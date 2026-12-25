package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Opens up a target that hides in cobwebs from head to toe: pours water at its feet, waits for the webs to wash away,
 * and takes the water back. A target with only one web is not worth it.
 */
final class WebBreak {
	private enum Step {
		POUR, WAIT, SCOOP
	}

	private final ApexBot bot;
	private final WebEscape webEscape;
	private final WaterPickup waterPickup;
	private @Nullable LivingEntity target;
	private Step step = Step.POUR;
	private long stepAt;
	private long nextAt;
	private long aimLowUntil;
	private int tries;
	private BlockPos cell = BlockPos.ZERO;
	private List<BlockPos> sourcesBefore = List.of();
	private @Nullable BlockPos source;

	WebBreak(final ApexBot bot, final WebEscape webEscape, final WaterPickup waterPickup) {
		this.bot = bot;
		this.webEscape = webEscape;
		this.waterPickup = waterPickup;
	}

	void reset() {
		this.target = null;
	}

	boolean isActive() {
		return this.target != null;
	}

	/** The feet are what is open now. */
	boolean shouldAimLow() {
		return this.bot.now() < this.aimLowUntil;
	}

	/** @return true while breaking the webs of the target */
	boolean tick(final LivingEntity current) {
		long now = this.bot.now();
		if (this.target == null) {
			if (now < this.nextAt
				|| !this.bot.rule(Gamerule.WEB_BREAK)
				|| !this.bot.targetWithin(this.bot.tuning().webWaterReach + 1.0)
				|| !this.bot.has(Hotbar.WATER, BotItems.WATER)
				|| this.findSpot(current) == null) {
				return false;
			}

			this.target = current;
			this.tries = 0;
			this.go(Step.POUR);
		}

		switch (this.step) {
			case POUR -> this.pour(current);
			case WAIT -> this.await(current);
			case SCOOP -> this.scoop();
		}

		return true;
	}

	/** Where to pour: the ground under the web at the target's feet. */
	private @Nullable Vec3 findSpot(final LivingEntity current) {
		BlockPos feet = Webs.atFeet(this.bot.terrain(), current);
		if (feet == null || !Webs.aboveFeet(this.bot.terrain(), current)) {
			return null;
		}

		boolean floor = this.bot.terrain().isSolid(feet.getX(), feet.getY() - 1, feet.getZ());
		Vec3 point = new Vec3(feet.getX() + 0.5, feet.getY() + (floor ? -0.05 : 0.5), feet.getZ() + 0.5);
		this.cell = feet;
		return Webs.canPourAt(this.bot, feet, point) ? point : null;
	}

	private void pour(final LivingEntity current) {
		Vec3 point = current == this.target ? this.findSpot(current) : null;
		if (point == null || !this.bot.has(Hotbar.WATER, BotItems.WATER)) {
			this.finish();
			return;
		}

		this.sourcesBefore = Webs.waterSources(this.bot.terrain(), this.cell);
		this.source = null;
		this.tries++;
		this.bot.lookAt(point);
		this.bot.useSlot(Hotbar.WATER);
		this.go(Step.WAIT);
	}

	private void await(final LivingEntity current) {
		Tuning tuning = this.bot.tuning();
		long waited = this.bot.now() - this.stepAt;
		if (waited < 2L) {
			return;
		}

		if (this.bot.has(Hotbar.WATER, BotItems.WATER)) {
			// Nothing was poured
			if (this.tries >= tuning.webWaterTries) {
				this.finish();
				this.nextAt = this.bot.now() + tuning.webDropCd;
			} else {
				this.go(Step.POUR);
			}

			return;
		}

		if (this.source == null) {
			List<BlockPos> now = Webs.waterSources(this.bot.terrain(), this.cell);
			now.removeAll(this.sourcesBefore);
			this.source = now.isEmpty() ? null : now.getFirst();
		}

		// Water needs 5 ticks per block to flow into the webs
		if (waited >= 30L || waited >= 7L && Webs.atFeet(this.bot.terrain(), current) == null) {
			this.go(Step.SCOOP);
		}
	}

	private void scoop() {
		if (this.source == null || !this.bot.terrain().isWaterSource(this.source) || !this.bot.has(Hotbar.WATER, BotItems.BUCKET)) {
			this.finish();
			return;
		}

		Vec3 centre = Vec3.atCenterOf(this.source);
		long tried = this.bot.now() - this.stepAt;
		if (tried > 12L || this.bot.player().getEyePosition().distanceTo(centre) > 4.5) {
			// Missed, or knocked too far away
			this.waterPickup.start(this.source);
			this.finish();
			return;
		}

		this.bot.lookAt(centre);
		if (tried % 4L == 1L) {
			this.bot.useSlot(Hotbar.WATER);
		}
	}

	private void go(final Step next) {
		this.step = next;
		this.stepAt = this.bot.now();
	}

	private void finish() {
		this.target = null;
		this.aimLowUntil = this.bot.now() + this.bot.tuning().webFeetTime;
		this.nextAt = Math.max(this.nextAt, this.bot.now() + 20L);
		this.webEscape.pauseUntil(this.bot.now() + 20L);
	}

	void describe(final BotReport report) {
		report.topic("Web break");
		if (this.target == null) {
			report.ready("next", this.nextAt);
		} else {
			report.add("step", this.step).add("try", this.tries);
		}

		report.until("aiming low", this.aimLowUntil);
	}
}
