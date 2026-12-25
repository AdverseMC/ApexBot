package dev.apexbot.nick;

import dev.apexbot.api.BotBody;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundChangeDifficultyPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/**
 * Shows everyone a player's new name and skin. Clients only read those when a player appears, so for them the player
 * leaves and comes back, all within one tick.
 */
final class ProfileUpdate {
	private static final byte KEEP_EVERYTHING = ClientboundRespawnPacket.KEEP_ALL_DATA;

	private ProfileUpdate() {
	}

	static void send(final ServerPlayer player) {
		ServerLevel level = player.level();
		PlayerList everyone = level.getServer().getPlayerList();
		// Null for the dead, who are no longer in the world
		ChunkMap.TrackedEntity tracked = level.getChunkSource().chunkMap.entityMap.get(player.getId());
		if (tracked != null) {
			level.players().forEach(tracked::removePlayer);
		}

		everyone.broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(player.getUUID())));
		everyone.broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(player)));
		if (tracked != null) {
			tracked.updatePlayers(level.players());
		}

		// Whoever is on the death screen gets the new skin by respawning
		if (!(player instanceof BotBody) && player.isAlive()) {
			reloadOwnSkin(player, level, everyone);
		}
	}

	/** What vanilla sends to a player who changes dimension, except that it is the same one. */
	private static void reloadOwnSkin(final ServerPlayer player, final ServerLevel level, final PlayerList playerList) {
		if (player.containerMenu != player.inventoryMenu) {
			player.closeContainer();
		}

		LevelData levelData = level.getLevelData();
		player.connection.send(new ClientboundRespawnPacket(player.createCommonSpawnInfo(level), KEEP_EVERYTHING));
		player.connection.send(new ClientboundChangeDifficultyPacket(levelData.getDifficulty(), levelData.isDifficultyLocked()));
		playerList.sendPlayerPermissionLevel(player);
		// The client has kept its speed and direction, but not its position
		player.connection.teleport(new PositionMoveRotation(player.position(), Vec3.ZERO, 0.0F, 0.0F), Relative.union(Relative.DELTA, Relative.ROTATION));
		player.onUpdateAbilities();
		playerList.sendLevelInfo(player, level);
		playerList.sendAllPlayerInfo(player);
		playerList.sendActivePlayerEffects(player);
		player.sendPostEffects();
		player.connection.send(new ClientboundSetExperiencePacket(player.experienceProgress, player.totalExperience, player.experienceLevel));
		if (player.getVehicle() != null) {
			player.connection.send(new ClientboundSetPassengersPacket(player.getVehicle()));
		}

		if (!player.getPassengers().isEmpty()) {
			player.connection.send(new ClientboundSetPassengersPacket(player));
		}

		if (player.getCamera() != player) {
			player.connection.send(new ClientboundSetCameraPacket(player.getCamera()));
		}
	}
}
