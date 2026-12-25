package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Getting away without a pearl: puts cobwebs between itself and the enemy, then runs. */
final class WebDrop {
	private static final int[] ANGLES = {0, 45, -45};

	private final ApexBot bot;
	private final Pearls pearls;
	private int placed = -1;
	private long runUntil;
	private long waitUntil;
	private long nextAt;

	WebDrop(final ApexBot bot, final Pearls pearls) {
		this.bot = bot;
		this.pearls = pearls;
	}

	void reset() {
		this.placed = -1;
	}

	boolean isActive() {
		return this.placed >= 0;
	}

	boolean isPossible() {
		return this.bot.rule(Gamerule.WEB_BUBBLE)
			&& this.bot.now() >= this.nextAt
			&& !(this.bot.rule(Gamerule.PEARLING) && this.pearls.hasPearl())
			&& this.bot.fetch(Hotbar.COBWEB, BotItems.COBWEB);
	}

	/** @param runTicks how long to run afterwards */
	void start(final int runTicks) {
		this.placed = 0;
		this.waitUntil = this.bot.now() + 1L;
		this.runUntil = this.bot.now() + 1L + ANGLES.length * 2L + runTicks;
		this.nextAt = this.bot.now() + this.bot.tuning().webDropCd;
	}

	/** @return true while placing or running */
	boolean tick() {
		if (!this.isActive()) {
			return false;
		}

		LivingEntity threat = this.bot.target();
		if (threat == null || this.bot.health() <= this.bot.tuning().totemHp || this.bot.now() >= this.runUntil) {
			this.reset();
			return false;
		}

		if (this.placed < ANGLES.length && this.bot.fetch(Hotbar.COBWEB, BotItems.COBWEB)) {
			if (this.bot.now() >= this.waitUntil) {
				this.place(threat, ANGLES[this.placed++]);
				this.waitUntil = this.bot.now() + 2L;
			}
		} else {
			this.placed = ANGLES.length;
			this.bot.runFrom(threat);
		}

		return true;
	}

	private void place(final LivingEntity threat, final int angle) {
		Vec3 pos = this.bot.position();
		Vec3 spot = pos.add(this.bot.awayFrom(threat).reverse().yRot(angle * (float)(Math.PI / 180.0)).scale(this.bot.tuning().webDropDist));
		int y = Mth.floor(pos.y + 0.01);
		for (int i = 0; i < 2 && !this.bot.terrain().isSolid(spot.x, y - 1, spot.z); i++) {
			y--;
		}

		this.bot.lookAt(new Vec3(Mth.floor(spot.x) + 0.5, y, Mth.floor(spot.z) + 0.5));
		this.bot.useSlot(Hotbar.COBWEB);
	}

	void describe(final BotReport report) {
		report.topic("Web drop");
		if (this.isActive()) {
			report.add("placed", this.placed).until("running", this.runUntil);
		} else {
			report.ready("next", this.nextAt);
		}
	}
}
