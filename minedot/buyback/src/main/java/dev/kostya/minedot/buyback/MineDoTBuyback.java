package dev.kostya.minedot.buyback;

import java.util.List;
import java.util.Properties;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;

/**
 * MineDoT Buyback: на экране смерти вместо «Возродиться» золотая кнопка «BUYBACK ◆ 50».
 * Возрождает так же, как обычная кнопка, но с пафосом: фанфары и золотая плашка «BUYBACK».
 * Алмазы не списываются — это шутка. «В главное меню» в том же стиле, что окна MineDoT.
 * /minedot buyback off возвращает обычный экран смерти. В хардкоре экран не трогаем.
 */
public class MineDoTBuyback implements ClientModInitializer {
	public static final String MOD_ID = "minedot_buyback";
	private static final String FILE = "minedot-buyback.properties";

	public static boolean enabled = true;

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Buyback {} загружен", Shared.version(MOD_ID));
		enabled = Boolean.parseBoolean(Shared.load(FILE).getProperty("enabled", "true"));

		HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
				Identifier.fromNamespaceAndPath(MOD_ID, "buyback_banner"), BuybackBanner::extract);
		ClientTickEvents.END_CLIENT_TICK.register(BuybackBanner::tick);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> Shared.register(dispatcher,
				ClientCommands.literal("buyback")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("Buyback: " + Shared.onOff(enabled)));
							return 1;
						})
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), true)))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), false)))));

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!enabled || !(screen instanceof DeathScreen) || client.level == null
					|| client.level.getLevelData().isHardcore()) {
				return;
			}
			List<AbstractWidget> widgets = Screens.getWidgets(screen);
			Button respawn = null;
			Button title = null;
			for (AbstractWidget w : widgets) {
				if (w instanceof Button b) {
					if (respawn == null) {
						respawn = b;
					} else if (title == null) {
						title = b;
					}
				}
			}
			if (respawn == null) {
				return;
			}
			Button vanillaRespawn = respawn;
			Button vanillaTitle = title;

			// Обычные кнопки убираем с экрана; сама игра продолжает включать их через секунду,
			// а мы повторяем это состояние на своих
			widgets.remove(vanillaRespawn);
			BuybackButton buyback = new BuybackButton(respawn.getX(), respawn.getY(), respawn.getWidth(), respawn.getHeight(), b -> {
				b.active = false;
				vanillaRespawn.active = false;
				doBuyback(client);
			});
			buyback.active = vanillaRespawn.active;
			widgets.add(buyback);

			Ui.StyledButton styledTitle = null;
			if (vanillaTitle != null) {
				widgets.remove(vanillaTitle);
				styledTitle = new Ui.StyledButton(title.getX(), title.getY(), title.getWidth(), title.getHeight(),
						vanillaTitle.getMessage(), b -> vanillaTitle.onPress(null));
				styledTitle.active = vanillaTitle.active;
				widgets.add(styledTitle);
			}

			Ui.StyledButton finalTitle = styledTitle;
			ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> {
				if (!BuybackBanner.pending()) {
					buyback.active = vanillaRespawn.active;
				}
				if (finalTitle != null) {
					finalTitle.active = vanillaTitle.active;
				}
			});
		});
	}

	private static int set(FabricClientCommandSource source, boolean value) {
		enabled = value;
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		Shared.save(FILE, p);
		source.sendFeedback(Component.literal("Buyback: " + Shared.onOff(value)
				+ (value ? "" : " (на экране смерти обычная кнопка «Возродиться»)")));
		return 1;
	}

	private static void doBuyback(Minecraft client) {
		if (client.player == null) {
			return;
		}
		var sounds = client.getSoundManager();
		sounds.play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 0.6F, 1.0F));
		sounds.play(SimpleSoundInstance.forUI(SoundEvents.TOTEM_USE, 1.2F, 0.6F));
		BuybackBanner.arm(client.player.getGameProfile().name());
		client.player.respawn();
	}

	/** Золотая кнопка «BUYBACK ◆ 50» в стиле MineDoT. */
	private static final class BuybackButton extends Ui.StyledButton {
		private static final int GOLD = 0xFFFFC83D;
		private static final int GOLD_EDGE = 0xFF7A4E00;

		BuybackButton(int x, int y, int w, int h, OnPress onPress) {
			super(x, y, w, h, Component.literal("BUYBACK 50"), onPress);
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			boolean hot = hot();
			int x = getX();
			int y = getY();
			int w = getWidth();
			int h = getHeight();
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, hot ? GOLD : GOLD_EDGE);
			g.fill(x, y, x + w, y + h, hot ? 0xE84A3510 : 0xD0261C0A);
			g.fill(x, y, x + w, y + 1, hot ? 0xFFFFE08A : 0xFF6A4A14);

			Font font = Minecraft.getInstance().font;
			int color = !this.active ? 0xFF7A6838 : hot ? 0xFFFFF1C4 : GOLD;
			String word = "BUYBACK";
			String amount = "50";
			int rowW = font.width(word) + 8 + 16 + 2 + font.width(amount);
			int rx = x + (w - rowW) / 2;
			int ty = y + (h - 8) / 2;
			g.text(font, word, rx, ty, color);
			int ix = rx + font.width(word) + 8;
			g.item(BuybackBanner.diamond(), ix, y + (h - 16) / 2);
			g.text(font, amount, ix + 18, ty, color);
		}
	}
}
