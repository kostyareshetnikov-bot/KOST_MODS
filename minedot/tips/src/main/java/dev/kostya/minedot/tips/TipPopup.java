package dev.kostya.minedot.tips;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Плашки «TIPPED» справа, как в Dota 2. Несколько типов видны одновременно стопкой:
 * новый появляется сверху со вспышкой, старые съезжают вниз и тускнеют, пока не уйдут.
 */
public final class TipPopup {
	/** Как в Dota 2: тип всегда на 50. */
	public static final int AMOUNT = 50;

	private static final int WIDTH = 214;
	private static final int HEIGHT = 58;
	private static final int HEAD = 32;
	private static final int GAP = 5;

	private static final long SHOW_MS = 5000;
	private static final long SLIDE_IN_MS = 250;
	private static final long SLIDE_OUT_MS = 350;
	private static final long FLASH_MS = 400;
	private static final int MAX_VISIBLE = 4;
	private static final int MAX_WAITING = 10;

	private static final int COLOR_EDGE = 0xFF07090C;
	private static final int COLOR_PANEL = 0xF0161B22;
	private static final int COLOR_PANEL_LIGHT = 0xFF2E3742;
	private static final int COLOR_HEAD_FRAME = 0xFF0B0E12;
	private static final int COLOR_TITLE = 0xFFE4E9EF;
	private static final int COLOR_AMOUNT = 0xFFFFFFFF;
	private static final int COLOR_SENDER = 0xFFF0D34A;
	private static final int COLOR_TARGET = 0xFF7EE08F;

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

	public record Tip(String sender, String target) {
	}

	private static final class Shown {
		final Tip tip;
		final long startedAt;
		float y = Float.NaN;

		Shown(Tip tip, long startedAt) {
			this.tip = tip;
			this.startedAt = startedAt;
		}
	}

	private static final Deque<Tip> WAITING = new ArrayDeque<>();
	/** Индекс 0 — самая свежая плашка, она сверху. */
	private static final List<Shown> SHOWN = new ArrayList<>();
	private static long lastFrameNanos = 0;

	private TipPopup() {
	}

	/** Тип от тебя игроку target: показать у себя и передать игрокам с модом через слои скина. */
	public static void tip(String target) {
		String self = Players.selfName();
		if (self != null) {
			push(new Tip(self, target));
			SkinChannel.send(target);
		}
	}

	public static void push(Tip tip) {
		if (WAITING.size() >= MAX_WAITING) {
			WAITING.pollFirst();
		}
		WAITING.addLast(tip);
	}

	public static void clear() {
		WAITING.clear();
		SHOWN.clear();
	}

	public static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		long now = System.currentTimeMillis();
		long nanos = System.nanoTime();
		float dt = lastFrameNanos == 0 ? 0.0F : Math.min(0.1F, (nanos - lastFrameNanos) / 1.0E9F);
		lastFrameNanos = nanos;

		SHOWN.removeIf(s -> now - s.startedAt > SHOW_MS);

		int top = Math.max(Math.max(6, ClockBridge.rightBottom() + 4), graphics.guiHeight() / 4 - HEIGHT / 2);
		int fit = Math.max(1, (graphics.guiHeight() - top - 6) / (HEIGHT + GAP));
		int maxVisible = Math.min(MAX_VISIBLE, fit);

		// Новые типы встают сверху, пока есть место
		while (!WAITING.isEmpty() && SHOWN.size() < maxVisible) {
			SHOWN.add(0, new Shown(WAITING.pollFirst(), now));
			playTipSound();
		}
		if (SHOWN.isEmpty()) {
			return;
		}

		int restX = graphics.guiWidth() - WIDTH - 8;
		// Рисуем снизу вверх, чтобы свежая плашка была поверх
		for (int i = SHOWN.size() - 1; i >= 0; i--) {
			Shown s = SHOWN.get(i);
			float targetY = top + i * (HEIGHT + GAP);
			if (Float.isNaN(s.y)) {
				s.y = targetY;
			} else {
				s.y += (targetY - s.y) * Math.min(1.0F, dt * 12.0F);
			}

			long t = now - s.startedAt;
			float shown;
			if (t < SLIDE_IN_MS) {
				shown = easeOut(t / (float) SLIDE_IN_MS);
			} else if (t > SHOW_MS - SLIDE_OUT_MS) {
				shown = easeOut((SHOW_MS - t) / (float) SLIDE_OUT_MS);
			} else {
				shown = 1.0F;
			}

			int x = restX + Math.round((WIDTH + 16) * (1.0F - shown));
			int y = Math.round(s.y);
			draw(graphics, s.tip, x, y);

			// Старые плашки тускнеют: «остаток» предыдущих типов
			if (i > 0) {
				int dim = Math.min(0x70, 0x28 * i);
				graphics.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, dim << 24);
			}
			// Вспышка при появлении
			if (t < FLASH_MS) {
				int a = Math.round(0x80 * (1.0F - t / (float) FLASH_MS));
				graphics.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, (a << 24) | 0xFFFFFF);
			}
		}
	}

	/**
	 * Звук типа. Громкость одного звука интерфейса игра ограничивает максимумом,
	 * поэтому звучим двумя слоями сразу: звон аметиста и звонкий «дзынь» уровня.
	 */
	private static void playTipSound() {
		var sounds = Minecraft.getInstance().getSoundManager();
		sounds.play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F, 1.0F));
		sounds.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.8F, 0.7F));
		sounds.play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F, 1.0F));
	}

	private static void draw(GuiGraphicsExtractor g, Tip tip, int x, int y) {
		Font font = Minecraft.getInstance().font;

		g.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, COLOR_EDGE);
		g.fill(x, y, x + WIDTH, y + HEIGHT, COLOR_PANEL);
		g.fill(x, y, x + WIDTH, y + 1, COLOR_PANEL_LIGHT);

		int leftHeadX = x + 10;
		int rightHeadX = x + WIDTH - 10 - HEAD;
		int headY = y + 6;
		drawHead(g, font, tip.sender(), leftHeadX, headY);
		drawHead(g, font, tip.target(), rightHeadX, headY);

		int nameY = y + HEIGHT - 12;
		drawName(g, font, tip.sender(), leftHeadX + HEAD / 2, nameY, COLOR_SENDER);
		drawName(g, font, tip.target(), rightHeadX + HEAD / 2, nameY, COLOR_TARGET);

		int cx = x + WIDTH / 2;
		g.pose().pushMatrix();
		g.pose().translate(cx, y + 10);
		g.pose().scale(1.5F);
		g.centeredText(font, "TIPPED", 0, 0, COLOR_TITLE);
		g.pose().popMatrix();

		String amount = String.valueOf(AMOUNT);
		float amountScale = 1.5F;
		int amountWidth = Math.round(font.width(amount) * amountScale);
		int rowWidth = 16 + 4 + amountWidth;
		int rowX = cx - rowWidth / 2;
		int rowY = y + 29;
		g.item(diamond(), rowX, rowY);
		g.pose().pushMatrix();
		g.pose().translate(rowX + 20, rowY + 2);
		g.pose().scale(amountScale);
		g.text(font, amount, 0, 0, COLOR_AMOUNT);
		g.pose().popMatrix();
	}

	private static void drawHead(GuiGraphicsExtractor g, Font font, String name, int x, int y) {
		g.fill(x - 2, y - 2, x + HEAD + 2, y + HEAD + 2, COLOR_HEAD_FRAME);
		PlayerInfo info = Players.byName(name);
		if (info != null) {
			PlayerFaceExtractor.extractRenderState(g, info.getSkin(), x, y, HEAD);
		} else {
			g.fill(x, y, x + HEAD, y + HEAD, 0xFF3A3F47);
			g.centeredText(font, "?", x + HEAD / 2, y + HEAD / 2 - 4, 0xFFBFC5CC);
		}
	}

	private static void drawName(GuiGraphicsExtractor g, Font font, String name, int centerX, int y, int color) {
		String shown = name;
		int maxWidth = 70;
		if (font.width(shown) > maxWidth) {
			shown = font.plainSubstrByWidth(shown, maxWidth - font.width("...")) + "...";
		}
		g.centeredText(font, shown, centerX, y, color);
	}

	private static float easeOut(float v) {
		float c = Math.max(0.0F, Math.min(1.0F, v));
		float inv = 1.0F - c;
		return 1.0F - inv * inv * inv;
	}
}
