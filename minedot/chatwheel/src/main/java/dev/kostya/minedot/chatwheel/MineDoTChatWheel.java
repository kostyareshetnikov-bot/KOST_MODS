package dev.kostya.minedot.chatwheel;

import java.util.Properties;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import org.lwjgl.sdl.SDLScancode;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
 * MineDoT Chat Wheel: колесо из 8 фраз по клавише G.
 * Фраза уходит игрокам с этим модом через слои скина, в обычный чат ничего не пишется.
 * Передаётся только номер фразы: если друг поменял свои фразы, он увидит свой текст под этим номером.
 */
public class MineDoTChatWheel implements ClientModInitializer {
	public static final String MOD_ID = "minedot_chatwheel";
	private static final String FILE = "minedot-chatwheel.properties";

	private static final String[] DEFAULT_PHRASES = {
		"Иду!", "Опасно!", "Отступаем", "Нужна помощь",
		"Спасибо", "Хорошо сыграно", "Ха-ха", "Удачи!"
	};
	private static final String[] PHRASES = DEFAULT_PHRASES.clone();

	private static final KeyMapping OPEN_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.minedot_chatwheel.open",
			InputConstants.Type.KEYBOARD,
			SDLScancode.SDL_SCANCODE_G,
			KeyMapping.Category.MISC));

	/** Чтобы не заспамить: не чаще раза в 2 секунды. */
	private static long lastSay = 0;

	@Override
	public void onInitializeClient() {
		org.slf4j.LoggerFactory.getLogger(MOD_ID).info("MineDoT Chat Wheel {} загружен", Shared.version(MOD_ID));
		loadPhrases();

		HudElementRegistry.attachElementAfter(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "chat_wheel"), ChatDisplay::extract);

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ChatChannel.tick(client);
			while (OPEN_KEY.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					client.gui.setScreen(new WheelScreen());
				}
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ChatChannel.reset();
			ChatDisplay.clear();
		});

		// /minedot chatwheel — список фраз; /minedot chatwheel <1-8> — сказать фразу
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> Shared.register(dispatcher,
				ClientCommands.literal("chatwheel")
						.executes(ctx -> {
							StringBuilder sb = new StringBuilder("Фразы чат-колеса (меняются в config/" + FILE + "):");
							for (int i = 0; i < 8; i++) {
								sb.append("\n  ").append(i + 1).append(". ").append(PHRASES[i]);
							}
							ctx.getSource().sendFeedback(Component.literal(sb.toString()));
							return 1;
						})
						.then(ClientCommands.argument("number", IntegerArgumentType.integer(1, 8))
								.executes(ctx -> {
									say(IntegerArgumentType.getInteger(ctx, "number") - 1);
									return 1;
								}))));
	}

	public static String phrase(int index) {
		return index >= 0 && index < 8 ? PHRASES[index] : "?";
	}

	public static void say(int index) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastSay < 2000) {
			return;
		}
		lastSay = now;
		ChatDisplay.push(mc.player.getGameProfile().name(), index);
		ChatChannel.send(index);
	}

	private static void loadPhrases() {
		Properties p = Shared.load(FILE);
		boolean missing = false;
		for (int i = 0; i < 8; i++) {
			String v = p.getProperty("phrase" + (i + 1));
			if (v == null || v.isBlank()) {
				missing = true;
				v = DEFAULT_PHRASES[i];
			}
			PHRASES[i] = v.length() > 24 ? v.substring(0, 24) : v;
		}
		if (missing) {
			Properties out = new Properties();
			for (int i = 0; i < 8; i++) {
				out.setProperty("phrase" + (i + 1), PHRASES[i]);
			}
			Shared.save(FILE, out);
		}
	}
}
