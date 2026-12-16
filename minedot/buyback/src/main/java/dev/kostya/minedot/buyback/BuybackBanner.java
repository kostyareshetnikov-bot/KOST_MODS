package dev.kostya.minedot.buyback;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Золотая плашка «BUYBACK» по центру экрана после выкупа: вспышка, крупная надпись,
 * алмаз с «−50» и строка «Ник выкупился». Появляется, когда игрок уже возродился.
 */
public final class BuybackBanner {
	private static final long SHOW_MS = 2800;
	private static final long FLASH_MS = 450;
	private static final long IN_MS = 220;
	private static final long OUT_MS = 500;
	/** Если сервер так и не возродил, не ждём вечно. */
	private static final long ARM_TIMEOUT_MS = 10_000;

	private static final int GOLD = 0xFFFFC83D;
	private static final int GOLD_DARK = 0xFF7A4E00;
	private static final int WHITE = 0xFFFFFFFF;
	/**
	 * Иконка создаётся при первой отрисовке, а не при загрузке класса: в 26.3 на первых тиках
	 * предметы ещё не готовы («Components not bound yet»), и ранний new ItemStack роняет игру.
	 */
	private static ItemStack diamondStack;

	private static ItemStack diamond() {
		if (diamondStack == null) {
			diamondStack = new ItemStack(Items.diamond());
		}
		return diamondStack;
	}

	private static String name = "";
	private static long armedAt = 0;
	private static long shownAt = 0;

	private BuybackBanner() {
	}

	static void arm(String playerName) {
		name = playerName;
		armedAt = System.currentTimeMillis();
		shownAt = 0;
	}

	static boolean pending() {
		return armedAt != 0;
	}

	/** Ждём, пока игрок реально возродится и экран смерти закроется. */
	static void tick(Minecraft mc) {
		if (armedAt == 0) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - armedAt > ARM_TIMEOUT_MS) {
			armedAt = 0;
			return;
		}
		if (mc.player != null && mc.player.isAlive() && mc.gui.screen() == null) {
			armedAt = 0;
			shownAt = now;
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F));
		}
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		if (shownAt == 0) {
			return;
		}
		long t = System.currentTimeMillis() - shownAt;
		if (t > SHOW_MS) {
			shownAt = 0;
			return;
		}
		int w = g.guiWidth();
		int h = g.guiHeight();

		// Золотая вспышка на весь экран
		if (t < FLASH_MS) {
			int a = Math.round(0x70 * (1.0F - t / (float) FLASH_MS));
			g.fill(0, 0, w, h, (a << 24) | 0xFFC83D);
		}

		float alpha = t > SHOW_MS - OUT_MS ? (SHOW_MS - t) / (float) OUT_MS : 1.0F;
		float pop = t < IN_MS ? 1.0F + 0.5F * (1.0F - t / (float) IN_MS) : 1.0F;
		Font font = Minecraft.getInstance().font;
		int cx = w / 2;
		int cy = h / 3;

		// Полоса-подложка
		int bandA = Math.round(0xB0 * alpha);
		g.fill(0, cy - 22, w, cy + 34, bandA << 24);
		g.fill(0, cy - 22, w, cy - 21, withAlpha(GOLD, alpha));
		g.fill(0, cy + 33, w, cy + 34, withAlpha(GOLD, alpha));

		// BUYBACK
		g.pose().pushMatrix();
		g.pose().translate(cx, cy - 8);
		g.pose().scale(3.0F * pop);
		g.centeredText(font, "BUYBACK", 1, 1, withAlpha(GOLD_DARK, alpha));
		g.centeredText(font, "BUYBACK", 0, 0, withAlpha(GOLD, alpha));
		g.pose().popMatrix();

		// алмаз и −50
		String cost = "-50";
		int costW = Math.round(font.width(cost) * 1.5F);
		int rowX = cx - (16 + 4 + costW) / 2;
		int rowY = cy + 16;
		if (alpha > 0.5F) {
			g.item(diamond(), rowX, rowY - 2);
		}
		g.pose().pushMatrix();
		g.pose().translate(rowX + 20, rowY + 1);
		g.pose().scale(1.5F);
		g.text(font, cost, 0, 0, withAlpha(0xFF7EE8F0, alpha));
		g.pose().popMatrix();

		g.centeredText(font, name + " выкупился", cx, cy + 38, withAlpha(WHITE, alpha));
	}

	private static int withAlpha(int argb, float alpha) {
		int a = Math.max(8, Math.min(255, Math.round(255 * alpha)));
		return (a << 24) | (argb & 0xFFFFFF);
	}
}
