package dev.apexbot.entity;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Queue;
import net.minecraft.server.players.PlayerList;

/**
 * Saves the inventories of bots, and everything else that vanilla saves about players. Vanilla would save everyone in the same tick, and with a thousand
 * bots the server would stand still for several seconds. So after an autosave it is the bots' turn, one after the other.
 */
final class BotSaves {
	/** At least one bot per tick, and more if there is time. */
	private static final long NANOS_PER_TICK = 2_000_000L;

	private final PlayerList players;
	private final Queue<FakeServerPlayer> waiting = new ArrayDeque<>();

	BotSaves(final PlayerList players) {
		this.players = players;
	}

	/** @param atOnce because somebody asked for it, and may stop the server right after that */
	void save(final Collection<FakeServerPlayer> bots, final boolean atOnce) {
		this.waiting.clear();
		if (atOnce) {
			bots.forEach(this.players::save);
		} else {
			this.waiting.addAll(bots);
		}
	}

	void tick() {
		long end = System.nanoTime() + NANOS_PER_TICK;
		while (!this.waiting.isEmpty()) {
			FakeServerPlayer bot = this.waiting.remove();
			// Whoever left was saved then
			if (bot.isSpawned()) {
				this.players.save(bot);
				if (System.nanoTime() >= end) {
					return;
				}
			}
		}
	}
}