package dev.kostya.minedot.clock;

import java.util.Properties;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/** MineDoT Clock: часы день/ночь. Только у себя, работает на любом сервере. */
public class MineDoTClock implements ClientModInitializer {
	public static final String MOD_ID = "minedot_clock";
	private static final String FILE = "minedot-clock.properties";

	public static boolean enabled = true;
	/** right, center или left */
	public static String position = "right";

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Clock {} загружен", Shared.version(MOD_ID));
		Properties p = Shared.load(FILE);
		enabled = Boolean.parseBoolean(p.getProperty("enabled", p.getProperty("clock", "true")));
		position = p.getProperty("position", p.getProperty("clock_position", "right"));
		if (!position.equals("right") && !position.equals("center") && !position.equals("left")) {
			position = "right";
		}

		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR,
				Identifier.fromNamespaceAndPath(MOD_ID, "day_clock"), DayClock::extract);

		// /minedot clock on|off|right|center|left
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> Shared.register(dispatcher,
				ClientCommands.literal("clock")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("Часы: " + Shared.onOff(enabled) + ", " + position));
							return 1;
						})
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), true, position, "вкл")))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), false, position, "выкл")))
						.then(ClientCommands.literal("right").executes(ctx -> set(ctx.getSource(), true, "right", "справа")))
						.then(ClientCommands.literal("center").executes(ctx -> set(ctx.getSource(), true, "center", "по центру")))
						.then(ClientCommands.literal("left").executes(ctx -> set(ctx.getSource(), true, "left", "слева")))));
	}

	private static int set(FabricClientCommandSource source, boolean on, String pos, String text) {
		enabled = on;
		position = pos;
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("position", position);
		Shared.save(FILE, p);
		source.sendFeedback(Component.literal("Часы: " + text));
		return 1;
	}
}
