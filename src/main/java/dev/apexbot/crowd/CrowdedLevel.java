package dev.apexbot.crowd;

import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** What {@code ServerLevelMixin} adds to every world. */
public interface CrowdedLevel {
	/** Something that players may be unable to walk through is there now. */
	void apexbot$addSolid(Entity entity);

	void apexbot$removeSolid(Entity entity);

	/** @param inTick whether the world is being ticked right now. Players only move before and after that. */
	void apexbot$setInTick(boolean inTick);

	/** Leaves out bots who have another one right next to them. */
	Set<ServerPlayer> apexbot$withoutNeighbours(Set<ServerPlayer> everyone);
}