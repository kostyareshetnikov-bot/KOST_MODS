package dev.kostya.minedot;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import org.lwjgl.sdl.SDLScancode;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/**
 * MineDoT — немного Dota 2 в Minecraft. Клиентский мод, работает на любом сервере.
 * Типы передаются через слои скина (SkinChannel), цифры урона и часы — чисто у себя.
 */
public class MineDoTClient implements ClientModInitializer {
	public static final String MOD_ID = "minedot";
	public static final String VERSION = FabricLoader.getInstance().getModContainer(MOD_ID)
			.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");

	private static final KeyMapping OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.minedot.open",
			InputConstants.Type.KEYBOARD,
			SDLScancode.SDL_SCANCODE_J,
			KeyMapping.Category.MISC));

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT {} загружен", VERSION);
		Config.load();

		// Цифры урона под остальным интерфейсом (над виньеткой), часы рядом с полосками боссов, плашки типов поверх всего
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
				Identifier.fromNamespaceAndPath(MOD_ID, "damage_numbers"), DamageNumbers::extract);
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR,
				Identifier.fromNamespaceAndPath(MOD_ID, "day_clock"), DayClock::extract);
		HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
				Identifier.fromNamespaceAndPath(MOD_ID, "tip_popup"), TipPopup::extract);

		// J (меняется в «Управление»): открыть список игроков
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			SkinChannel.tick(client);
			DamageNumbers.tick(client);
			while (OPEN_KEY.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new TipScreen());
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TipPopup.clear();
			SkinChannel.reset();
			DamageNumbers.reset();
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

		// /minedot — что включено; /minedot clock|damage on|off — включить или выключить
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
				ClientCommands.literal("minedot")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("MineDoT " + VERSION
									+ " | часы: " + onOff(Config.clock) + " (" + Config.clockPosition + ")"
									+ " | цифры урона: " + onOff(Config.damageNumbers)));
							return 1;
						})
						.then(ClientCommands.literal("clock")
								.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), "Часы", true, v -> Config.clock = v)))
								.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), "Часы", false, v -> Config.clock = v)))
								.then(ClientCommands.literal("right").executes(ctx -> place(ctx.getSource(), "right", "справа")))
								.then(ClientCommands.literal("center").executes(ctx -> place(ctx.getSource(), "center", "по центру")))
								.then(ClientCommands.literal("left").executes(ctx -> place(ctx.getSource(), "left", "слева"))))
						.then(ClientCommands.literal("damage")
								.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), "Цифры урона", true, v -> Config.damageNumbers = v)))
								.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), "Цифры урона", false, v -> Config.damageNumbers = v))))));
	}

	private static int place(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource source, String pos, String text) {
		Config.clockPosition = pos;
		Config.clock = true;
		Config.save();
		source.sendFeedback(Component.literal("Часы: " + text));
		return 1;
	}

	private static String onOff(boolean value) {
		return value ? "вкл" : "выкл";
	}

	private static int set(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource source, String what,
			boolean value, java.util.function.Consumer<Boolean> setter) {
		setter.accept(value);
		Config.save();
		source.sendFeedback(Component.literal(what + ": " + onOff(value)));
		return 1;
	}
}
