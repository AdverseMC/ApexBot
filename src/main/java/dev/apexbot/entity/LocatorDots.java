package dev.apexbot.entity;

import java.util.Collection;
import java.util.function.BooleanSupplier;

/**
 * Whether bots show up on the locator bars of players. In a crowd, the dots only cover each other, and drawing them takes a client up to a quarter of its time.
 * Real players always keep theirs.
 */
final class LocatorDots {
	private static final int CROWD = 50;
	/** Less than {@link #CROWD}, so that the dots do not flicker while bots die and come back. */
	private static final int NO_CROWD = 40;

	private final BooleanSupplier hideInCrowds;
	private boolean hidden;

	LocatorDots(final BooleanSupplier hideInCrowds) {
		this.hideInCrowds = hideInCrowds;
	}

	boolean areHidden() {
		return this.hidden;
	}

	void tick(final Collection<FakeServerPlayer> bots) {
		boolean hide = this.hideInCrowds.getAsBoolean() && bots.size() > (this.hidden ? NO_CROWD : CROWD);
		if (hide != this.hidden) {
			this.hidden = hide;
			// Asks every bot again, see FakeServerPlayer.makeWaypointConnectionWith
			bots.stream().filter(FakeServerPlayer::isAlive).forEach(bot -> bot.level().getWaypointManager().remakeConnections(bot));
		}
	}
}