package dev.apexbot.ai;

import dev.apexbot.ai.nav.JumpBody.Abilities;
import dev.apexbot.ai.nav.JumpPlanner;
import dev.apexbot.ai.nav.JumpPlanner.Move;
import dev.apexbot.ai.nav.JumpPlanner.Push;
import dev.apexbot.ai.nav.JumpTable;
import dev.apexbot.ai.nav.Navigator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Makes the jumps on the way that the {@link Navigator} has found. Each tick, {@link JumpPlanner} says what to do; this presses the
 * keys for it: takes a run-up, jumps, steers in the air, and comes to a stop.
 */
final class Parkour {
	private enum Step {
		NONE, RUN_UP, FLYING, LANDING
	}

	/** If it has not jumped after this many ticks, something is different from what was planned. */
	private static final int TIME_FOR_RUN_UP = 120;
	private static final int TIME_FOR_LANDING = 10;
	/** The furthest from the middle of a block that a player can stand is 0.8. */
	private static final double ON_BLOCK = 0.8;
	/**
	 * How far back from the middle the bot goes for its run-up, one after the other until it works. A few centimeters can decide
	 * whether the last step ends at the edge. Beyond 0.8, it would fall off behind.
	 */
	private static final double[] RUN_UPS = {0.65, 0.3, 0.6, 0.4, 0.68, 0.2};
	private static final double CLOSE = 0.08;
	private static final double STOPPED = 0.1;

	private final ApexBot bot;
	private final Footwork footwork;
	private Step step = Step.NONE;
	private boolean ticked;
	private long since;
	private Navigator.@Nullable Jump jump;
	private JumpPlanner.@Nullable Shape shape;
	private int tries;
	/** On its last steps towards the edge, too fast to stop. */
	private boolean running;

	Parkour(final ApexBot bot, final Footwork footwork) {
		this.bot = bot;
		this.footwork = footwork;
	}

	/** Off the ground, or about to be. Doing something else now would mean falling down. */
	boolean isCommitted() {
		return this.running || this.step == Step.FLYING || this.step == Step.LANDING;
	}

	/** Call this at the end of each tick: if something more important has taken over, this stops. */
	void endTick() {
		if (!this.ticked) {
			this.reset();
		}

		this.ticked = false;
	}

	void reset() {
		this.step = Step.NONE;
		this.jump = null;
		this.running = false;
	}

	/** @return true while jumping */
	boolean tick() {
		if (this.step == Step.NONE && !this.start()) {
			return false;
		}

		this.ticked = true;
		switch (this.step) {
			case RUN_UP -> this.runUp();
			case FLYING -> this.fly();
			default -> this.land();
		}

		return this.step != Step.NONE;
	}

	private boolean start() {
		Navigator navigator = this.bot.navigator();
		Navigator.Jump next = navigator.isUpToDate(this.bot.now()) ? navigator.jump() : null;
		if (next == null || !this.bot.player().onGround() || !this.isOn(next.from())) {
			return false;
		}

		// The world may have changed since the way was planned
		JumpTable.Jump possible = JumpTable.find(this.bot.terrain(), next.from(), next.to());
		if (possible == null) {
			navigator.avoid(next, this.bot.now());
			return false;
		}

		this.tries = 0;
		this.jump = next;
		this.shape = possible.shape();
		this.goTo(Step.RUN_UP);
		return true;
	}

	private void goTo(final Step next) {
		this.step = next;
		this.since = this.bot.now();
	}

	private void fail() {
		this.bot.navigator().avoid(this.jump, this.bot.now());
		this.reset();
	}

	private boolean isOn(final long cell) {
		Vec3 off = this.bot.position().subtract(Navigator.bottomCenter(cell));
		return Math.abs(off.x) < ON_BLOCK && Math.abs(off.z) < ON_BLOCK && Math.abs(off.y) < 0.2;
	}

	private JumpPlanner planner() {
		ServerPlayer player = this.bot.player();
		double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED) / (player.isSprinting() ? 1.3 : 1.0);
		Abilities abilities = new Abilities(
			speed,
			player.getAttributeValue(Attributes.SNEAKING_SPEED),
			player.getAttributeValue(Attributes.JUMP_STRENGTH) + player.getJumpBoostPower(),
			player.getAttributeValue(Attributes.GRAVITY),
			player.hasEffect(MobEffects.SLOW_FALLING),
			player.getFoodData().getFoodLevel() > 6 && !player.hasEffect(MobEffects.BLINDNESS)
		);
		return new JumpPlanner(abilities, this.bot.terrain(), Navigator.bottomCenter(this.jump.from()), this.shape);
	}

	// ---- The jump ----

	private void runUp() {
		Vec3 pos = this.bot.position();
		Vec3 from = Navigator.bottomCenter(this.jump.from());
		Vec3 way = Navigator.bottomCenter(this.jump.to()).subtract(from).multiply(1.0, 0.0, 1.0);
		Vec3 start = from.subtract(way.scale(RUN_UPS[this.tries] / Math.max(Math.abs(way.x), Math.abs(way.z))));
		Vec3 toStart = start.subtract(pos).multiply(1.0, 0.0, 1.0);
		// Something may have pushed it away
		if (!this.bot.player().onGround() || toStart.horizontalDistance() > 4.0 || Math.abs(pos.y - from.y) > 0.5) {
			this.reset();
			return;
		}

		JumpPlanner planner = this.planner();
		Move move = planner.onGround(pos, this.bot.body().velocity(), this.bot.player().isShiftKeyDown());
		this.running = move == Move.RUN;
		if (move == Move.BACK_UP) {
			if (toStart.horizontalDistance() < CLOSE) {
				this.tries++;
			}

			if (this.bot.now() - this.since > TIME_FOR_RUN_UP || this.tries >= RUN_UPS.length) {
				this.fail();
				return;
			}

			this.face(planner.run(pos, false));
			Vec3 next = pos.add(toStart.normalize().scale(Math.min(0.4, toStart.horizontalDistance())));
			if (this.bot.terrain().isSupported(next.x, next.y, next.z)) {
				this.footwork.walk(toStart, false);
			} else {
				this.footwork.sneak(toStart);
			}

			return;
		}

		this.face(planner.run(pos, move == Move.JUMP));
		this.bot.leap();
		this.bot.press(1, 0, move == Move.JUMP, true);
		if (move == Move.JUMP) {
			this.goTo(Step.FLYING);
		}
	}

	private void fly() {
		Vec3 pos = this.bot.position();
		if (this.bot.player().onGround() && this.bot.now() - this.since > 1L) {
			if (this.isOn(this.jump.to())) {
				this.goTo(Step.LANDING);
				this.land();
			} else {
				this.fail();
			}

			return;
		}

		Vec3 velocity = this.bot.body().velocity();
		if (velocity.y < 0.0 && pos.y < BlockPos.getY(this.jump.to()) - 0.1) {
			this.fail();
			return;
		}

		Push push = this.planner().inAir(pos, velocity);
		this.face(push);
		this.bot.press(push.forward(), 0, false, push.forward() > 0);
	}

	/** Holding sneak keeps a player from sliding off the other side. */
	private void land() {
		Vec3 velocity = this.bot.body().velocity();
		if (!this.bot.player().onGround() || velocity.horizontalDistance() < STOPPED || this.bot.now() - this.since > TIME_FOR_LANDING) {
			this.reset();
			return;
		}

		Vec3 ahead = this.bot.position().add(velocity.normalize().scale(0.6));
		if (this.bot.terrain().isSupported(ahead.x, this.bot.position().y, ahead.z)) {
			// Enough room, so keep going
			this.reset();
			return;
		}

		this.footwork.sneak(velocity.reverse());
	}

	private void face(final Push push) {
		this.bot.lookAt(this.bot.player().getEyePosition().add(8.0 * push.x(), 0.0, 8.0 * push.z()));
	}

	void describe(final BotReport report) {
		if (this.step != Step.NONE) {
			report.topic("Jumping").add("step", this.step).add("to", BlockPos.of(this.jump.to()).toShortString());
		}
	}
}
