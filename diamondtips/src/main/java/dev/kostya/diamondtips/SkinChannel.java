package dev.kostya.diamondtips;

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
 * Передача типов без плагинов и без чата, через слои скина.
 *
 * 1. Ближний канал (быстрый, ~1 с). Все 7 слоёв скина сервер рассылает тем, кто видит игрока.
 *    Кадр: 6 символов по 6 бит (плащ..правая штанина), шапка переключается на каждом символе
 *    и служит тактом: [42][21][хеш ника x3][контрольная сумма].
 *
 * 2. Дальний канал (~5 с). Когда меняется шапка, сервер сообщает об этом ВСЕМ игрокам через таб.
 *    Данные лежат в паузах между переключениями шапки:
 *    синхро-пауза 30 тиков, потом 6 пауз по 5/10/15/20 тиков = 2 бита каждая
 *    (10 бит хеша ника + 2 бита проверки).
 *
 * Игроки без мода видят только мигание внешнего слоя скина.
 */
public final class SkinChannel {
	private static final Logger LOGGER = LoggerFactory.getLogger("diamondtips");

	private static final int HAT = 1 << 6;
	private static final int DATA = 0x3F;

	// Ближний канал
	private static final int START_A = 0b101010;
	private static final int START_B = 0b010101;
	private static final int FRAME_LEN = 6;
	private static final int NEAR_STEP = 4;

	// Дальний канал
	private static final int SYNC_GAP = 30;
	private static final int SYNC_MIN = 26;
	private static final int SYNC_MAX = 34;
	/** Шаг паузы: 5/10/15/20 тиков. Лаг до ±2 тиков не ломает расшифровку. */
	private static final int GAP_UNIT = 5;
	private static final int FAR_SYMBOLS = 6;

	/** Один и тот же тип, пришедший обоими каналами, показываем один раз. */
	private static final long DEDUPE_MS = 15_000;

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
	private static final Map<UUID, List<Integer>> FAR_SYMBOLS_READ = new HashMap<>();
	private static final Map<String, Long> RECENT = new HashMap<>();

	private SkinChannel() {
	}

	public static void send(String target) {
		if (OUTBOX.size() < 5) {
			OUTBOX.addLast(target);
		}
	}

	public static void reset() {
		OUTBOX.clear();
		STEPS.clear();
		waitTicks = 0;
		LAST_MASK.clear();
		NEAR_HISTORY.clear();
		LAST_TAB_HAT.clear();
		LAST_TAB_EVENT.clear();
		FAR_SYMBOLS_READ.clear();
		RECENT.clear();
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
			String target = OUTBOX.pollFirst();
			if (target == null) {
				return;
			}
			buildFrames(target, realMask(mc));
		}
		Step step = STEPS.pollFirst();
		if (step == null) {
			return;
		}
		sendMask(mc, step.mask());
		Step next = STEPS.peekFirst();
		waitTicks = next == null ? 0 : next.delay() - 1;
	}

	private static void buildFrames(String target, int realMask) {
		STEPS.clear();
		int hash = nameHash(target);
		int hat = realMask & HAT;
		int other = realMask & ~(HAT | DATA);

		// --- ближний кадр ---
		int p1 = hash & DATA;
		int p2 = (hash >> 6) & DATA;
		int p3 = (hash >> 12) & 0x0F;
		int[] data = {START_A, START_B, p1, p2, p3, nearChecksum(p1, p2, p3)};
		for (int d : data) {
			hat ^= HAT;
			STEPS.addLast(new Step(NEAR_STEP, other | hat | d));
		}
		STEPS.addLast(new Step(NEAR_STEP, realMask));
		hat = realMask & HAT;

		// --- дальний кадр: только шапка, остальные слои как были ---
		int base = realMask & ~HAT;
		hat ^= HAT;
		STEPS.addLast(new Step(12, base | hat)); // первое переключение
		hat ^= HAT;
		STEPS.addLast(new Step(SYNC_GAP, base | hat)); // синхро-пауза
		for (int v : farSymbols(hash)) {
			hat ^= HAT;
			STEPS.addLast(new Step(GAP_UNIT * (v + 1), base | hat));
		}
		STEPS.addLast(new Step(30, realMask)); // вернуть шапку как была
	}

	private static int[] farSymbols(int hash) {
		int h = hash & 0x3FF;
		int[] s = new int[FAR_SYMBOLS];
		for (int i = 0; i < 5; i++) {
			s[i] = (h >> (i * 2)) & 3;
		}
		s[5] = farChecksum(s);
		return s;
	}

	private static int farChecksum(int[] s) {
		int sum = 1;
		for (int i = 0; i < 5; i++) {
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

	// ================= приём: ближний канал =================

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
			if (history.size() > FRAME_LEN) {
				history.remove(0);
			}
			String target = decodeNear(history);
			if (target != null) {
				history.clear();
				deliver(player.getGameProfile().name(), target);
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
		if (h.size() != FRAME_LEN || h.get(0) != START_A || h.get(1) != START_B) {
			return null;
		}
		int p1 = h.get(2);
		int p2 = h.get(3);
		int p3 = h.get(4);
		if (p3 > 0x0F || h.get(5) != nearChecksum(p1, p2, p3)) {
			return null;
		}
		return nameByHash(p1 | (p2 << 6) | (p3 << 12), 0xFFFF);
	}

	private static int nearChecksum(int p1, int p2, int p3) {
		return (p1 * 7 + p2 * 13 + p3 * 17 + 29) & DATA;
	}

	// ================= приём: дальний канал (таб) =================

	private static void tickReceiveFar(Minecraft mc) {
		UUID self = mc.player.getUUID();
		List<UUID> seen = new ArrayList<>();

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

			// Шапка переключилась: смотрим паузу с прошлого переключения
			Long prev = LAST_TAB_EVENT.put(id, tickCounter);
			if (prev == null) {
				continue;
			}
			int gap = (int) (tickCounter - prev);

			if (gap >= SYNC_MIN && gap <= SYNC_MAX) {
				FAR_SYMBOLS_READ.put(id, new ArrayList<>());
				continue;
			}
			List<Integer> symbols = FAR_SYMBOLS_READ.get(id);
			if (symbols == null) {
				continue;
			}
			int v = Math.round(gap / (float) GAP_UNIT) - 1;
			if (v < 0 || v > 3) {
				FAR_SYMBOLS_READ.remove(id);
				continue;
			}
			symbols.add(v);
			if (symbols.size() == FAR_SYMBOLS) {
				FAR_SYMBOLS_READ.remove(id);
				String target = decodeFar(symbols);
				if (target != null) {
					deliver(info.getProfile().name(), target);
				}
			}
		}

		LAST_TAB_HAT.keySet().retainAll(seen);
		LAST_TAB_EVENT.keySet().retainAll(seen);
		FAR_SYMBOLS_READ.keySet().retainAll(seen);
	}

	private static String decodeFar(List<Integer> symbols) {
		int[] s = symbols.stream().mapToInt(Integer::intValue).toArray();
		if (s[5] != farChecksum(s)) {
			return null;
		}
		int h = 0;
		for (int i = 0; i < 5; i++) {
			h |= s[i] << (i * 2);
		}
		return nameByHash(h, 0x3FF);
	}

	// ================= общее =================

	private static void deliver(String sender, String target) {
		long now = System.currentTimeMillis();
		RECENT.values().removeIf(t -> now - t > DEDUPE_MS);
		String key = sender.toLowerCase() + ">" + target.toLowerCase();
		if (RECENT.containsKey(key)) {
			return;
		}
		RECENT.put(key, now);
		TipPopup.push(new TipPopup.Tip(sender, target));
	}

	private static String nameByHash(int hash, int bits) {
		for (String name : Players.allNames()) {
			if ((nameHash(name) & bits) == hash) {
				return name;
			}
		}
		return null;
	}

	private static int nameHash(String name) {
		return name.toLowerCase().hashCode() & 0xFFFF;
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
