package dev.apexbot.api;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Creates and tracks bots for one server. Must only be used on the server thread. */
public interface BotBodies {
	/** @throws BotSpawnException if the name is invalid, or the name or UUID is already online */
	BotBody spawn(BotSpawnRequest request) throws BotSpawnException;

	/**
	 * Like {@link #spawn}, but the bot continues with the inventory, health, effects and game mode it had when the world was
	 * last saved.
	 */
	BotBody restore(BotSpawnRequest request) throws BotSpawnException;

	/**
	 * Looks up the account with the bot's name, then spawns the bot with its skin, and with its name as the owner writes it:
	 * "dream" becomes "Dream". The server never waits for the lookup. If there is no such account, or it cannot be reached,
	 * the bot gets the default skin and keeps the name it was given.
	 *
	 * @return completes on the server thread, with a {@link BotSpawnException} if the bot could not be created
	 */
	CompletableFuture<BotBody> spawnWithSkin(BotSpawnRequest request);

	/** Finds a bot by name, ignoring case. Null for unknown names and for real players. */
	@Nullable BotBody get(String name);

	/** A snapshot, so bots may be spawned or removed while iterating. */
	Collection<BotBody> all();

	/** @return how many bots were removed */
	int despawnAll(Component reason);
}