package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.build.BuildSite;
import dev.apexbot.config.Gamerule;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What people have told one bot to do with {@code /bot}: follow someone, go somewhere, hold keys, click. A fight comes first; the
 * bot carries on with its orders afterwards.
 *
 * <p>Following and going leave the rest to the {@link Brain}, so the bot still eats and gets out of cobwebs. Orders for its hands and
 * keys do not: from then on the bot does exactly what it is told, and nothing else, until they are done or {@link #clear() cleared}.
 */
public final class Orders {
	public enum Key {
		FORWARD, BACK, LEFT, RIGHT, JUMP, SNEAK, SPRINT;

		public String id() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	public enum Action {
		ATTACK, USE, JUMP, DROP, DROP_STACK, SWAP_HANDS
	}

	/** How often to do something: every so many ticks, or one of the two constants. */
	public record Pace(int ticks) {
		public static final Pace ONCE = new Pace(0);
		/** Holds the button down. */
		public static final Pace CONTINUOUS = new Pace(-1);
	}

	private static final class Task {
		private final Pace pace;
		private long nextAt;

		Task(final Pace pace) {
			this.pace = pace;
		}
	}

	private static final Set<Key> DIRECTIONS = EnumSet.of(Key.FORWARD, Key.BACK, Key.LEFT, Key.RIGHT);
	/** A bot that follows someone stops this close to them, and starts again when they are further away than the other. */
	private static final double NEAR = 2.5;
	private static final double FAR = 4.0;
	private static final double RUN_DISTANCE = 6.0;
	/** Closer than this, running would overshoot. */
	private static final double WALK_DISTANCE = 2.0;
	private static final double ARRIVED = 0.35;
	/** What is reported then. */
	static final String ARRIVED_TEXT = "has arrived";
	/** Ticks without getting any closer to a place, before the bot gives up. Long enough for a detour. */
	private static final int PATIENCE = 30 * 20;
	private static final int SIGHT_SPOTS = 6;

	private final ApexBot bot;
	private final Footwork footwork;
	private final Parkour parkour;
	private final Climb climb;

	private final Set<Key> keys = EnumSet.noneOf(Key.class);
	private final Map<Action, Task> tasks = new EnumMap<>(Action.class);
	/** The hotbar slot to hold, or -1. */
	private int slot = -1;

	private @Nullable UUID leader;
	/** Coming after them right now, not standing next to them. */
	private boolean catchingUp;
	private @Nullable Vec3 place;
	private Consumer<String> report = message -> {
	};
	private double closest;
	private @Nullable BuildJob job;
	private int ticksWithoutProgress;

	Orders(final ApexBot bot) {
		this.bot = bot;
		this.footwork = new Footwork(bot);
		this.parkour = new Parkour(bot, this.footwork);
		this.climb = new Climb(bot, this.footwork);
	}

	// ---- Giving orders ----

	public void follow(final UUID who) {
		this.stopTravelling();
		this.keys.removeAll(DIRECTIONS);
		this.leader = who;
		this.catchingUp = true;
	}

	/** @param report is told how it went, for example "has arrived" */
	public void go(final Vec3 where, final Consumer<String> report) {
		this.stopTravelling();
		this.keys.removeAll(DIRECTIONS);
		this.place = where;
		this.report = report;
		this.closest = Double.MAX_VALUE;
		this.ticksWithoutProgress = 0;
	}

	private void stopTravelling() {
		if (this.job != null) {
			this.job.stop();
			this.job = null;
		}

		if (this.isTravelling()) {
			this.leader = null;
			this.place = null;
			this.parkour.reset();
			this.climb.reset();
			this.bot.navigator().reset();
		}
	}

	/**
	 * Takes part in a build. Replaces whatever else the bot was told to do.
	 *
	 * @param report is told why this bot has stopped before the end, if it does
	 */
	public void build(final BuildSite site, final Consumer<String> report) {
		this.clear();
		this.job = new BuildJob(this.bot, this.footwork, site, report);
	}

	/** What the bot is building, or null. */
	public @Nullable BuildSite site() {
		return this.job == null ? null : this.job.site();
	}

	/** Holds a key from now on. A direction replaces the opposite one, and wherever the bot was going. */
	public void press(final Key key) {
		if (DIRECTIONS.contains(key)) {
			this.stopTravelling();
			this.keys.remove(switch (key) {
				case FORWARD -> Key.BACK;
				case BACK -> Key.FORWARD;
				case LEFT -> Key.RIGHT;
				default -> Key.LEFT;
			});
		}

		this.keys.add(key);
	}

	public void release(final Key key) {
		this.keys.remove(key);
	}

	/** Lets go of the keys for walking. */
	public void stand() {
		this.stopTravelling();
		this.keys.removeAll(DIRECTIONS);
	}

	/** Replaces an earlier order for the same action. */
	public void act(final Action action, final Pace pace) {
		this.tasks.put(action, new Task(pace));
	}

	/** Holds this hotbar slot, 0 to 8, instead of its sword. */
	public void hold(final int hotbarSlot) {
		this.slot = hotbarSlot;
	}

	/** Forgets all orders. */
	public void clear() {
		this.stopTravelling();
		this.keys.clear();
		this.tasks.clear();
		this.slot = -1;
	}

	public boolean isTravelling() {
		return this.leader != null || this.place != null;
	}

	/** In a jump or on a ladder, where it has to look ahead. */
	boolean needsEyes() {
		return this.parkour.isCommitted() || this.climb.isActive();
	}

	private boolean isHandsOn() {
		return this.job != null || !this.keys.isEmpty() || !this.tasks.isEmpty() || this.slot >= 0;
	}

	BotState state() {
		return this.leader != null ? BotState.FOLLOWING : this.place != null ? BotState.TRAVELLING : this.job != null ? BotState.BUILDING : this.isHandsOn() ? BotState.ORDERED : BotState.IDLE;
	}

	// ---- Carrying them out ----

	/** Whether {@link #tick} should run instead of the brain. Never in a fight, unless the bot is in the middle of a jump. */
	boolean comeFirst() {
		return this.parkour.isCommitted() || !this.bot.isFighting() && (this.isHandsOn() || this.climb.isActive());
	}

	void tick() {
		if (this.job != null) {
			BuildJob current = this.job;
			if (!current.tick() && this.job == current) {
				this.job = null;
			}

			return;
		}

		if (this.slot >= 0) {
			this.bot.controls().selectSlot(this.slot);
		}

		boolean travelling = this.isTravelling();
		boolean needsHands = this.travel();
		boolean jump = !needsHands && this.doTasks() || this.keys.contains(Key.JUMP);
		if (travelling) {
			Input walk = this.bot.keys();
			boolean sneak = walk.shift() || !needsHands && this.keys.contains(Key.SNEAK) && this.canSneakOn();
			if (jump || sneak) {
				this.bot.press(new Input(walk.forward(), walk.backward(), walk.left(), walk.right(), jump || walk.jump(), sneak, walk.sprint() && !sneak));
			}
		} else if (jump || !this.keys.isEmpty()) {
			this.bot.press(
				new Input(
					this.keys.contains(Key.FORWARD), this.keys.contains(Key.BACK), this.keys.contains(Key.LEFT), this.keys.contains(Key.RIGHT),
					jump, this.keys.contains(Key.SNEAK), this.keys.contains(Key.SPRINT)
				)
			);
			// If it is told to walk off a cliff, it does
			this.bot.leap();
		}
	}

	/** Call this at the end of each tick: if something more important has taken over, a jump or climb stops. */
	void endTick() {
		this.parkour.endTick();
		this.climb.endTick();
	}

	// ---- Clicking ----

	/** @return true to press the jump key */
	private boolean doTasks() {
		boolean jump = false;
		for (Iterator<Map.Entry<Action, Task>> iterator = this.tasks.entrySet().iterator(); iterator.hasNext();) {
			Map.Entry<Action, Task> entry = iterator.next();
			Action action = entry.getKey();
			Task task = entry.getValue();
			if (this.bot.now() < task.nextAt) {
				continue;
			}

			if (task.pace.equals(Pace.ONCE)) {
				iterator.remove();
			}

			task.nextAt = this.bot.now() + task.pace.ticks;
			boolean held = task.pace.equals(Pace.CONTINUOUS);
			switch (action) {
				case ATTACK -> this.attack(held);
				case USE -> {
					if (held) {
						this.bot.holdUse();
					} else {
						this.bot.controls().use();
					}
				}
				case JUMP -> jump = true;
				case DROP -> this.bot.controls().dropHeldItem(false);
				case DROP_STACK -> this.bot.controls().dropHeldItem(true);
				case SWAP_HANDS -> this.bot.controls().swapHands();
			}
		}

		return jump;
	}

	/** Holding the button breaks blocks, and hits whoever is under the crosshair each time the weapon is ready again. */
	private void attack(final boolean held) {
		HitResult hit = this.bot.controls().crosshair();
		if (hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK) {
			this.bot.holdAttack();
		} else if (!held || hit instanceof EntityHitResult && this.bot.player().getAttackStrengthScale(0.0F) >= 1.0F) {
			this.bot.controls().attack();
		}
	}

	// ---- Getting somewhere ----

	/** One tick of following or going, if the bot is told to. @return true if that needs its hands too, for climbing and jumping */
	boolean travel() {
		if (!this.isTravelling()) {
			return false;
		}

		if (this.bot.player().isPassenger()) {
			// Off the horse
			this.bot.pressSneaking(0, 0);
			return false;
		}

		return this.leader != null ? this.followTo(this.leader) : this.goTo(this.place);
	}

	private boolean followTo(final UUID who) {
		Entity entity = this.bot.player().level().getEntity(who);
		if (!(entity instanceof LivingEntity target) || !target.isAlive() || target.isSpectator()) {
			// Dead, gone, or in another dimension. They may come back
			return false;
		}

		double distance = target.position().distanceTo(this.bot.position());
		Vec3 eyes = target.getEyePosition();
		boolean close = distance <= (this.catchingUp ? NEAR : FAR) && this.bot.terrain().isClear(this.bot.player().getEyePosition(), eyes, SIGHT_SPOTS);
		if (close && !this.parkour.isCommitted() && !this.climb.isActive()) {
			this.catchingUp = false;
			this.bot.lookAt(eyes);
			return false;
		}

		this.catchingUp = true;
		return this.walkTo(target.position(), NEAR, distance > RUN_DISTANCE || target.isSprinting());
	}

	private boolean goTo(final Vec3 where) {
		Vec3 way = where.subtract(this.bot.position());
		if (!this.parkour.isCommitted() && !this.climb.isActive()) {
			if (way.horizontalDistance() < ARRIVED && (Math.abs(way.y) < 1.0 || Navigator.isOnGroundOf(this.bot.terrain(), this.bot.position(), where))) {
				this.finish(ARRIVED_TEXT);
				return false;
			}

			if (way.length() < this.closest - 0.5) {
				this.closest = way.length();
				this.ticksWithoutProgress = 0;
			} else if (++this.ticksWithoutProgress > PATIENCE) {
				this.finish("cannot find a way to " + BlockPos.containing(where).toShortString());
				return false;
			}
		}

		return this.walkTo(where, 0.0, way.horizontalDistance() > WALK_DISTANCE);
	}

	private void finish(final String outcome) {
		this.stopTravelling();
		this.report.accept(outcome);
	}

	private boolean walkTo(final Vec3 target, final double closeEnough, final boolean run) {
		boolean pathfinding = this.bot.rule(Gamerule.PATHFINDING);
		if (pathfinding && (this.parkour.tick() || this.climb.tick(target, closeEnough))) {
			return true;
		}

		this.footwork.walkTo(target, run);
		return false;
	}

	/** A sneaking player cannot step down, not even one block. */
	private boolean canSneakOn() {
		Vec3 pos = this.bot.position();
		Vec3 ahead = pos.add(Vec3.directionFromRotation(0.0F, this.bot.player().getYRot()).scale(0.7));
		return this.bot.terrain().isSupported(ahead.x, pos.y, ahead.z) || this.bot.terrain().isSolid(ahead.x, pos.y + 0.3, ahead.z);
	}

	void describe(final BotReport report) {
		if (this.state() == BotState.IDLE) {
			return;
		}

		report.topic("Orders");
		if (this.leader != null) {
			Entity target = this.bot.player().level().getEntity(this.leader);
			report.add("follow", target == null ? "someone who is not here" : target.getName().getString());
		}

		if (this.place != null) {
			report.add("go to", BlockPos.containing(this.place).toShortString());
		}

		if (this.job != null) {
			this.job.describe(report);
		}

		List.copyOf(this.keys).forEach(key -> report.add("hold", key.id()));
		this.tasks.forEach((action, task) -> report.add(
			action.name().toLowerCase(Locale.ROOT).replace('_', ' '), task.pace.equals(Pace.CONTINUOUS) ? "all the time" : task.pace.equals(Pace.ONCE) ? "once" : "every " + task.pace.ticks + "t"
		));
		report.addIf(this.slot >= 0, "slot " + (this.slot + 1));
		this.parkour.describe(report);
		this.climb.describe(report);
	}
}
