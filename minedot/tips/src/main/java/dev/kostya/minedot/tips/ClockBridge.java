package dev.kostya.minedot.tips;

import java.lang.reflect.Field;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Если стоит MineDoT Clock и часы справа, плашки типов встают ниже часов.
 * Моды не зависят друг от друга: значение читается через отражение, без часов здесь 0.
 */
final class ClockBridge {
	private static boolean looked = false;
	private static Field field;

	private ClockBridge() {
	}

	static int rightBottom() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("minedot_clock")) {
				try {
					field = Class.forName("dev.kostya.minedot.clock.DayClock").getField("rightBottom");
				} catch (ReflectiveOperationException | RuntimeException e) {
					field = null;
				}
			}
		}
		if (field == null) {
			return 0;
		}
		try {
			return field.getInt(null);
		} catch (IllegalAccessException e) {
			return 0;
		}
	}
}
