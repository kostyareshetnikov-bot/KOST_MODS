package dev.kostya.minedot.tips;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * Передача типов без плагинов и без чата, через слои скина. Один тип — один кадр из двух частей.
 *
 * 1. Ближняя часть (~1 с). Все 7 слоёв скина сервер рассылает тем, кто видит игрока.
 *    6 символов по 6 бит (плащ..правая штанина), шапка переключается на каждом символе
 *    и служит тактом: [42][21][16 бит кода ника][проверка].
 *
 * 2. Дальняя часть (~4,5 с после ближней). О смене шапки сервер сообщает ВСЕМ через таб.
 *    Данные лежат в паузах между переключениями шапки. Последнее переключение ближней части
 *    служит стартом, затем синхро-пауза 27 тиков и 5 пауз по 5/10/15/20 тиков (2 бита каждая):
 *    6 бит кода ника + 2 бита «соли» + 2 бита проверки.
 *    Соль подбирается так, чтобы 6-битный код получателя не совпадал ни с чьим в табе.
 *
 * Если под код подходят два ника, тип не показывается: лучше ничего, чем не тому.
 * Игроки без мода видят только мигание внешнего слоя скина.
 */
public final class SkinChannel {
	private static final Logger LOGGER = LoggerFactory.getLogger("minedot");

	private static final int HAT = 1 << 6;
	private static final int DATA = 0x3F;

	// Ближняя часть
	private static final int START_A = 0b101010;
	private static final int START_B = 0b010101;
	private static final int NEAR_LEN = 6;
	private static final int NEAR_STEP = 4;

	// Дальняя часть
	private static final int SYNC_GAP = 27;
	private static final int SYNC_MIN = 24;
	private static final int SYNC_MAX = 31;
	/** Шаг паузы: 5/10/15/20 тиков. Лаг до ±2 тиков не ломает расшифровку. */
	private static final int GAP_UNIT = 5;
	private static final int FAR_LEN = 5;

	/** Дальняя часть приходит примерно через 4,5 с после ближней; ждём её с запасом. */
	private static final long FAR_ECHO_MS = 9_000;

	private record Step(int delay, int mask) {
	}

	// Отправка
	private static final Deque<String> OUTBOX = new ArrayDeque<>();
	private static final Deque<Step> STEPS = new ArrayDeque<>();
	private static int waitTicks = 0;

	// Приём
	private static long tickCounter = 0;
	private static final Map<UUID, Integer> LAST_MASK = new HashMap<>();
	private static final Map<UUID, List<Integer>> NEAR_HISTORY = new HashMap<>();
	private static final Map<UUID, Boolean> LAST_TAB_HAT = new HashMap<>();
	private static final Map<UUID, Long> LAST_TAB_EVENT = new HashMap<>();
	private static final Map<UUID, List<Integer>> FAR_READ = new HashMap<>();
	/** Игрок, чей тип уже пришёл ближней частью: его дальнюю часть того же кадра пропускаем. */
	private static final Map<UUID, Long> AWAIT_FAR_ECHO = new HashMap<>();

	private SkinChannel() {
	}

	public static void send(String target) {
		if (OUTBOX.size() < 5) {
			OUTBOX.addLast(target);
		}
	}

	public static void reset() {
		if (!STEPS.isEmpty()) {
			SkinLock.release();
		}
		OUTBOX.clear();
		STEPS.clear();
		waitTicks = 0;
		LAST_MASK.clear();
		NEAR_HISTORY.clear();
		LAST_TAB_HAT.clear();
		LAST_TAB_EVENT.clear();
		FAR_READ.clear();
		AWAIT_FAR_ECHO.clear();
	}

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.getConnection() == null) {
			return;
		}
		tickCounter++;
		tickSend(mc);
		tickReceiveNear(mc);
		tickReceiveFar(mc);
	}

	// ================= отправка =================

	private static void tickSend(Minecraft mc) {
		if (waitTicks > 0) {
			waitTicks--;
			return;
		}
		if (STEPS.isEmpty()) {
			String target = OUTBOX.peekFirst();
			if (target == null) {
				return;
			}
			buildFrame(target, realMask(mc));
			// Канал скина общий с чат-колесом: если занят, тип подождёт в очереди
			if (!SkinLock.tryAcquire(frameMs() + 500)) {
				STEPS.clear();
				return;
			}
			OUTBOX.pollFirst();
		}
		Step step = STEPS.pollFirst();
		if (step == null) {
			return;
		}
		sendMask(mc, step.mask());
		Step next = STEPS.peekFirst();
		waitTicks = next == null ? 0 : next.delay() - 1;
		if (next == null) {
			SkinLock.release();
		}
	}

	/** Сколько миллисекунд займёт собранный кадр. */
	private static long frameMs() {
		long ticks = 0;
		for (Step st : STEPS) {
			ticks += st.delay();
		}
		return ticks * 50;
	}

	private static void buildFrame(String target, int realMask) {
		STEPS.clear();
		int hat = realMask & HAT;
		int other = realMask & ~(HAT | DATA);

		// --- ближняя часть: 6 переключений шапки (чётное число, шапка вернётся как была) ---
		int full = fullHash(target);
		int p1 = full & DATA;
		int p2 = (full >> 6) & DATA;
		int p3 = (full >> 12) & 0x0F;
		int[] near = {START_A, START_B, p1, p2, p3, nearCheck(p1, p2, p3)};
		boolean first = true;
		for (int d : near) {
			hat ^= HAT;
			STEPS.addLast(new Step(first ? 0 : NEAR_STEP, other | hat | d));
			first = false;
		}
		// Вернуть остальные слои; шапка уже как была, так что для таба это не событие
		STEPS.addLast(new Step(NEAR_STEP, realMask));

		// --- дальняя часть: только шапка, остальные слои как были ---
		int base = realMask & ~HAT;
		int salt = pickSalt(target);
		int[] far = farSymbols(saltedHash(target, salt), salt);
		hat ^= HAT;
		// Старт отсчёта синхро-паузы — последнее переключение ближней части
		STEPS.addLast(new Step(SYNC_GAP - NEAR_STEP, base | hat));
		for (int v : far) {
			hat ^= HAT;
			STEPS.addLast(new Step(GAP_UNIT * (v + 1), base | hat));
		}
		// 6 + 1 + 5 = 12 переключений: шапка снова как была. Финальная отправка на всякий случай.
		STEPS.addLast(new Step(10, realMask));
	}

	/** Соль, при которой 6-битный код получателя уникален среди всех в табе. */
	private static int pickSalt(String target) {
		List<String> names = Players.allNames();
		int bestSalt = 0;
		int bestCount = Integer.MAX_VALUE;
		for (int salt = 0; salt < 4; salt++) {
			int code = saltedHash(target, salt);
			int count = 0;
			for (String name : names) {
				if (saltedHash(name, salt) == code) {
					count++;
				}
			}
			if (count <= 1) {
				return salt;
			}
			if (count < bestCount) {
				bestCount = count;
				bestSalt = salt;
			}
		}
		return bestSalt;
	}

	private static int[] farSymbols(int code6, int salt) {
		int[] s = {code6 & 3, (code6 >> 2) & 3, (code6 >> 4) & 3, salt & 3, 0};
		s[4] = farCheck(s);
		return s;
	}

	private static int farCheck(int[] s) {
		int sum = 1;
		for (int i = 0; i < 4; i++) {
			sum += s[i] * (i + 1);
		}
		return sum & 3;
	}

	private static int realMask(Minecraft mc) {
		Object value = component(mc.options.buildPlayerInformation(), "modelCustomisation");
		return value instanceof Integer i ? i : 0x7F;
	}

	private static void sendMask(Minecraft mc, int mask) {
		ClientPacketListener connection = mc.getConnection();
		if (connection == null) {
			return;
		}
		ClientInformation info = withMask(mc.options.buildPlayerInformation(), mask);
		if (info != null) {
			connection.send(new ServerboundClientInformationPacket(info));
		}
	}

	// ================= приём: ближняя часть =================

	private static void tickReceiveNear(Minecraft mc) {
		UUID self = mc.player.getUUID();
		List<UUID> seen = new ArrayList<>();

		for (Player player : mc.level.players()) {
			UUID id = player.getUUID();
			if (id.equals(self)) {
				continue;
			}
			seen.add(id);

			int mask = maskOf(player);
			Integer last = LAST_MASK.put(id, mask);
			if (last == null || ((last ^ mask) & HAT) == 0) {
				continue;
			}

			List<Integer> history = NEAR_HISTORY.computeIfAbsent(id, k -> new ArrayList<>());
			history.add(mask & DATA);
			if (history.size() > NEAR_LEN) {
				history.remove(0);
			}
			String target = decodeNear(history);
			if (target != null) {
				history.clear();
				AWAIT_FAR_ECHO.put(id, System.currentTimeMillis());
				TipPopup.push(new TipPopup.Tip(player.getGameProfile().name(), target));
			}
		}

		LAST_MASK.keySet().retainAll(seen);
		NEAR_HISTORY.keySet().retainAll(seen);
	}

	private static int maskOf(Player player) {
		int mask = 0;
		for (PlayerModelPart part : PlayerModelPart.values()) {
			if (player.isModelPartShown(part)) {
				mask |= part.getMask();
			}
		}
		return mask;
	}

	private static String decodeNear(List<Integer> h) {
		if (h.size() != NEAR_LEN || h.get(0) != START_A || h.get(1) != START_B) {
			return null;
		}
		int p1 = h.get(2);
		int p2 = h.get(3);
		int p3 = h.get(4);
		if (p3 > 0x0F || h.get(5) != nearCheck(p1, p2, p3)) {
			return null;
		}
		int code = p1 | (p2 << 6) | (p3 << 12);
		return uniqueName(name -> fullHash(name) == code);
	}

	private static int nearCheck(int p1, int p2, int p3) {
		return (p1 * 7 + p2 * 13 + p3 * 17 + 29) & DATA;
	}

	// ================= приём: дальняя часть (таб) =================

	private static void tickReceiveFar(Minecraft mc) {
		UUID self = mc.player.getUUID();
		List<UUID> seen = new ArrayList<>();
		long now = System.currentTimeMillis();
		AWAIT_FAR_ECHO.values().removeIf(t -> now - t > FAR_ECHO_MS);

		for (PlayerInfo info : Players.online()) {
			UUID id = info.getProfile().id();
			if (id.equals(self)) {
				continue;
			}
			seen.add(id);

			boolean hat = info.showHat();
			Boolean last = LAST_TAB_HAT.put(id, hat);
			if (last == null || last == hat) {
				continue;
			}

			Long prev = LAST_TAB_EVENT.put(id, tickCounter);
			if (prev == null) {
				continue;
			}
			int gap = (int) (tickCounter - prev);

			if (gap >= SYNC_MIN && gap <= SYNC_MAX) {
				FAR_READ.put(id, new ArrayList<>());
				continue;
			}
			List<Integer> symbols = FAR_READ.get(id);
			if (symbols == null) {
				continue;
			}
			int v = Math.round(gap / (float) GAP_UNIT) - 1;
			if (v < 0 || v > 3) {
				FAR_READ.remove(id);
				continue;
			}
			symbols.add(v);
			if (symbols.size() == FAR_LEN) {
				FAR_READ.remove(id);
				String target = decodeFar(symbols);
				if (target == null) {
					continue;
				}
				// Этот кадр уже показан по ближней части
				if (AWAIT_FAR_ECHO.remove(id) != null) {
					continue;
				}
				TipPopup.push(new TipPopup.Tip(info.getProfile().name(), target));
			}
		}

		LAST_TAB_HAT.keySet().retainAll(seen);
		LAST_TAB_EVENT.keySet().retainAll(seen);
		FAR_READ.keySet().retainAll(seen);
	}

	private static String decodeFar(List<Integer> symbols) {
		int[] s = symbols.stream().mapToInt(Integer::intValue).toArray();
		if (s[4] != farCheck(s)) {
			return null;
		}
		int code = s[0] | (s[1] << 2) | (s[2] << 4);
		int salt = s[3];
		return uniqueName(name -> saltedHash(name, salt) == code);
	}

	// ================= коды ников =================

	private interface NameTest {
		boolean matches(String name);
	}

	/** Ник, если под код подходит ровно один игрок в табе, иначе null. */
	private static String uniqueName(NameTest test) {
		String found = null;
		for (String name : Players.allNames()) {
			if (test.matches(name)) {
				if (found != null) {
					return null;
				}
				found = name;
			}
		}
		return found;
	}

	private static int fullHash(String name) {
		return name.toLowerCase().hashCode() & 0xFFFF;
	}

	private static int saltedHash(String name, int salt) {
		int h = name.toLowerCase().hashCode() ^ (salt * 0x45D9F3B);
		h = (h ^ (h >>> 16)) * 0x45D9F3B;
		h ^= h >>> 16;
		return h & 0x3F;
	}

	// ---------- ClientInformation: копия записи с другим набором слоёв ----------

	private static Object component(Object record, String name) {
		try {
			for (RecordComponent c : record.getClass().getRecordComponents()) {
				if (c.getName().equals(name)) {
					return c.getAccessor().invoke(record);
				}
			}
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("Не удалось прочитать {}", name, e);
		}
		return null;
	}

	private static ClientInformation withMask(ClientInformation info, int mask) {
		try {
			RecordComponent[] parts = ClientInformation.class.getRecordComponents();
			Class<?>[] types = new Class<?>[parts.length];
			Object[] values = new Object[parts.length];
			for (int i = 0; i < parts.length; i++) {
				types[i] = parts[i].getType();
				values[i] = parts[i].getName().equals("modelCustomisation") ? mask : parts[i].getAccessor().invoke(info);
			}
			Constructor<ClientInformation> ctor = ClientInformation.class.getDeclaredConstructor(types);
			return ctor.newInstance(values);
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("Не удалось собрать ClientInformation", e);
			return null;
		}
	}
}
