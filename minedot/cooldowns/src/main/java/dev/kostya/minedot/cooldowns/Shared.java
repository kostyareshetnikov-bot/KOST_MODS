package dev.kostya.minedot.cooldowns;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;

/** Общие мелочи модов MineDoT. У каждого мода своя копия: моды не зависят друг от друга. */
final class Shared {
	private static final String[] MODS = {"minedot_tips", "minedot_damage", "minedot_clock", "minedot_cooldowns", "minedot_chatwheel", "minedot_buyback", "minedot_courier"};

	private Shared() {
	}

	static Path configFile(String name) {
		return FabricLoader.getInstance().getConfigDir().resolve(name);
	}

	/** Читает свой файл настроек, а если его нет — старый общий minedot.properties (до 1.5.0). */
	static Properties load(String name) {
		Properties p = new Properties();
		Path own = configFile(name);
		Path legacy = configFile("minedot.properties");
		Path from = Files.exists(own) ? own : legacy;
		if (Files.exists(from)) {
			try (Reader r = Files.newBufferedReader(from)) {
				p.load(r);
			} catch (IOException ignored) {
				// останутся значения по умолчанию
			}
		}
		return p;
	}

	static void save(String name, Properties p) {
		try (Writer w = Files.newBufferedWriter(configFile(name))) {
			p.store(w, "MineDoT");
		} catch (IOException ignored) {
			// не удалось сохранить — настройки останутся до перезапуска
		}
	}

	/** /minedot без аргументов: какие моды MineDoT стоят. Все три мода регистрируют одно и то же. */
	static LiteralArgumentBuilder<FabricClientCommandSource> root() {
		return ClientCommands.literal("minedot").executes(ctx -> {
			StringBuilder sb = new StringBuilder("MineDoT:");
			for (String id : MODS) {
				FabricLoader.getInstance().getModContainer(id).ifPresent(c -> sb.append("\n  ")
						.append(c.getMetadata().getName()).append(' ')
						.append(c.getMetadata().getVersion().getFriendlyString()));
			}
			ctx.getSource().sendFeedback(Component.literal(sb.toString()));
			return 1;
		});
	}

	static String version(String id) {
		return FabricLoader.getInstance().getModContainer(id)
				.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
	}

	static String onOff(boolean value) {
		return value ? "вкл" : "выкл";
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher,
			LiteralArgumentBuilder<FabricClientCommandSource> sub) {
		dispatcher.register(root().then(sub));
	}
}
