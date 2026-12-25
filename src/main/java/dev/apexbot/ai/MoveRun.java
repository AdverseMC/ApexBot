package dev.apexbot.ai;

import dev.apexbot.ai.MovePlan.Beat;
import dev.apexbot.ai.MovePlan.Kind;
import dev.apexbot.ai.MovePlan.Step;
import dev.apexbot.config.Gamerule;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One bot doing a taught move once. It goes through the {@link MovePlan} beat by beat with the same rhythm, but aims at where its own opponent is, comes
 * closer if they are too far away, and waits with a hit until it can land. It checks what came of each step. If one went wrong, it does that part again,
 * or goes on without it, and only stops if nothing of that helps.
 */
final class MoveRun {
	enum Outcome {
		RUNNING, DONE, FAILED
	}

	private enum Result {
		DONE, WAIT, FAILED
	}

	/** Ticks to wait for the moment to do a step, on the ground and in the air. */
	private static final int PATIENCE = 30;
	private static final int PATIENCE_IN_AIR = 100;
	/** This much further away than in the recording, the bot comes closer before it goes on. */
	private static final double TOO_FAR = 1.0;
	private static final double CLOSE = 2.0;
	/** There may be no way to them, such as across a crater. After so many ticks, the move goes on from where the bot is. */
	private static final int LONGEST_STALL = 60;
	private static final float FULL_CHARGE = 0.9F;
	/** Falling deeper than this makes a smash with the mace. Less than that is a critical hit. */
	private static final double SMASH = 1.5;
	private static final double SEARCH = 2.5;
	private static final double REACH = 4.5;
	/** How often the same part of the move is done again before the bot gives up. */
	private static final int MAX_RETRIES = 3;
	private static final int MAX_CLICKS = 4;
	/** Placing depends on where the opponent stands and what has been blown up. Looking at every place in detail would take too long. */
	private static final int PLACES = 12;
	/** Getting to the right distance for a minecart, and waiting for the opponent to stand still for a moment. */
	private static final int CART_PATIENCE = 100;
	private static final double CART_MIN_DISTANCE = 3.0;
	/** A spear has to be held for a moment before it does anything, so it comes down this far away at the latest, or so many ticks more than needed. */
	private static final double CHARGE_DISTANCE = 16.0;
	private static final int CHARGE_MARGIN = 6;
	/** Turning around further away than this is not flying past. */
	private static final double PASS_DISTANCE = 6.0;
	private static final int LONGEST_CHARGE = 70;
	private static final int LONGEST_LANDING = 100;

	private final ApexBot bot;
	private final MovePlan plan;
	private final Footwork footwork;
	private final Clicks clicks;
	private final LivingEntity target;
	private final float healthBefore;
	private final long startedAt;
	private final Deque<int[]> swapped = new ArrayDeque<>();

	private int clock;
	private int next;
	/** The direction to the target, as long as it means anything. */
	private float reference;
	private long waitingSince = -1L;
	private boolean clicked;
	private int tries;
	private boolean wasInAir;
	private boolean jump;
	private boolean chasing;
	/** For how many ticks it has been coming closer, for this step. */
	private int stalled;
	private long holdUntil = -1L;
	private float lowestHealth;
	private boolean hurt;
	private String problem = "";

	private final Blasts blasts;
	private final MinecartAttack carts;
	private final Flight flight;
	private final ItemStack wornBefore;
	private int retries;
	/** The step that the retries are for. */
	private int retriedStep = -1;
	private String retried = "";
	/** Waits for the cooldown of an item before it does something again. */
	private boolean resting;
	/** Where it has put things during this move. */
	private final Map<Block, BlockPos> placed = new HashMap<>();
	private @Nullable BlockPos clickedCell;
	private @Nullable BlockState clickedState;
	/** Hits the target took, and how many it was when the charge began. */
	private int strikes;
	private int strikesBefore;
	private long chargingSince = -1L;
	private double closest;
	private long landingSince = -1L;

	MoveRun(final ApexBot bot, final MovePlan plan, final LivingEntity target, final int entry) {
		this.bot = bot;
		this.plan = plan;
		this.footwork = new Footwork(bot);
		this.clicks = new Clicks(bot);
		this.target = target;
		this.clock = entry;
		this.startedAt = bot.now();
		this.reference = MovePlan.yawTo(target.position().subtract(bot.position()));
		this.healthBefore = target.getHealth() + target.getAbsorptionAmount();
		this.lowestHealth = this.healthBefore;
		this.blasts = new Blasts(bot);
		this.carts = new MinecartAttack(bot);
		this.flight = new Flight(bot, plan, target);
		this.flight.begin(entry);
		this.wornBefore = bot.item(Hotbar.CHEST).copy();
		this.arrange();
	}

	String name() {
		return this.plan.name;
	}

	/** The target has lost health meanwhile. */
	boolean hasHurt() {
		return this.hurt;
	}

	String problem() {
		return this.problem;
	}

	// ---- Items ----

	/** Something for the main hand may have ended up in the other one, where a totem does more good. */
	private void clearOffhand() {
		ItemStack held = this.bot.item(Hotbar.OFFHAND);
		boolean needed = this.plan.items.stream().anyMatch(item -> Clicks.match(item, held) > 0 && this.clicks.find(item, 0, Hotbar.MAIN_END) < 0);
		if (needed && this.plan.steps.stream().noneMatch(step -> step.hand() == InteractionHand.OFF_HAND)) {
			int totem = this.bot.find(BotItems.TOTEM);
			int slot = totem >= 0 ? totem : this.bot.find(ItemStack::isEmpty);
			if (slot >= 0) {
				this.bot.controls().swapItems(slot, Hotbar.OFFHAND);
			}
		}
	}

	/** Puts everything the move takes on the hotbar. */
	private void arrange() {
		this.clearOffhand();
		boolean[] taken = new boolean[Hotbar.MAIN_START];
		List<Step> missing = new ArrayList<>();
		for (Step step : this.plan.steps) {
			if (step.item().isEmpty() || step.kind() == Kind.DIG || step.kind() == Kind.CART) {
				continue;
			}

			if (step.hand() == InteractionHand.OFF_HAND) {
				int slot = this.clicks.find(step.item(), 0, Hotbar.MAIN_END);
				if (Clicks.match(step.item(), this.bot.item(Hotbar.OFFHAND)) == 0 && slot >= 0) {
					this.swap(slot, Hotbar.OFFHAND);
				}
			} else {
				int slot = this.clicks.find(step.item(), 0, Hotbar.MAIN_START);
				if (slot >= 0) {
					taken[slot] = true;
				} else {
					missing.add(step);
				}
			}
		}

		for (Step step : missing) {
			int from = this.clicks.find(step.item(), Hotbar.MAIN_START, Hotbar.MAIN_END);
			for (int slot = taken.length - 1; slot >= 0 && from >= 0; slot--) {
				if (!taken[slot]) {
					taken[slot] = true;
					this.swap(from, slot);
					break;
				}
			}
		}
	}

	private void swap(final int one, final int other) {
		if (this.bot.controls().swapItems(one, other)) {
			this.swapped.push(new int[] {one, other});
		}
	}

	/** Everything back to where the brain expects it. */
	void finish() {
		this.carts.stop();
		this.swapped.forEach(slots -> this.bot.controls().swapItems(slots[0], slots[1]));
		this.swapped.clear();
		if (this.plan.flies && BotItems.CHESTPLATE.test(this.wornBefore)) {
			// Whatever went wrong, it does not go on fighting in an elytra
			this.bot.fetch(Hotbar.CHEST, BotItems.CHESTPLATE);
		}

		this.bot.controls().releaseAll();
	}

	// ---- The tick ----

	Outcome tick() {
		if (!this.target.isAlive()) {
			this.hurt = true;
			return Outcome.DONE;
		} else if (this.target.isRemoved() || this.target.level() != this.bot.player().level()) {
			return this.fail("the target is gone");
		}

		boolean onGround = this.bot.player().onGround();
		float health = this.target.getHealth() + this.target.getAbsorptionAmount();
		this.hurt |= health < this.lowestHealth;
		this.strikes += health < this.lowestHealth ? 1 : 0;
		// A totem or an apple may heal it in between
		this.lowestHealth = health;
		if (this.bot.now() - this.startedAt > 3L * this.plan.beats.size() + 3L * PATIENCE_IN_AIR) {
			return this.fail("took too long");
		} else if (onGround && this.bot.health() <= this.bot.tuning().totemHp && !this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM)) {
			return this.fail("too hurt");
		}

		Vec3 way = this.target.position().subtract(this.bot.position());
		this.reference = way.horizontalDistance() < MovePlan.TOO_CLOSE ? this.reference : MovePlan.yawTo(way);
		this.jump = false;
		boolean looking = false;
		boolean waiting = false;
		Step step = this.next < this.plan.steps.size() ? this.plan.steps.get(this.next) : null;
		if (this.resting && this.rest(way, onGround)) {
			return Outcome.RUNNING;
		}

		if (step != null && this.isDue(step, onGround)) {
			this.waitingSince = this.waitingSince < 0L ? this.bot.now() : this.waitingSince;
			Result result = this.work(step, onGround);
			// In flight, and while changing armor, the eyes stay on the way
			looking = step.kind() != Kind.WEAR && step.kind() != Kind.CHARGE && !(this.plan.flies && step.kind() == Kind.USE);
			if (result == Result.DONE) {
				this.goOn(step);
				step = this.next < this.plan.steps.size() ? this.plan.steps.get(this.next) : null;
			} else if (result == Result.FAILED || this.bot.now() - this.waitingSince > this.patience(step, onGround)) {
				if (!this.recover(step)) {
					return this.fail("no chance for step " + (this.next + 1) + ", " + step.kind());
				}

				return Outcome.RUNNING;
			} else {
				waiting = true;
			}
		}

		this.wasInAir |= !onGround;
		if (this.bot.now() < this.holdUntil) {
			this.bot.holdUse();
		}

		if (!looking) {
			if (step != null && this.clock + 1 >= step.holdFrom() && this.bot.now() >= this.holdUntil && step.kind() != Kind.DIG) {
				// In time, because weapons have to charge
				this.clicks.take(step.item(), step.hand());
			}

			this.look();
		}

		if (this.plan.flies) {
			this.fly(step, waiting);
		} else if (!this.move(step, way, onGround, waiting)) {
			return this.fail("nowhere to go");
		}

		return this.next >= this.plan.steps.size() && this.clock >= this.plan.beats.size() - 1 && !this.isLanding(onGround) ? Outcome.DONE : Outcome.RUNNING;
	}

	private Outcome fail(final String why) {
		this.problem = why;
		return Outcome.FAILED;
	}

	/** In the air, there is no way back to an ordinary fight. */
	private boolean isLanding(final boolean onGround) {
		if (!this.plan.flies || onGround) {
			return false;
		}

		this.landingSince = this.landingSince < 0L ? this.bot.now() : this.landingSince;
		return this.bot.now() - this.landingSince < LONGEST_LANDING;
	}

	private int patience(final Step step, final boolean onGround) {
		return step.kind() == Kind.CART ? CART_PATIENCE : onGround ? PATIENCE : PATIENCE_IN_AIR;
	}

	// ---- After a step ----

	private void goOn(final Step step) {
		this.next++;
		this.startStep();
		// If it came early, the time until then is over
		this.clock = Math.max(this.clock, step.until() - 1);
		if (step.kind() == Kind.CHARGE) {
			this.flight.goOn(this.clock);
		}
	}

	private void startStep() {
		this.waitingSince = -1L;
		this.chargingSince = -1L;
		this.clicked = false;
		this.clickedCell = null;
		this.tries = 0;
		this.wasInAir = false;
		this.stalled = 0;
	}

	private void goBackTo(final int beat) {
		this.retries++;
		this.retried = "step " + (this.next + 1);
		this.clock = beat;
		this.next = this.plan.stepAfter(beat);
		this.startStep();
	}

	/** A step went wrong. @return false if there is nothing to be done about it */
	private boolean recover(final Step step) {
		int placing = this.plan.placedBefore(this.next);
		if (this.retriedStep != this.next) {
			this.retriedStep = this.next;
			this.retries = 0;
		}

		if (this.retries < MAX_RETRIES) {
			if (this.plan.flies) {
				// Once more from the start of this flight, from wherever the bot is now
				this.goBackTo(this.plan.flightBefore(this.next));
				this.flight.goOn(this.clock);
				return true;
			} else if (placing >= 0 && this.find(step) == null) {
				// Something has blown it up
				this.placed.remove(step.block());
				this.goBackTo(this.plan.steps.get(placing).tick() - 1);
				return true;
			} else if (step.falling()) {
				this.goBackTo(this.plan.takeOffBefore(step));
				this.resting = true;
				return true;
			}
		}

		if (this.next + 1 < this.plan.steps.size() && !this.plan.isNeeded(this.next)) {
			this.retried = "without step " + (this.next + 1);
			this.goOn(step);
			return true;
		}

		return false;
	}

	/** Until everything can be used again, the bot stays near its target. @return whether it still has to wait */
	private boolean rest(final Vec3 way, final boolean onGround) {
		if (onGround && this.plan.items.stream().noneMatch(this.bot.player().getCooldowns()::isOnCooldown)) {
			this.resting = false;
			return false;
		}

		this.turn(this.reference, this.pitchToTarget());
		this.footwork.walk(way.horizontalDistance() > this.beat().distance() + TOO_FAR ? way : Vec3.ZERO, false);
		return true;
	}

	private Beat beat() {
		return this.plan.beats.get(Math.min(this.clock + 1, this.plan.beats.size() - 1));
	}

	/** Falling takes as long as it takes, so a hit from the air comes as soon as it can. */
	private boolean isDue(final Step step, final boolean onGround) {
		if (step.tick() <= this.clock + 1) {
			return true;
		}

		if (step.kind() == Kind.CHARGE) {
			// The way back may be shorter than it was
			return this.flight.isGliding() && this.flight.isApproaching(this.clock, step) && this.flight.way().length() < this.chargeDistance(step);
		}

		if (step.kind() != Kind.HIT || !step.falling() || onGround || this.bot.player().getKnownMovement().y >= 0.0) {
			return false;
		}

		for (int i = this.clock; i < step.tick(); i++) {
			if (this.plan.beats.get(i).onGround()) {
				return false;
			}
		}

		return true;
	}

	private double chargeDistance(final Step step) {
		return Math.max(CHARGE_DISTANCE, this.bot.body().velocity().length() * (step.item().get(DataComponents.KINETIC_WEAPON).delayTicks() + CHARGE_MARGIN));
	}

	// ---- Moving ----

	private void fly(final @Nullable Step step, final boolean waiting) {
		boolean firework = step != null && step.kind() == Kind.USE && BotItems.ROCKET.test(step.item());
		boolean charge = step != null && step.kind() == Kind.CHARGE && this.flight.isApproaching(this.clock, step);
		this.flight.press(this.clock, waiting && firework || charge);
		if (!waiting && this.clock < this.plan.beats.size() - 1) {
			this.clock++;
		}
	}

	/** @return false if there is no safe way on */
	private boolean move(final @Nullable Step step, final Vec3 way, final boolean onGround, final boolean waiting) {
		Beat beat = this.beat();
		double distance = way.horizontalDistance();
		boolean needsFoe = step != null && step.isAtFoe();
		double gap = distance - beat.distance();
		boolean tooFar = gap > TOO_FAR && step != null && this.stalled < LONGEST_STALL;
		this.chasing = onGround && distance > CLOSE && (waiting && needsFoe || tooFar);
		this.stalled += this.chasing && !waiting ? 1 : 0;
		Vec3 direction;
		boolean run = beat.keys().sprint();
		if (this.chasing) {
			direction = way;
			run = true;
		} else if (!onGround && step != null && step.kind() == Kind.HIT && step.falling()) {
			// Towards where they are, but not past them
			Vec3 off = way.subtract(this.bot.body().velocity().scale(4.0)).multiply(1.0, 0.0, 1.0);
			direction = off.length() > 0.4 ? off : Vec3.ZERO;
		} else if (waiting && step != null && step.kind() == Kind.CART) {
			direction = this.wayToShoot(step, way);
		} else {
			direction = waiting && onGround ? Vec3.ZERO : this.direction(beat);
		}

		boolean leaps = !this.chasing && !waiting && beat.keys().jump() && onGround || this.jump;
		Vec3 heading = direction.multiply(1.0, 0.0, 1.0).normalize();
		if (onGround && heading.lengthSqr() > 0.0 && this.bot.rule(Gamerule.PATHFINDING)) {
			int maxDrop = this.bot.tuning().maxDrop;
			if (!this.bot.terrain().isSafe(this.bot.position(), heading.x, heading.z, leaps ? 2.5 : 1.0, maxDrop)) {
				if (leaps) {
					return false;
				}

				heading = Vec3.ZERO;
			}
		}

		this.footwork.walk(heading, leaps || this.chasing && this.bot.mustStepUp(heading));
		Input keys = this.bot.keys();
		boolean sneak = beat.keys().shift() && !this.chasing;
		this.bot.press(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump() || !onGround && beat.keys().jump(), sneak, keys.forward() && run && !sneak));
		if (!waiting && !(this.chasing && tooFar) && this.clock < this.plan.beats.size() - 1) {
			this.clock++;
		}

		return true;
	}

	/** To about the distance from which it was shown, unless the arrow is already on its way. */
	private Vec3 wayToShoot(final Step step, final Vec3 way) {
		double wanted = Math.max(CART_MIN_DISTANCE, step.aim().distance());
		double distance = way.horizontalDistance();
		return this.carts.isBusy() ? Vec3.ZERO : distance > wanted + 0.5 ? way : distance < wanted - 0.7 ? way.scale(-1.0) : Vec3.ZERO;
	}

	/** Where the recorded keys led, seen from the target. */
	private Vec3 direction(final Beat beat) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, this.reference + beat.yaw());
		Vec3 left = Footwork.leftOf(forward);
		Input keys = beat.keys();
		return forward.scale((keys.forward() ? 1.0 : 0.0) - (keys.backward() ? 1.0 : 0.0)).add(left.scale((keys.left() ? 1.0 : 0.0) - (keys.right() ? 1.0 : 0.0)));
	}

	// ---- Looking ----

	/** The view follows the target at the bot's own speed, and a little off, by its difficulty. */
	private void look() {
		Beat beat = this.beat();
		if (this.plan.flies) {
			Step step = this.next < this.plan.steps.size() ? this.plan.steps.get(this.next) : null;
			Vec2 view = this.landingSince >= 0L ? this.flight.landing() : this.flight.view(this.clock, step);
			this.turn(view.x, view.y);
			return;
		}

		float yaw = this.reference + (this.chasing ? 0.0F : beat.yaw());
		float pitch = this.chasing ? this.pitchToTarget() : beat.aimed() ? this.pitchToTarget() + beat.pitch() : beat.pitch();
		this.turn(yaw, pitch);
	}

	private void turn(final float yaw, final float pitch) {
		float speed = (float)this.bot.tuning().aimSpeed;
		// Two steps per tick, like in Melee
		float share = 1.0F - (1.0F - speed) * (1.0F - speed);
		float yawNow = this.bot.player().getYRot();
		float pitchNow = this.bot.player().getXRot();
		this.bot.controls().look(yawNow + Mth.wrapDegrees(yaw - yawNow) * share, pitchNow + (pitch - pitchNow) * share);
	}

	private float pitchToTarget() {
		return MovePlan.pitchTo(this.bot.position(), this.target.position());
	}

	// ---- The steps ----

	private Result work(final Step step, final boolean onGround) {
		if (step.kind() == Kind.CART) {
			return this.cart(step);
		} else if (step.kind() == Kind.WEAR) {
			return this.wear(step);
		}

		if (step.kind() != Kind.DIG && !this.clicks.take(step.item(), step.hand())) {
			return Result.FAILED;
		}

		if (this.bot.player().getCooldowns().isOnCooldown(step.item())) {
			this.look();
			return Result.WAIT;
		}

		return switch (step.kind()) {
			case HIT -> this.hit(step, onGround);
			case STAB -> this.stab(step);
			case HIT_OTHER, CLICK_ENTITY -> this.clickOther(step);
			case USE -> this.use(step);
			case PLACE -> this.place(step);
			case CLICK -> this.click(step);
			case DIG -> this.dig(step);
			case CHARGE -> this.charge(step, onGround);
			case WEAR, CART -> throw new IllegalStateException();
		};
	}

	private boolean isCharged(final Step step) {
		return this.bot.player().getAttackStrengthScale(0.5F) >= Math.min(step.act().charge(), FULL_CHARGE) - 0.05F;
	}

	private Result hit(final Step step, final boolean onGround) {
		Vec3 aim = this.target.position().add(this.jitter(), 0.9 + this.jitter(), this.jitter());
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 line = aim.subtract(eye);
		this.turn(MovePlan.yawTo(line), (float)(-Mth.atan2(line.y, line.horizontalDistance()) * 180.0 / Math.PI));
		if (step.falling()) {
			if (onGround && step.fall() > SMASH) {
				// It came down without a hit
				return this.wasInAir ? Result.FAILED : Result.WAIT;
			} else if (onGround) {
				this.jump = this.isCharged(step) && line.length() < 3.5;
				return Result.WAIT;
			} else if (this.bot.player().getKnownMovement().y > -0.03 || step.fall() > SMASH && this.bot.player().fallDistance < SMASH) {
				return Result.WAIT;
			}
		}

		if (this.isCharged(step) && this.bot.controls().crosshair() instanceof EntityHitResult hit && hit.getEntity() == this.target) {
			this.bot.controls().attack();
			return Result.DONE;
		}

		return Result.WAIT;
	}

	private double jitter() {
		return (this.bot.random().nextDouble() * 2.0 - 1.0) * this.bot.tuning().aimJitter;
	}

	/** Looks the way the item was aimed, right now. Further away, whatever flies has to be aimed higher. */
	private void aim(final Step step) {
		Beat beat = step.aim();
		float pitch = beat.pitch();
		if (beat.aimed()) {
			double distance = this.target.position().subtract(this.bot.position()).horizontalDistance();
			pitch = this.pitchToTarget() + pitch * (float)Math.clamp(distance / Math.max(1.0, beat.distance()), 0.3, 3.0);
		}

		this.bot.controls().look(this.reference + beat.yaw(), pitch);
	}

	private Result stab(final Step step) {
		this.aim(step);
		if (!this.isCharged(step)) {
			return Result.WAIT;
		}

		this.bot.controls().attack();
		return Result.DONE;
	}

	/** Right-clicks with the elytra or the chestplate, and looks whether the bot really wears it. */
	private Result wear(final Step step) {
		EquipmentSlot slot = step.item().get(DataComponents.EQUIPPABLE).slot();
		ItemStack worn = this.bot.player().getItemBySlot(slot);
		if (Clicks.match(step.item(), worn) > 0) {
			return Result.DONE;
		}

		if (this.tries++ >= MAX_CLICKS || !this.clicks.take(step.item(), InteractionHand.MAIN_HAND)) {
			return Result.FAILED;
		}

		this.bot.controls().use();
		return Result.WAIT;
	}

	/** All of it is one trick, and {@link MinecartAttack} knows how it is done. */
	private Result cart(final Step step) {
		if (this.carts.isBusy()) {
			this.carts.tick(this.target);
		} else if (!this.carts.startAt(this.target, this.position(step))) {
			this.turn(this.reference, this.pitchToTarget());
		}

		return this.carts.shots() > 0 ? Result.DONE : Result.WAIT;
	}

	/** Flies at the target with the spear held, until it is past. */
	private Result charge(final Step step, final boolean onGround) {
		long now = this.bot.now();
		if (this.chargingSince < 0L) {
			if (!this.flight.isGliding()) {
				return Result.WAIT;
			}

			this.chargingSince = now;
			this.strikesBefore = this.strikes;
			this.closest = Double.MAX_VALUE;
		}

		Vec3 way = this.flight.way();
		double distance = way.length();
		this.closest = Math.min(this.closest, distance);
		boolean past = way.dot(this.bot.body().velocity()) < 0.0 && this.closest < PASS_DISTANCE && now > this.chargingSince + 2L;
		if (past) {
			// Flying past without a hit is a miss, and worth another try
			return this.strikes == this.strikesBefore ? Result.FAILED : Result.DONE;
		} else if (now - this.chargingSince > LONGEST_CHARGE || onGround && distance > REACH) {
			return Result.FAILED;
		}

		this.bot.holdUse();
		return Result.WAIT;
	}

	private Result use(final Step step) {
		if (this.plan.flies && BotItems.ROCKET.test(step.item())) {
			// On the ground or against a block, it would fly off without the bot
			if (!this.flight.isGliding() || this.bot.controls().crosshair().getType() == HitResult.Type.BLOCK) {
				return Result.WAIT;
			}

			this.bot.controls().use();
			return Result.DONE;
		}

		this.aim(step);
		if (step.act().ticks() > 1) {
			this.holdUntil = this.bot.now() + step.act().ticks();
			this.bot.holdUse();
		} else {
			this.bot.controls().use();
		}

		return Result.DONE;
	}

	/** Where a place in the recording is in this fight. */
	private Vec3 position(final Step step) {
		return (step.aroundFoe() ? this.target.position() : this.bot.position()).add(MovePlan.way(step.offset(), this.reference));
	}

	private Level level() {
		return this.bot.player().level();
	}

	private Direction face(final Step step) {
		Direction recorded = step.act().spot().face();
		return recorded.getAxis().isVertical() ? recorded : Direction.UP;
	}

	private Result place(final Step step) {
		Vec3 wanted = this.position(step);
		BlockPos exactly = BlockPos.containing(wanted);
		BlockPos done = this.clicked ? this.clickedCell : exactly;
		if (done != null && this.level().getBlockState(done).is(step.block())) {
			this.placed.put(step.block(), done);
			return Result.DONE;
		}

		if (this.clicked) {
			this.clicked = false;
			if (++this.tries >= MAX_CLICKS) {
				return Result.FAILED;
			}
		}

		// Near the opponent, the ground may have been blown away in the meantime
		int around = step.aroundFoe() ? 2 : 1;
		boolean solid = !step.act().change().after().getCollisionShape(this.level(), exactly).isEmpty();
		List<BlockPos> cells = new ArrayList<>();
		for (BlockPos cell : BlockPos.betweenClosed(exactly.offset(-around, -around - 1, -around), exactly.offset(around, 1, around))) {
			if (this.clicks.isRoomAt(cell) && (!solid || this.level().getEntitiesOfClass(LivingEntity.class, new AABB(cell)).isEmpty())
				&& (!step.block().equals(Blocks.RESPAWN_ANCHOR) || this.blasts.canHurt(this.target, Vec3.atCenterOf(cell), cell))) {
				cells.add(cell.immutable());
			}
		}

		cells.sort(Comparator.comparingDouble(cell -> Vec3.atCenterOf(cell).distanceToSqr(wanted)));
		for (BlockPos cell : cells.subList(0, Math.min(PLACES, cells.size()))) {
			if (this.clicks.aimToPlace(cell, this.face(step), 0.5)) {
				this.bot.controls().use();
				this.clicked = true;
				this.clickedCell = cell;
				return Result.WAIT;
			}
		}

		this.turn(this.reference, this.pitchToTarget());
		return Result.WAIT;
	}

	/** The block of that kind that the bot has put down itself, or else the nearest one. */
	private @Nullable BlockPos find(final Step step) {
		BlockPos own = this.placed.get(step.block());
		if (own != null && this.level().getBlockState(own).is(step.block())) {
			return own;
		}

		Vec3 wanted = this.position(step);
		BlockPos best = null;
		for (BlockPos cell : BlockPos.betweenClosed(BlockPos.containing(wanted.add(-SEARCH, -SEARCH, -SEARCH)), BlockPos.containing(wanted.add(SEARCH, SEARCH, SEARCH)))) {
			if (this.level().getBlockState(cell).is(step.block())
				&& cell.closerToCenterThan(this.bot.player().getEyePosition(), REACH + 0.5)
				&& (best == null || Vec3.atCenterOf(cell).distanceToSqr(wanted) < Vec3.atCenterOf(best).distanceToSqr(wanted))) {
				best = cell.immutable();
			}
		}

		return best;
	}

	private Result click(final Step step) {
		if (this.clicked) {
			if (this.level().getBlockState(this.clickedCell) != this.clickedState) {
				return Result.DONE;
			}

			this.clicked = false;
			if (++this.tries >= MAX_CLICKS) {
				return Result.FAILED;
			}
		}

		BlockPos block = this.find(step);
		if (block == null) {
			return this.plan.placedBefore(this.next) >= 0 ? Result.FAILED : Result.WAIT;
		}

		Direction face = this.face(step);
		Vec3 middle = Vec3.atCenterOf(block);
		if (!this.clicks.aimAt(block, face, middle.add(face.getUnitVec3().scale(0.5))) && !this.clicks.aimAt(block, middle)) {
			return Result.WAIT;
		}

		this.bot.controls().use();
		if (step.act().change() == null) {
			return Result.DONE;
		}

		// Such as glowstone in an anchor. The next step makes no sense before that is in
		this.clicked = true;
		this.clickedCell = block;
		this.clickedState = this.level().getBlockState(block);
		return Result.WAIT;
	}

	private Result clickOther(final Step step) {
		Entity entity = this.clicks.nearest(step.act().victim().type(), this.position(step), SEARCH);
		if (entity == null || entity == this.target || !this.clicks.aimAt(entity)) {
			return Result.WAIT;
		}

		if (step.kind() == Kind.HIT_OTHER) {
			this.bot.controls().attack();
		} else {
			this.bot.controls().use();
		}

		return Result.DONE;
	}

	/** Not worth giving up the move for. */
	private Result dig(final Step step) {
		BlockPos block = this.find(step);
		if (block == null || this.bot.now() - this.waitingSince > step.act().ticks() + 10L || !this.clicks.aimAt(block, Vec3.atCenterOf(block))) {
			return Result.DONE;
		}

		this.clicks.take(step.item(), InteractionHand.MAIN_HAND);
		this.bot.holdAttack();
		return Result.WAIT;
	}

	void describe(final BotReport report) {
		report.topic("Taught move").add(this.plan.name).add("beat", this.clock + " of " + this.plan.beats.size()).add("step", this.next + " of " + this.plan.steps.size())
			.addIf(this.chasing, "coming closer").addIf(this.waitingSince >= 0L, "waiting for its chance")
			.addIf(this.retries > 0, this.retries + " times again").addIf(!this.retried.isEmpty(), "last trouble: " + this.retried);
		if (this.next < this.plan.steps.size() && this.plan.steps.get(this.next).kind() == Kind.CART) {
			this.carts.describe(report);
		}
	}
}
