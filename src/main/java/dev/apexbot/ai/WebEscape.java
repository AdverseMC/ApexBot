package dev.apexbot.ai;

import dev.apexbot.config.Tuning;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Gets the bot out of cobwebs: steps out of those at its side that are too high for water on top, washes others away with a water bucket and takes the water
 * back, or throws a pearl. If one way does not work, the next try uses another. Every step has a time limit, so a bot can never get stuck in here.
 */
final class WebEscape {
	private enum Way {
		/** Only brushing against a web beside the bot: away from it. */
		STEP,
		/** Water straight down, onto the web the bot's head is in. */
		DOWN,
		/** Water next to the web around the head. */
		SIDE,
		/** Water on top of a web at the feet, even if the bot only touches a corner of it. */
		TOP,
		PEARL
	}

	private enum Step {
		WALK, POUR, WAIT, SCOOP, FINISH, FLY
	}

	/** Longest time for one step away from a web. Moving through it is slow. */
	private static final int STEP_TIME = 15;

	private final ApexBot bot;
	private final Footwork footwork;
	private final WaterPickup waterPickup;
	private Pearls pearls;
	private @Nullable Way way;
	private Step step = Step.POUR;
	private @Nullable Vec3 aim;
	private BlockPos web = BlockPos.ZERO;
	private long startedAt;
	private long stepAt;
	private long nextAt;
	private int failures;
	private boolean washedAway;

	WebEscape(final ApexBot bot, final Footwork footwork, final WaterPickup waterPickup) {
		this.bot = bot;
		this.footwork = footwork;
		this.waterPickup = waterPickup;
	}

	void setPearls(final Pearls pearls) {
		this.pearls = pearls;
	}

	void reset() {
		this.way = null;
	}

	boolean isActive() {
		return this.way != null;
	}

	/** The webs around the bot are its own. */
	void pauseUntil(final long time) {
		this.nextAt = Math.max(this.nextAt, time);
	}

	/** @return true while escaping */
	boolean tick() {
		if (this.way == null) {
			return this.bot.now() >= this.nextAt && this.start();
		}

		Tuning tuning = this.bot.tuning();
		long now = this.bot.now();
		if (now - this.startedAt > tuning.webMaxTime || now - this.stepAt > tuning.webStageTime) {
			this.finish(false);
			return true;
		}

		switch (this.step) {
			case WALK -> {
				List<BlockPos> webs = Webs.touching(this.bot.terrain(), this.bot.player());
				Vec3 out = this.stepOut(webs);
				if (webs.isEmpty() || out == null || now - this.stepAt > STEP_TIME) {
					this.finish(webs.isEmpty());
				} else {
					// Turning around for one step, and back again, would look like spinning
					LivingEntity threat = this.bot.target();
					if (threat != null) {
						this.bot.lookAt(threat.position().add(0.0, 0.9, 0.0));
					}

					this.footwork.walk(out, false);
				}
			}
			case POUR -> {
				// It must really be a full bucket, or this would only scoop
				if (!this.bot.fetch(Hotbar.WATER, BotItems.WATER)) {
					this.finish(false);
				} else {
					this.lookAtWeb();
					this.bot.useSlot(Hotbar.WATER);
					this.go(Step.WAIT);
				}
			}
			case WAIT -> {
				this.lookAtWeb();
				int wait = switch (this.way) {
					case SIDE -> tuning.webSideWait;
					case DOWN -> tuning.webDownWait;
					default -> tuning.webTopWait;
				};
				// Beside the bot, only the one it has poured on matters. It can step out of the others
				this.washedAway = this.way == Way.TOP ? !this.bot.terrain().isWeb(this.web.getX(), this.web.getY(), this.web.getZ())
					: !Webs.isInside(Webs.touching(this.bot.terrain(), this.bot.player()), this.bot.player());
				if (this.washedAway || now - this.stepAt >= wait) {
					this.go(Step.SCOOP);
				}
			}
			case SCOOP -> {
				BlockPos source = this.nearestSource();
				if (source != null && this.bot.has(Hotbar.WATER, BotItems.BUCKET)) {
					this.bot.lookAt(Vec3.atCenterOf(source));
					this.bot.useSlot(Hotbar.WATER);
				}

				this.go(Step.FINISH);
			}
			case FINISH -> this.finish(this.washedAway);
			case FLY -> {
				if (Webs.highest(this.bot.terrain(), this.bot.player()) == null) {
					this.finish(true);
				} else if (now - this.stepAt >= 16L) {
					this.finish(false);
				}
			}
		}

		return true;
	}

	private void go(final Step next) {
		this.step = next;
		this.stepAt = this.bot.now();
	}

	private @Nullable BlockPos nearestSource() {
		return Webs.nearest(Webs.waterSources(this.bot.terrain(), this.bot.player().blockPosition()), this.bot.player().getEyePosition());
	}

	private void lookAtWeb() {
		if (this.aim == null) {
			this.bot.lookDown();
		} else {
			this.bot.lookAt(this.aim);
		}
	}

	private boolean start() {
		BlockPos highest = Webs.highest(this.bot.terrain(), this.bot.player());
		if (highest == null) {
			this.failures = 0;
			return false;
		}

		this.washedAway = false;
		this.startedAt = this.bot.now();
		this.web = highest;
		boolean water = this.bot.find(BotItems.WATER) >= 0
			&& !this.bot.player().level().environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, this.web);
		boolean covered = Webs.aboveFeet(this.bot.terrain(), this.bot.player());
		Vec3 top = covered ? null : this.topOfWeb();
		// Water on top is better, and stepping out only the second try then
		if (this.failures == (water && top != null ? 1 : 0) && this.stepOut(Webs.touching(this.bot.terrain(), this.bot.player())) != null) {
			this.way = Way.STEP;
			this.go(Step.WALK);
			return true;
		}

		List<Way> ways = new ArrayList<>();
		Vec3 side = covered ? this.besideWeb() : null;
		if (water && top != null) {
			ways.add(Way.TOP);
		}

		if (water && this.canPourDown()) {
			ways.add(Way.DOWN);
		}

		if (water && side != null) {
			ways.add(Way.SIDE);
		}

		Vec3 pearlAim = this.pearls.canThrow() ? this.pearlAim() : null;
		if (pearlAim != null) {
			ways.add(Way.PEARL);
		}

		if (ways.isEmpty()) {
			this.nextAt = this.bot.now() + 10L;
			return false;
		}

		this.way = ways.get(this.failures % ways.size());
		this.aim = this.way == Way.TOP ? top : this.way == Way.SIDE ? side : null;
		if (this.way == Way.TOP) {
			this.web = BlockPos.containing(top);
		}

		if (this.way == Way.PEARL) {
			this.pearls.throwAt(pearlAim);
			this.go(Step.FLY);
		} else {
			this.go(Step.POUR);
		}

		return true;
	}

	/** The one way out of an escape. */
	private void finish(final boolean worked) {
		boolean poured = this.way != Way.PEARL && this.way != Way.STEP;
		this.way = null;
		this.failures = worked ? 0 : this.failures + 1;
		Tuning tuning = this.bot.tuning();
		this.nextAt = this.bot.now() + (poured ? Math.max(tuning.webCd, tuning.waterRefillDelay) : 1L);
		if (poured) {
			BlockPos left = Webs.nearest(Webs.waterSources(this.bot.terrain(), this.web), this.bot.position());
			if (left != null) {
				this.waterPickup.start(left);
			}
		}
	}

	/** The direction away from webs beside the bot. Null if it is inside of one, between two, or cannot go there. */
	private @Nullable Vec3 stepOut(final List<BlockPos> webs) {
		if (Webs.isInside(webs, this.bot.player())) {
			return null;
		}

		Vec3 pos = this.bot.position();
		Vec3 out = Vec3.ZERO;
		for (BlockPos web : webs) {
			double x = Mth.floor(pos.x) - web.getX();
			double z = Mth.floor(pos.z) - web.getZ();
			out = out.add(x, 0.0, z);
		}

		if (out.lengthSqr() < 0.01) {
			return null;
		}

		out = out.normalize();
		return this.bot.terrain().isSafe(pos, out.x, out.z, 0.6, this.bot.tuning().maxDrop) ? out : null;
	}

	/** If the bot's head is in a web, the water goes above that. */
	private boolean canPourDown() {
		Vec3 eye = this.bot.player().getEyePosition();
		int x = Mth.floor(eye.x);
		int y = Mth.floor(eye.y);
		int z = Mth.floor(eye.z);
		return !this.bot.terrain().isWeb(x, y, z) || !this.bot.terrain().isWeb(x, y + 1, z) && !this.bot.terrain().isSolid(x, y + 1, z);
	}

	/** The top of a web at the bot's feet that it can pour onto. */
	private @Nullable Vec3 topOfWeb() {
		for (BlockPos cell : Webs.at(this.bot.terrain(), this.bot.player(), this.bot.player().getY() + 0.1)) {
			Vec3 point = new Vec3(cell.getX() + 0.5, cell.getY() + 0.98, cell.getZ() + 0.5);
			if (!this.bot.terrain().isSolid(point.x, cell.getY() + 1, point.z)
				&& !this.bot.terrain().isWeb(cell.getX(), cell.getY() + 1, cell.getZ())
				&& Webs.canPourAt(this.bot, cell, point)) {
				return point;
			}
		}

		return null;
	}

	/** Where to look so that the water lands beside the web around the bot's head: the opposite way from a free cell. */
	private @Nullable Vec3 besideWeb() {
		Vec3 eye = this.bot.player().getEyePosition();
		List<BlockPos> webs = Webs.at(this.bot.terrain(), this.bot.player(), eye.y);
		if (!webs.isEmpty()) {
			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos behind = webs.getFirst().relative(direction.getOpposite());
				if (this.bot.terrain().state(behind.getX(), behind.getY(), behind.getZ()).isAir()) {
					return eye.add(direction.getStepX() * 5.0, 0.0, direction.getStepZ() * 5.0);
				}
			}
		}

		return null;
	}

	/** Away from the enemy if possible, never at the bot's own feet. Null if walled in. */
	private @Nullable Vec3 pearlAim() {
		LivingEntity threat = this.bot.target();
		Vec3 away = threat != null ? this.bot.awayFrom(threat) : new Vec3(1.0, 0.0, 0.0);
		Vec3 eye = this.bot.player().getEyePosition();
		for (int angle : new int[]{0, 45, -45, 90, -90, 135, -135, 180}) {
			Vec3 aim = eye.add(away.yRot(angle * Mth.DEG_TO_RAD).scale(10.0)).add(0.0, 10.0 * this.bot.tuning().retreatUp, 0.0);
			if (this.bot.terrain().isClear(eye, aim, 12)) {
				return aim;
			}
		}

		return null;
	}

	void describe(final BotReport report) {
		report.topic("Web escape");
		if (this.way == null) {
			report.ready("next", this.nextAt);
		} else {
			report.add("way", this.way).add("step", this.step).since("started", this.startedAt);
		}

		report.addIf(this.failures > 0, this.failures + " failed");
	}
}
