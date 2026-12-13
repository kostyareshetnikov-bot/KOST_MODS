package dev.kostya.minedot.tips;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import org.lwjgl.sdl.SDLScancode;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/**
 * MineDoT Tips: типы на 50 алмазов, как в Dota 2. Клиентский мод, работает на любом сервере.
 * Типы передаются игрокам с этим модом через слои скина (SkinChannel).
 */
public class MineDoTTips implements ClientModInitializer {
	public static final String MOD_ID = "minedot_tips";
	public static final String VERSION = Shared.version(MOD_ID);

	private static final KeyMapping OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.minedot_tips.open",
			InputConstants.Type.KEYBOARD,
			SDLScancode.SDL_SCANCODE_J,
			KeyMapping.Category.MISC));

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Tips {} загружен", VERSION);

		HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
				Identifier.fromNamespaceAndPath(MOD_ID, "tip_popup"), TipPopup::extract);

		// J (меняется в «Управление»): открыть список игроков
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			SkinChannel.tick(client);
			while (OPEN_KEY.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new TipScreen());
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TipPopup.clear();
			SkinChannel.reset();
		});

		// /tip — список игроков, /tip <ник> — тип сразу
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
				ClientCommands.literal("tip")
						.executes(ctx -> {
							Minecraft mc = ctx.getSource().getClient();
							mc.execute(() -> mc.gui.setScreen(new TipScreen()));
							return 1;
						})
						.then(ClientCommands.argument("player", StringArgumentType.word())
								.suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Players.otherNames(), builder))
								.executes(ctx -> {
									String target = StringArgumentType.getString(ctx, "player");
									if (Players.byName(target) == null) {
										ctx.getSource().sendError(Component.literal("Игрока " + target + " нет на сервере"));
										return 0;
									}
									TipPopup.tip(target);
									return 1;
								}))));

		// /minedot — какие моды MineDoT стоят
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(Shared.root()));
	}
}
