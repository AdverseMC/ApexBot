package dev.apexbot.ai;

import dev.apexbot.ai.BuildSpots.Spot;
import dev.apexbot.ai.nav.DigPath;
import dev.apexbot.build.BlockWork;
import dev.apexbot.build.BlockWork.Kind;
import dev.apexbot.build.BlockWork.Step;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.BuildSite.Cell;
import dev.apexbot.build.Supplies;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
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
	/** How often to look for the way again while flying out of the way of the others. */
	private static final int LOOK_AGAIN_TICKS = 20;
	/** How long to try to get out of scaffolding to the side. */
	private static final int STEP_ASIDE_TICKS = 100;
	/** Before looking for a way out of the build again, and the same if there was none. It takes long. */
	private static final int LEAVE_AGAIN_TICKS = 60;
	private static final int NO_WAY_OUT_TICKS = 300;
	/** At a spot for this long without a way to place the block the right way round, any way will do. It is turned afterwards. */
	private static final int TURN_TICKS = 3;
	/** Close enough to a spot to see whether it is a good one. */
	private static final double ARRIVED = 0.3;
	/** Ticks at a spot, to get to the middle of it, or until somebody has gone out of the way. */
	private static final int PATIENCE = 20;
	/** So long after the last moment of mining it still counts as mining. */
	private static final int MINING_TICKS = 2;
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
	/** How many steps of a long way to walk at a time, and how close to the end of them to go on with the next ones. */
	private static final int STRETCH = 12;
	private static final double NEXT_STRETCH = 3.0;
	/** So close to the middle of a column, the bot fits between the blocks beside it. */
	private static final double CENTERED = 0.12;
	/** On the way down through scaffolding, let go this far above the right height, because the key takes a moment. */
	private static final double STOP_EARLY = 0.35;
	/** Falling further than this hurts. To get down from higher up, they use scaffolding. */
	static final int DEEPEST_DROP = 3;
	/** So close to the top of scaffolding, someone may step on it before all of it has come down. */
	private static final double ABOUT_TO_CLIMB = 4.0;
	/** Scaffolding holds other scaffolding so far beside it. */
	private static final double HOLDS_ACROSS = 7.0;
	/** Slower than this, in blocks per tick, it is not going there. */
	private static final double STANDING_STILL = 0.02;
	/** After finding no way to this many blocks in a row, a bot that is locked in digs its way out. While clearing up, one is enough. */
	private static final int NO_WAYS = 2;
	/** Before looking for a way to dig again, after there was none. It takes long. */
	private static final int DIG_AGAIN_TICKS = 200;
	/** While somebody else digs the way out. */
	private static final int WAIT_TICKS = 20;
	/** So long, a block that somebody digs a way to is left to that bot. */
	private static final int DIGGING_TICKS = 600;
	private static final int FULL = 20;
	/** How far it gets in the next tick, and how many ticks of its speed it slides on after that. */
	private static final double NEXT_STEP = 0.15;
	private static final double SLIDING = 2.0;
	private static final double SLIDING_IN_THE_AIR = 5.0;
	/** This close to lava, nobody stands still. */
	private static final double LAVA_CLOSE = 0.3;
	/** So far from where it mines, it walks back against the water. */
	private static final double DRIFTED = 0.15;
	/** This close to a deep drop, it sneaks. */
	private static final double CLOSE = 0.45;
	/** How far others could push it before it can do anything about it. */
	private static final double PUSHED = 1.0;
	/** How far down one can go without falling. */
	private static final double STEP = 0.6;
	/** So far from an edge, it stops running. */
	private static final List<Double> BRAKING = List.of(0.7, 1.3, 2.0, 2.7);
	/** Blocks per tick. Walking is slower than this. */
	private static final double RUNNING = 0.23;
	/** With less health than this, it stays where it is for a while, to heal. */
	private static final float BADLY_HURT = 10.0F;
	private static final int REST_TICKS = 60;
	private static final int REST_AGAIN_TICKS = 200;

	private final ApexBot bot;
	private final UUID id;
	private final Footwork footwork;
	private final BuildSite site;
	private final Consumer<String> report;
	private final BuildAim aim;
	private final BuildSpots spots;
	private final Hover hover;
	private final Climb climb;
	private final Tunnel tunnel;
	/** The last block it broke to get through. */
	private @Nullable BlockPos opened;
	/** To how many blocks in a row it has found no way. */
	private int noWays;
	private long digAgainAt;
	/** With nothing to do, it is on its way out of the build. Unlike digging, that can wait. */
	private boolean leaves;
	/** Where it was when it last looked for a way out. If it is still there, that way did not work. */
	private @Nullable BlockPos leftFrom;
	private long leaveAt;
	private long restUntil;

	private @Nullable Cell cell;
	private @Nullable Spot spot;
	/** Where the bot has to climb first to get to the spot, if that is on a roof. */
	private @Nullable Spot wayUp;
	/** The way on foot to the bottom of the spot, or of the way up, and how far along the bot is going right now. */
	private List<BlockPos> way = List.of();
	private int goingTo;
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
	/** When it got there, or -1. */
	private long arrivedAt = -1L;
	/** When it last broke something that takes more than a click. */
	private long minedAt = -1000L;
	/** Where it stood when it began. */
	private Vec3 minesAt = Vec3.ZERO;
	/** What was there at the last click. */
	private @Nullable BlockState before;
	/** How many have changed nothing. */
	private int clicks;
	private long nextClickAt;
	private long askAt;
	private long lookAgainAt;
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
		this.tunnel = new Tunnel(bot, footwork, this.climb, this::digThrough);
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
		} else {
			// Whatever hurts them heals, and they need no food
			this.bot.player().getFoodData().setFoodLevel(FULL);
			this.bot.player().getFoodData().setSaturation(FULL);
		}

		// It only walks and climbs, so there must be no gaps on its way
		this.bot.navigator().setJumps(false);
		// Many of them share narrow scaffolding, high up, and a push makes whoever is mining begin again. Anywhere else, whoever is in the way can be pushed aside
		this.bot.controls().setPushable(this.flies() || !this.isBesideDrop(PUSHED) && !this.isLavaIn(this.bot.player().getBoundingBox().inflate(PUSHED, 0.0, PUSHED)) && this.now() - this.minedAt > MINING_TICKS);
		// It looks out for edges by itself, because it must not sneak on scaffolding
		this.bot.leap();
		this.checkScaffolding();

		if (this.opened != null && this.site.level().getBlockState(this.opened).canBeReplaced()) {
			this.site.reopen(this.opened, this.now());
			this.opened = null;
			this.tunnel.keepGoing();
			this.site.keepGoing(this.now());
		}

		if (!this.flies() && this.leaveLava()) {
			return true;
		}

		if (this.tunnel.isActive() && !this.leaves) {
			this.site.keepBusy(this.now());
			this.tunnel.tick();
			this.site.digsAt(this.id, this.tunnel.isActive() ? this.bot.player().blockPosition() : null);
			this.climb.endTick();
			this.stayOnTop(DigPath.DEEPEST_DROP, true);
			this.stopBeforeLava();
			return true;
		}

		if (this.now() > this.restUntil + REST_AGAIN_TICKS && this.bot.player().getHealth() < BADLY_HURT && this.bot.player().onGround() && !this.flies()) {
			this.restUntil = this.now() + REST_TICKS;
		}

		if (this.now() < this.restUntil) {
			this.stayOnTop(DEEPEST_DROP, true);
			return true;
		}

		if (!this.flies() && this.breakWeb()) {
			return true;
		}

		boolean clicks = false;
		Step step = this.chooseCell();
		this.idleSince = step != null ? -1L : this.idleSince < 0L ? this.now() : this.idleSince;
		if (step == null) {
			this.standAside();
		} else {
			this.tunnel.stop();
			clicks = this.work(step);
			if (!clicks) {
				this.travel(step);
			}

			this.keepWayFree(step);
		}

		this.climb.endTick();
		// Some clicks do something else while it sneaks
		this.stayOnTop(DEEPEST_DROP, !clicks);
		this.stopBeforeLava();
		return true;
	}

	private boolean isLavaIn(final AABB box) {
		return BlockPos.betweenClosedStream(box.deflate(1.0E-4)).anyMatch(this.bot.terrain()::isLava);
	}

	/** Lava may flow to where it stands and mines. @return false if there is none, or no way out of it */
	private boolean leaveLava() {
		ServerPlayer player = this.bot.player();
		AABB body = player.getBoundingBox();
		boolean standsStill = player.getKnownMovement().horizontalDistance() < STANDING_STILL;
		if (!this.isLavaIn(standsStill ? body.inflate(LAVA_CLOSE, 0.0, LAVA_CLOSE) : body)) {
			return false;
		}

		BlockPos away = this.spots.awayFromLava();
		if (away == null) {
			return false;
		}

		this.leaveSpot();
		this.site.keepBusy(this.now());
		Vec3 way = Vec3.atBottomCenterOf(away).subtract(player.position());
		this.footwork.walk(way, way.y > STEP || this.bot.terrain().isLiquid(player.position()));
		return true;
	}

	/** It may have flowed across the way since that was planned. */
	private void stopBeforeLava() {
		ServerPlayer player = this.bot.player();
		Input keys = this.bot.keys();
		int forward = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
		int left = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
		if (this.flies() || forward == 0 && left == 0 || this.isLavaIn(player.getBoundingBox())) {
			return;
		}

		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 way = facing.scale(forward).add(Footwork.leftOf(facing).scale(left)).normalize();
		Vec3 speed = player.getKnownMovement().multiply(1.0, 0.0, 1.0);
		AABB next = player.getBoundingBox().move(way.scale(NEXT_STEP).add(speed.scale(SLIDING)));
		for (int down = 0; down <= DEEPEST_DROP; down++) {
			AABB there = next.move(0.0, -down, 0.0);
			if (this.isLavaIn(there)) {
				this.footwork.walk(speed.reverse(), false);
				this.bot.navigator().reset();
				this.leaveSpot();
				return;
			} else if (!this.site.level().noCollision(player, there.move(0.0, -0.1, 0.0))) {
				return;
			}
		}
	}

	/** A cobweb holds it in place, so that comes before everything else. @return false if it is in none */
	private boolean breakWeb() {
		BlockPos web = BlockPos.betweenClosedStream(this.bot.player().getBoundingBox()).filter(pos -> this.site.level().getBlockState(pos).is(Blocks.COBWEB)).map(BlockPos::immutable).findFirst().orElse(null);
		if (web == null) {
			return false;
		}

		this.site.keepBusy(this.now());
		this.supply(Items.SHEARS);
		this.holdToolFor(this.site.level().getBlockState(web));
		this.bot.lookAt(Vec3.atCenterOf(web));
		if (this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(web)) {
			this.opened = web;
			this.bot.holdAttack();
			this.site.keepGoing(this.now());
		}

		return true;
	}

	/** While it mines, nobody may build between it and the block, or around it. In creative mode that is over at once. */
	private void keepWayFree(final Step step) {
		if (this.cell == null || step.kind() != Kind.DIG || this.flies() || this.arrivedAt < 0L && !BlockWork.isHard(this.site.level(), this.cell.pos())) {
			return;
		}

		BlockPos feet = this.spot == null ? this.bot.player().blockPosition() : this.spot.feet();
		Vec3 eye = this.spot == null ? this.bot.player().getEyePosition() : this.spots.eyeAt(Vec3.atBottomCenterOf(feet), false, false);
		this.site.mines(this.id, feet, eye, this.cell.pos());
	}

	/** Lets go of everything. */
	void stop() {
		this.climb.reset();
		this.tunnel.stop();
		this.site.digsAt(this.id, null);
		this.hover.endSpectating();
		this.bot.controls().fly(false);
	}

	/** Makes sure there is something to do. @return the next step for it, or null if there is nothing right now */
	private @Nullable Step chooseCell() {
		// Often a block needs only one click, so the next one can begin in the same tick
		for (int i = 0; i < 2; i++) {
			if (this.cell == null || !this.site.renew(this.cell, this.id, this.now())) {
				if (this.cell != null) {
					this.take(null);
				}

				if (this.now() < this.askAt) {
					return null;
				}

				Cell next = this.site.claim(this.id, this.bot.player().getEyePosition(), this.now(), this::isInReach);
				if (next == null) {
					this.askAt = this.now() + ASK_AGAIN;
					return null;
				}

				this.take(next);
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
		if (item != Items.AIR && !this.flies() && this.bot.find(stack -> stack.is(item)) < 0) {
			Supplies.give(this.bot.player().getInventory(), item);
		}
	}

	private void hold(final Step step) {
		if (step.kind() == Kind.DIG) {
			BlockState block = this.site.level().getBlockState(this.cell.pos());
			if (block.is(Blocks.COBWEB)) {
				// Anything else takes 20 seconds
				this.supply(Items.SHEARS);
			}

			this.holdToolFor(block);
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
			&& this.aim.find(this.eye(step), other, step, this.stackFor(step), this.sneaks(step), false) != null;
	}

	private boolean isInTheWay(final Cell other) {
		return this.bot.player().getBoundingBox().intersects(this.placeOf(other));
	}

	/** Together with whoever stands on it if it is a trapdoor, because they would fall when it opens. */
	private AABB placeOf(final Cell other) {
		AABB place = new AABB(other.pos());
		return this.site.level().getBlockState(other.pos()).getBlock() instanceof TrapDoorBlock ? place.expandTowards(0.0, 0.1, 0.0) : place;
	}

	/** Not where its eyes are now, or it would see the place only until it sneaks. */
	private Vec3 eye(final Step step) {
		return this.spots.eyeAt(this.bot.position(), this.flies(), this.sneaks(step));
	}

	private boolean sneaks(final Step step) {
		return step.onNeighbour() && !this.isOnScaffolding();
	}

	/** Whether somebody else is where the block has to go, or on the trapdoor that is about to open. */
	private boolean isOccupied() {
		return !this.cell.wanted().getCollisionShape(this.site.level(), this.cell.pos()).isEmpty()
			&& !this.site.level().getEntities(this.bot.player(), this.placeOf(this.cell), entity -> entity.blocksBuilding && entity.isAlive() && !entity.isSpectator()).isEmpty();
	}

	/** Does the step from where the bot is. @return false if that is not possible from here */
	private boolean work(final Step step) {
		boolean arrived = this.spot == null || this.arrivedAt >= 0L;
		// Whoever flies can click on the way
		if (!arrived && !this.flies() || this.hover.isSpectator() || this.isInTheWay(this.cell)) {
			return false;
		}

		boolean isScaffolding = this.site.isScaffolding(this.cell.pos());
		BlockPos here = this.bot.player().blockPosition();
		if (this.spot == null && !this.flies() && step.kind() == Kind.DIG && BlockWork.isHard(this.site.level(), this.cell.pos()) && !here.below().equals(this.cell.pos())) {
			// It takes so long that going to the best place first is worth it, where nobody walks in between
			return false;
		}

		if (isScaffolding && this.spots.hangsInTheAir(here)) {
			// This may be what holds it
			return false;
		}

		if (isScaffolding && this.isOnScaffolding() && here.getX() == this.cell.pos().getX() && here.getZ() == this.cell.pos().getZ()) {
			this.climbDown();
			return true;
		}

		boolean sneaks = this.sneaks(step);
		boolean anyWay = this.arrivedAt >= 0L && this.now() - this.arrivedAt >= TURN_TICKS;
		Vec3 point = this.aim.find(this.eye(step), this.cell, step, this.stackFor(step), sneaks, anyWay);
		if (point == null) {
			return false;
		} else if (isScaffolding && this.isInUse(this.cell.pos()) || this.site.isScaffolding(this.cell.pos().above()) && this.isInUse(this.cell.pos().above())) {
			// Falling would hurt. That one may be waiting for this bot in turn, so something else comes first then
			this.waitForOthers();
			return true;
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

		if ((step.kind() == Kind.PLACE || step.kind() == Kind.USE) && this.isOccupied() || step.onNeighbour() && this.site.isInMinersWay(this.cell.pos(), this.id)) {
			this.waitForOthers();
			return true;
		}

		if (step.kind() == Kind.DIG && this.bot.controls().crosshair().getType() == HitResult.Type.ENTITY) {
			Vec3 free = this.aim.findPastOthers(this.eye(step), this.cell, step);
			this.bot.lookAt(free == null ? point : free);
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

	/** Somebody has to go away first. That should not take long, or else another block comes first. */
	private void waitForOthers() {
		this.occupiedSince = this.occupiedSince < 0L ? this.now() : this.occupiedSince;
		if (this.now() - this.occupiedSince > PATIENCE) {
			this.site.release(this.cell, this.now());
			this.take(null);
		}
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

		if (this.now() - this.minedAt > MINING_TICKS) {
			this.minesAt = this.spot == null ? this.bot.position() : Vec3.atBottomCenterOf(this.spot.feet());
		}

		Vec3 back = this.minesAt.subtract(this.bot.position());
		if (!this.flies() && this.bot.terrain().isLiquid(this.bot.position()) && back.horizontalDistance() > DRIFTED) {
			// Or the water would carry it away, and it would have to begin again
			Footwork.Step keys = this.footwork.keysFor(back);
			this.bot.press(keys.forward(), keys.left(), false, false);
		}

		this.bot.holdAttack();
		this.site.keepGoing(this.now());
		this.minedAt = this.now();
		if (this.arrivedAt >= 0L) {
			// Somebody may walk past. The patience for that begins anew
			this.arrivedAt = this.now();
		}
	}

	// ---- Getting there ----

	private void travel(final Step step) {
		if (this.spot != null && (this.now() > this.travelUntil || (this.arrivedAt >= 0L ? this.now() - this.arrivedAt > PATIENCE : this.isStuck()))) {
			this.lostWays += this.arrivedAt < 0L && !this.flies() ? 1 : 0;
			this.badSpots.add(this.spot.feet());
			this.leaveSpot();
		}

		if (this.spot == null) {
			if (!this.site.mayPlan(this.id)) {
				this.stay();
				return;
			}

			long start = System.nanoTime();
			this.lastMovedAt = this.now();
			boolean searches = this.badSpots.size() < BAD_SPOTS && this.lostWays < LOST_WAYS;
			this.spot = searches ? this.spots.find(this.cell, step, this.stackFor(step), this.flies(), this.badSpots) : null;
			boolean isCrowded = searches && this.spot == null && this.spots.isCrowded();
			boolean digs = this.spot == null && !isCrowded && this.badSpots.isEmpty() && this.digsAWay();
			this.site.hasPlanned(System.nanoTime() - start);
			if (digs) {
				this.take(null);
				return;
			}

			if (this.spot == null) {
				if (isCrowded) {
					this.site.waitForRoom(this.cell, this.now());
				} else if (!this.badSpots.isEmpty() || !this.spots.giveUp(this.cell)) {
					this.site.unreachable(this.cell, this.id, this.now());
				}

				this.take(null);
				this.stay();
				return;
			}

			this.noWays = 0;
			this.site.goTo(this.id, this.spot.feet());
			this.wayUp = this.flies() ? null : this.spots.wayUpTo(this.spot);
			this.downFirst = !this.flies() && this.spots.beginsDown(this.wayUp == null ? this.spot : this.wayUp);
			double distance = Vec3.atBottomCenterOf(this.spot.feet()).distanceTo(this.bot.position());
			int climbing = this.spot.height() + (this.wayUp == null ? 0 : this.wayUp.height());
			this.way = this.flies() ? List.of() : this.spots.wayTo((this.wayUp == null ? this.spot : this.wayUp).bottom());
			this.goingTo = 0;
			this.travelUntil = this.now() + TRAVEL_TICKS + (long)(TICKS_PER_BLOCK * (Math.max(distance, this.way.size()) + 3 * climbing));
		}

		boolean arrived = this.flies() ? this.flyTo(this.spot) : this.walkTo(this.spot);
		if (arrived && this.arrivedAt < 0L) {
			this.arrivedAt = this.now();
		}
	}

	/**
	 * With no way on foot, a bot in survival mode digs one: out of the build if it is locked in, or else to a block that nobody can get to.
	 *
	 * @return false if it should not, or cannot
	 */
	private boolean digsAWay() {
		if (this.flies() || !this.spots.hasNoWay()) {
			return false;
		}

		boolean locked = this.spots.isLockedIn();
		if (!locked && this.site.isClearingUp()) {
			// Not for helper blocks that nobody sees
			return false;
		} else if (locked ? ++this.noWays < NO_WAYS && !this.site.isClearingUp() : !this.site.hasFailed(this.cell)) {
			// While clearing up, the others may be locked in with it, and then nobody would try a second time
			return false;
		} else if (locked && this.site.leaveToOthers(this.cell, this.id)) {
			return true;
		} else if (locked && this.site.isDigging(this.spots::isInReach)) {
			// Then this one can go the same way
			this.site.release(this.cell, this.now());
			this.askAt = this.now() + WAIT_TICKS;
			return true;
		} else if (this.now() < this.digAgainAt) {
			return false;
		}

		List<BlockPos> path = locked ? this.spots.digOut() : this.spots.digIn(this.cell);
		if (path == null) {
			this.digAgainAt = this.now() + DIG_AGAIN_TICKS;
			return false;
		}

		this.site.release(this.cell, this.now());
		if (!locked) {
			this.site.reserve(this.cell, this.id, this.now() + DIGGING_TICKS);
		}

		this.noWays = 0;
		this.site.digsAt(this.id, this.bot.player().blockPosition());
		this.leaves = false;
		this.tunnel.start(path, DigPath.DEEPEST_DROP);
		return true;
	}

	/** Breaks a block of the build that is in the way. Someone puts it back later. */
	private void digThrough(final BlockPos block) {
		this.holdToolFor(this.site.level().getBlockState(block));
		this.bot.lookAt(Vec3.atCenterOf(block));
		if (this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && this.site.canDig(hit.getBlockPos())) {
			this.opened = hit.getBlockPos();
			this.bot.holdAttack();
			this.tunnel.keepGoing();
		}
	}

	/**
	 * On foot, it stops before it would walk or slide off an edge.
	 *
	 * @param maySneak whether to sneak near an edge even without going there, because others may push it off
	 */
	private void stayOnTop(final int maxDrop, final boolean maySneak) {
		ServerPlayer player = this.bot.player();
		boolean onScaffolding = this.isOnScaffolding() || this.bot.terrain().isScaffolding(player.getOnPos());
		Input keys = this.bot.keys();
		boolean inTheAir = !player.onGround();
		if (this.flies() || onScaffolding && keys.shift() || inTheAir && this.isDrop(0.0, 0.0, maxDrop + 1)) {
			return;
		}

		int forward = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
		int left = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 way = facing.scale(forward).add(Footwork.leftOf(facing).scale(left)).normalize();
		Vec3 speed = player.getKnownMovement();
		if ((keys.sprint() || keys.jump()) && BRAKING.stream().anyMatch(distance -> this.isDropAhead(way.scale(distance), maxDrop))) {
			// With a run-up, a jump would be too far
			this.bot.press(forward, left, keys.jump() && speed.horizontalDistance() < RUNNING, false);
		}

		boolean ahead = this.isDropAhead(way.scale(NEXT_STEP).add(speed.scale(inTheAir ? SLIDING_IN_THE_AIR : SLIDING)), maxDrop + (inTheAir ? 1 : 0));
		// Whoever sneaks can neither step down nor onto scaffolding
		boolean stepsDown = this.isDropAhead(way.scale(CLOSE), STEP) || this.isScaffoldingIn(this.below(way.x * CLOSE, way.z * CLOSE, STEP));
		boolean canWait = maySneak && !inTheAir && !keys.jump() && !stepsDown && (!onScaffolding || forward == 0 && left == 0);
		if (!ahead && !(canWait && this.isBesideDrop(CLOSE))) {
			return;
		}

		if (onScaffolding) {
			BlockPos middle = this.isOnScaffolding() ? player.blockPosition() : player.getOnPos();
			this.footwork.walk(Vec3.atBottomCenterOf(middle).subtract(player.position()), keys.jump());
		} else if (inTheAir) {
			// Back, or it would fly past what it has jumped on
			this.footwork.walk(speed.reverse(), false);
		} else {
			this.bot.pressSneaking(forward, left);
		}
	}

	/** Whether it would fall deep if it was that far away in one of the four directions. */
	private boolean isBesideDrop(final double distance) {
		return Direction.Plane.HORIZONTAL.stream().anyMatch(side -> this.isDrop(side.getStepX() * distance, side.getStepZ() * distance, DEEPEST_DROP));
	}

	private boolean isDropAhead(final Vec3 way, final double depth) {
		// The second and third are for walking along a wall
		return this.isDrop(way.x, way.z, depth) || this.isDrop(way.x, 0.0, depth) || this.isDrop(0.0, way.z, depth);
	}

	/** Whether there is nothing below the bot for that far, once it has moved a little. */
	private boolean isDrop(final double x, final double z, final double depth) {
		AABB below = this.below(x, z, depth);
		BlockPos there = BlockPos.containing(this.bot.position().add(x, 0.0, z));
		if (this.site.isComingDown(there) && this.isScaffoldingIn(below) && !there.equals(this.bot.player().blockPosition())) {
			return true;
		}

		// Scaffolding only seems to be nothing while the bot sneaks
		return this.site.level().noCollision(this.bot.player(), below) && !this.isScaffoldingIn(below);
	}

	private AABB below(final double x, final double z, final double depth) {
		AABB body = this.bot.player().getBoundingBox();
		return new AABB(body.minX + x, body.minY - depth - 0.1, body.minZ + z, body.maxX + x, body.minY - 0.01, body.maxZ + z);
	}

	private boolean isScaffoldingIn(final AABB box) {
		return BlockPos.betweenClosedStream(box).anyMatch(this.bot.terrain()::isScaffolding);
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
		if (!this.hover.flyTo(target.feet())) {
			this.badSpots.add(target.feet());
			this.leaveSpot();
			return false;
		}

		return !this.hover.isSpectator() && this.bot.position().distanceTo(Hover.in(target.feet())) < ARRIVED;
	}

	private void stay() {
		if (this.flies()) {
			this.hover.steer(this.bot.position());
		}
	}

	/** Nothing to do right now, so do not be in the way of the others. */
	private void standAside() {
		if (this.flies()) {
			if (this.now() >= this.lookAgainAt) {
				// Something may have been built across the way
				this.lookAgainAt = this.now() + LOOK_AGAIN_TICKS;
				this.hover.reset();
			}

			boolean inTheWay = BlockPos.betweenClosedStream(this.bot.player().getBoundingBox()).anyMatch(this.site::isOpen);
			if (!inTheWay && this.now() - this.idleSince < IDLE_TICKS || !this.hover.flyTo(this.spots.above())) {
				this.stay();
			}
		} else if (this.tunnel.isActive()) {
			this.site.keepBusy(this.now());
			this.tunnel.tick();
		} else if (this.isOnScaffolding() && !this.spots.hangsInTheAir(this.bot.player().blockPosition())) {
			this.climbDown();
		} else if (this.now() - this.idleSince < STEP_ASIDE_TICKS && BlockPos.betweenClosedStream(this.bot.player().getBoundingBox()).anyMatch(this.site::isScaffolding)) {
			// It can only be taken away when nobody is in it. If there is no room beside it, the bot leaves
			BlockPos free = this.spots.besideScaffolding();
			if (free != null) {
				this.footwork.walkTo(Vec3.atBottomCenterOf(free), false, DEEPEST_DROP);
			}
		} else if (this.site.bounds().inflate(0.5, 2.0, 0.5).intersects(this.bot.player().getBoundingBox())) {
			boolean inTheWay = BlockPos.betweenClosedStream(this.bot.player().getBoundingBox()).anyMatch(this.site::isOpen);
			if ((inTheWay || this.now() - this.idleSince >= IDLE_TICKS) && this.now() >= this.leaveAt && this.bot.player().onGround() && this.site.mayPlan(this.id)) {
				long start = System.nanoTime();
				List<BlockPos> wayOut = this.spots.wayOut();
				BlockPos here = this.bot.player().blockPosition();
				// Without anything to do outside, digging or a long fall is only worth it if nothing can be built where it stands
				List<BlockPos> digs = inTheWay && (wayOut.isEmpty() || here.equals(this.leftFrom)) ? this.spots.digOut() : null;
				this.leftFrom = here;
				this.leaves = digs == null && !wayOut.isEmpty();
				this.leaveAt = this.now() + (this.leaves || digs != null ? LEAVE_AGAIN_TICKS : NO_WAY_OUT_TICKS);
				this.site.isLockedIn(this.id, wayOut.isEmpty());
				this.site.hasPlanned(System.nanoTime() - start);
				if (digs == null) {
					this.tunnel.start(wayOut, DEEPEST_DROP);
				} else {
					this.tunnel.start(digs, DigPath.DEEPEST_DROP);
				}
			}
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
		if (this.isOnScaffolding() && !leaves && sameColumn && up > 0.0 && !this.isHighEnough(target) && this.bot.terrain().isScaffolding(BlockPos.containing(this.bot.player().getEyePosition()))) {
			// Inside of the column, just below its top, it can go on from there
			if (this.bot.player().onGround()) {
				this.putScaffolding(target);
			}

			return false;
		}

		if (this.isOnScaffolding() && (leaves || sameColumn && (up < -STOP_EARLY || up > 0.0 && !this.isHighEnough(target)))) {
			this.climbDown();
			return false;
		}

		Vec3 way = Vec3.atBottomCenterOf(target.feet()).subtract(this.bot.position());
		if (!sameColumn) {
			Vec3 bottom = Vec3.atBottomCenterOf(this.nextOnWay(target.bottom()));
			if (!this.climb.tick(bottom, 0.0)) {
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

	/** A place that is not far along the way. Looking for the whole way again and again would take long, and the search may not even get that far. */
	private BlockPos nextOnWay(final BlockPos end) {
		if (this.way.isEmpty() || !this.way.getLast().equals(end)) {
			return end;
		}

		int last = this.way.size() - 1;
		if (this.goingTo == 0 || Vec3.atBottomCenterOf(this.way.get(this.goingTo)).distanceTo(this.bot.position()) < NEXT_STRETCH) {
			this.goingTo = Math.min(last, this.goingTo + STRETCH);
			while (this.goingTo < last && this.bot.terrain().isScaffolding(this.way.get(this.goingTo))) {
				this.goingTo++;
			}
		}

		return this.way.get(this.goingTo);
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
		BlockPos feet = this.bot.player().blockPosition();
		// Not on a slab with scaffolding below it
		return this.spots.isOnScaffolding(feet)
			&& (this.bot.terrain().isScaffolding(feet) || this.site.level().getBlockState(feet).getCollisionShape(this.site.level(), feet).isEmpty());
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

	/** Puts one more on top of the column, from inside of it at the bottom or near the top. */
	private void putScaffolding(final Spot target) {
		BlockPos top = this.topOf(target.bottom());
		if (!this.site.level().getBlockState(top).canBeReplaced()) {
			this.badSpots.add(target.feet());
			this.leaveSpot();
			return;
		} else if (this.site.isInMinersWay(top, this.id)) {
			// If that takes long, it looks for another place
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
		} else if (!this.spots.hangsInTheAir(this.bot.player().blockPosition())) {
			this.bot.pressSneaking(0, 0);
		}
	}

	/**
	 * Whether someone else is in the scaffolding above this, and would fall down with it, or is about to step on it while it comes down. Whoever stands at
	 * the bottom would not. The same goes for scaffolding beside it that nothing else may hold. Nobody waits for someone who only stands near its top
	 * and cannot get there.
	 */
	private boolean isInUse(final BlockPos bottom) {
		BlockPos top = this.topOf(bottom);
		return this.site.level().players().stream().filter(player -> player != this.bot.player() && !player.isSpectator()).anyMatch(player -> {
			// Whoever climbs jumps at the top
			boolean isIn = player.blockPosition().atY(0).equals(bottom.atY(0)) && player.getY() > bottom.getY() + 0.5 && player.getY() < top.getY() + 2.0;
			boolean mayStepOn = player.getKnownMovement().horizontalDistance() > STANDING_STILL || this.site.mayComeDown(player.getUUID());
			boolean isHeld = player.blockPosition().closerThan(bottom.atY(player.getBlockY()), HOLDS_ACROSS) && this.spots.hangsInTheAir(player.blockPosition());
			return isIn || isHeld || mayStepOn && top.getY() - bottom.getY() > DEEPEST_DROP && player.position().distanceTo(Vec3.atBottomCenterOf(top)) < ABOUT_TO_CLIMB;
		});
	}

	void describe(final BotReport report) {
		report.topic("Building").add(this.site.name()).add(this.site.describe());
		if (this.cell != null) {
			report.add("block", this.cell.pos().toShortString()).add("step", this.site.step(this.cell).kind()).addIf(this.spot != null, "going there").add("clicks", this.clicks);
		}
	}
}
