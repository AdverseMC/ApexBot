package dev.apexbot.api;

import com.mojang.authlib.properties.Property;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Everything needed to create a bot.
 *
 * @param skin the account's signed "textures" property, or empty for the default skin
 */
public record BotSpawnRequest(
	String name, UUID uuid, ServerLevel level, Vec3 position, float yaw, float pitch, GameType gameType, Optional<Property> skin
) {
	public BotSpawnRequest {
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(uuid, "uuid");
		Objects.requireNonNull(level, "level");
		Objects.requireNonNull(position, "position");
		Objects.requireNonNull(gameType, "gameType");
		Objects.requireNonNull(skin, "skin");
	}

	/**
	 * A survival bot whose UUID is derived from its name, so the same name is always the same "player". It is not the
	 * real account's UUID, so a bot never shares statistics or saved items with the person whose name it has.
	 */
	public static BotSpawnRequest of(final String name, final ServerLevel level, final Vec3 position, final float yaw, final float pitch) {
		return new BotSpawnRequest(name, UUIDUtil.createOfflinePlayerUUID(name), level, position, yaw, pitch, GameType.SURVIVAL, Optional.empty());
	}

	/** The same bot under another name, and so with the UUID that belongs to that name. */
	public BotSpawnRequest withName(final String name) {
		return new BotSpawnRequest(name, UUIDUtil.createOfflinePlayerUUID(name), this.level, this.position, this.yaw, this.pitch, this.gameType, this.skin);
	}

	public BotSpawnRequest withSkin(final Optional<Property> skin) {
		return new BotSpawnRequest(this.name, this.uuid, this.level, this.position, this.yaw, this.pitch, this.gameType, skin);
	}
}