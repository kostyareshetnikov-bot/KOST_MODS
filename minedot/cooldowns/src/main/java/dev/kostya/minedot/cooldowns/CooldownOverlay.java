package dev.kostya.minedot.cooldowns;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;

/**
 * Шторка перезарядки как в Dota 2: тёмный сектор по часовой стрелке от 12 часов
 * и оставшиеся секунды по центру слота. Работает для любого предмета на перезарядке
 * (эндер-жемчуг, плод хоруса, рог, заряд ветра, щит после удара топором...).
 */
public final class CooldownOverlay {
	private static final int SHADE = 0xB0000000;
	private static final int EDGE = 0x60FFFFFF;
	private static final int TEXT = 0xFFFFFFFF;

	/** Когда впервые увидели перезарядку предмета: по скорости убывания считаем, сколько осталось. */
	private static final class Track {
		final long startMs;
		final float startPct;
		long totalMs = -1;

		Track(long startMs, float startPct) {
			this.startMs = startMs;
			this.startPct = startPct;
		}
	}

	private static final Map<Item, Track> TRACKS = new HashMap<>();

	private CooldownOverlay() {
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (!MineDoTCooldowns.enabled || player == null || player.isSpectator()) {
			TRACKS.clear();
			return;
		}
		ItemCooldowns cooldowns = player.getCooldowns();
		long now = System.currentTimeMillis();
		Map<Item, Boolean> seen = new HashMap<>();

		int cx = g.guiWidth() / 2;
		int y = g.guiHeight() - 19;
		for (int i = 0; i < 9; i++) {
			draw(g, mc.font, cooldowns, player.getInventory().getItem(i), cx - 90 + i * 20 + 2, y, now, seen);
		}
		ItemStack offhand = player.getOffhandItem();
		int offX = player.getMainArm() == HumanoidArm.RIGHT ? cx - 91 - 26 : cx + 91 + 10;
		draw(g, mc.font, cooldowns, offhand, offX, y, now, seen);

		TRACKS.keySet().retainAll(seen.keySet());
	}

	private static void draw(GuiGraphicsExtractor g, Font font, ItemCooldowns cooldowns, ItemStack stack,
			int x, int y, long now, Map<Item, Boolean> seen) {
		if (stack.isEmpty()) {
			return;
		}
		float pct = cooldowns.getCooldownPercent(stack, 0.0F);
		if (pct <= 0.0F) {
			return;
		}
		Item item = stack.getItem();
		seen.put(item, Boolean.TRUE);

		Track t = TRACKS.get(item);
		if (t == null || pct > t.startPct + 0.05F) {
			t = new Track(now, pct);
			TRACKS.put(item, t);
		}
		// Длительность узнаём, когда перезарядка заметно сдвинулась
		if (t.totalMs < 0 && t.startPct - pct > 0.04F) {
			t.totalMs = Math.round((now - t.startMs) / (t.startPct - pct));
		}
		float fraction = pct;
		long remainingMs = -1;
		if (t.totalMs > 0) {
			remainingMs = Math.max(0, Math.round(t.startPct * t.totalMs) - (now - t.startMs));
			fraction = Math.min(pct + 0.05F, Math.max(0.0F, remainingMs / (float) t.totalMs));
		}

		sweep(g, x, y, fraction);

		if (remainingMs >= 0) {
			String text = remainingMs >= 1000 ? String.valueOf((remainingMs + 999) / 1000)
					: String.format("%.1f", remainingMs / 1000.0F);
			g.pose().pushMatrix();
			g.pose().translate(x + 8, y + 4);
			g.pose().scale(0.9F);
			g.centeredText(font, text, 0, 0, TEXT);
			g.pose().popMatrix();
		}
	}

	/** Тёмный сектор: доля fraction круга, от 12 часов по часовой стрелке. Рисуем построчно отрезками. */
	private static void sweep(GuiGraphicsExtractor g, int x, int y, float fraction) {
		double limit = fraction * Math.PI * 2.0;
		for (int py = 0; py < 16; py++) {
			int runStart = -1;
			for (int px = 0; px <= 16; px++) {
				boolean dark = false;
				if (px < 16) {
					double dx = px + 0.5 - 8.0;
					double dy = py + 0.5 - 8.0;
					double angle = Math.atan2(dx, -dy);
					if (angle < 0) {
						angle += Math.PI * 2.0;
					}
					dark = angle < limit;
				}
				if (dark && runStart < 0) {
					runStart = px;
				} else if (!dark && runStart >= 0) {
					g.fill(x + runStart, y + py, x + px, y + py + 1, SHADE);
					runStart = -1;
				}
			}
		}
		// Светлая линия по краю сектора — как граница шторки в доте
		double edge = limit;
		for (int r = 1; r < 8; r++) {
			int ex = (int) Math.floor(8.0 + Math.sin(edge) * r);
			int ey = (int) Math.floor(8.0 - Math.cos(edge) * r);
			if (ex >= 0 && ex < 16 && ey >= 0 && ey < 16) {
				g.fill(x + ex, y + ey, x + ex + 1, y + ey + 1, EDGE);
			}
		}
	}
}
