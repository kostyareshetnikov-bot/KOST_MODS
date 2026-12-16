package dev.kostya.minedot.buyback;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;

/**
 * MineDoT Buyback: на экране смерти над «Возродиться» золотая кнопка «Buyback (-50 алмазов)».
 * Возрождает так же, как обычная кнопка, но с пафосом: фанфары и золотая плашка «BUYBACK».
 * Алмазы не списываются — это шутка. В хардкоре кнопки нет.
 */
public class MineDoTBuyback implements ClientModInitializer {
	public static final String MOD_ID = "minedot_buyback";

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Buyback {} загружен", Shared.version(MOD_ID));

		HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
				Identifier.fromNamespaceAndPath(MOD_ID, "buyback_banner"), BuybackBanner::extract);
		ClientTickEvents.END_CLIENT_TICK.register(BuybackBanner::tick);

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof DeathScreen) || client.level == null || client.level.getLevelData().isHardcore()) {
				return;
			}
			List<AbstractWidget> widgets = Screens.getWidgets(screen);
			Button respawn = null;
			for (AbstractWidget w : widgets) {
				if (w instanceof Button b) {
					respawn = b;
					break;
				}
			}
			if (respawn == null) {
				return;
			}
			Button vanilla = respawn;
			Button buyback = Button.builder(
					Component.literal("Buyback (-50 алмазов)").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					b -> {
						b.active = false;
						vanilla.active = false;
						doBuyback(client);
					})
					.pos(respawn.getX(), respawn.getY() - 24)
					.size(respawn.getWidth(), respawn.getHeight())
					.build();
			// Как и обычная кнопка, становится доступной не сразу после смерти
			buyback.active = respawn.active;
			widgets.add(buyback);
			ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> {
				if (!BuybackBanner.pending()) {
					buyback.active = vanilla.active;
				}
			});
		});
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
}
