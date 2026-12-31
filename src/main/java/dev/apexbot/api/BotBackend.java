package dev.apexbot.api;

import net.minecraft.world.entity.player.Player;

/**
 * An implementation of the bots' bodies, with what the mod has to tell it about the server. To try another one, change the
 * one line in {@code ApexBots} that creates it.
 */
public interface BotBackend extends BotBodies {
	/** Call when any player leaves, for whatever reason (command, kick, death, server stop). */
	void onPlayerLeft(Player player);

	/**
	 * Call first when any player leaves. When a singleplayer world is closed, vanilla removes everyone but its owner before
	 * it says that the server is stopping. They are not disconnected first, which never happens otherwise.
	 */
	boolean isTakenByClosingWorld(Player player);

	/** Call when the server is about to stop. Bots leaving from now on will be back. */
	void keepScoresAndTeams();

	/** Call when datapacks were reloaded. */
	void onDataReloaded();

	/**
	 * Call when the world is saved.
	 *
	 * @param atOnce or else a few bots per tick
	 */
	void saveAll(boolean atOnce);

	/** Call once per tick. */
	void tick();
}
