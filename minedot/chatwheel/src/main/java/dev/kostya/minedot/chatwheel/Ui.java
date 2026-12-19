package dev.kostya.minedot.chatwheel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * Общий стиль окон MineDoT, взятый с плашки TIPPED: тёмная полупрозрачная панель,
 * чёрная кромка, светлая линия сверху, жёлтый для выделения.
 */
final class Ui {
	static final int EDGE = 0xFF07090C;
	static final int PANEL = 0xC8161B22;
	static final int PANEL_LIGHT = 0xFF2E3742;
	static final int TILE = 0x8C202833;
	static final int TILE_HOT = 0xE02E3742;
	static final int TITLE = 0xFFE4E9EF;
	static final int MUTED = 0xFF8A95A3;
	static final int ACCENT = 0xFFF0D34A;
	static final int GREEN = 0xFF7EE08F;
	static final int DIM = 0x50000000;

	private Ui() {
	}

	/** Панель как у плашки типа, но полупрозрачная. */
	static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x - 1, y - 1, x + w + 1, y + h + 1, EDGE);
		g.fill(x, y, x + w, y + h, PANEL);
		g.fill(x, y, x + w, y + 1, PANEL_LIGHT);
	}

	/** Плитка-кнопка: в покое еле заметна, под мышкой светлеет и получает жёлтую рамку. */
	static void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hot) {
		if (hot) {
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, ACCENT);
			g.fill(x, y, x + w, y + h, TILE_HOT);
		} else {
			g.fill(x, y, x + w, y + h, TILE);
			g.fill(x, y + h - 1, x + w, y + h, 0x40000000);
		}
	}

	/** Крупный заголовок по центру, как «TIPPED». */
	static void title(GuiGraphicsExtractor g, Font font, String text, int cx, int y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(1.5F);
		g.centeredText(font, text, 0, 0, color);
		g.pose().popMatrix();
	}

	/** Кнопка в стиле MineDoT вместо ванильной. */
	static class StyledButton extends Button {
		StyledButton(int x, int y, int w, int h, Component message, OnPress onPress) {
			super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
		}

		boolean hot() {
			return this.active && this.isHoveredOrFocused();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean hot = hot();
			tile(g, getX(), getY(), getWidth(), getHeight(), hot);
			Font font = Minecraft.getInstance().font;
			int color = !this.active ? 0xFF4E5763 : hot ? ACCENT : TITLE;
			g.centeredText(font, getMessage(), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2, color);
		}
	}
}
