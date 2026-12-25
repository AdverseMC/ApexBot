package dev.apexbot.ai;

import dev.apexbot.ai.nav.AirPath;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Flying as in creative mode: to a place, around whatever is in the way, and staying there. */
final class Hover {
	/** Feet this far above the bottom of a cell. Touching the ground would end the flight. */
	static final double HEIGHT = 0.15;

	private static final double INPUT = 0.98;
	/** Up and down with the keys. */
	private static final double CLIMB = 3.0;
	/** How much of the way to go in one tick. More would overshoot. */
	private static final double HASTE = 0.3;
	private static final double RUN_DISTANCE = 3.0;
	/** Closer than this to a corner of the way, head for the next one. */
	private static final double REACHED = 0.4;
	private static final double SPOTS = 0.5;
	/** A block in the way that was not there when the way was planned may have an easy way around it. */
	private static final int FRESH_TICKS = 10;

	private final ApexBot bot;
	private @Nullable Vec3 goal;
	private Deque<BlockPos> path = new ArrayDeque<>();
	private long plannedAt;
	private @Nullable BlockPos obstacle;

	Hover(final ApexBot bot) {
		this.bot = bot;
	}

	/** The middle of a cell, for a flying bot. */
	static Vec3 in(final BlockPos cell) {
		return Vec3.atBottomCenterOf(cell).add(0.0, HEIGHT, 0.0);
	}

	/** The block to break before it goes on, or null. */
	@Nullable BlockPos obstacle() {
		return this.obstacle;
	}

	/**
	 * Flies on towards a cell.
	 *
	 * @param canBreak which blocks it may break if there is no other way. See {@link #obstacle}
	 * @return false if there is no way
	 */
	boolean flyTo(final BlockPos cell, final Predicate<BlockPos> canBreak) {
		this.obstacle = null;
		Vec3 pos = this.bot.position();
		Vec3 target = in(cell);
		if (!target.equals(this.goal)) {
			this.goal = target;
			this.plannedAt = this.bot.now();
			this.path.clear();
			if (!this.isClear(pos, target)) {
				Deque<BlockPos> found = AirPath.find(this.bot.terrain(), this.bot.player().blockPosition(), cell, canBreak);
				if (found == null) {
					this.goal = null;
					return false;
				}

				this.path = found;
			}
		}

		while (!this.path.isEmpty() && pos.distanceToSqr(in(this.path.peekFirst())) < REACHED * REACHED) {
			this.path.removeFirst();
		}

		// Cut corners, one at a time
		if (this.path.size() > 1) {
			BlockPos first = this.path.removeFirst();
			if (!this.isClear(pos, in(this.path.peekFirst()))) {
				this.path.addFirst(first);
			}
		}

		this.obstacle = this.path.isEmpty() ? null : AirPath.obstacle(this.bot.terrain(), this.path.peekFirst());
		if (this.obstacle != null) {
			if (this.bot.now() - this.plannedAt > FRESH_TICKS) {
				this.obstacle = null;
				this.reset();
			}

			this.steer(in(this.bot.player().blockPosition()));
			return true;
		}

		Vec3 next = this.path.isEmpty() ? target : in(this.path.peekFirst());
		if (next.subtract(pos).horizontalDistance() > 1.0) {
			this.bot.lookAt(new Vec3(next.x, this.bot.player().getEyeY(), next.z));
		}

		this.steer(next);
		return true;
	}

	/** Forgets the way. Call this if something has been built since. */
	void reset() {
		this.goal = null;
	}

	/** Whether nothing solid is on the straight line. */
	private boolean isClear(final Vec3 from, final Vec3 to) {
		AABB box = this.bot.player().getBoundingBox().move(this.bot.position().scale(-1.0)).deflate(0.02);
		int spots = Mth.ceil(from.distanceTo(to) / SPOTS);
		for (int i = 1; i <= spots; i++) {
			if (!this.bot.player().level().noBlockCollision(null, box.move(from.lerp(to, (double)i / spots)))) {
				return false;
			}
		}

		return true;
	}

	/** Presses the keys that lead to a point. Call this after turning the view, because keys mean something else in every direction. */
	void steer(final Vec3 target) {
		Vec3 velocity = this.bot.body().velocity();
		Vec3 way = target.subtract(this.bot.position());
		Vec3 wanted = way.scale(HASTE);
		boolean run = way.horizontalDistance() > RUN_DISTANCE;
		double power = this.bot.player().getAbilities().getFlyingSpeed();
		Vec3 facing = Vec3.directionFromRotation(0.0F, this.bot.player().getYRot());
		Vec3 leftwards = Footwork.leftOf(facing);
		int forward = 0;
		int left = 0;
		double best = Double.MAX_VALUE;
		for (int f = -1; f <= 1; f++) {
			for (int l = -1; l <= 1; l++) {
				Vec3 push = facing.scale(f).add(leftwards.scale(l)).normalize().scale(INPUT * power * (run && f > 0 ? 2.0 : 1.0));
				double error = velocity.add(push).subtract(wanted).horizontalDistanceSqr();
				if (error < best) {
					best = error;
					forward = f;
					left = l;
				}
			}
		}

		int up = 0;
		for (int option = -1; option <= 1; option++) {
			up = Math.abs(velocity.y + option * power * CLIMB - way.y) < Math.abs(velocity.y + up * power * CLIMB - way.y) ? option : up;
		}

		this.bot.press(new Input(forward > 0, forward < 0, left > 0, left < 0, up > 0, up < 0, run && forward > 0));
	}

	/** The same without changing the height, but as if sneaking: the keys for up and down together do nothing else in the air. */
	void sneak(final Vec3 target) {
		this.steer(target);
		Input keys = this.bot.keys();
		this.bot.press(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), true, true, false));
	}
}
