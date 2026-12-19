package dev.kostya.minedot.tips;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/** Список игроков в стиле плашки TIPPED: нажал на игрока, тип на 50 и окно закрылось. */
public class TipScreen extends Screen {
	private static final int COLUMNS = 2;
	private static final int TILE_W = 150;
	private static final int TILE_H = 24;
	private static final int GAP = 4;
	private static final int PAD = 10;
	private static final int HEADER = 34;
	private static final int FOOTER = 30;
	private static final int HEAD = 16;

	private int page = 0;
	private int pages = 1;
	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private boolean empty;

	public TipScreen() {
		super(Component.literal("Кому типнуть?"));
	}

	@Override
	protected void init() {
		List<PlayerInfo> players = Players.others();
		empty = players.isEmpty();

		int gridW = COLUMNS * TILE_W + (COLUMNS - 1) * GAP;
		int maxRows = Math.max(1, (this.height - 40 - HEADER - FOOTER - 2 * PAD) / (TILE_H + GAP));
		int perPage = maxRows * COLUMNS;
		pages = Math.max(1, (players.size() + perPage - 1) / perPage);
		page = Math.max(0, Math.min(page, pages - 1));

		int from = page * perPage;
		int to = Math.min(players.size(), from + perPage);
		int rows = empty ? 1 : Math.max(1, (to - from + COLUMNS - 1) / COLUMNS);

		panelW = gridW + 2 * PAD;
		panelH = HEADER + rows * (TILE_H + GAP) - GAP + PAD + FOOTER;
		panelX = (this.width - panelW) / 2;
		panelY = (this.height - panelH) / 2;

		int left = panelX + PAD;
		int top = panelY + HEADER;
		for (int i = from; i < to; i++) {
			String name = players.get(i).getProfile().name();
			int slot = i - from;
			int bx = left + (slot % COLUMNS) * (TILE_W + GAP);
			int by = top + (slot / COLUMNS) * (TILE_H + GAP);
			this.addRenderableWidget(new PlayerTile(bx, by, name, b -> {
				TipPopup.tip(name);
				this.onClose();
			}));
		}

		int footerY = panelY + panelH - FOOTER + 6;
		if (pages > 1) {
			Ui.StyledButton prev = new Ui.StyledButton(left, footerY, 20, 18, Component.literal("<"), b -> {
				page--;
				this.rebuildWidgets();
			});
			prev.active = page > 0;
			this.addRenderableWidget(prev);
			Ui.StyledButton next = new Ui.StyledButton(left + gridW - 20, footerY, 20, 18, Component.literal(">"), b -> {
				page++;
				this.rebuildWidgets();
			});
			next.active = page < pages - 1;
			this.addRenderableWidget(next);
		}
		this.addRenderableWidget(new Ui.StyledButton(panelX + panelW / 2 - 40, footerY, 80, 18,
				Component.literal("Закрыть"), b -> this.onClose()));
	}

	/** Без ванильного размытия: мир за окном слегка затемнён и остаётся виден. */
	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		graphics.fill(0, 0, this.width, this.height, Ui.DIM);
		// Панель рисуем здесь: фон всегда идёт раньше кнопок
		Ui.panel(graphics, panelX, panelY, panelW, panelH);
		int cx = panelX + panelW / 2;
		Ui.title(graphics, this.font, "КОМУ ТИПНУТЬ?", cx, panelY + 9, Ui.TITLE);
		graphics.fill(panelX + PAD, panelY + HEADER - 8, panelX + panelW - PAD, panelY + HEADER - 7, Ui.PANEL_LIGHT);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);

		int cx = panelX + panelW / 2;
		if (empty) {
			graphics.centeredText(this.font, "На сервере больше никого нет", cx, panelY + HEADER + 8, Ui.MUTED);
		}
		if (pages > 1) {
			graphics.centeredText(this.font, (page + 1) + " / " + pages, cx, panelY + panelH - FOOTER - 2, Ui.MUTED);
		}
		String version = "MineDoT Tips " + MineDoTTips.VERSION;
		graphics.text(this.font, version, this.width - this.font.width(version) - 4, this.height - 12, Ui.MUTED);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Плитка игрока: голова в рамке, ник; под мышкой ник жёлтый и справа «◆ 50». */
	private static final class PlayerTile extends Ui.StyledButton {
		private final String name;

		PlayerTile(int x, int y, String name, OnPress onPress) {
			super(x, y, TILE_W, TILE_H, Component.literal(name), onPress);
			this.name = name;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean hot = hot();
			int x = getX();
			int y = getY();
			Ui.tile(g, x, y, getWidth(), getHeight(), hot);
			Font font = Minecraft.getInstance().font;

			int hx = x + 4;
			int hy = y + (TILE_H - HEAD) / 2;
			g.fill(hx - 1, hy - 1, hx + HEAD + 1, hy + HEAD + 1, Ui.EDGE);
			PlayerInfo info = Players.byName(name);
			if (info != null) {
				PlayerFaceExtractor.extractRenderState(g, info.getSkin(), hx, hy, HEAD);
			} else {
				g.fill(hx, hy, hx + HEAD, hy + HEAD, 0xFF3A3F47);
			}

			int reserve = hot ? 34 : 0;
			int maxW = getWidth() - HEAD - 14 - reserve;
			String shown = font.width(name) > maxW ? font.plainSubstrByWidth(name, maxW - font.width("...")) + "..." : name;
			g.text(font, shown, hx + HEAD + 6, y + (TILE_H - 8) / 2, hot ? Ui.ACCENT : Ui.TITLE);

			if (hot) {
				int rx = x + getWidth() - 34;
				g.item(TipPopup.diamond(), rx, y + (TILE_H - 16) / 2);
				g.text(font, String.valueOf(TipPopup.AMOUNT), rx + 17, y + (TILE_H - 8) / 2, 0xFFFFFFFF);
			}
		}
	}
}
