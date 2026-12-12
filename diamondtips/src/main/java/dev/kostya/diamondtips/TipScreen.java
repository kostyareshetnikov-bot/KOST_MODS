package dev.kostya.diamondtips;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/** Список игроков: нажал на ник, тип на 50 и окно закрылось. */
public class TipScreen extends Screen {
	private static final int COLUMNS = 2;
	private static final int BUTTON_W = 130;
	private static final int BUTTON_H = 20;
	private static final int GAP = 4;

	private int page = 0;
	private final List<Button> playerButtons = new ArrayList<>();
	private final List<String> playerButtonNames = new ArrayList<>();

	public TipScreen() {
		super(Component.literal("Кому типнуть?"));
	}

	@Override
	protected void init() {
		playerButtons.clear();
		playerButtonNames.clear();

		List<PlayerInfo> players = Players.others();

		int gridWidth = COLUMNS * BUTTON_W + (COLUMNS - 1) * GAP;
		int left = (this.width - gridWidth) / 2;
		int top = 32;
		int bottomArea = 34;
		int rows = Math.max(1, (this.height - top - bottomArea) / (BUTTON_H + GAP));
		int perPage = rows * COLUMNS;
		int pages = Math.max(1, (players.size() + perPage - 1) / perPage);
		page = Math.max(0, Math.min(page, pages - 1));

		int from = page * perPage;
		int to = Math.min(players.size(), from + perPage);
		for (int i = from; i < to; i++) {
			String name = players.get(i).getProfile().name();
			int slot = i - from;
			int bx = left + (slot % COLUMNS) * (BUTTON_W + GAP);
			int by = top + (slot / COLUMNS) * (BUTTON_H + GAP);

			Button button = this.addRenderableWidget(Button.builder(Component.literal(name), b -> {
				TipPopup.tip(name);
				this.onClose();
			}).pos(bx, by).size(BUTTON_W, BUTTON_H).build());
			playerButtons.add(button);
			playerButtonNames.add(name);
		}

		int bottom = this.height - BUTTON_H - 8;
		if (pages > 1) {
			this.addRenderableWidget(Button.builder(Component.literal("<"), b -> {
				page--;
				this.rebuildWidgets();
			}).pos(left, bottom).size(20, BUTTON_H).build()).active = page > 0;
			this.addRenderableWidget(Button.builder(Component.literal(">"), b -> {
				page++;
				this.rebuildWidgets();
			}).pos(left + gridWidth - 20, bottom).size(20, BUTTON_H).build()).active = page < pages - 1;
		}
		this.addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> this.onClose())
				.pos(this.width / 2 - 50, bottom).size(100, BUTTON_H).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);

		graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
		String version = "Diamond Tips " + DiamondTipsClient.VERSION;
		graphics.text(this.font, version, this.width - this.font.width(version) - 4, this.height - 12, 0xFF808080);

		if (playerButtons.isEmpty()) {
			graphics.centeredText(this.font, "На сервере больше никого нет", this.width / 2, 60, 0xFFAAAAAA);
		}

		// Головы слева на кнопках
		for (int i = 0; i < playerButtons.size(); i++) {
			Button button = playerButtons.get(i);
			PlayerInfo info = Players.byName(playerButtonNames.get(i));
			if (info != null) {
				PlayerFaceExtractor.extractRenderState(graphics, info.getSkin(), button.getX() + 4, button.getY() + 4, 12);
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
