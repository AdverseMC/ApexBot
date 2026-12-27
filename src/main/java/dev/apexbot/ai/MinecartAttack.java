package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Puts a TNT minecart next to the target and sets it off with a burning arrow, if possible from behind a log that takes most
 * of the explosion. There are two ways:
 *
 * <ul>
 * <li>With a bow that has Flame, the arrow comes first: a slow shot, and while it is in the air the rail and the minecart go
 * down in front of it. The target has no time to react.
 * <li>With a crossbow, the minecart comes first, then a fire in front of it, and the arrow flies through. A faster arrow makes
 * a bigger explosion.
 * </ul>
 */
final class MinecartAttack {
	private enum Step {
		LOG, DRAW, RELEASE, RAIL, CART, FIRE, SHOOT
	}

	/** @param log where the bot puts a log or planks for cover, or null */
	private record Plan(BlockPos cell, @Nullable BlockPos fire, @Nullable BlockPos log, boolean crossbow) {
	}

	private record Spot(double score, BlockPos cell) {
	}

	/** A short draw makes a slow arrow, so it is still in the air while rail and minecart go down. */
	private static final int DRAW_TICKS = 5;
	private static final double BOW_SPEED = 0.5625;
	private static final double CROSSBOW_SPEED = 3.15;
	/** Near the top of the minecart, so that the arrow clears the log. */
	private static final double AIM_HEIGHT = 0.65;
	/** How much of the bot's body a log has to shield to be worth it. */
	private static final double MIN_COVER = 0.65;
	private static final double[] LOG_DISTANCES = {0.35, 0.45, 0.55, 0.65, 0.75, 0.85};
	private static final double[] BODY_SIDES = {-0.28, 0.0, 0.28};
	private static final double[] BODY_HEIGHTS = {0.1, 0.6, 1.1, 1.6};

	private static final double MAX_DISTANCE = 6.5;
	private static final double MAX_FROM_TARGET = 3.5;
	private static final double MAX_REACH = 4.4;
	private static final double TOO_CLOSE = 2.0;
	/** Looking at every place in detail would take too long. */
	private static final int TRIES = 8;

	private static final int STEP_TIME = 10;
	private static final int MAX_TIME = 60;
	private static final int PAUSE = 10;
	private static final int MELEE_TICKS = 40;
	/** So many ticks without a good place, and the bot uses its sword for a while. */
	private static final int NO_SPOT_TICKS = 15;
	private static final double NO_SPOT_DISTANCE = 4.5;
	private static final int IDLE_TICKS = 20;
	/** After so many ticks near the target without a minecart, it is time to try from another side. */
	private static final int STALE_TICKS = 300;
	private static final int LOAD_TIME = 40;
	private static final double LOAD_DISTANCE = 2.5;

	private final ApexBot bot;
	private final Blasts blasts;
	private @Nullable Plan plan;
	/** Where the minecart should go, while looking for a place, or null if that does not matter. */
	private @Nullable Vec3 wanted;
	private Step step = Step.LOG;
	private long stepAt;
	private long giveUpAt;
	private long nextAt;
	private long nextCrossbowAt;
	private long meleeUntil;
	private long blownUpAt;
	private int withoutSpot;
	private int fruitless;

	private boolean loading;
	private long loadUntil;
	private int withBow;
	private int withCrossbow;
	private int withCover;
	/** How many minecarts were in the hand when the step began. */
	private int cartsBefore;
	private String lastResult = "none yet";

	MinecartAttack(final ApexBot bot) {
		this.bot = bot;
		this.blasts = new Blasts(bot);
	}

	/** Placing, shooting or loading. */
	boolean isBusy() {
		return this.plan != null || this.loading;
	}

	/** Nothing has blown up for a while. Trying does not count. */
	boolean isIdle() {
		return this.bot.now() - this.blownUpAt > IDLE_TICKS;
	}

	/** The next minecart can come any moment, so the bot should be at the right distance. Loading the crossbow takes some room too. */
	boolean isReady() {
		return this.bot.now() >= this.nextAt - PAUSE && this.bot.now() >= this.meleeUntil
			&& this.bot.find(BotItems.RAIL) >= 0 && this.bot.find(BotItems.CART) >= 0
			&& (this.hasBow() || this.canUseCrossbow() || this.canLoad());
	}

	/** For too long there has been no good place for a minecart from where the bot stands. Starts counting again. */
	boolean isStale() {
		if (this.fruitless < STALE_TICKS) {
			return false;
		}

		this.fruitless = 0;
		return true;
	}

	/** How many minecarts the bot has shot at. */
	int shots() {
		return this.withBow + this.withCrossbow;
	}

	void stop() {
		if (this.isBusy() && this.bot.player().isUsingItem()) {
			// Changing items puts the bow down without a shot
			this.bot.controls().selectSlot(Hotbar.SWORD);
		}

		this.plan = null;
		this.loading = false;
	}

	private void giveUp(final String reason, final int meleeTicks) {
		this.stop();
		this.lastResult = "gave up: " + reason;
		this.nextAt = this.bot.now() + PAUSE;
		this.meleeUntil = this.bot.now() + meleeTicks;
	}

	private void finish() {
		this.withCover += this.plan.log == null ? 0 : 1;
		this.lastResult = this.plan.crossbow ? "crossbow" : "bow";
		if (this.plan.crossbow) {
			this.withCrossbow++;
			this.nextCrossbowAt = this.bot.now() + this.bot.tuning().tmXbowCd;
		} else {
			this.withBow++;
		}

		this.plan = null;
		this.fruitless = 0;
		this.blownUpAt = this.bot.now();
		this.nextAt = this.bot.now() + this.bot.tuning().tmCartCd;
	}

	// ---- The items ----

	private boolean hasBow() {
		return this.bot.find(BotItems.FLAME_BOW) >= 0 && this.bot.find(BotItems.ARROW) >= 0;
	}

	/** Without a bow for it, even a difficulty that prefers the bow uses the crossbow. */
	private boolean hasCrossbowItems() {
		return (this.bot.tuning().tmXbow || this.bot.find(BotItems.FLAME_BOW) < 0)
			&& this.bot.rule(Gamerule.XBOW)
			&& this.bot.now() >= this.nextCrossbowAt
			&& this.bot.find(BotItems.FLINT_AND_STEEL) >= 0
			&& this.bot.find(BotItems.COVER) >= 0;
	}

	private boolean canLoad() {
		return this.hasCrossbowItems() && this.bot.find(BotItems.CROSSBOW) >= 0 && this.bot.find(BotItems.ARROW) >= 0;
	}

	private boolean canUseCrossbow() {
		return this.hasCrossbowItems() && this.bot.find(BotItems.LOADED_CROSSBOW) >= 0;
	}

	/** Loads the crossbow ahead of time, unless the target is too close for that. */
	void load(final double distance) {
		long now = this.bot.now();
		if (!this.loading) {
			if (distance < LOAD_DISTANCE || this.plan != null || !this.canLoad() || this.bot.find(BotItems.LOADED_CROSSBOW) >= 0
				|| !this.bot.fetch(Hotbar.BOW, BotItems.CROSSBOW)) {
				return;
			}

			this.loading = true;
			this.loadUntil = now + LOAD_TIME;
		}

		if (!this.bot.has(Hotbar.BOW, BotItems.CROSSBOW) || now >= this.loadUntil) {
			this.loading = false;
			return;
		}

		this.bot.controls().selectSlot(Hotbar.BOW);
		if (!this.bot.has(Hotbar.BOW, BotItems.LOADED_CROSSBOW)) {
			this.bot.holdUseMainHand();
		} else if (!this.bot.player().isUsingItem()) {
			this.loading = false;
		}
	}

	// ---- Finding a place ----

	/** @return true if the bot has found a good place and starts */
	boolean start(final LivingEntity target, final double distance) {
		long now = this.bot.now();
		if (!this.hasBow() && !this.canUseCrossbow()) {
			return false;
		}

		this.fruitless += distance <= NO_SPOT_DISTANCE ? 1 : 0;
		if (this.loading || now < this.nextAt || now < this.meleeUntil || distance > MAX_DISTANCE || !this.bot.player().onGround()
			|| !this.bot.fetch(Hotbar.RAIL, BotItems.RAIL) || !this.bot.fetch(Hotbar.CART, BotItems.CART)) {
			return false;
		}

		this.plan = this.findPlan(target);
		if (this.plan == null) {
			if (distance <= NO_SPOT_DISTANCE && ++this.withoutSpot >= NO_SPOT_TICKS) {
				this.withoutSpot = 0;
				this.meleeUntil = now + MELEE_TICKS;
			}

			return false;
		}

		this.withoutSpot = 0;
		this.giveUpAt = now + MAX_TIME;
		boolean ready = this.bot.fetch(Hotbar.BOW, this.plan.crossbow ? BotItems.LOADED_CROSSBOW : BotItems.FLAME_BOW)
			&& (this.plan.log == null || this.bot.fetch(Hotbar.AXE, BotItems.COVER));
		if (!ready) {
			this.giveUp("items missing", 0);
			return false;
		}

		this.go(this.plan.crossbow ? Step.RAIL : Step.LOG);
		this.tick(target);
		return true;
	}

	private @Nullable Plan findPlan(final LivingEntity target) {
		boolean crossbow = this.canUseCrossbow();
		boolean bow = this.hasBow();
		boolean logs = this.bot.find(BotItems.COVER) >= 0;
		List<BlockPos> cells = this.findCells(target);
		if (crossbow) {
			for (BlockPos cell : cells) {
				BlockPos fire = this.fireCell(cell);
				BlockPos log = fire == null ? null : this.coverCell(cell, fire);
				if (log != null && (this.isFire(fire) || this.blasts.canPlaceAt(fire))) {
					return new Plan(cell, fire, log, true);
				}
			}
		}

		if (!bow || cells.isEmpty()) {
			return null;
		}

		if (logs) {
			for (BlockPos cell : cells) {
				BlockPos log = this.coverCell(cell, null);
				if (log != null) {
					return new Plan(cell, null, log, false);
				}
			}
		}

		return new Plan(cells.getFirst(), null, null, false);
	}

	/** For a taught move: once, with the bow, and as near as possible to where it was shown. @return true if the bot starts */
	boolean startAt(final LivingEntity target, final Vec3 place) {
		if (this.bot.now() < this.nextAt || !this.hasBow() || !this.bot.player().onGround()
			|| !this.bot.fetch(Hotbar.RAIL, BotItems.RAIL) || !this.bot.fetch(Hotbar.CART, BotItems.CART) || !this.bot.fetch(Hotbar.BOW, BotItems.FLAME_BOW)) {
			return false;
		}

		this.wanted = place;
		List<BlockPos> cells = this.findCells(target);
		this.wanted = null;
		if (cells.isEmpty()) {
			return false;
		}

		this.plan = new Plan(cells.getFirst(), null, null, false);
		this.giveUpAt = this.bot.now() + MAX_TIME;
		this.go(Step.DRAW);
		this.tick(target);
		return true;
	}

	/** The best places next to the target where the bot can really put a rail and a minecart. */
	private List<BlockPos> findCells(final LivingEntity target) {
		Vec3 center = target.position();
		Vec3 eye = this.bot.player().getEyePosition();
		BlockPos feet = BlockPos.containing(center);
		int own = Mth.floor(this.bot.position().y);
		List<Vec3> allies = this.blasts.alliesNear(center);
		List<Spot> spots = new ArrayList<>();
		for (BlockPos cell : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 2, 2))) {
			Vec3 explosion = Vec3.atLowerCornerWithOffset(cell, 0.5, 0.4, 0.5);
			// Distances cost next to nothing, so they come before any look at the blocks
			if (!center.closerThan(explosion, MAX_FROM_TARGET) || !eye.closerThan(Vec3.atBottomCenterOf(cell), MAX_REACH)
				|| isBehind(eye, center, explosion) || !this.blasts.isWorthIt(center, explosion, allies)) {
				continue;
			}

			boolean rail = this.isRail(cell);
			if (rail || eye.y > cell.getY() + 0.05 && this.blasts.isFree(cell) && Blocks.RAIL.defaultBlockState().canSurvive(this.level(), cell)) {
				// On the target's own level, the explosion hurts it most
				double score = center.distanceTo(explosion) - (rail ? 0.5 : 0.0) + 1.2 * Math.abs(cell.getY() - feet.getY()) - (cell.getY() > own ? 0.6 : 0.0);
				spots.add(new Spot(score + (this.wanted == null ? 0.0 : this.wanted.distanceTo(Vec3.atCenterOf(cell))), cell.immutable()));
			}
		}

		spots.sort(Comparator.comparingDouble(Spot::score));
		return spots.stream().limit(TRIES).map(Spot::cell).filter(cell -> this.canPlaceCart(target, cell)).toList();
	}

	/** The target would catch the arrow itself. */
	private static boolean isBehind(final Vec3 eye, final Vec3 target, final Vec3 cart) {
		Vec3 way = cart.subtract(eye).multiply(1.0, 0.0, 1.0);
		Vec3 toTarget = target.subtract(eye).multiply(1.0, 0.0, 1.0);
		double length = Math.max(way.length(), 0.001);
		double along = toTarget.dot(way) / length;
		return along > 0.0 && along < length - 0.6 && Math.abs(toTarget.x * way.z - toTarget.z * way.x) / length < 0.45;
	}

	private boolean canPlaceCart(final LivingEntity target, final BlockPos cell) {
		return this.level().getEntitiesOfClass(LivingEntity.class, new AABB(cell).deflate(0.1)).isEmpty()
			&& this.blasts.canHurt(target, Vec3.atLowerCornerWithOffset(cell, 0.5, 0.1, 0.5), cell)
			&& (this.isRail(cell) ? this.blasts.canClick(cell, 0.06) : this.blasts.canPlaceAt(cell));
	}

	/** The last block an arrow from the crossbow crosses on its way to the minecart, or null if a fire there would not work. */
	private @Nullable BlockPos fireCell(final BlockPos cell) {
		Vec3 aim = aimPoint(cell);
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 back = eye.subtract(aim);
		double length = Math.max(back.horizontalDistance(), 0.001);
		for (double distance = 0.1; distance < 1.6; distance += 0.1) {
			Vec3 point = aim.add(back.scale(distance / length));
			BlockPos fire = BlockPos.containing(point.x, cell.getY(), point.z);
			if (!fire.equals(cell)) {
				boolean works = point.y < cell.getY() + 1
					&& !fire.equals(this.bot.player().blockPosition())
					&& (this.isFire(fire) || this.blasts.state(fire).isAir() && this.blasts.isFree(fire));
				return works ? fire : null;
			}
		}

		return null;
	}

	/**
	 * Where a log shields the bot, and neither stops the arrow nor hides what still has to be placed. Null if nowhere.
	 *
	 * @param fire where a fire has to go, or null
	 */
	private @Nullable BlockPos coverCell(final BlockPos cell, final @Nullable BlockPos fire) {
		Vec3 pos = this.bot.position();
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 cart = Vec3.atBottomCenterOf(cell);
		Vec3 explosion = cart.add(0.0, 0.1, 0.0);
		Vec3 back = pos.subtract(cart).multiply(1.0, 0.0, 1.0);
		Vec3 side = Footwork.leftOf(back.normalize());
		Set<BlockPos> seen = new HashSet<>();
		BlockPos best = null;
		int bestCount = 0;
		for (double distance : LOG_DISTANCES) {
			for (int y : new int[] {cell.getY(), Mth.floor(pos.y)}) {
				BlockPos log = BlockPos.containing(cart.x + back.x * distance, y, cart.z + back.z * distance);
				if (!seen.add(log) || log.equals(cell) || log.equals(fire) || this.isInside(log)) {
					continue;
				}

				AABB block = new AABB(log);
				AABB wide = block.inflate(0.05);
				boolean inTheWay = wide.clip(eye, aimPoint(cell)).isPresent()
					// With the bow, the log comes first
					|| fire == null && (wide.clip(eye, cart.add(0.0, -0.02, 0.0)).isPresent() || wide.clip(eye, cart.add(0.0, 0.06, 0.0)).isPresent());
				if (inTheWay) {
					continue;
				}

				int shielded = 0;
				for (double offset : BODY_SIDES) {
					for (double height : BODY_HEIGHTS) {
						shielded += block.clip(explosion, pos.add(side.scale(offset)).add(0.0, height, 0.0)).isPresent() ? 1 : 0;
					}
				}

				if (shielded > bestCount && (this.isSolid(log) || this.blasts.isFree(log) && this.blasts.isEmpty(block.deflate(0.01)) && this.blasts.canPlaceAt(log))) {
					bestCount = shielded;
					best = log;
				}
			}
		}

		return bestCount >= MIN_COVER * BODY_SIDES.length * BODY_HEIGHTS.length ? best : null;
	}

	/** Whether the bot itself is in the way of a block there, or could drift into it. */
	private boolean isInside(final BlockPos cell) {
		return this.bot.player().getBoundingBox().inflate(0.02, 0.0, 0.02).intersects(new AABB(cell));
	}

	// ---- Doing it ----

	private void go(final Step next) {
		this.step = next;
		this.stepAt = this.bot.now();
		this.cartsBefore = this.bot.item(Hotbar.CART).getCount();
	}

	/** @return true while the bot is at it. Every step is checked in the world before the next one starts */
	boolean tick(final LivingEntity target) {
		if (this.plan == null) {
			return false;
		}

		long now = this.bot.now();
		if (now >= this.giveUpAt) {
			this.giveUp("took too long", 0);
		} else if (this.bot.position().closerThan(Vec3.atBottomCenterOf(this.plan.cell), TOO_CLOSE)) {
			this.giveUp("too close", 0);
		} else if (now - this.stepAt >= (this.step == Step.DRAW ? 2 * STEP_TIME : STEP_TIME)) {
			// Something is in the way
			this.giveUp("stuck at " + this.step, MELEE_TICKS);
		} else if ((this.step == Step.DRAW || this.step == Step.SHOOT) && !this.isStillWorthIt(target)) {
			this.giveUp("no longer worth it", 0);
		}

		if (this.plan == null) {
			return false;
		}

		BlockPos cell = this.plan.cell;
		switch (this.step) {
			case LOG -> {
				if (this.plan.log != null && !this.isSolid(this.plan.log)) {
					if (this.isInside(this.plan.log)) {
						this.bot.lookAt(Vec3.atCenterOf(cell));
						this.bot.press(-1, 0, false, false);
					} else if (this.blasts.canPlaceAt(this.plan.log)) {
						this.bot.useSlot(Hotbar.AXE);
					}
				} else if (this.plan.crossbow) {
					this.next(Step.SHOOT, target);
				} else if (this.canPlaceCart(target, cell)) {
					this.next(Step.DRAW, target);
				} else {
					this.giveUp("place no longer free", 0);
				}
			}
			case DRAW -> {
				this.bot.controls().selectSlot(Hotbar.BOW);
				this.aimAt(cell, BOW_SPEED);
				if (this.bot.player().isUsingItem() && this.bot.player().getTicksUsingItem() >= DRAW_TICKS) {
					// Not holding the button any longer is what shoots
					this.go(Step.RELEASE);
				} else {
					this.bot.holdUseMainHand();
				}
			}
			case RELEASE -> {
				if (!this.bot.player().isUsingItem()) {
					this.next(Step.RAIL, target);
				}
			}
			case RAIL -> {
				if (this.isRail(cell)) {
					this.next(Step.CART, target);
				} else if (this.blasts.canPlaceAt(cell)) {
					this.bot.useSlot(Hotbar.RAIL);
				}
			}
			case CART -> {
				// It may have blown up already
				if (this.bot.item(Hotbar.CART).getCount() < this.cartsBefore || this.hasCart(cell)) {
					if (this.plan.crossbow) {
						this.next(Step.FIRE, target);
					} else {
						this.finish();
					}
				} else if (!this.isRail(cell)) {
					this.giveUp("rail gone", 0);
				} else if (this.blasts.canClick(cell, 0.06)) {
					this.bot.useSlot(Hotbar.CART);
				}
			}
			case FIRE -> {
				if (this.isFire(this.plan.fire)) {
					this.next(Step.LOG, target);
				} else if (this.blasts.canPlaceAt(this.plan.fire)) {
					this.bot.useSlot(Hotbar.FLINT);
				}
			}
			case SHOOT -> {
				this.aimAt(cell, CROSSBOW_SPEED);
				this.bot.useSlot(Hotbar.BOW);
				this.finish();
			}
		}

		return true;
	}

	private void next(final Step next, final LivingEntity target) {
		this.go(next);
		this.tick(target);
	}

	/** Target, teammates and the bot itself may have moved. */
	private boolean isStillWorthIt(final LivingEntity target) {
		Vec3 center = target.position();
		return this.blasts.isWorthIt(center, Vec3.atLowerCornerWithOffset(this.plan.cell, 0.5, 0.4, 0.5), this.blasts.alliesNear(center));
	}

	private static Vec3 aimPoint(final BlockPos cell) {
		return Vec3.atLowerCornerWithOffset(cell, 0.5, AIM_HEIGHT, 0.5);
	}

	/** Aims higher to make up for the arrow's drop: it loses 0.05 blocks per tick of speed each tick. */
	private void aimAt(final BlockPos cell, final double speed) {
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 aim = aimPoint(cell);
		Vec3 lifted = aim;
		for (int i = 0; i < 3; i++) {
			double ticks = eye.distanceTo(lifted) / speed;
			lifted = aim.add(0.0, 0.025 * ticks * ticks, 0.0);
		}

		this.bot.lookAt(lifted);
	}

	// ---- What is there ----

	private boolean isRail(final BlockPos cell) {
		return this.blasts.state(cell).is(Blocks.RAIL);
	}

	private boolean isFire(final BlockPos cell) {
		return this.blasts.state(cell).is(BlockTags.FIRE);
	}

	private boolean isSolid(final BlockPos cell) {
		return this.bot.terrain().isSolid(cell.getX(), cell.getY(), cell.getZ());
	}

	private boolean hasCart(final BlockPos cell) {
		return !this.level().getEntitiesOfClass(MinecartTNT.class, new AABB(cell).deflate(0.3, 0.0, 0.3)).isEmpty();
	}

	private ServerLevel level() {
		return this.bot.player().level();
	}

	void describe(final BotReport report) {
		report.topic("Minecarts");
		if (this.plan != null) {
			report.add("step", this.step).add("at", this.plan.cell.toShortString()).add(this.plan.crossbow ? "crossbow" : "bow").add(this.plan.log == null ? "no cover" : "behind a log");
		} else {
			report.add(this.withBow + " with the bow").add(this.withCrossbow + " with the crossbow").add(this.withCover + " behind a log").add("last", this.lastResult).ready("next", this.nextAt).until("sword only", this.meleeUntil);
		}

		report.addIf(this.loading, "loading the crossbow");
		if (this.bot.tuning().tmXbow) {
			report.ready("crossbow", this.nextCrossbowAt);
		}
	}
}
