package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import net.minecraft.world.entity.LivingEntity;

/**
 * Getting away to heal, in stages: below {@code runHp} the bot runs, below {@code bubbleHp} it hides in a {@link WebBubble}, and below {@code retreatHp} it throws a pearl.
 * Afterwards it eats until it feels better, but not forever. Backing off to eat at higher health is all {@link Eating}.
 */
final class Retreat {
	/** From here on, nobody hits it while it eats. */
	private static final double SAFE_DISTANCE = 9.0;
	private static final int LONGEST_RUN = 50;
	/** Eats for this long after it got away. */
	private static final int HEALING = 160;
	/** Closer than this, there is no point in going on. */
	private static final double CAUGHT = 4.0;
	/** Nobody needs a bubble if there is nobody near. */
	private static final double BUBBLE_DISTANCE = 6.0;

	private final ApexBot bot;
	private final Pearls pearls;
	private final Eating eating;
	private final WebBubble bubble;
	private final WebEscape webEscape;
	private final WebDrop webDrop;
	/** Its pearl is in the air. */
	private boolean leaving;
	private long runUntil;
	private long healUntil;
	private long nextRunAt;

	Retreat(final ApexBot bot, final Pearls pearls, final Eating eating, final WebBubble bubble, final WebEscape webEscape, final WebDrop webDrop) {
		this.bot = bot;
		this.pearls = pearls;
		this.eating = eating;
		this.bubble = bubble;
		this.webEscape = webEscape;
		this.webDrop = webDrop;
	}

	void reset() {
		this.leaving = false;
		this.runUntil = 0L;
		this.healUntil = 0L;
		this.bubble.reset();
		this.eating.standStill(false);
	}

	/** Its place, or what it holds, must not change. */
	boolean isActive() {
		return this.bubble.isActive() || this.leaving || this.bot.now() < this.runUntil;
	}

	boolean isPlacing() {
		return this.bubble.isPlacing();
	}

	/** Its cobwebs are there for a reason. Comes before {@link WebEscape}. */
	void keepWebs() {
		if (this.bubble.isActive()) {
			this.webEscape.pauseUntil(this.bot.now() + 2L);
		}
	}

	/** The last way out. The totem is in the offhand by then. @return true if it has thrown one */
	boolean throwPearl(final LivingEntity target) {
		if (!this.pearls.wantsRetreat()) {
			return false;
		}

		this.reset();
		this.eating.stop();
		// Whoever is about to be somewhere else does not have to wash away a bubble
		this.webEscape.pauseUntil(this.bot.now() + 40L);
		this.pearls.retreatFrom(target, this.bot.tuning().retreatDist);
		this.healUntil = this.bot.now() + HEALING;
		this.leaving = true;
		return true;
	}

	/** @return true while the bot is running, hiding or healing */
	boolean tick(final LivingEntity target) {
		Tuning tuning = this.bot.tuning();
		double hp = this.bot.health();
		long now = this.bot.now();
		this.leaving &= this.pearls.isInFlight();
		if (this.leaving) {
			// Nothing here is worth beginning any more
			this.bot.runFrom(target);
			return true;
		}

		boolean wantsBubble = !this.bubble.isActive() && hp < tuning.bubbleHp && this.bot.targetWithin(BUBBLE_DISTANCE) && this.bubble.isPossible();
		if (wantsBubble && this.bubble.start()) {
			this.eating.stop();
			this.runUntil = 0L;
		}

		if (this.bubble.isActive()) {
			return this.hide(target);
		}

		if (!this.canHeal()) {
			this.runUntil = 0L;
			this.healUntil = 0L;
			return false;
		}

		// In the middle of a jump, it does not run away from its bubble
		boolean isLanding = wantsBubble && !this.bot.player().onGround();
		if (hp < tuning.runHp && !isLanding && now >= this.nextRunAt && !this.eating.isAlmostDone() && this.bot.targetWithin(tuning.retreatEnemyDist)
			&& Webs.highest(this.bot.terrain(), this.bot.player()) == null && this.bot.wayOut(target, 2.0) != null) {
			this.eating.stop();
			this.nextRunAt = now + tuning.retreatCd;
			this.healUntil = now + LONGEST_RUN + HEALING;
			if (this.bot.player().onGround() && this.webDrop.isPossible()) {
				// That includes the running
				this.webDrop.start(tuning.webRunTime);
				return true;
			}

			this.runUntil = now + LONGEST_RUN;
		}

		if (now < this.runUntil) {
			if (this.bot.targetWithin(SAFE_DISTANCE)) {
				this.bot.runFrom(target);
				return true;
			}

			this.runUntil = 0L;
		}

		return now < this.healUntil && this.heal(target);
	}

	private boolean canHeal() {
		return this.bot.rule(Gamerule.EATING) && this.bot.health() < this.bot.tuning().eatHp && this.bot.find(BotItems.APPLE) >= 0;
	}

	/** @return true while it stays in the bubble */
	private boolean hide(final LivingEntity target) {
		if (this.bubble.tick()) {
			this.eating.stop();
			return true;
		}

		if (!this.bubble.isActive() || !this.canHeal()) {
			// Out of there, with water if it has some
			this.bubble.reset();
			this.eating.standStill(false);
			return false;
		}

		this.eating.standStill(true);
		if (!this.eat()) {
			this.bubble.stay(target);
		}

		return true;
	}

	private boolean heal(final LivingEntity target) {
		if (this.bot.targetWithin(CAUGHT) && !this.eating.isActive()) {
			this.healUntil = 0L;
			return false;
		}

		if (this.eat()) {
			return true;
		}

		if (this.bot.targetWithin(SAFE_DISTANCE)) {
			this.bot.runFrom(target);
		} else {
			this.bot.lookAt(target.position().add(0.0, 0.9, 0.0));
		}

		return true;
	}

	private boolean eat() {
		this.bot.fetch(Hotbar.APPLE, BotItems.APPLE);
		return this.eating.tick(this.bot.tuning().eatHp, true);
	}

	void describe(final BotReport report) {
		report.topic("Retreat").ready("next run", this.nextRunAt).until("running", this.runUntil).until("healing", this.healUntil);
		this.bubble.describe(report);
	}
}