package dev.kostya.minedot.courier;

import java.util.Random;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Сообщения курьера сверху по центру: что он «доставил», погиб, возродился. */
final class CourierHud {
	private static final long SHOW_MS = 3500;
	private static final String[] GIFTS = {
		"один листик",
		"ничего, но с любовью",
		"камень (очень ценный)",
		"носок без пары",
		"чек на 50 алмазов (просрочен)",
		"пустую коробку",
		"совет: не стой в лаве",
		"1 пиксель",
		"свежий воздух",
		"записку «скоро буду»",
		"палку. Просто палку.",
		"коробку для коробки",
		"привет от крипера",
		"твою совесть (ты её потерял)",
	};
	private static final Random RANDOM = new Random();
	/**
	 * Иконка создаётся при первой отрисовке, а не при загрузке класса: в 26.3 на первых тиках
	 * предметы ещё не готовы («Components not bound yet»), и ранний new ItemStack роняет игру.
	 */
	private static ItemStack parcelIconStack;

	private static ItemStack parcelIcon() {
		if (parcelIconStack == null) {
			parcelIconStack = new ItemStack(Items.BUNDLE);
		}
		return parcelIconStack;
	}

	private static String text = "";
	private static int color = 0xFFFFFFFF;
	private static boolean parcel = false;
	private static long shownAt = 0;

	private CourierHud() {
	}

	static void delivered() {
		text = "Курьер доставил: " + GIFTS[RANDOM.nextInt(GIFTS.length)];
		color = 0xFFF0D34A;
		parcel = true;
		shownAt = System.currentTimeMillis();
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, 0.8F, 1.0F));
	}

	static void show(String message, int argb) {
		text = message;
		color = argb;
		parcel = false;
		shownAt = System.currentTimeMillis();
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F, 0.8F));
	}

	static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		if (shownAt == 0) {
			return;
		}
		long t = System.currentTimeMillis() - shownAt;
		if (t > SHOW_MS) {
			shownAt = 0;
			return;
		}
		float alpha = t > SHOW_MS - 500 ? (SHOW_MS - t) / 500.0F : 1.0F;
		Font font = Minecraft.getInstance().font;
		int w = font.width(text) + (parcel ? 22 : 0) + 12;
		int x = (g.guiWidth() - w) / 2;
		int y = 34;
		g.fill(x, y, x + w, y + 20, a(0x161B22, 0.85F * alpha));
		g.fill(x, y, x + w, y + 1, a(0x2E3742, alpha));
		int tx = x + 6;
		if (parcel && alpha > 0.5F) {
			g.item(parcelIcon(), tx, y + 2);
		}
		if (parcel) {
			tx += 22;
		}
		g.text(font, text, tx, y + 6, a(color & 0xFFFFFF, alpha));
	}

	private static int a(int rgb, float alpha) {
		int v = Math.max(8, Math.min(255, Math.round(255 * alpha)));
		return (v << 24) | (rgb & 0xFFFFFF);
	}
}
