package dev.kostya.minedot.chatwheel;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector4f;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Как фраза выглядит у получателя: строка в ленте слева («Ник: фраза»)
 * и пузырь над головой отправителя, если он виден рядом.
 */
public final class ChatDisplay {
	private static final long LIFE_MS = 6000;
	private static final long BUBBLE_MS = 4000;
	private static final long FADE_MS = 600;
	private static final int MAX_LINES = 5;

	private static final int COLOR_NAME = 0xFFF0D34A;
	private static final int COLOR_TEXT = 0xFFFFFFFF;

	private record Line(String sender, int index, long bornAt) {
	}

	private static final List<Line> LINES = new ArrayList<>();

	private ChatDisplay() {
	}

	public static void push(String sender, int index) {
		LINES.add(new Line(sender, index, System.currentTimeMillis()));
		while (LINES.size() > MAX_LINES) {
			LINES.remove(0);
		}
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7F, 1.0F));
	}

	public static void clear() {
		LINES.clear();
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		long now = System.currentTimeMillis();
		LINES.removeIf(l -> now - l.bornAt() > LIFE_MS);
		if (LINES.isEmpty()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;

		// Лента слева, по середине экрана: новые снизу
		int y = g.guiHeight() / 2 - 10;
		for (Line l : LINES) {
			float alpha = alpha(now - l.bornAt(), LIFE_MS);
			String name = l.sender() + ": ";
			String text = MineDoTChatWheel.phrase(l.index());
			int w = font.width(name) + font.width(text);
			g.fill(2, y - 2, 2 + w + 6, y + 10, withAlpha(0x000000, 0.55F * alpha));
			g.text(font, name, 5, y, withAlpha(COLOR_NAME, alpha));
			g.text(font, text, 5 + font.width(name), y, withAlpha(COLOR_TEXT, alpha));
			y += 13;
		}

		// Пузыри над головами отправителей
		if (mc.level == null) {
			return;
		}
		Camera camera = mc.gameRenderer.mainCamera();
		if (!camera.isInitialized()) {
			return;
		}
		Matrix4f projection = camera.getViewRotationProjectionMatrix(new Matrix4f());
		Vec3 cam = camera.position();
		for (Line l : LINES) {
			long age = now - l.bornAt();
			if (age > BUBBLE_MS) {
				continue;
			}
			Player sender = findPlayer(mc, l.sender());
			if (sender == null || sender == mc.player) {
				continue;
			}
			Vec3 pos = sender.position().add(0, sender.getBbHeight() + 0.75, 0);
			Vector4f v = new Vector4f((float) (pos.x - cam.x), (float) (pos.y - cam.y), (float) (pos.z - cam.z), 1.0F);
			projection.transform(v);
			if (v.w <= 0.05F) {
				continue;
			}
			float nx = v.x / v.w;
			float ny = v.y / v.w;
			if (Math.abs(nx) > 1.1F || Math.abs(ny) > 1.1F) {
				continue;
			}
			int sx = Math.round((nx * 0.5F + 0.5F) * g.guiWidth());
			int sy = Math.round((0.5F - ny * 0.5F) * g.guiHeight());
			float alpha = alpha(age, BUBBLE_MS);
			String text = MineDoTChatWheel.phrase(l.index());
			int w = font.width(text);
			g.fill(sx - w / 2 - 4, sy - 6, sx + w / 2 + 4, sy + 7, withAlpha(0x161B22, 0.85F * alpha));
			g.fill(sx - 2, sy + 7, sx + 2, sy + 9, withAlpha(0x161B22, 0.85F * alpha));
			g.centeredText(font, text, sx, sy - 3, withAlpha(COLOR_TEXT, alpha));
		}
	}

	private static Player findPlayer(Minecraft mc, String name) {
		for (Player p : mc.level.players()) {
			if (p.getGameProfile().name().equalsIgnoreCase(name)) {
				return p;
			}
		}
		return null;
	}

	private static float alpha(long age, long life) {
		long left = life - age;
		return left >= FADE_MS ? 1.0F : Math.max(0.0F, left / (float) FADE_MS);
	}

	private static int withAlpha(int rgb, float alpha) {
		int a = Math.max(8, Math.min(255, Math.round(255 * alpha)));
		return (a << 24) | (rgb & 0xFFFFFF);
	}
}
