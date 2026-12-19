package dev.kostya.minedot.courier;

import java.util.Properties;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.sdl.SDLScancode;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;

/**
 * MineDoT Courier: маленький призрак с рюкзаком летает за тобой.
 * K — улетает «за вещами» и возвращается с ерундой; тебя бьют — паникует; ты погиб — он тоже,
 * возрождается через минуту. Сервер о курьере не знает: это клиентская сущность.
 * Друзья с этим модом видят твоего курьера: сигнал «у меня есть курьер» идёт через слои скина.
 */
public class MineDoTCourier implements ClientModInitializer {
	public static final String MOD_ID = "minedot_courier";
	private static final String FILE = "minedot-courier.properties";

	/** Свой курьер */
	public static boolean enabled = true;
	/** Сообщать друзьям о своём курьере (мигание скина) */
	public static boolean share = true;
	/** Показывать курьеров других игроков */
	public static boolean showOthers = true;
	public static final String SKIN_GHOST = "ghost";
	public static final String SKIN_CAT = "cat";
	/** Облик своего курьера: ghost или cat */
	public static String skin = SKIN_GHOST;
	/** Наземный режим: курьер идёт по земле, взлетает сам в воде, лаве, на элитрах и в полёте */
	public static boolean ground = false;

	private static final KeyMapping DELIVER_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.minedot_courier.deliver",
			InputConstants.Type.KEYBOARD,
			SDLScancode.SDL_SCANCODE_K,
			KeyMapping.Category.MISC));

	private static long lastDeliver = 0;

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Courier {} загружен", Shared.version(MOD_ID));
		Properties p = Shared.load(FILE);
		enabled = Boolean.parseBoolean(p.getProperty("enabled", "true"));
		share = Boolean.parseBoolean(p.getProperty("share", "true"));
		showOthers = Boolean.parseBoolean(p.getProperty("show_others", "true"));
		skin = SKIN_CAT.equals(p.getProperty("skin", SKIN_GHOST)) ? SKIN_CAT : SKIN_GHOST;
		ground = "ground".equals(p.getProperty("mode", "fly"));

		HudElementRegistry.attachElementAfter(VanillaHudElements.SUBTITLES,
				Identifier.fromNamespaceAndPath(MOD_ID, "courier_messages"), CourierHud::extract);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			CourierSignal.tick(client);
			CourierManager.tick(client);
			while (DELIVER_KEY.consumeClick()) {
				deliver(client);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			CourierManager.clear();
			CourierSignal.reset();
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> CourierSignal.reset());

		// /minedot courier — состояние; on|off|deliver; share on|off; others on|off
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> Shared.register(dispatcher,
				ClientCommands.literal("courier")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(Component.literal("Курьер: " + Shared.onOff(enabled)
									+ " | друзья видят твоего: " + Shared.onOff(share)
									+ " | показывать чужих: " + Shared.onOff(showOthers)));
							return 1;
						})
						.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), "Курьер", () -> enabled = true, true)))
						.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), "Курьер", () -> {
							enabled = false;
							CourierManager.removeMine(Minecraft.getInstance());
						}, false)))
						.then(ClientCommands.literal("deliver").executes(ctx -> {
							deliver(Minecraft.getInstance());
							return 1;
						}))
						.then(ClientCommands.literal("share")
								.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), "Друзья видят твоего курьера", () -> {
									share = true;
									CourierSignal.announceSoon();
								}, true)))
								.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), "Друзья видят твоего курьера", () -> share = false, false))))
						.then(ClientCommands.literal("mode")
								.then(ClientCommands.literal("ground").executes(ctx -> setMode(ctx.getSource(), true)))
								.then(ClientCommands.literal("fly").executes(ctx -> setMode(ctx.getSource(), false))))
						.then(ClientCommands.literal("skin")
								.then(ClientCommands.literal(SKIN_GHOST).executes(ctx -> setSkin(ctx.getSource(), SKIN_GHOST)))
								.then(ClientCommands.literal(SKIN_CAT).executes(ctx -> setSkin(ctx.getSource(), SKIN_CAT))))
						.then(ClientCommands.literal("others")
								.then(ClientCommands.literal("on").executes(ctx -> set(ctx.getSource(), "Курьеры других игроков", () -> showOthers = true, true)))
								.then(ClientCommands.literal("off").executes(ctx -> set(ctx.getSource(), "Курьеры других игроков", () -> showOthers = false, false))))));
	}

	private static void deliver(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (!enabled || now - lastDeliver < 3000) {
			return;
		}
		if (CourierManager.mineRespawning(mc)) {
			CourierHud.show("Курьер ещё не возродился", 0xFFAEB6C0);
			return;
		}
		if (CourierManager.deliverMine(mc)) {
			lastDeliver = now;
			CourierSignal.announceDelivery();
		}
	}

	private static int setMode(FabricClientCommandSource source, boolean value) {
		ground = value;
		save();
		CourierSignal.announceSoon();
		source.sendFeedback(Component.literal("Режим курьера: " + (value ? "по земле" : "в полёте")));
		return 1;
	}

	private static int setSkin(FabricClientCommandSource source, String value) {
		skin = value;
		save();
		CourierSignal.announceSoon();
		source.sendFeedback(Component.literal("Облик курьера: " + (SKIN_CAT.equals(value) ? "кот" : "призрак")));
		return 1;
	}

	private static int set(FabricClientCommandSource source, String what, Runnable change, boolean value) {
		change.run();
		save();
		source.sendFeedback(Component.literal(what + ": " + Shared.onOff(value)));
		return 1;
	}

	private static void save() {
		Properties p = new Properties();
		p.setProperty("enabled", String.valueOf(enabled));
		p.setProperty("share", String.valueOf(share));
		p.setProperty("show_others", String.valueOf(showOthers));
		p.setProperty("skin", skin);
		p.setProperty("mode", ground ? "ground" : "fly");
		Shared.save(FILE, p);
	}
}
