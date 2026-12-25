package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Holds the shield up against someone diving or rushing at the bot, such as a mace attack. */
final class Brace {
	/** Faster than this is a teleport. */
	private static final double MAX_SPEED = 5.0;

	private final ApexBot bot;
	private @Nullable LivingEntity threat;
	private long until;

	Brace(final ApexBot bot) {
		this.bot = bot;
	}

	/** @return true while bracing */
	boolean tick() {
		boolean onHotbar = this.bot.has(Hotbar.TOTEM, BotItems.SHIELD) && !this.bot.has(Hotbar.OFFHAND, BotItems.SHIELD);
		if (!this.bot.isFighting() || !this.bot.rule(Gamerule.SHIELDING) || !onHotbar && !this.bot.has(Hotbar.OFFHAND, BotItems.SHIELD)) {
			return false;
		}

		for (LivingEntity target : this.bot.closestTargets()) {
			if (this.isIncoming(target)) {
				this.threat = target;
				this.until = this.bot.now() + this.bot.tuning().braceHold;
			}
		}

		if (this.bot.now() >= this.until || this.threat == null || !this.threat.isAlive()) {
			return false;
		}

		// A shield only covers the front, so keep facing the attacker
		this.bot.lookAt(this.threat.position().add(0.0, 1.2, 0.0));
		this.bot.controls().selectSlot(onHotbar ? Hotbar.TOTEM : Hotbar.SWORD);
		this.bot.holdUse();
		return true;
	}

	private boolean isIncoming(final LivingEntity target) {
		Tuning tuning = this.bot.tuning();
		Vec3 velocity = target.getKnownMovement();
		double speed = velocity.length();
		if (speed < Math.min(tuning.braceSpeed, 0.4) || speed > MAX_SPEED) {
			return false;
		}

		Vec3 toBot = this.bot.position().subtract(target.position());
		// Falling onto the bot from above
		if (velocity.y <= -0.4 && -toBot.y > 1.5 && toBot.horizontalDistance() <= tuning.braceMiss && toBot.y / velocity.y <= tuning.braceLead) {
			return true;
		}

		// Flying or lunging straight at it
		double distance = Math.max(toBot.length(), 0.001);
		double closing = velocity.dot(toBot) / distance;
		if (closing < tuning.braceSpeed || distance / closing > tuning.braceLead) {
			return false;
		}

		double along = distance * closing / speed;
		return Math.sqrt(Math.max(0.0, distance * distance - along * along)) <= tuning.braceMiss;
	}

	void describe(final BotReport report) {
		if (this.threat != null && this.bot.now() < this.until) {
			report.topic("Bracing").add("against", this.threat.getName().getString()).until("holding", this.until);
		}
	}
}
