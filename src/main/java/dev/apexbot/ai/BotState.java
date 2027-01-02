package dev.apexbot.ai;

import java.util.Locale;

/** What a bot is busy with, for showing to people. */
public enum BotState {
	IDLE,
	FIGHTING,
	EATING,
	/** Holding a totem until its health is back up. */
	RECOVERING,
	/** Getting out of cobwebs. */
	REJECTING,
	/** Repairing its armor. */
	MENDING,
	/** Taking supplies out of a shulker box. */
	RESTOCKING,
	/** On a ladder, or building its way to the target. */
	CLIMBING,
	/** On its way after someone, as told with {@code /bot follow}. */
	FOLLOWING,
	/** On its way to a place, as told with {@code /bot go}. */
	TRAVELLING,
	/** Building something that was saved, as told with {@code /bot build}. */
	BUILDING,
	/** Waiting for somebody to practise against it. */
	PRACTISING,
	/** Holding keys or clicking, as told with {@code /bot}. */
	ORDERED;

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}
}
