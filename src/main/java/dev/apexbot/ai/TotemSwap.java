package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;

/** Trades the offhand shield for a totem when health is low, and back once the bot has recovered. */
final class TotemSwap {
	private final ApexBot bot;
	private boolean active;
	private long since;

	TotemSwap(final ApexBot bot) {
		this.bot = bot;
	}

	/** The totem is in the offhand, and the shield (if any) on the hotbar. */
	boolean isActive() {
		return this.active;
	}

	boolean hasTotem() {
		return this.bot.has(Hotbar.TOTEM, BotItems.TOTEM);
	}

	/**
	 * @param pearlFirst the bot is about to throw a pearl instead
	 * @param urgent swap even though health is not that low yet
	 * @return true if the bot swapped
	 */
	boolean tick(final boolean pearlFirst, final boolean urgent, final boolean eating) {
		if (!this.bot.rule(Gamerule.TOTEM)) {
			return false;
		}

		double hp = this.bot.health();
		long now = this.bot.now();
		if (this.active) {
			if (eating || hp <= this.bot.tuning().recExitHp && now - this.since <= this.bot.tuning().recTimeout) {
				return false;
			}
		} else if (!this.hasTotem() || pearlFirst || hp > this.bot.tuning().totemHp && !urgent) {
			return false;
		}

		this.active = !this.active;
		this.since = now;
		this.bot.controls().selectSlot(Hotbar.TOTEM);
		this.bot.controls().swapHands();
		return true;
	}

	void describe(final BotReport report) {
		report.topic("Totem").add(this.active ? "in the offhand" : this.hasTotem() ? "on the hotbar" : "none");
		if (this.active) {
			report.since("swapped", this.since);
		}
	}
}
