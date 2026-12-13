package dev.kostya.minedot.damage;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Цифры урона как в Dota 2: всплывают над существом, которое потеряло здоровье.
 * Здоровье мобов и игроков сервер и так присылает клиенту, так что работает на любом сервере.
 * Криты (твои удары в прыжке) — крупные красные с «!».
 */
public final class DamageNumbers {
	private static final double RANGE = 48.0;
	private static final int MAX_NUMBERS = 60;
	private static final long LIFE_MS = 1000;
	private static final long CRIT_LIFE_MS = 1300;
	private static final long POP_MS = 150;
	/** Сколько тиков после крита ждём, пока сервер пришлёт новое здоровье цели. */
	private static final int CRIT_WINDOW_TICKS = 20;

	private static final int COLOR_NORMAL = 0xFFF5E6B0;
	private static final int COLOR_CRIT = 0xFFFF3B30;

	private record Number(Vec3 pos, String text, boolean crit, long bornAt) {
	}

	private static final Map<Integer, Float> LAST_HEALTH = new HashMap<>();
	private static final Map<Integer, Long> CRIT_AT = new HashMap<>();
	private static final List<Number> NUMBERS = new ArrayList<>();
	private static final Random RANDOM = new Random();
	private static long tickCounter = 0;

	private DamageNumbers() {
	}

	public static void markCrit(Entity target) {
		CRIT_AT.put(target.getId(), tickCounter);
	}

	public static void reset() {
		LAST_HEALTH.clear();
		CRIT_AT.clear();
		NUMBERS.clear();
	}

	public static void tick(Minecraft mc) {
		tickCounter++;
		if (mc.level == null || mc.player == null) {
			return;
		}
		CRIT_AT.values().removeIf(t -> tickCounter - t > CRIT_WINDOW_TICKS);

		Set<Integer> seen = new HashSet<>();
		Vec3 me = mc.player.position();
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living) || entity == mc.player) {
				continue;
			}
			if (entity.position().distanceToSqr(me) > RANGE * RANGE) {
				continue;
			}
			int id = entity.getId();
			seen.add(id);

			float health = living.getHealth();
			Float last = LAST_HEALTH.put(id, health);
			if (last == null || !MineDoTDamage.enabled) {
				continue;
			}
			float damage = last - health;
			if (damage < 0.05F) {
				continue;
			}

			boolean crit = CRIT_AT.remove(id) != null;
			double dx = (RANDOM.nextDouble() - 0.5) * 0.6;
			double dz = (RANDOM.nextDouble() - 0.5) * 0.6;
			Vec3 pos = entity.position().add(dx, entity.getBbHeight() + 0.25, dz);
			NUMBERS.add(new Number(pos, format(damage) + (crit ? "!" : ""), crit, System.currentTimeMillis()));
			while (NUMBERS.size() > MAX_NUMBERS) {
				NUMBERS.remove(0);
			}
		}
		LAST_HEALTH.keySet().retainAll(seen);
	}

	private static String format(float damage) {
		float rounded = Math.round(damage * 10.0F) / 10.0F;
		if (rounded == Math.floor(rounded)) {
			return String.valueOf((int) rounded);
		}
		return String.valueOf(rounded);
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		if (NUMBERS.isEmpty()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.gameRenderer.mainCamera();
		if (!camera.isInitialized()) {
			return;
		}
		Matrix4f projection = camera.getViewRotationProjectionMatrix(new Matrix4f());
		Vec3 cam = camera.position();
		Font font = mc.font;
		long now = System.currentTimeMillis();
		int width = g.guiWidth();
		int height = g.guiHeight();

		Iterator<Number> it = NUMBERS.iterator();
		while (it.hasNext()) {
			Number n = it.next();
			long life = n.crit() ? CRIT_LIFE_MS : LIFE_MS;
			long t = now - n.bornAt();
			if (t > life) {
				it.remove();
				continue;
			}
			float progress = t / (float) life;

			// Цифра поднимается вверх
			double rise = 0.9 * progress;
			Vector4f v = new Vector4f(
					(float) (n.pos().x - cam.x),
					(float) (n.pos().y + rise - cam.y),
					(float) (n.pos().z - cam.z),
					1.0F);
			projection.transform(v);
			if (v.w <= 0.05F) {
				continue; // за спиной
			}
			float ndcX = v.x / v.w;
			float ndcY = v.y / v.w;
			if (Math.abs(ndcX) > 1.2F || Math.abs(ndcY) > 1.2F) {
				continue;
			}
			float sx = (ndcX * 0.5F + 0.5F) * width;
			float sy = (0.5F - ndcY * 0.5F) * height;

			float base = n.crit() ? 1.8F : 1.15F;
			float pop = t < POP_MS ? 1.0F + 0.6F * (1.0F - t / (float) POP_MS) : 1.0F;
			float alpha = progress < 0.6F ? 1.0F : 1.0F - (progress - 0.6F) / 0.4F;
			int a = Math.max(8, Math.round(255 * alpha));
			int color = ((n.crit() ? COLOR_CRIT : COLOR_NORMAL) & 0x00FFFFFF) | (a << 24);

			g.pose().pushMatrix();
			g.pose().translate(sx, sy);
			g.pose().scale(base * pop);
			g.centeredText(font, n.text(), 0, -4, color);
			g.pose().popMatrix();
		}
	}
}
