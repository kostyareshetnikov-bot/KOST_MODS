package dev.kostya.minedot.cooldowns;

import java.util.Properties;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/** MineDoT Cooldowns: дотовская круговая шторка перезарядки с секундами на хотбаре. */
public class MineDoTCooldowns implements ClientModInitializer {
	public static final String MOD_ID = "minedot_cooldowns";
	private static final String FILE = "minedot-cooldowns.properties";

	public static boolean enabled = true;

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Cooldowns {} загружен", Shared.version(MOD_ID));
		enabled = Boolean.parseBoolean(Shared.load(FILE).getProperty("enabled", "true"));

		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR,
				Identifier.fromNamespaceAndPath(MOD_ID, "cooldowns"), CooldownOverlay::extract);

		// /minedot cooldowns on|off
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> Shared.register(dispatcher,
				ClientCommands.literal("cooldowns")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("Кулдауны: " + Shared.onOff(enabled)));
							return 1;
						})
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), true)))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), false)))));
	}

	private static int set(FabricClientCommandSource source, boolean value) {
		enabled = value;
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		Shared.save(FILE, p);
		source.sendFeedback(Component.literal("Кулдауны: " + Shared.onOff(value)));
		return 1;
	}
}
