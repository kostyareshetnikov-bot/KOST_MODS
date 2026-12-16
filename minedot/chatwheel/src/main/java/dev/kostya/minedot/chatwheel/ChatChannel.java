package dev.kostya.minedot.chatwheel;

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
 * Передача номера фразы чат-колеса через слои скина, как типы в MineDoT Tips.
 *
 * Ближняя часть (~0,5 с, кто тебя видит): 3 символа по 6 бит, шапка — такт:
 * [42][37][номер + проверка]. У типов кадр начинается с [42][21], так что моды друг другу не мешают.
 *
 * Дальняя часть (~3 с, все через таб): синхро-пауза 36 тиков (у типов 27), затем 2 паузы
 * по 5/10/15/20 тиков: 3 бита номера + 1 бит чётности.
 *
 * Канал скина общий с типами: занимаем его через SkinLock.
 */
public final class ChatChannel {
	private static final Logger LOGGER = LoggerFactory.getLogger("minedot_chatwheel");

	private static final int HAT = 1 << 6;
	private static final int DATA = 0x3F;

	private static final int START_A = 0b101010;
	private static final int START_B = 0b100101;
	private static final int NEAR_STEP = 4;

	private static final int SYNC_GAP = 36;
	private static final int SYNC_MIN = 33;
	private static final int SYNC_MAX = 40;
	private static final int GAP_UNIT = 5;
	private static final int FAR_LEN = 2;

	private static final long FAR_ECHO_MS = 6_000;
	private static final int MAX_OUTBOX = 2;

	private record Step(int delay, int mask) {
	}

	private static final Deque<Integer> OUTBOX = new ArrayDeque<>();
	private static final Deque<Step> STEPS = new ArrayDeque<>();
	private static int waitTicks = 0;

	private static long tickCounter = 0;
	private static final Map<UUID, Integer> LAST_MASK = new HashMap<>();
	private static final Map<UUID, List<Integer>> NEAR_HISTORY = new HashMap<>();
	private static final Map<UUID, Boolean> LAST_TAB_HAT = new HashMap<>();
	private static final Map<UUID, Long> LAST_TAB_EVENT = new HashMap<>();
	private static final Map<UUID, List<Integer>> FAR_READ = new HashMap<>();
	private static final Map<UUID, Long> AWAIT_FAR_ECHO = new HashMap<>();

	private ChatChannel() {
	}

	/** Отправить фразу с номером index (0..7). */
	public static void send(int index) {
		if (index < 0 || index > 7) {
			return;
		}
		if (OUTBOX.size() >= MAX_OUTBOX) {
			OUTBOX.pollFirst();
		}
		OUTBOX.addLast(index);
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
			Integer index = OUTBOX.peekFirst();
			if (index == null) {
				return;
			}
			buildFrame(index, realMask(mc));
			if (!SkinLock.tryAcquire(frameMs() + 500)) {
				STEPS.clear();
				return; // канал занят типом — подождём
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

	private static long frameMs() {
		long ticks = 0;
		for (Step s : STEPS) {
			ticks += s.delay();
		}
		return ticks * 50;
	}

	private static void buildFrame(int index, int realMask) {
		STEPS.clear();
		int hat = realMask & HAT;
		int other = realMask & ~(HAT | DATA);
		int base = realMask & ~HAT;

		// ближняя часть: 3 переключения шапки
		int[] near = {START_A, START_B, nearData(index)};
		boolean first = true;
		for (int d : near) {
			hat ^= HAT;
			STEPS.addLast(new Step(first ? 0 : NEAR_STEP, other | hat | d));
			first = false;
		}
		// вернуть остальные слои, шапку пока не трогаем (для таба это не событие)
		STEPS.addLast(new Step(NEAR_STEP, base | hat));

		// дальняя часть: синхро-пауза от последнего переключения ближней части, затем 2 паузы
		hat ^= HAT;
		STEPS.addLast(new Step(SYNC_GAP - NEAR_STEP, base | hat));
		for (int v : farSymbols(index)) {
			hat ^= HAT;
			STEPS.addLast(new Step(GAP_UNIT * (v + 1), base | hat));
		}
		// 3 + 1 + 2 = 6 переключений: шапка снова как была
		STEPS.addLast(new Step(10, realMask));
	}

	static int nearData(int index) {
		return (index & 7) | (((index * 5 + 3) & 7) << 3);
	}

	static int[] farSymbols(int index) {
		int parity = (Integer.bitCount(index & 7) + 1) & 1;
		return new int[] {index & 3, ((index >> 2) & 1) | (parity << 1)};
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
			List<Integer> h = NEAR_HISTORY.computeIfAbsent(id, k -> new ArrayList<>());
			h.add(mask & DATA);
			if (h.size() > 3) {
				h.remove(0);
			}
			if (h.size() == 3 && h.get(0) == START_A && h.get(1) == START_B) {
				int d = h.get(2);
				int index = d & 7;
				if (nearData(index) == d) {
					h.clear();
					AWAIT_FAR_ECHO.put(id, System.currentTimeMillis());
					ChatDisplay.push(player.getGameProfile().name(), index);
				}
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

	// ================= приём: дальняя часть (таб) =================

	private static void tickReceiveFar(Minecraft mc) {
		ClientPacketListener connection = mc.getConnection();
		if (connection == null) {
			return;
		}
		UUID self = mc.player.getUUID();
		long now = System.currentTimeMillis();
		AWAIT_FAR_ECHO.values().removeIf(t -> now - t > FAR_ECHO_MS);
		List<UUID> seen = new ArrayList<>();

		for (PlayerInfo info : connection.getOnlinePlayers()) {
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
				int index = symbols.get(0) | ((symbols.get(1) & 1) << 2);
				int[] expect = farSymbols(index);
				if (expect[1] != symbols.get(1)) {
					continue;
				}
				if (AWAIT_FAR_ECHO.remove(id) != null) {
					continue; // уже показано по ближней части
				}
				ChatDisplay.push(info.getProfile().name(), index);
			}
		}
		LAST_TAB_HAT.keySet().retainAll(seen);
		LAST_TAB_EVENT.keySet().retainAll(seen);
		FAR_READ.keySet().retainAll(seen);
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
