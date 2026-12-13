package dev.kostya.minedot.damage;

import java.util.Properties;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/** MineDoT Damage Numbers: цифры урона над мобами и игроками. Только у себя, работает на любом сервере. */
public class MineDoTDamage implements ClientModInitializer {
	public static final String MOD_ID = "minedot_damage";
	private static final String FILE = "minedot-damage.properties";

	public static boolean enabled = true;

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Damage Numbers {} загружен", Shared.version(MOD_ID));
		Properties p = Shared.load(FILE);
		enabled = Boolean.parseBoolean(p.getProperty("enabled", p.getProperty("damage_numbers", "true")));

		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS,
				Identifier.fromNamespaceAndPath(MOD_ID, "damage_numbers"), DamageNumbers::extract);
		ClientTickEvents.END_CLIENT_TICK.register(DamageNumbers::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DamageNumbers.reset());

		// /minedot damage on|off
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> Shared.register(dispatcher,
				ClientCommands.literal("damage")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("Цифры урона: " + Shared.onOff(enabled)));
							return 1;
						})
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), true)))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), false)))));
	}

	private static int set(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource source, boolean value) {
		enabled = value;
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		Shared.save(FILE, p);
		source.sendFeedback(Component.literal("Цифры урона: " + Shared.onOff(value)));
		return 1;
	}
}
