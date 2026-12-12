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
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * Передача типов без плагинов и без чата.
 *
 * Слои скина (плащ, куртка, рукава, штанины, шапка) клиент сообщает серверу сам,
 * а сервер рассылает их всем, кто видит игрока. Мод на ~1 секунду переключает слои
 * по коду, моды других игроков этот код читают. Игроки без мода видят только
 * короткое мигание внешнего слоя скина.
 *
 * Кадр: 6 символов по 6 бит (плащ..правая штанина). Шапка меняется на каждом
 * символе и служит «тактом»: новый символ = шапка переключилась.
 * [42][21][хеш ника, 3 символа][контрольная сумма], потом слои возвращаются как были.
 */
public final class SkinChannel {
	private static final Logger LOGGER = LoggerFactory.getLogger("diamondtips");

	private static final int HAT = 1 << 6;
	private static final int DATA = 0x3F;
	private static final int START_A = 0b101010;
	private static final int START_B = 0b010101;
	private static final int FRAME_LEN = 6;
	/** Тиков между символами: с запасом на лаги сервера. */
	private static final int TICKS_PER_SYMBOL = 4;

	// Отправка
	private static final Deque<String> OUTBOX = new ArrayDeque<>();
	private static final Deque<Integer> SYMBOLS = new ArrayDeque<>();
	private static int waitTicks = 0;
	private static boolean sending = false;

	// Приём
	private static final Map<UUID, Integer> LAST_MASK = new HashMap<>();
	private static final Map<UUID, List<Integer>> HISTORY = new HashMap<>();

	private SkinChannel() {
	}

	public static void send(String target) {
		if (OUTBOX.size() < 5) {
			OUTBOX.addLast(target);
		}
	}

	public static void reset() {
		OUTBOX.clear();
		SYMBOLS.clear();
		sending = false;
		waitTicks = 0;
		LAST_MASK.clear();
		HISTORY.clear();
	}

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null || mc.getConnection() == null) {
			return;
		}
		tickSend(mc);
		tickReceive(mc);
	}

	// ---------- отправка ----------

	private static void tickSend(Minecraft mc) {
		if (waitTicks > 0) {
			waitTicks--;
			return;
		}

		if (!sending) {
			String target = OUTBOX.pollFirst();
			if (target == null) {
				return;
			}
			buildFrame(target, realMask(mc));
			sending = true;
		}

		Integer mask = SYMBOLS.pollFirst();
		if (mask == null) {
			sending = false;
			return;
		}
		sendMask(mc, mask);
		waitTicks = TICKS_PER_SYMBOL - 1;
	}

	private static void buildFrame(String target, int realMask) {
		SYMBOLS.clear();
		int hash = nameHash(target);
		int p1 = hash & DATA;
		int p2 = (hash >> 6) & DATA;
		int p3 = (hash >> 12) & 0x0F;
		int[] data = {START_A, START_B, p1, p2, p3, checksum(p1, p2, p3)};

		int hat = realMask & HAT;
		int other = realMask & ~(HAT | DATA);
		for (int d : data) {
			hat ^= HAT;
			SYMBOLS.addLast(other | hat | d);
		}
		SYMBOLS.addLast(realMask); // вернуть скин как был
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

	// ---------- приём ----------

	private static void tickReceive(Minecraft mc) {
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

			List<Integer> history = HISTORY.computeIfAbsent(id, k -> new ArrayList<>());
			history.add(mask & DATA);
			if (history.size() > FRAME_LEN) {
				history.remove(0);
			}
			String target = decode(history);
			if (target != null) {
				history.clear();
				TipPopup.push(new TipPopup.Tip(player.getGameProfile().name(), target));
			}
		}

		LAST_MASK.keySet().retainAll(seen);
		HISTORY.keySet().retainAll(seen);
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

	private static String decode(List<Integer> h) {
		if (h.size() != FRAME_LEN || h.get(0) != START_A || h.get(1) != START_B) {
			return null;
		}
		int p1 = h.get(2);
		int p2 = h.get(3);
		int p3 = h.get(4);
		if (p3 > 0x0F || h.get(5) != checksum(p1, p2, p3)) {
			return null;
		}
		int hash = p1 | (p2 << 6) | (p3 << 12);
		for (String name : Players.allNames()) {
			if (nameHash(name) == hash) {
				return name;
			}
		}
		return null;
	}

	private static int nameHash(String name) {
		return name.toLowerCase().hashCode() & 0xFFFF;
	}

	private static int checksum(int p1, int p2, int p3) {
		return (p1 * 7 + p2 * 13 + p3 * 17 + 29) & DATA;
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
