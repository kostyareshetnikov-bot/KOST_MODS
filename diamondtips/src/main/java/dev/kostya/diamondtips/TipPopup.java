package dev.kostya.diamondtips;

import java.util.ArrayDeque;
import java.util.Deque;

import org.jspecify.annotations.Nullable;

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

/** Плашка «TIPPED» сверху экрана, как в Dota 2. Типы показываются по очереди. */
public final class TipPopup {
	private static final int WIDTH = 214;
	private static final int HEIGHT = 58;
	private static final int HEAD = 32;

	private static final long SHOW_MS = 4500;
	private static final long SLIDE_IN_MS = 250;
	private static final long SLIDE_OUT_MS = 350;
	private static final int MAX_QUEUE = 10;

	private static final int COLOR_EDGE = 0xFF07090C;
	private static final int COLOR_PANEL = 0xF0161B22;
	private static final int COLOR_PANEL_LIGHT = 0xFF2E3742;
	private static final int COLOR_HEAD_FRAME = 0xFF0B0E12;
	private static final int COLOR_TITLE = 0xFFE4E9EF;
	private static final int COLOR_AMOUNT = 0xFFFFFFFF;
	private static final int COLOR_SENDER = 0xFFF0D34A;
	private static final int COLOR_TARGET = 0xFF7EE08F;

	private static final ItemStack DIAMOND = new ItemStack(Items.DIAMOND);

	private static final Deque<Tip> QUEUE = new ArrayDeque<>();
	private static @Nullable Tip current;
	private static long startedAt;

	/** Как в Dota 2: тип всегда на 50. */
	public static final int AMOUNT = 50;

	public record Tip(String sender, String target) {
	}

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
		if (QUEUE.size() >= MAX_QUEUE) {
			QUEUE.pollFirst();
		}
		QUEUE.addLast(tip);
	}

	public static void clear() {
		QUEUE.clear();
		current = null;
	}

	public static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		long now = System.currentTimeMillis();

		if (current != null && now - startedAt > SHOW_MS) {
			current = null;
		}
		if (current == null) {
			current = QUEUE.pollFirst();
			if (current == null) {
				return;
			}
			startedAt = now;
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F, 1.0F));
		}

		long t = now - startedAt;
		float shown;
		if (t < SLIDE_IN_MS) {
			shown = easeOut(t / (float) SLIDE_IN_MS);
		} else if (t > SHOW_MS - SLIDE_OUT_MS) {
			shown = easeOut((SHOW_MS - t) / (float) SLIDE_OUT_MS);
		} else {
			shown = 1.0F;
		}

		// Справа, на трети высоты экрана; выезжает из-за правого края
		int restX = graphics.guiWidth() - WIDTH - 8;
		int x = restX + Math.round((WIDTH + 16) * (1.0F - shown));
		int y = graphics.guiHeight() / 3 - HEIGHT / 2;
		draw(graphics, current, x, y);
	}

	private static void draw(GuiGraphicsExtractor g, Tip tip, int x, int y) {
		Font font = Minecraft.getInstance().font;

		// Рамка и фон
		g.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, COLOR_EDGE);
		g.fill(x, y, x + WIDTH, y + HEIGHT, COLOR_PANEL);
		g.fill(x, y, x + WIDTH, y + 1, COLOR_PANEL_LIGHT);

		// Головы
		int leftHeadX = x + 10;
		int rightHeadX = x + WIDTH - 10 - HEAD;
		int headY = y + 6;
		drawHead(g, font, tip.sender(), leftHeadX, headY);
		drawHead(g, font, tip.target(), rightHeadX, headY);

		// Ники под головами
		int nameY = y + HEIGHT - 12;
		drawName(g, font, tip.sender(), leftHeadX + HEAD / 2, nameY, COLOR_SENDER);
		drawName(g, font, tip.target(), rightHeadX + HEAD / 2, nameY, COLOR_TARGET);

		// TIPPED
		int cx = x + WIDTH / 2;
		g.pose().pushMatrix();
		g.pose().translate(cx, y + 10);
		g.pose().scale(1.5F);
		g.centeredText(font, "TIPPED", 0, 0, COLOR_TITLE);
		g.pose().popMatrix();

		// Алмаз + сумма
		String amount = String.valueOf(AMOUNT);
		float amountScale = 1.5F;
		int amountWidth = Math.round(font.width(amount) * amountScale);
		int rowWidth = 16 + 4 + amountWidth;
		int rowX = cx - rowWidth / 2;
		int rowY = y + 29;
		g.item(DIAMOND, rowX, rowY);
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
			// Игрок вышел с сервера: рисуем заглушку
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
