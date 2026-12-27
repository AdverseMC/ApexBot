package dev.apexbot.ai;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Saves a bot from a deep fall: a wind charge at the ground, just before it gets there. */
final class SoftLanding {
	private static final double MIN_SPEED = 0.6;
	private static final double MIN_FALL = 5.0;

	private final ApexBot bot;
	private boolean done;

	SoftLanding(final ApexBot bot) {
		this.bot = bot;
	}

	/** Before the next fall. */
	void reset() {
		this.done = false;
	}

	/** Call this each tick while the bot is falling. */
	void tick() {
		double fallSpeed = -this.bot.player().getKnownMovement().y;
		if (this.done || fallSpeed < MIN_SPEED || this.bot.player().fallDistance <= MIN_FALL || this.bot.player().isFallFlying()) {
			return;
		}

		Vec3 pos = this.bot.position();
		int depth = Math.max(4, Mth.ceil(fallSpeed * 2.5));
		for (int i = 1; i <= depth; i++) {
			if (this.bot.terrain().isSolid(pos.x, pos.y - i, pos.z)) {
				if (this.bot.fetch(Hotbar.WIND_CHARGE, BotItems.WIND_CHARGE)) {
					this.done = true;
					this.bot.lookDown();
					this.bot.useSlot(Hotbar.WIND_CHARGE);
				}

				return;
			}
		}
	}
}
