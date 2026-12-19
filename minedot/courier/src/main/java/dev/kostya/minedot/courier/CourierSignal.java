package dev.kostya.minedot.courier;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * Сигнал «у меня есть курьер» и «курьер улетел за вещами» через слои скина, как у типов.
 *
 * Ближняя часть (~0,8 с, кто тебя видит): 4 символа, шапка — такт: [42][53][что][проверка].
 * Дальняя часть (через таб, все на сервере): синхро-пауза 45 тиков и две паузы:
 * «что» (5, 10 или 15 тиков) и проверка (до суммы 20 тиков).
 * Что: 1 — есть курьер-призрак, 2 — доставка, 3 — есть курьер-кот.
 * Метки и паузы отличаются от типов ([42][21], 27 тиков) и чат-колеса ([42][37], 36 тиков).
 *
 * Когда шлём: через 5 с после входа, когда на сервер кто-то зашёл, раз в 5 минут и при доставке.
 * Канал занимаем через общий SkinLock.
 */
final class CourierSignal {
	private static final Logger LOGGER = LoggerFactory.getLogger("minedot_courier");

	static final int PRESENT = 1;
	static final int DELIVER = 2;
	/** «У меня есть курьер» в облике кота */
	static final int PRESENT_CAT = 3;
	/** «У меня есть курьер» в наземном режиме: призрак и кот */
	static final int PRESENT_GHOST_GROUND = 4;
	static final int PRESENT_CAT_GROUND = 5;
	/**
	 * Сумма двух дальних пауз в единицах GAP_UNIT: «что» + проверка. С шагом 4 тика самая длинная пауза
	 * 20 тиков — меньше синхро-пауз всех каналов (типы 24–31, чат 33–40, курьер 42–48).
	 */
	private static final int FAR_SUM = 6;

	private static final int HAT = 1 << 6;
	private static final int DATA = 0x3F;
	private static final int START_A = 0b101010;
	private static final int START_B = 0b110101;
	private static final int NEAR_STEP = 4;
	private static final int SYNC_GAP = 45;
	private static final int SYNC_MIN = 42;
	private static final int SYNC_MAX = 48;
	private static final int GAP_UNIT = 4;

	private static final int FIRST_DELAY_TICKS = 100;
	private static final int PERIOD_TICKS = 5 * 60 * 20;

	private record Step(int delay, int mask) {
	}

	private static final Deque<Integer> OUTBOX = new ArrayDeque<>();
	private static final Deque<Step> STEPS = new ArrayDeque<>();
	private static int waitTicks = 0;
	private static long tickCounter = 0;
	private static long nextAnnounce = FIRST_DELAY_TICKS;
	private static int lastTabSize = -1;

	// Приём
	private static final Set<UUID> OWNERS = new HashSet<>();
	private static final Map<UUID, Integer> LAST_MASK = new HashMap<>();
	private static final Map<UUID, List<Integer>> NEAR_HISTORY = new HashMap<>();
	private static final Map<UUID, Boolean> LAST_TAB_HAT = new HashMap<>();
	private static final Map<UUID, Long> LAST_TAB_EVENT = new HashMap<>();
	private static final Set<UUID> FAR_WAIT = new HashSet<>();

	private CourierSignal() {
	}

	static Set<UUID> owners() {
		return OWNERS;
	}

	static void announceDelivery() {
		queue(DELIVER);
	}

	static void announceSoon() {
		nextAnnounce = Math.min(nextAnnounce, tickCounter + 20);
	}

	private static void queue(int what) {
		if (!MineDoTCourier.share || !MineDoTCourier.enabled) {
			return;
		}
		if (OUTBOX.size() < 3) {
			OUTBOX.addLast(what);
		}
	}

	static void reset() {
		if (!STEPS.isEmpty()) {
			SkinLock.release();
		}
		OUTBOX.clear();
		STEPS.clear();
		waitTicks = 0;
		nextAnnounce = tickCounter + FIRST_DELAY_TICKS;
		lastTabSize = -1;
		OWNERS.clear();
		LAST_MASK.clear();
		NEAR_HISTORY.clear();
		LAST_TAB_HAT.clear();
		LAST_TAB_EVENT.clear();
		FAR_WAIT.clear();
	}

	static void tick(Minecraft mc) {
		ClientPacketListener connection = mc.getConnection();
		if (mc.player == null || mc.level == null || connection == null) {
			return;
		}
		tickCounter++;

		// Кто-то зашёл на сервер — пусть узнает про нашего курьера
		int tabSize = connection.getOnlinePlayers().size();
		if (lastTabSize >= 0 && tabSize > lastTabSize) {
			nextAnnounce = Math.min(nextAnnounce, tickCounter + 100);
		}
		lastTabSize = tabSize;
		if (tickCounter >= nextAnnounce) {
			nextAnnounce = tickCounter + PERIOD_TICKS;
			if (OUTBOX.stream().noneMatch(CourierSignal::isPresent)) {
				queue(presentCode());
			}
		}

		tickSend(mc);
		tickReceiveNear(mc);
		tickReceiveFar(mc, connection);
	}

	// ================= отправка =================

	private static void tickSend(Minecraft mc) {
		if (waitTicks > 0) {
			waitTicks--;
			return;
		}
		if (STEPS.isEmpty()) {
			Integer what = OUTBOX.peekFirst();
			if (what == null) {
				return;
			}
			buildFrame(what, realMask(mc));
			long ms = 0;
			for (Step s : STEPS) {
				ms += s.delay() * 50L;
			}
			if (!SkinLock.tryAcquire(ms + 500)) {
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

	static int check(int what) {
		return (what * 11 + 7) & DATA;
	}

	private static void buildFrame(int what, int realMask) {
		STEPS.clear();
		int hat = realMask & HAT;
		int other = realMask & ~(HAT | DATA);
		int base = realMask & ~HAT;
		int[] near = {START_A, START_B, what, check(what)};
		boolean first = true;
		for (int d : near) {
			hat ^= HAT;
			STEPS.addLast(new Step(first ? 0 : NEAR_STEP, other | hat | d));
			first = false;
		}
		// 4 переключения — шапка как была; вернуть остальные слои
		STEPS.addLast(new Step(NEAR_STEP, realMask));
		// дальняя часть: синхро-пауза от последнего переключения ближней части и одна пауза
		hat ^= HAT;
		STEPS.addLast(new Step(SYNC_GAP - NEAR_STEP, base | hat));
		hat ^= HAT;
		STEPS.addLast(new Step(GAP_UNIT * what, base | hat));
		hat ^= HAT;
		STEPS.addLast(new Step(GAP_UNIT * (FAR_SUM - what), base | hat));
		STEPS.addLast(new Step(10, realMask));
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

	// ================= приём =================

	private static boolean known(int what) {
		return what == DELIVER || isPresent(what);
	}

	private static boolean isPresent(int what) {
		return what == PRESENT || what == PRESENT_CAT || what == PRESENT_GHOST_GROUND || what == PRESENT_CAT_GROUND;
	}

	private static int presentCode() {
		boolean cat = MineDoTCourier.SKIN_CAT.equals(MineDoTCourier.skin);
		if (MineDoTCourier.ground) {
			return cat ? PRESENT_CAT_GROUND : PRESENT_GHOST_GROUND;
		}
		return cat ? PRESENT_CAT : PRESENT;
	}

	/** Облик курьера другого игрока: пока не узнали — призрак. */
	static String skinOf(UUID id) {
		return SKINS.getOrDefault(id, MineDoTCourier.SKIN_GHOST);
	}

	/** Ходит ли курьер другого игрока по земле: пока не узнали — летает. */
	static boolean groundOf(UUID id) {
		return GROUND.contains(id);
	}

	private static final Set<UUID> GROUND = new HashSet<>();

	private static final Map<UUID, String> SKINS = new HashMap<>();

	private static void received(UUID id, int what, boolean near) {
		OWNERS.add(id);
		if (what == PRESENT) {
			SKINS.put(id, MineDoTCourier.SKIN_GHOST);
		} else if (what == PRESENT_CAT) {
			SKINS.put(id, MineDoTCourier.SKIN_CAT);
		} else if (what == PRESENT_GHOST_GROUND) {
			SKINS.put(id, MineDoTCourier.SKIN_GHOST);
		} else if (what == PRESENT_CAT_GROUND) {
			SKINS.put(id, MineDoTCourier.SKIN_CAT);
		}
		if (isPresent(what)) {
			if (what == PRESENT_GHOST_GROUND || what == PRESENT_CAT_GROUND) {
				GROUND.add(id);
			} else {
				GROUND.remove(id);
			}
		}
		if (what == DELIVER) {
			if (near) {
				FAR_WAIT.add(id);
			} else if (FAR_WAIT.remove(id)) {
				return; // эту доставку уже показали по ближней части
			}
			CourierManager.deliverRemote(id);
		}
	}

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
			if (h.size() > 4) {
				h.remove(0);
			}
			if (h.size() == 4 && h.get(0) == START_A && h.get(1) == START_B) {
				int what = h.get(2);
				if (known(what) && h.get(3) == check(what)) {
					h.clear();
					received(id, what, true);
				}
			}
		}
		LAST_MASK.keySet().retainAll(seen);
		NEAR_HISTORY.keySet().retainAll(seen);
	}

	private static void tickReceiveFar(Minecraft mc, ClientPacketListener connection) {
		UUID self = mc.player.getUUID();
		Set<UUID> online = new HashSet<>();
		Map<UUID, Long> syncAt = SYNC_SEEN;
		for (PlayerInfo info : connection.getOnlinePlayers()) {
			UUID id = info.getProfile().id();
			online.add(id);
			if (id.equals(self)) {
				continue;
			}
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
				syncAt.put(id, tickCounter);
				continue;
			}
			Long syncTick = syncAt.remove(id);
			if (syncTick != null) {
				int what = Math.round(gap / (float) GAP_UNIT);
				if (known(what)) {
					FAR_WHAT.put(id, what);
				}
				continue;
			}
			Integer what = FAR_WHAT.remove(id);
			if (what != null && Math.round(gap / (float) GAP_UNIT) == FAR_SUM - what) {
				received(id, what, false);
			}
		}
		// Ушёл с сервера — забываем его курьера
		OWNERS.retainAll(online);
		LAST_TAB_HAT.keySet().retainAll(online);
		LAST_TAB_EVENT.keySet().retainAll(online);
		syncAt.keySet().retainAll(online);
		FAR_WHAT.keySet().retainAll(online);
		FAR_WAIT.retainAll(online);
	}

	private static final Map<UUID, Long> SYNC_SEEN = new HashMap<>();
	private static final Map<UUID, Integer> FAR_WHAT = new HashMap<>();

	private static int maskOf(Player player) {
		int mask = 0;
		for (PlayerModelPart part : PlayerModelPart.values()) {
			if (player.isModelPartShown(part)) {
				mask |= part.getMask();
			}
		}
		return mask;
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
