package dev.kostya.minedot;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.loader.api.FabricLoader;

/** Настройки в config/minedot.properties. Меняются командой /minedot. */
public final class Config {
	private static final Logger LOGGER = LoggerFactory.getLogger("minedot");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("minedot.properties");

	public static boolean damageNumbers = true;
	public static boolean clock = true;
	/** right, center или left */
	public static String clockPosition = "right";

	private Config() {
	}

	public static void load() {
		if (!Files.exists(FILE)) {
			save();
			return;
		}
		Properties p = new Properties();
		try (Reader r = Files.newBufferedReader(FILE)) {
			p.load(r);
		} catch (IOException e) {
			LOGGER.warn("Не удалось прочитать {}", FILE, e);
			return;
		}
		damageNumbers = Boolean.parseBoolean(p.getProperty("damage_numbers", "true"));
		clock = Boolean.parseBoolean(p.getProperty("clock", "true"));
		clockPosition = p.getProperty("clock_position", "right");
		if (!clockPosition.equals("right") && !clockPosition.equals("center") && !clockPosition.equals("left")) {
			clockPosition = "right";
		}
	}

	public static void save() {
		Properties p = new Properties();
		p.setProperty("damage_numbers", String.valueOf(damageNumbers));
		p.setProperty("clock", String.valueOf(clock));
		p.setProperty("clock_position", clockPosition);
		try (Writer w = Files.newBufferedWriter(FILE)) {
			p.store(w, "MineDoT");
		} catch (IOException e) {
			LOGGER.warn("Не удалось сохранить {}", FILE, e);
		}
	}
}
