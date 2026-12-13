package dev.kostya.minedot.tips;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;

/** Список игроков из таба (то, что клиент и так знает о сервере). */
public final class Players {
	private Players() {
	}

	public static List<PlayerInfo> online() {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null) {
			return List.of();
		}
		List<PlayerInfo> list = new ArrayList<>(connection.getOnlinePlayers());
		list.sort(Comparator.comparing(info -> info.getProfile().name().toLowerCase()));
		return list;
	}

	/** Все, кроме себя: себе типать нельзя, как и в доте. */
	public static List<PlayerInfo> others() {
		String self = selfName();
		List<PlayerInfo> list = new ArrayList<>(online());
		list.removeIf(info -> info.getProfile().name().equalsIgnoreCase(self));
		return list;
	}

	public static List<String> otherNames() {
		return others().stream().map(info -> info.getProfile().name()).toList();
	}

	public static @Nullable PlayerInfo byName(String name) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		return connection == null ? null : connection.getPlayerInfo(name);
	}

	public static @Nullable String selfName() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null ? null : mc.player.getGameProfile().name();
	}

	public static List<String> allNames() {
		return online().stream().map(info -> info.getProfile().name()).toList();
	}
}
