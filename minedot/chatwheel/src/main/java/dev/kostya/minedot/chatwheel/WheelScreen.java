package dev.kostya.minedot.chatwheel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Колесо из 8 фраз в стиле плашки TIPPED: полупрозрачное кольцо, фразы-плитки по кругу.
 * Нажал на фразу — она ушла в чат, окно закрылось. Esc — отмена.
 */
public class WheelScreen extends Screen {
	private static final int CHIP_W = 96;
	private static final int CHIP_H = 18;

	/** Полуоси колец: внешнего, внутреннего и того, по которому стоят фразы. */
	private int outerX;
	private int outerY;
	private int innerX;
	private int innerY;

	public WheelScreen() {
		super(Component.literal("Чат-колесо"));
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int cy = this.height / 2;
		outerY = Math.max(50, Math.min(96, cy - 16));
		outerX = Math.min(Math.round(outerY * 1.6F), cx - 8);
		innerY = Math.round(outerY * 0.36F);
		innerX = Math.round(outerX * 0.30F);
		float midX = (outerX + innerX) / 2.0F + 6;
		float midY = (outerY + innerY) / 2.0F + 2;

		for (int i = 0; i < 8; i++) {
			// по часовой стрелке от 12 часов
			double a = Math.toRadians(-90 + i * 45);
			int bx = (int) Math.round(cx + Math.cos(a) * midX) - CHIP_W / 2;
			int by = (int) Math.round(cy + Math.sin(a) * midY) - CHIP_H / 2;
			int index = i;
			this.addRenderableWidget(new Ui.StyledButton(bx, by, CHIP_W, CHIP_H,
					Component.literal((i + 1) + ". " + MineDoTChatWheel.phrase(i)), b -> {
						MineDoTChatWheel.say(index);
						this.onClose();
					}));
		}
	}

	/** Без ванильного размытия: лёгкое затемнение и само кольцо. Фон рисуется раньше кнопок. */
	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		graphics.fill(0, 0, this.width, this.height, Ui.DIM);
		int cx = this.width / 2;
		int cy = this.height / 2;
		// само кольцо и тёмный кружок в центре
		ring(graphics, cx, cy, outerX, outerY, innerX, innerY, Ui.PANEL);
		ring(graphics, cx, cy, innerX - 3, innerY - 3, 0, 0, Ui.PANEL);
		// тонкие кромки: чёрная снаружи и у центра, светлая по внешнему краю, как линия на плашке типа
		ring(graphics, cx, cy, outerX + 1, outerY + 1, outerX, outerY, Ui.EDGE);
		ring(graphics, cx, cy, outerX, outerY, outerX - 1, outerY - 1, Ui.PANEL_LIGHT);
		ring(graphics, cx, cy, innerX - 3, innerY - 3, innerX - 4, innerY - 4, Ui.PANEL_LIGHT);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		int cx = this.width / 2;
		int cy = this.height / 2;
		Ui.title(graphics, this.font, "ЧАТ", cx, cy - 8, Ui.TITLE);
		graphics.centeredText(this.font, "Esc — отмена", cx, cy + 8, Ui.MUTED);
	}

	/**
	 * Эллиптическое кольцо построчно: в каждой строке до двух отрезков между внешним и внутренним эллипсом.
	 * Если внутренний эллипс больше или равен внешнему по высоте строки, кольцо в ней — сплошная полоса.
	 */
	private static void ring(GuiGraphicsExtractor g, int cx, int cy, int ox, int oy, int ix, int iy, int color) {
		for (int dy = -oy; dy < oy; dy++) {
			float t = (dy + 0.5F) / oy;
			int wo = Math.round(ox * (float) Math.sqrt(Math.max(0.0F, 1.0F - t * t)));
			if (wo <= 0) {
				continue;
			}
			int wi = 0;
			if (iy > 0 && Math.abs(dy + 0.5F) < iy) {
				float u = (dy + 0.5F) / iy;
				wi = Math.round(ix * (float) Math.sqrt(Math.max(0.0F, 1.0F - u * u)));
			}
			int y = cy + dy;
			if (wi <= 0) {
				g.fill(cx - wo, y, cx + wo, y + 1, color);
			} else if (wi < wo) {
				g.fill(cx - wo, y, cx - wi, y + 1, color);
				g.fill(cx + wi, y, cx + wo, y + 1, color);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
