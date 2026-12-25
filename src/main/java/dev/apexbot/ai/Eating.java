package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import net.minecraft.world.phys.Vec3;

/** Eats a golden apple when health is low, backing away if there is room. */
final class Eating {
	/** Deciding anew every tick would make even a small chance a certainty. */
	private static final int RECONSIDER_TICKS = 60;

	private final ApexBot bot;
	private boolean active;
	private boolean backAway;
	private long doneAt;
	/** When the last apple allows another. */
	private long readyAt;
	/** The same, or later if the bot has decided to wait. */
	private long nextAt;

	Eating(final ApexBot bot) {
		this.bot = bot;
	}

	boolean isActive() {
		return this.active;
	}

	void stop() {
		this.active = false;
	}

	/** Whether the bot would eat if nothing more urgent came up. */
	boolean isWanted() {
		return this.isWanted(this.bot.tuning().eatHp);
	}

	private boolean isWanted(final double belowHealth) {
		return this.bot.rule(Gamerule.EATING) && this.bot.health() < belowHealth && this.bot.has(Hotbar.APPLE, BotItems.APPLE);
	}

	/** @return true while eating */
	boolean tick() {
		return this.tick(this.bot.tuning().eatHp, false);
	}

	/**
	 * @param belowHealth when to eat, if not at the usual health
	 * @param certain do not leave it to chance
	 * @return true while eating
	 */
	boolean tick(final double belowHealth, final boolean certain) {
		long now = this.bot.now();
		if (this.active && (now >= this.doneAt || !this.bot.has(Hotbar.APPLE, BotItems.APPLE))) {
			this.active = false;
			this.readyAt = now + Math.max(this.bot.tuning().eatCd, this.bot.tuning().swordCd + 12);
			this.nextAt = this.readyAt;
		}

		if (!this.active) {
			if (now < (certain ? this.readyAt : this.nextAt) || !this.isWanted(belowHealth)) {
				return false;
			}

			if (!certain && this.bot.random().nextDouble() >= this.bot.tuning().eatChance) {
				this.nextAt = now + RECONSIDER_TICKS;
				return false;
			}

			this.active = true;
			this.doneAt = now + this.bot.tuning().eatTime;
			this.bot.controls().selectSlot(Hotbar.APPLE);
		}

		if (!this.bot.holdUseMainHand()) {
			// Only now does it really begin
			this.doneAt = now + this.bot.tuning().eatTime;
		}

		Vec3 back = Vec3.directionFromRotation(0.0F, this.bot.player().getYRot()).reverse();
		this.backAway = this.bot.isFighting() && this.bot.terrain().isSafe(this.bot.position(), back.x, back.z, 1.2, this.bot.tuning().maxDrop);
		this.bot.press(this.backAway ? -1 : 0, 0, false, false);
		return true;
	}

	void describe(final BotReport report) {
		report.topic("Eating").add(this.active ? "yes" : "no").addIf(this.active && this.backAway, "backing away");
		if (this.active) {
			report.until("busy", this.doneAt);
		} else {
			report.ready("next apple", this.nextAt);
		}
	}
}
