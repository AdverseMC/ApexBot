package dev.apexbot.crowd;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * Tells {@code ServerLevelMixin} what happens, and has the lists of players say who is a bot.
 *
 * <p>All of this only makes a crowd of bots cheaper. If one of those mixins no longer fits a new version of Minecraft, it can be left out, and everything still
 * works.
 */
public final class Crowds {
	/** By default they are not. */
	private static final ClassValue<Boolean> CAN_BE_SOLID = new ClassValue<>() {
		@Override
		protected Boolean computeValue(final Class<?> type) {
			try {
				return type.getMethod("canBeCollidedWith", Entity.class).getDeclaringClass() != Entity.class;
			} catch (NoSuchMethodException e) {
				return true;
			}
		}
	};

	private Crowds() {
	}

	/** Whether players may be unable to walk through entities of a class. */
	public static boolean canBeSolid(final Class<? extends Entity> type) {
		return CAN_BE_SOLID.get(type);
	}

	/** Must happen before anything else that may spawn a bot when the server starts. */
	public static void register() {
		ServerLevelEvents.LOAD.register((server, level) -> level.players = new PlayersAndBots(level.players));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> server.getPlayerList().players = new PlayersAndBots(server.getPlayerList().players));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (level instanceof CrowdedLevel crowded && canBeSolid(entity.getClass())) {
				crowded.apexbot$addSolid(entity);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (level instanceof CrowdedLevel crowded && canBeSolid(entity.getClass())) {
				crowded.apexbot$removeSolid(entity);
			}
		});
		ServerTickEvents.START_LEVEL_TICK.register(level -> setInTick(level, true));
		ServerTickEvents.END_LEVEL_TICK.register(level -> setInTick(level, false));
	}

	private static void setInTick(final ServerLevel level, final boolean inTick) {
		if (level instanceof CrowdedLevel crowded) {
			crowded.apexbot$setInTick(inTick);
		}
	}
}