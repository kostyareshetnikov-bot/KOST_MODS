package dev.kostya.minedot.clock;

import java.lang.reflect.Field;
import java.util.Map;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Часы день/ночь, как таймер в Dota 2 (по умолчанию справа сверху, чтобы не мешать Jade): время суток в Minecraft
 * и сколько реального времени осталось до ночи или до утра.
 */
public final class DayClock {
	private static final int WIDTH = 92;
	private static final int HEIGHT = 26;
	private static final int DAY = 24000;
	private static final int NIGHT_START = 13000;

	private static final int COLOR_EDGE = 0xFF07090C;
	private static final int COLOR_PANEL = 0xE6161B22;
	private static final int COLOR_PANEL_LIGHT = 0xFF2E3742;
	private static final int COLOR_DAY = 0xFFFFD970;
	private static final int COLOR_NIGHT = 0xFF9DB7FF;
	private static final int COLOR_SUB = 0xFFAEB6C0;

	/**
	 * Иконка создаётся при первой отрисовке, а не при загрузке класса: в 26.3 на первых тиках
	 * предметы ещё не готовы («Components not bound yet»), и ранний new ItemStack роняет игру.
	 */
	private static ItemStack clockIconStack;

	private static ItemStack clockIcon() {
		if (clockIconStack == null) {
			clockIconStack = new ItemStack(Items.clockIcon());
		}
		return clockIconStack;
	}

	private static long lastTime = Long.MIN_VALUE;
	private static long lastChangeMs = 0;

	private static boolean bossLookupDone = false;
	private static Object bossOverlay;
	private static Field bossEvents;

	private DayClock() {
	}

	/** Нижний край часов, когда они справа: плашки типов встают ниже. 0, если часов справа нет. */
	public static int rightBottom = 0;

	public static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		rightBottom = 0;
		if (!MineDoTClock.enabled || mc.level == null) {
			return;
		}

		long time = mc.level.getOverworldClockTime();
		long now = System.currentTimeMillis();
		if (time != lastTime) {
			lastTime = time;
			lastChangeMs = now;
		}
		boolean running = now - lastChangeMs < 1500;

		int t = (int) Math.floorMod(time, (long) DAY);
		boolean night = t >= NIGHT_START && t < 23000;
		int hours = (t / 1000 + 6) % 24;
		int minutes = (t % 1000) * 60 / 1000;
		String clock = String.format("%02d:%02d", hours, minutes);

		String sub;
		if (!running) {
			sub = "время стоит";
		} else {
			boolean beforeNight = t < NIGHT_START;
			int next = beforeNight ? NIGHT_START : DAY;
			int seconds = (next - t) / 20;
			sub = (beforeNight ? "ночь через " : "утро через ") + seconds / 60 + ":" + String.format("%02d", seconds % 60);
		}

		Font font = mc.font;
		int x;
		int y;
		switch (MineDoTClock.position) {
			case "center" -> {
				x = (g.guiWidth() - WIDTH) / 2;
				y = 2 + bossOffset();
			}
			case "left" -> {
				x = 3;
				y = 3;
			}
			default -> {
				// Справа сверху, под значками эффектов (зелья, маяк)
				x = g.guiWidth() - WIDTH - 3;
				y = 3 + effectsOffset(mc);
			}
		}
		rightBottom = MineDoTClock.position.equals("right") ? y + HEIGHT + 1 : 0;

		g.fill(x - 1, y - 1, x + WIDTH + 1, y + HEIGHT + 1, COLOR_EDGE);
		g.fill(x, y, x + WIDTH, y + HEIGHT, COLOR_PANEL);
		g.fill(x, y, x + WIDTH, y + 1, COLOR_PANEL_LIGHT);

		g.item(clockIcon(), x + 4, y + 5);

		int textX = x + 24;
		g.text(font, clock, textX, y + 4, night ? COLOR_NIGHT : COLOR_DAY);
		g.pose().pushMatrix();
		g.pose().translate(textX, y + 15);
		g.pose().scale(0.75F);
		g.text(font, sub, 0, 0, COLOR_SUB);
		g.pose().popMatrix();
	}

	/** Значки эффектов справа сверху: полезные в первом ряду, вредные во втором. */
	private static int effectsOffset(Minecraft mc) {
		if (mc.player == null) {
			return 0;
		}
		boolean good = false;
		boolean bad = false;
		for (MobEffectInstance effect : mc.player.getActiveEffects()) {
			if (!effect.showIcon()) {
				continue;
			}
			if (effect.getEffect().value().isBeneficial()) {
				good = true;
			} else {
				bad = true;
			}
		}
		return bad ? 51 : good ? 25 : 0;
	}

	/** Если сверху висят полоски боссов, часы опускаются под них. */
	private static int bossOffset() {
		if (!bossLookupDone) {
			bossLookupDone = true;
			findBossOverlay();
		}
		if (bossOverlay == null || bossEvents == null) {
			return 0;
		}
		try {
			Object events = bossEvents.get(bossOverlay);
			int count = events instanceof Map<?, ?> m ? m.size() : 0;
			return count == 0 ? 0 : 10 + count * 19;
		} catch (IllegalAccessException e) {
			return 0;
		}
	}

	/** Ищем, где игра держит полоски боссов: в Gui, в Minecraft или на уровень глубже. */
	private static void findBossOverlay() {
		Minecraft mc = Minecraft.getInstance();
		try {
			bossEvents = BossHealthOverlay.class.getDeclaredField("events");
			bossEvents.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			bossEvents = null;
			return;
		}
		for (Object owner : new Object[] {mc.gui, mc}) {
			bossOverlay = scan(owner, 1);
			if (bossOverlay != null) {
				return;
			}
		}
	}

	private static Object scan(Object owner, int depth) {
		if (owner == null) {
			return null;
		}
		for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				if (f.getType().isPrimitive() || java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
					continue;
				}
				try {
					f.setAccessible(true);
					Object value = f.get(owner);
					if (value instanceof BossHealthOverlay) {
						return value;
					}
					if (depth > 0 && value != null && value.getClass().getName().startsWith("net.minecraft.client.gui")) {
						Object found = scan(value, depth - 1);
						if (found != null) {
							return found;
						}
					}
				} catch (ReflectiveOperationException | RuntimeException e) {
					// поле недоступно, идём дальше
				}
			}
		}
		return null;
	}
}
