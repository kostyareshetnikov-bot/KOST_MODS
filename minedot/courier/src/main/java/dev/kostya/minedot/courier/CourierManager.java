package dev.kostya.minedot.courier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;

/**
 * Все курьеры в мире: свой и курьеры игроков, от которых пришёл сигнал «у меня есть курьер».
 * Чужой курьер появляется, когда его хозяин в зоне видимости, и живёт по тем же правилам.
 */
final class CourierManager {
	private static final Map<UUID, Courier> COURIERS = new HashMap<>();
	/** Хозяин → тик, до которого курьер «в пути к возрождению». */
	private static final Map<UUID, Long> RESPAWN_AT = new HashMap<>();
	private static ClientLevel lastLevel;
	private static long ticks = 0;

	private CourierManager() {
	}

	static void tick(Minecraft mc) {
		ticks++;
		ClientLevel level = mc.level;
		if (level != lastLevel) {
			// Сменился мир или измерение: старые сущности остались в прошлом мире
			COURIERS.clear();
			lastLevel = level;
		}
		if (level == null || mc.player == null) {
			return;
		}

		Set<UUID> wanted = new HashSet<>();
		if (MineDoTCourier.enabled) {
			wanted.add(mc.player.getUUID());
		}
		if (MineDoTCourier.showOthers) {
			wanted.addAll(CourierSignal.owners());
		}

		// Убираем лишних
		Iterator<Map.Entry<UUID, Courier>> it = COURIERS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Courier> e = it.next();
			Courier c = e.getValue();
			boolean ownerHere = c.owner.isAlive() || c.owner.isDeadOrDying();
			if (!wanted.contains(e.getKey()) || c.owner.isRemoved() || !ownerHere || c.owner.level() != level) {
				// Погиб и хозяин уже возродился (новый объект игрока) — всё равно ждём минуту
				if (c.state() == Courier.State.DEAD) {
					RESPAWN_AT.put(e.getKey(), ticks + Courier.RESPAWN_TICKS);
				}
				c.remove(level);
				it.remove();
			}
		}

		// Добавляем нужных, если хозяин виден и курьер не ждёт возрождения
		for (UUID id : wanted) {
			if (COURIERS.containsKey(id)) {
				continue;
			}
			Player owner = level.getPlayerByUUID(id);
			if (owner == null || owner.isDeadOrDying()) {
				continue;
			}
			Long respawn = RESPAWN_AT.get(id);
			if (respawn != null && ticks < respawn) {
				continue;
			}
			if (respawn != null) {
				RESPAWN_AT.remove(id);
				if (owner == mc.player) {
					CourierHud.show("Курьер возродился", 0xFF7EE08F);
				}
			}
			COURIERS.put(id, new Courier(owner, owner == mc.player));
		}

		// Тик каждого; погибшие уходят на возрождение
		it = COURIERS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Courier> e = it.next();
			if (!e.getValue().tick(level)) {
				RESPAWN_AT.put(e.getKey(), ticks + Courier.RESPAWN_TICKS);
				it.remove();
			}
		}
	}

	/** Свой курьер: отправить за вещами. @return получилось ли */
	static boolean deliverMine(Minecraft mc) {
		if (mc.player == null) {
			return false;
		}
		Courier c = COURIERS.get(mc.player.getUUID());
		if (c == null || !c.canDeliver()) {
			return false;
		}
		c.deliver();
		return true;
	}

	/** Чужой курьер по сигналу улетает за вещами. */
	static void deliverRemote(UUID owner) {
		Courier c = COURIERS.get(owner);
		if (c != null) {
			c.deliver();
		}
	}

	static boolean mineRespawning(Minecraft mc) {
		return mc.player != null && RESPAWN_AT.containsKey(mc.player.getUUID());
	}

	static void clear() {
		ClientLevel level = Minecraft.getInstance().level;
		if (level != null) {
			for (Courier c : COURIERS.values()) {
				c.remove(level);
			}
		}
		COURIERS.clear();
		RESPAWN_AT.clear();
	}

	static void removeMine(Minecraft mc) {
		if (mc.player == null || mc.level == null) {
			return;
		}
		Courier c = COURIERS.remove(mc.player.getUUID());
		if (c != null) {
			c.remove(mc.level);
		}
	}
}
