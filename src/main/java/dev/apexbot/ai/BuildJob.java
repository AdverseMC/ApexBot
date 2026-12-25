package dev.apexbot.ai;

import dev.apexbot.ai.BuildSpots.Spot;
import dev.apexbot.build.BlockWork;
import dev.apexbot.build.BlockWork.Kind;
import dev.apexbot.build.BlockWork.Step;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.BuildSite.Cell;
import dev.apexbot.build.Supplies;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One bot's part in a {@link BuildSite}. Again and again, it asks for a block, goes where it can reach it, and clicks. In creative mode it flies. In
 * survival mode it walks, and climbs on scaffolding to get higher up. That stays where it is, so that everyone can use it again.
 */
final class BuildJob {
	/** As fast as a player who clicks again and again. */
	private static final int CLICK_TICKS = 2;
	/** Clicks that change nothing, before the bot tries something else. */
	private static final int CLICKS = 3;
	private static final int ASK_AGAIN = 4;
	/** Perhaps there is something to do again soon, so it is not worth flying off before that. */
	private static final int IDLE_TICKS = 40;
	/** At a spot for this long without a way to place the block the right way round, any way will do. It is turned afterwards. */
	private static final int TURN_TICKS = 3;
	/** Close enough to a spot to see whether it is a good one. */
	private static final double ARRIVED = 0.3;
	/** Ticks at a spot, to get to the middle of it, or until somebody has gone out of the way. */
	private static final int PATIENCE = 20;
	private static final int TRAVEL_TICKS = 100;
	/** Not getting anywhere for this long means that there is no way on foot. */
	private static final int STUCK_TICKS = 30;
	/** The same in the air: somebody has built something across the way. */
	private static final int STUCK_FLYING_TICKS = 10;
	/** After this many bad spots, another block comes first. */
	private static final int BAD_SPOTS = 4;
	/** After not getting to this many spots on foot, somebody else has to try. Everyone may be waiting for this block. */
	private static final int LOST_WAYS = 2;
	/** Longer, for every block of the way. */
	private static final int TICKS_PER_BLOCK = 10;
	/** So close to the middle of a column, the bot fits between the blocks beside it. */
	private static final double CENTERED = 0.12;
	/** On the way down through scaffolding, let go this far above the right height, because the key takes a moment. */
	private static final double STOP_EARLY = 0.35;
	/** Off a roof is quicker than any other way down, and does not hurt builders. */
	static final int DEEPEST_DROP = 48;

	private final ApexBot bot;
	private final UUID id;
	private final Footwork footwork;
	private final BuildSite site;
	private final Consumer<String> report;
	private final BuildAim aim;
	private final BuildSpots spots;
	private final Hover hover;
	private final Climb climb;

	private @Nullable Cell cell;
	private @Nullable Spot spot;
	/** Where the bot has to climb first to get to the spot, if that is on a roof. */
	private @Nullable Spot wayUp;
	/** It has to come down from the scaffolding it is on before it goes anywhere. */
	private boolean downFirst;
	private final Set<BlockPos> badSpots = new HashSet<>();
	/** How many of those it did not even get to. */
	private int lostWays;
	/** When the bot has to have reached the spot. */
	private long travelUntil;
	/** Where it was when it last got anywhere, and when. */
	private Vec3 lastPlace = Vec3.ZERO;
	/** Where it has been on its way to the spot. */
	private final Set<BlockPos> visited = new HashSet<>();
	private long lastMovedAt;
	/** The last block it broke to get through. */
	private @Nullable BlockPos opened;
	/** When it got there, or -1. */
	private long arrivedAt = -1L;
	/** What was there at the last click. */
	private @Nullable BlockState before;
	/** How many have changed nothing. */
	private int clicks;
	private long nextClickAt;
	private long askAt;
	/** Since when there has been nothing to do, or -1. */
	private long idleSince = -1L;
	/** Since when somebody has been standing where the block has to go, or on the scaffolding that has to go, or -1. */
	private long occupiedSince = -1L;
	/** Where the bot has clicked to put scaffolding. */
	private @Nullable BlockPos scaffolded;

	/** @param report is told why this bot has stopped, unless the whole build is over */
	BuildJob(final ApexBot bot, final Footwork footwork, final BuildSite site, final Consumer<String> report) {
		this.bot = bot;
		this.id = bot.body().uuid();
		this.footwork = footwork;
		this.site = site;
		this.report = report;
		this.aim = new BuildAim(bot.player());
		this.spots = new BuildSpots(bot, site, this.aim);
		this.hover = new Hover(bot);
		this.climb = new Climb(bot, footwork, false);
	}

	BuildSite site() {
		return this.site;
	}

	private boolean flies() {
		return this.bot.player().getAbilities().mayfly;
	}

	private long now() {
		return this.bot.now();
	}

	// ---- The tick ----

	/** @return false once it is over */
	boolean tick() {
		if (this.bot.player().level() != this.site.level()) {
			this.report.accept("is in another dimension and has stopped building");
			return false;
		}

		this.site.tick(this.now());
		if (this.site.isOver()) {
			this.stop();
			return false;
		}

		if (this.flies()) {
			this.bot.controls().fly(true);
		}

		this.checkScaffolding();
		if (this.isOnScaffolding()) {
			// It would sneak at the edge, and go down with that
			this.bot.leap();
		}

		if (this.opened != null && this.site.level().getBlockState(this.opened).canBeReplaced()) {
			this.site.reopen(this.opened);
			this.opened = null;
		}

		Step step = this.chooseCell();
		this.idleSince = step != null ? -1L : this.idleSince < 0L ? this.now() : this.idleSince;
		if (step == null) {
			this.standAside();
		} else if (!this.work(step)) {
			this.travel(step);
		}

		this.climb.endTick();
		return true;
	}

	/** Lets go of everything. */
	void stop() {
		this.climb.reset();
		this.bot.controls().fly(false);
	}

	/** Makes sure there is something to do. @return the next step for it, or null if there is nothing right now */
	private @Nullable Step chooseCell() {
		// Often a block needs only one click, so the next one can begin in the same tick
		for (int i = 0; i < 2; i++) {
			if (this.cell == null || !this.site.renew(this.cell, this.id, this.now())) {
				this.take(null);
				if (this.now() < this.askAt) {
					return null;
				}

				this.take(this.site.claim(this.id, this.bot.player().getEyePosition(), this.now(), this::isInReach));
				if (this.cell == null) {
					this.askAt = this.now() + ASK_AGAIN;
					return null;
				}
			}

			if (this.clicks > 0) {
				this.site.turn(this.cell);
			}

			Step step = this.site.step(this.cell);
			if (step.kind() == Kind.DONE) {
				this.site.settle(this.cell, this.now());
			} else if (step.kind() == Kind.WAIT) {
				this.site.postpone(this.cell, this.now());
			} else {
				boolean changed = this.site.level().getBlockState(this.cell.pos()) != this.before;
				// A click that put something else there counts as a failure, or this could go on forever
				boolean wrong = changed && this.clicks > 0 && step.kind() == Kind.DIG;
				if (changed && !wrong) {
					this.clicks = 0;
				}

				if (this.clicks < CLICKS && !wrong) {
					this.supply(itemFor(step));
					return step;
				}

				this.site.postpone(this.cell, this.now());
			}

			this.take(null);
		}

		return null;
	}

	private void take(final @Nullable Cell next) {
		this.cell = next;
		this.clicks = 0;
		this.occupiedSince = -1L;
		this.badSpots.clear();
		this.lostWays = 0;
		this.leaveSpot();
	}

	private void leaveSpot() {
		this.spot = null;
		this.site.goTo(this.id, null);
		this.wayUp = null;
		this.visited.clear();
		this.arrivedAt = -1L;
		this.hover.reset();
	}

	// ---- Items ----

	/** Air for a bare hand or a tool. */
	private static Item itemFor(final Step step) {
		// Without an item, any block will do
		return step.onNeighbour() && step.item() == Items.AIR ? Items.DIRT : step.item();
	}

	/** What to hold for a step. Empty for a bare hand or a tool. */
	private ItemStack stackFor(final Step step) {
		return itemFor(step) == Items.AIR ? ItemStack.EMPTY : new ItemStack(itemFor(step));
	}

	/** In survival mode, builders are given more of whatever has run out. */
	private void supply(final Item item) {
		if (item != Items.AIR && !this.bot.player().hasInfiniteMaterials() && this.bot.find(stack -> stack.is(item)) < 0) {
			Supplies.give(this.bot.player().getInventory(), item);
		}
	}

	private void hold(final Step step) {
		if (step.kind() == Kind.DIG) {
			this.holdToolFor(this.site.level().getBlockState(this.cell.pos()));
		} else if (step.kind() == Kind.USE && step.item() == Items.AIR) {
			int free = this.bot.find(ItemStack::isEmpty, 0, Hotbar.MAIN_START);
			if (free >= 0) {
				this.bot.controls().selectSlot(free);
			} else {
				// A tool does nothing to a door or a repeater
				this.bot.controls().takeFromCreative(ItemStack.EMPTY);
			}
		} else {
			this.hold(this.stackFor(step));
		}
	}

	private void hold(final ItemStack wanted) {
		Predicate<ItemStack> same = stack -> ItemStack.isSameItem(stack, wanted);
		int selected = this.bot.controls().selectedSlot();
		if (this.bot.has(selected, same)) {
			return;
		}

		int slot = this.bot.find(same);
		if (slot >= Hotbar.MAIN_START) {
			this.bot.controls().swapItems(slot, selected);
		} else if (slot >= 0) {
			this.bot.controls().selectSlot(slot);
		} else {
			this.bot.controls().takeFromCreative(wanted);
		}
	}

	private void holdToolFor(final BlockState block) {
		int best = -1;
		float bestSpeed = 0.0F;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			ItemStack stack = this.bot.item(slot);
			// In creative mode, swords break nothing. With scaffolding in hand, one cannot click through scaffolding
			float speed = stack.is(ItemTags.SWORDS) || stack.is(Items.SCAFFOLDING) ? 0.0F : stack.getDestroySpeed(block) + (slot == this.bot.controls().selectedSlot() ? 0.01F : 0.0F);
			if (speed > bestSpeed) {
				best = slot;
				bestSpeed = speed;
			}
		}

		if (best >= Hotbar.MAIN_START) {
			this.bot.controls().swapItems(best, this.bot.controls().selectedSlot());
		} else if (best >= 0) {
			this.bot.controls().selectSlot(best);
		}
	}

	// ---- Clicking ----

	/** Whether the bot can do what is next for a block without going anywhere. */
	private boolean isInReach(final Cell other) {
		Step step = this.site.step(other);
		return !this.isInTheWay(other) && !this.site.isScaffolding(other.pos())
			&& this.aim.find(this.bot.player().getEyePosition(), other, step, this.stackFor(step), this.sneaks(step), false) != null;
	}

	private boolean isInTheWay(final Cell other) {
		return this.bot.player().getBoundingBox().intersects(new AABB(other.pos()));
	}

	private boolean sneaks(final Step step) {
		return step.onNeighbour() && !this.isOnScaffolding();
	}

	/** Whether somebody else is where the block has to go. */
	private boolean isOccupied() {
		return !this.cell.wanted().getCollisionShape(this.site.level(), this.cell.pos()).isEmpty()
			&& !this.site.level().getEntities(this.bot.player(), new AABB(this.cell.pos()), entity -> entity.blocksBuilding && entity.isAlive()).isEmpty();
	}

	/** Does the step from where the bot is. @return false if that is not possible from here */
	private boolean work(final Step step) {
		boolean arrived = this.spot == null || this.arrivedAt >= 0L;
		// Whoever flies can click on the way
		if (!arrived && !this.flies() || this.isInTheWay(this.cell)) {
			return false;
		}

		boolean isScaffolding = this.site.isScaffolding(this.cell.pos());
		BlockPos here = this.bot.player().blockPosition();
		if (isScaffolding && this.isOnScaffolding() && here.getX() == this.cell.pos().getX() && here.getZ() == this.cell.pos().getZ()) {
			this.climbDown();
			return true;
		}

		boolean sneaks = this.sneaks(step);
		boolean anyWay = this.arrivedAt >= 0L && this.now() - this.arrivedAt >= TURN_TICKS;
		Vec3 point = this.aim.find(this.bot.player().getEyePosition(), this.cell, step, this.stackFor(step), sneaks, anyWay);
		if (point == null) {
			return false;
		} else if (isScaffolding && this.isInUse(this.cell.pos())) {
			// Not for long, because that one may be waiting for this bot in turn. A fall does not hurt builders
			this.occupiedSince = this.occupiedSince < 0L ? this.now() : this.occupiedSince;
			if (this.now() - this.occupiedSince < PATIENCE) {
				return true;
			}
		}

		this.hold(step);
		this.bot.lookAt(point);
		if (this.flies()) {
			Vec3 place = this.spot == null || !arrived ? this.bot.position() : Hover.in(this.spot.feet());
			if (sneaks) {
				this.hover.sneak(place);
			} else {
				this.hover.steer(place);
			}
		} else if (sneaks) {
			this.bot.pressSneaking(0, 0);
		}

		if (this.bot.player().isShiftKeyDown() != sneaks) {
			// From the next tick on
			return true;
		}

		if (step.kind() == Kind.PLACE && this.isOccupied()) {
			this.occupiedSince = this.occupiedSince < 0L ? this.now() : this.occupiedSince;
			if (this.now() - this.occupiedSince > PATIENCE) {
				this.site.release(this.cell, this.now());
				this.take(null);
			}

			return true;
		}

		if (!(this.bot.controls().crosshair() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
			|| !(step.onNeighbour() ? hit.getBlockPos().relative(hit.getDirection()) : hit.getBlockPos()).equals(this.cell.pos())) {
			// Somebody is in the way, or something has just been built there
			return this.arrivedAt >= 0L && this.now() - this.arrivedAt < PATIENCE;
		}

		if (step.kind() == Kind.DIG) {
			this.dig();
		} else if (this.now() >= this.nextClickAt) {
			this.bot.controls().useOn(hit.getBlockPos(), hit.getDirection());
			this.nextClickAt = this.now() + CLICK_TICKS;
			this.before = this.site.level().getBlockState(this.cell.pos());
			this.clicks++;
		}

		return true;
	}

	/** Breaks the block under the crosshair, however long it takes. */
	private void dig() {
		BlockState block = this.site.level().getBlockState(this.cell.pos());
		if (block.getDestroyProgress(this.bot.player(), this.site.level(), this.cell.pos()) <= 0.0F) {
			// Bedrock, for example
			this.site.postpone(this.cell, this.now());
			this.take(null);
			return;
		}

		this.bot.holdAttack();
		this.site.keepGoing(this.now());
	}

	// ---- Getting there ----

	private void travel(final Step step) {
		if (this.spot != null && (this.now() > this.travelUntil || (this.arrivedAt >= 0L ? this.now() - this.arrivedAt > PATIENCE : this.isStuck()))) {
			this.lostWays += this.arrivedAt < 0L && !this.flies() ? 1 : 0;
			this.badSpots.add(this.spot.feet());
			this.leaveSpot();
		}

		if (this.spot == null) {
			if (!this.site.mayPlan()) {
				this.stay();
				return;
			}

			this.lastMovedAt = this.now();
			this.spot = this.badSpots.size() >= BAD_SPOTS || this.lostWays >= LOST_WAYS ? null : this.spots.find(this.cell, step, this.stackFor(step), this.flies(), this.badSpots);
			if (this.spot == null) {
				this.site.unreachable(this.cell, this.id, this.now());
				this.take(null);
				this.stay();
				return;
			}

			this.site.goTo(this.id, this.spot.feet());
			this.wayUp = this.flies() ? null : this.spots.wayUpTo(this.spot);
			this.downFirst = !this.flies() && this.spots.beginsDown(this.wayUp == null ? this.spot : this.wayUp);
			double distance = Vec3.atBottomCenterOf(this.spot.feet()).distanceTo(this.bot.position());
			int climbing = this.spot.height() + (this.wayUp == null ? 0 : this.wayUp.height());
			this.travelUntil = this.now() + TRAVEL_TICKS + (long)(TICKS_PER_BLOCK * (distance + 3 * climbing));
		}

		boolean arrived = this.flies() ? this.flyTo(this.spot) : this.walkTo(this.spot);
		if (arrived && this.arrivedAt < 0L) {
			this.arrivedAt = this.now();
		}
	}

	private boolean isStuck() {
		// On foot, it could go up and down in the same place forever
		if (this.flies() ? this.bot.position().distanceTo(this.lastPlace) > 0.5 : this.visited.add(this.bot.player().blockPosition())) {
			this.lastPlace = this.bot.position();
			this.lastMovedAt = this.now();
		}

		return this.now() - this.lastMovedAt > (this.flies() ? STUCK_FLYING_TICKS : STUCK_TICKS);
	}

	private boolean flyTo(final Spot target) {
		if (!this.hover.flyTo(target.feet(), this.site::canReopen)) {
			this.badSpots.add(target.feet());
			this.leaveSpot();
			return false;
		}

		if (this.hover.obstacle() != null) {
			this.openUp(this.hover.obstacle());
			return false;
		}

		return this.bot.position().distanceTo(Hover.in(target.feet())) < ARRIVED;
	}

	/** Breaks a block of the build that is in the way. Someone puts it back later. */
	private void openUp(final BlockPos obstacle) {
		this.holdToolFor(this.site.level().getBlockState(obstacle));
		this.bot.lookAt(Vec3.atCenterOf(obstacle));
		if (this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && this.site.canReopen(hit.getBlockPos())) {
			this.opened = hit.getBlockPos();
			this.bot.holdAttack();
		}
	}

	private void stay() {
		if (this.flies()) {
			this.hover.steer(this.bot.position());
		}
	}

	/** Nothing to do right now, so do not be in the way of the others. */
	private void standAside() {
		if (this.flies()) {
			boolean inTheWay = BlockPos.betweenClosedStream(this.bot.player().getBoundingBox()).anyMatch(this.site::isOpen);
			if (!inTheWay && this.now() - this.idleSince < IDLE_TICKS || !this.hover.flyTo(this.spots.aside(true), pos -> false)) {
				this.stay();
			}
		} else if (this.isOnScaffolding()) {
			this.climbDown();
		} else if (BlockPos.betweenClosedStream(this.bot.player().getBoundingBox()).anyMatch(this.site::isScaffolding)) {
			// It can only be taken away when nobody is in it
			BlockPos free = this.spots.besideScaffolding();
			if (free != null) {
				this.footwork.walkTo(Vec3.atBottomCenterOf(free), false, DEEPEST_DROP);
			}
		} else if (this.site.bounds().inflate(0.5, 2.0, 0.5).intersects(this.bot.player().getBoundingBox())) {
			this.bot.dareDrop(DEEPEST_DROP);
			this.footwork.walkTo(Vec3.atBottomCenterOf(this.spots.aside(false)), false, DEEPEST_DROP);
		}
	}

	private boolean walkTo(final Spot target) {
		if (this.wayUp != null) {
			if (this.climbTo(this.wayUp)) {
				this.wayUp = null;
			}

			return false;
		}

		return this.climbTo(target);
	}

	/** Goes to the bottom of the column, and up on scaffolding from there if the feet have to be higher. */
	private boolean climbTo(final Spot target) {
		BlockPos here = this.bot.player().blockPosition();
		boolean sameColumn = here.getX() == target.feet().getX() && here.getZ() == target.feet().getZ();
		boolean climbing = target.height() > 0;
		double up = target.feet().getY() - this.bot.position().y;
		// From the top, it may also go on to a roof
		this.downFirst &= this.isOnScaffolding() || !this.bot.player().onGround();
		boolean leaves = !sameColumn && (target.ground() < here.getY() || this.downFirst) && !this.climb.isActive();
		if (this.isOnScaffolding() && (leaves || sameColumn && (up < -STOP_EARLY || up > 0.0 && !this.isHighEnough(target)))) {
			this.climbDown();
			return false;
		}

		Vec3 way = Vec3.atBottomCenterOf(target.feet()).subtract(this.bot.position());
		if (!sameColumn) {
			Vec3 bottom = Vec3.atBottomCenterOf(target.bottom());
			if (!this.climb.tick(bottom, 0.0)) {
				this.bot.dareDrop(DEEPEST_DROP);
				this.footwork.walkTo(bottom, way.horizontalDistance() > 3.0, DEEPEST_DROP);
			}

			return false;
		}

		if (way.horizontalDistance() > (climbing ? CENTERED : ARRIVED)) {
			this.toMiddle(way);
			return false;
		}

		if (climbing && up > 0.0) {
			if (this.isHighEnough(target)) {
				this.bot.press(0, 0, true, false);
			} else if (this.bot.player().onGround()) {
				this.putScaffolding(target);
			}

			return false;
		}

		// A little closer to the middle, until it works
		if (!climbing && way.horizontalDistance() > 0.05) {
			this.toMiddle(way);
		}

		return this.bot.player().onGround();
	}

	private void toMiddle(final Vec3 way) {
		if (this.isOnScaffolding()) {
			this.footwork.walk(way, false);
		} else {
			this.footwork.sneak(way);
		}
	}

	// ---- Scaffolding ----

	/** Standing on top of it, or climbing in it. At the bottom, the bot can sneak as anywhere else. */
	private boolean isOnScaffolding() {
		return this.spots.isOnScaffolding(this.bot.player().blockPosition());
	}

	/** The first place without scaffolding, from there upwards. */
	private BlockPos topOf(final BlockPos bottom) {
		BlockPos top = bottom;
		while (this.bot.terrain().isScaffolding(top)) {
			top = top.above();
		}

		return top;
	}

	private boolean isHighEnough(final Spot target) {
		return this.topOf(target.bottom()).getY() >= target.feet().getY();
	}

	/** Puts one more on top of the column, from inside of it at the bottom. */
	private void putScaffolding(final Spot target) {
		BlockPos top = this.topOf(target.bottom());
		if (!this.site.level().getBlockState(top).canBeReplaced()) {
			this.badSpots.add(target.feet());
			this.leaveSpot();
			return;
		}

		this.supply(Items.SCAFFOLDING);
		this.hold(new ItemStack(Items.SCAFFOLDING));
		int height = top.getY() - target.ground();
		// From below its eyes, the bot has to sneak to put the next one on top. With its eyes inside of one, it has to look at a side.
		// The first one may stand on a barrel, which would open
		boolean sneaks = height == 1 || height == 0 && BlockWork.reactsToClick(this.site.level(), top.below());
		if (height <= 1) {
			this.bot.lookDown();
		} else {
			this.bot.controls().look(this.bot.player().getYRot(), 0.0F);
		}

		if (sneaks) {
			this.bot.pressSneaking(0, 0);
		}

		if (this.bot.player().isShiftKeyDown() == sneaks && this.now() >= this.nextClickAt && this.bot.controls().crosshair() instanceof BlockHitResult hit
			&& hit.getType() == HitResult.Type.BLOCK && top.equals(this.placeOfScaffolding(hit, sneaks))) {
			this.bot.controls().useOn(hit.getBlockPos(), hit.getDirection());
			this.nextClickAt = this.now() + CLICK_TICKS;
			this.scaffolded = top;
			this.site.tryScaffolding(top);
		}
	}

	/** Where a click puts scaffolding. On other scaffolding it goes on top of the column, or to the side, by the rules of {@code ScaffoldingBlockItem}. */
	private BlockPos placeOfScaffolding(final BlockHitResult hit, final boolean sneaks) {
		BlockPos pos = this.bot.terrain().isScaffolding(hit.getBlockPos()) ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
		if (!this.bot.terrain().isScaffolding(pos)) {
			return pos;
		}

		Direction clicked = hit.isInside() ? hit.getDirection().getOpposite() : hit.getDirection();
		Direction side = sneaks ? clicked : hit.getDirection() == Direction.UP ? this.bot.player().getDirection() : Direction.UP;
		return side == Direction.UP ? this.topOf(pos) : pos.relative(side);
	}

	/** Remembers what has to be taken away at the end. */
	private void checkScaffolding() {
		if (this.scaffolded != null && this.bot.terrain().isScaffolding(this.scaffolded)) {
			this.site.addScaffolding(this.scaffolded);
			this.site.keepGoing(this.now());
			this.lastMovedAt = this.now();
		}

		this.scaffolded = null;
	}

	/** Slides down in the middle of the column. */
	private void climbDown() {
		Vec3 way = Vec3.atBottomCenterOf(this.bot.player().blockPosition()).subtract(this.bot.position());
		if (way.horizontalDistance() > CENTERED) {
			// Not sneaking, or it would never leave a block beside the column
			this.footwork.walk(way, false);
		} else {
			this.bot.pressSneaking(0, 0);
		}
	}

	/** Whether someone else is in the scaffolding above this, and would fall down with it. Whoever stands at the bottom would not. */
	private boolean isInUse(final BlockPos bottom) {
		int top = this.topOf(bottom).getY();
		return this.site.level().players().stream().anyMatch(
			player -> player != this.bot.player() && !player.isSpectator() && player.blockPosition().atY(0).equals(bottom.atY(0)) && player.getY() > bottom.getY() + 0.5 && player.getY() < top + 1.0
		);
	}

	void describe(final BotReport report) {
		report.topic("Building").add(this.site.name()).add(this.site.describe());
		if (this.cell != null) {
			report.add("block", this.cell.pos().toShortString()).add("step", this.site.step(this.cell).kind()).addIf(this.spot != null, "going there").add("clicks", this.clicks);
		}
	}
}
