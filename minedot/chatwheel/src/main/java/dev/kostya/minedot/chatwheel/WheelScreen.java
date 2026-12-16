package dev.kostya.minedot.chatwheel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Колесо из 8 фраз по кругу. Нажал на фразу — она ушла, окно закрылось. Esc — отмена. */
public class WheelScreen extends Screen {
	private static final int BUTTON_W = 104;
	private static final int BUTTON_H = 20;

	public WheelScreen() {
		super(Component.literal("Чат-колесо"));
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int cy = this.height / 2;
		int rx = Math.min(120, this.width / 2 - BUTTON_W / 2 - 4);
		int ry = Math.min(72, this.height / 2 - BUTTON_H - 4);
		for (int i = 0; i < 8; i++) {
			// по часовой стрелке от 12 часов
			double a = Math.toRadians(-90 + i * 45);
			int bx = (int) Math.round(cx + Math.cos(a) * rx) - BUTTON_W / 2;
			int by = (int) Math.round(cy + Math.sin(a) * ry) - BUTTON_H / 2;
			int index = i;
			this.addRenderableWidget(Button.builder(Component.literal((i + 1) + ". " + MineDoTChatWheel.phrase(i)), b -> {
				MineDoTChatWheel.say(index);
				this.onClose();
			}).pos(bx, by).size(BUTTON_W, BUTTON_H).build());
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 4, 0xFFFFFFFF);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
