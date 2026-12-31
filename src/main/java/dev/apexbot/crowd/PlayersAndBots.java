package dev.apexbot.crowd;

import dev.apexbot.api.BotBody;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;

/**
 * A list of everyone, like the one Minecraft would use, that also knows who of them is no bot.
 *
 * <p>Minecraft sends every sound, particle and message to everyone in its lists. Bots have no client that could play or show any of it, so with a thousand of
 * them, nearly all of that work is for nothing. See the mixins that use {@link #real}.
 */
public final class PlayersAndBots extends ArrayList<ServerPlayer> {
	private static final long serialVersionUID = 1L;

	private transient List<ServerPlayer> real = List.of();
	private transient int countedAt = -1;

	public PlayersAndBots(final Collection<ServerPlayer> players) {
		super(players);
	}

	/** Everyone in the list who is no bot, in the same order. Do not change it. */
	public static List<ServerPlayer> real(final List<ServerPlayer> players) {
		// Another mod may have put a list of its own there
		return players instanceof PlayersAndBots known ? known.real() : players;
	}

	private List<ServerPlayer> real() {
		// Goes up whenever somebody comes or leaves
		if (this.countedAt != this.modCount) {
			this.countedAt = this.modCount;
			this.real = this.stream().filter(player -> !(player instanceof BotBody)).toList();
		}

		return this.real;
	}
}