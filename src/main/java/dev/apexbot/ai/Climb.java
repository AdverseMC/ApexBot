package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.config.Gamerule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Gets the bot to a target that it cannot simply walk to: up and down ladders, and where even the {@link Navigator} knows no way,
 * with blocks from its inventory. It jumps and puts them under its feet to get up, and sneaks backwards over a gap to bridge it.
 */
final class Climb {
	private enum Step {
		NONE, LADDER, BRIDGE, PILLAR
	}

	/** Usually the first in line to be free, and given back afterwards. */
	private static final int BLOCK_SLOT = 8;
	private static final int TIME_WITHOUT_PROGRESS = 60;
	private static final int PAUSE = 20;
	/** Before the next try, if this one got the bot nowhere. */
	private static final int PAUSE_AFTER_FAILURE = 200;
	private static final int MAX_BRIDGE = 48;
	/** From a bridge above a target further down than this, there is no way to it. */
	private static final double LOWEST_TARGET = 4.0;
	/** With the middle of the bot this far from the middle of the block it stands on, it sees the side of that block. */
	private static final double OVER_THE_EDGE = 0.6;
	private static final double NEXT_BLOCK = 0.7;
	/** A jump is 1.25 blocks high. */
	private static final double ROOM_FOR_BLOCK = 1.05;
	private static final int ANY_DROP = 60;

	private final ApexBot bot;
	private final Footwork footwork;
	/** Otherwise it only climbs what is there. */
	private final boolean builds;
	private Step step = Step.NONE;
	private boolean ticked;
	private long nextAt;
	private long progressAt;
	/** Where the item from the block slot is waiting, or -1. */
	private int borrowedFrom = -1;
	private int blockSlot;

	private long[] path = {};
	private int index;

	/** The block the bot stands on, or stood on when it jumped. */
	private BlockPos support = BlockPos.ZERO;
	private @Nullable BlockPos lastPlaced;
	private int placed;
	private double giveUpDistance;
	private double closeEnough;

	Climb(final ApexBot bot, final Footwork footwork) {
		this(bot, footwork, true);
	}

	/** @param builds whether it may use blocks from the inventory */
	Climb(final ApexBot bot, final Footwork footwork, final boolean builds) {
		this.bot = bot;
		this.footwork = footwork;
		this.builds = builds;
	}

	boolean isActive() {
		return this.step != Step.NONE;
	}

	/** It has got the bot closer just now. */
	boolean isHelping() {
		return this.isActive() && this.bot.now() == this.progressAt;
	}

	/** Call this at the end of each tick: if something more important has taken over, this stops. */
	void endTick() {
		if (!this.ticked && this.isActive()) {
			this.finish(PAUSE);
		}

		this.ticked = false;
	}

	void reset() {
		if (this.isActive()) {
			this.finish(0);
		}
	}

	private void finish(final int pause) {
		// If it holds something else by now, somebody needs that
		if (this.borrowedFrom >= 0 && (this.bot.item(BLOCK_SLOT).isEmpty() || this.bot.has(BLOCK_SLOT, BotItems.BUILDING_BLOCK))) {
			this.bot.controls().swapItems(BLOCK_SLOT, this.borrowedFrom);
		}

		this.borrowedFrom = -1;
		this.step = Step.NONE;
		this.nextAt = this.bot.now() + pause;
		this.bot.navigator().reset();
	}

	/**
	 * @param closeEnough within this distance, there is nothing to build for
	 * @return true while climbing or building
	 */
	boolean tick(final Vec3 target, final double closeEnough) {
		this.closeEnough = closeEnough;
		if (!this.isActive() && !this.start(target)) {
			return false;
		}

		this.ticked = true;
		if (this.bot.now() - this.progressAt > TIME_WITHOUT_PROGRESS) {
			this.finish(PAUSE_AFTER_FAILURE);
			return false;
		}

		if (this.isTooHurt()) {
			this.finish(PAUSE);
			return false;
		}

		// It knows what it is doing
		this.bot.dareDrop(ANY_DROP);
		switch (this.step) {
			case LADDER -> this.followLadder();
			case BRIDGE -> this.bridge(target);
			default -> this.pillar(target);
		}

		return this.isActive();
	}

	// ---- Starting ----

	private boolean start(final Vec3 target) {
		long now = this.bot.now();
		Navigator navigator = this.bot.navigator();
		if (now < this.nextAt
			|| !this.bot.rule(Gamerule.PATHFINDING)
			|| !this.bot.player().onGround() && !this.bot.player().onClimbable()
			|| this.isTooHurt()
			|| !navigator.isUpToDate(now)) {
			return false;
		}

		Vec3 pos = this.bot.position();
		this.progressAt = now;
		if (navigator.isClimbAhead(this.bot.terrain(), pos)) {
			this.path = navigator.restOfWalk();
			this.index = 0;
			this.step = Step.LADDER;
			return true;
		}

		if (!this.builds || !this.bot.player().onGround() || !this.bot.rule(Gamerule.BUILDING) || this.isInReach(target) || !navigator.isDeadEnd(this.bot.terrain(), target)) {
			return false;
		}

		this.nextAt = now + PAUSE;
		this.support = this.bot.player().getOnPos();
		if (!this.isSolid(this.support)) {
			return false;
		}

		double up = target.y - pos.y;
		Step next = up >= 2.0 ? Step.PILLAR : up > -LOWEST_TARGET && this.gapTowards(target) && !this.isRoofOver(target, this.support.relative(this.way(target))) ? Step.BRIDGE : Step.NONE;
		if (next == Step.NONE || next == Step.PILLAR && (this.isRoofed(pos) || this.countBlocks() < up - 1.0) || !this.holdBlocks()) {
			return false;
		}

		this.step = next;
		this.lastPlaced = null;
		this.placed = 0;
		this.giveUpDistance = Math.max(5.0, target.subtract(pos).horizontalDistance() + 3.0);
		return true;
	}

	/** In a fight, there are better things to do then. */
	private boolean isTooHurt() {
		return this.bot.isFighting() && this.bot.health() < this.bot.tuning().retreatHp;
	}

	/** Then this is a matter for the sword. */
	private boolean isInReach(final Vec3 target) {
		return target.distanceToSqr(this.bot.position()) < this.closeEnough * this.closeEnough
			&& this.bot.terrain().isClear(this.bot.position().add(0.0, 1.5, 0.0), target.add(0.0, 1.5, 0.0), 3);
	}

	private boolean isSolid(final BlockPos cell) {
		return this.bot.terrain().isSolid(cell.getX(), cell.getY(), cell.getZ());
	}

	private boolean isRoofed(final Vec3 pos) {
		return this.bot.terrain().isSolid(pos.x, pos.y + 2.01, pos.z);
	}

	/** Whether the next block towards the target is missing. A wall would need something else than a bridge. */
	private boolean gapTowards(final Vec3 target) {
		BlockPos next = this.support.relative(this.way(target));
		return !this.isSolid(next) && !this.isSolid(next.above()) && !this.isSolid(next.above(2));
	}

	/** Walling someone in would only make them harder to get to. */
	private boolean isRoofOver(final Vec3 target, final BlockPos cell) {
		double distance = Math.max(Math.abs(target.x - cell.getX() - 0.5), Math.abs(target.z - cell.getZ() - 0.5));
		return distance < (target.y < cell.getY() ? 2.5 : 0.5);
	}

	private Direction way(final Vec3 target) {
		double dx = target.x - this.support.getX() - 0.5;
		double dz = target.z - this.support.getZ() - 0.5;
		return Math.abs(dx) >= Math.abs(dz) ? dx > 0.0 ? Direction.EAST : Direction.WEST : dz > 0.0 ? Direction.SOUTH : Direction.NORTH;
	}

	private int countBlocks() {
		int count = 0;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			count += this.bot.has(slot, BotItems.BUILDING_BLOCK) ? this.bot.item(slot).getCount() : 0;
		}

		return count;
	}

	/** Selects the building blocks. When a stack is used up, the next one follows. */
	private boolean holdBlocks() {
		if (!this.isActive() || !this.bot.has(this.blockSlot, BotItems.BUILDING_BLOCK)) {
			int from = this.bot.find(BotItems.BUILDING_BLOCK);
			if (from < 0) {
				return false;
			}

			this.blockSlot = Math.min(from, BLOCK_SLOT);
			if (from > BLOCK_SLOT) {
				this.bot.controls().swapItems(from, BLOCK_SLOT);
				this.borrowedFrom = this.borrowedFrom < 0 ? from : this.borrowedFrom;
			}
		}

		this.bot.controls().selectSlot(this.blockSlot);
		return true;
	}

	// ---- Ladders ----

	private void followLadder() {
		Vec3 pos = this.bot.position();
		while (this.index < this.path.length && this.toCell(pos, this.index).horizontalDistanceSqr() < 0.2 && Math.abs(this.toCell(pos, this.index).y) < 0.6) {
			this.index++;
			this.progressAt = this.bot.now();
		}

		Terrain terrain = this.bot.terrain();
		// Nobody can stand in the air on top of a ladder, so head for the ledge behind it
		if (this.index + 1 < this.path.length
			&& BlockPos.getY(this.path[this.index + 1]) == BlockPos.getY(this.path[this.index])
			&& !terrain.isLadder(this.path[this.index])
			&& terrain.isLadder(BlockPos.offset(this.path[this.index], Direction.DOWN))
			&& terrain.isLadder(BlockPos.containing(pos).asLong())) {
			this.index++;
		}

		boolean done = this.bot.player().onGround() && !Navigator.hasClimb(this.path, Math.max(0, this.index - 1), this.index + 3);
		if (this.index >= this.path.length || done) {
			this.finish(1);
			return;
		}

		Vec3 way = this.toCell(pos, this.index);
		boolean up = way.y > 0.3;
		boolean down = way.y < -0.3;
		boolean forward = way.horizontalDistance() > (up ? 0.15 : down ? 0.25 : 0.0);
		this.bot.lookAt(new Vec3(pos.x + way.x, this.bot.player().getEyeY(), pos.z + way.z));
		// Whoever does not sneak stands on scaffolding as on any other block
		boolean sneak = down && terrain.isScaffolding(BlockPos.containing(pos.x, pos.y - 0.2, pos.z));
		this.bot.press(new Input(forward, false, false, false, up, sneak, false));
	}

	private Vec3 toCell(final Vec3 pos, final int at) {
		long cell = this.path[at];
		return new Vec3(BlockPos.getX(cell) + 0.5 - pos.x, BlockPos.getY(cell) - pos.y, BlockPos.getZ(cell) + 0.5 - pos.z);
	}

	// ---- Bridges ----

	private void bridge(final Vec3 target) {
		Vec3 pos = this.bot.position();
		Direction way = this.way(target);
		BlockPos next = this.support.relative(way);
		Vec3 offCentre = pos.subtract(Vec3.atBottomCenterOf(this.support));
		double along = offCentre.x * way.getStepX() + offCentre.z * way.getStepZ();
		boolean solid = this.isSolid(next);
		if (solid && along >= NEXT_BLOCK) {
			if (this.placed > 0 && !next.equals(this.lastPlaced)) {
				// Solid ground: across
				this.finish(1);
				return;
			}

			this.support = next;
			this.progressAt = this.bot.now();
			next = next.relative(way);
			along -= 1.0;
			solid = this.isSolid(next);
		}

		if (this.isRoofOver(target, next) || pos.y < this.support.getY() + 0.5 || this.placed >= MAX_BRIDGE || this.isInReach(target)
			|| this.isSolid(next.above()) || this.isSolid(next.above(2)) || !this.holdBlocks()) {
			this.finish(PAUSE);
			return;
		}

		Vec3 forward = way.getUnitVec3();
		Vec3 sideways = way.getAxis() == Direction.Axis.X ? new Vec3(0.0, 0.0, offCentre.z) : new Vec3(offCentre.x, 0.0, 0.0);
		if (!solid && along >= OVER_THE_EDGE) {
			this.bot.lookAt(Vec3.atCenterOf(this.support).add(forward.scale(0.5)).add(0.0, 0.2, 0.0));
			if (this.bot.controls().crosshair() instanceof BlockHitResult hit
				&& hit.getType() == HitResult.Type.BLOCK
				&& hit.getBlockPos().equals(this.support)
				&& hit.getDirection() == way) {
				this.bot.controls().use();
				if (!next.equals(this.lastPlaced)) {
					this.lastPlaced = next;
					this.placed++;
				}
			}
		} else {
			// Backwards, with the edge of the block in view
			this.bot.lookAt(this.bot.player().getEyePosition().subtract(forward.scale(2.0)).subtract(0.0, 12.6, 0.0));
		}

		this.footwork.sneak(forward.subtract(sideways.scale(4.0)));
	}

	// ---- Pillars ----

	private void pillar(final Vec3 target) {
		Vec3 pos = this.bot.position();
		boolean onGround = this.bot.player().onGround();
		boolean level = onGround && pos.y >= target.y - 0.6;
		if (level) {
			// Before the bot wanders off again, there may be a gap to bridge
			this.finish(1);
			return;
		}

		if (target.subtract(pos).horizontalDistance() > this.giveUpDistance || onGround && this.isRoofed(pos) || !this.holdBlocks()) {
			this.finish(PAUSE);
			return;
		}

		if (onGround) {
			this.support = this.bot.player().getOnPos();
			Vec3 toCentre = new Vec3(Mth.floor(pos.x) + 0.5 - pos.x, 0.0, Mth.floor(pos.z) + 0.5 - pos.z);
			if (toCentre.lengthSqr() > 0.04) {
				this.footwork.sneak(toCentre);
			} else {
				this.bot.lookDown();
				this.bot.press(0, 0, true, false);
			}

			return;
		}

		this.bot.lookDown();
		BlockPos cell = this.support.above();
		if (pos.y >= cell.getY() + ROOM_FOR_BLOCK && !this.isSolid(cell)) {
			this.bot.controls().use();
			this.progressAt = this.bot.now();
		}
	}

	void describe(final BotReport report) {
		if (this.isActive()) {
			report.topic("Climbing").add("step", this.step).since("last progress", this.progressAt);
		}
	}
}
