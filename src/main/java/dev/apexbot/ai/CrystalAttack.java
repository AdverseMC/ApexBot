package dev.apexbot.ai;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Explosions next to the target: end crystals on obsidian, and respawn anchors with glowstone. Looks at what is there
 * already and does the next thing that is missing, one click at a time, so it also uses what others have placed.
 */
final class CrystalAttack {
	private static final int SIDEWAYS = 3;
	private static final int DOWN = 2;
	private static final int UP = 2;
	/** The same around the bot itself, when it has to blast a way. */
	private static final int CLEARING_REACH = 4;
	private static final double ALLY_ANCHOR_DISTANCE = 8.0;
	/** Ticks before the bot tries the same thing again if a click there did nothing, as under spawn protection. */
	private static final int AVOID_TICKS = 40;
	private static final int STALLED_TICKS = 20;
	/** How far ahead of the bot it blasts a way. */
	private static final double CLEARING_DISTANCE = 4.0;
	/** Places are few where it has to do that, so it stands closer than some difficulties usually do. */
	private static final double CLEARING_MIN_SELF = 2.0;
	private static final int MAX_AVOIDED = 64;

	/** Somewhere to click. The lower the score, the better. */
	private record Spot(double score, BlockPos cell, Vec3 explosion) {
	}

	private final ApexBot bot;
	private final Blasts blasts;
	private final List<Spot> charged = new ArrayList<>();
	private final List<Spot> uncharged = new ArrayList<>();
	private final List<Spot> bases = new ArrayList<>();
	private final List<Spot> free = new ArrayList<>();
	private final Long2LongOpenHashMap avoidUntil = new Long2LongOpenHashMap();
	private long nextAt;
	private long nextAnchorAt;
	/** When the bot last did something, or was too far away to. */
	private long busyAt;
	private long actedAt;
	private long clickedAt;
	/** What to blow up: the target, or what is in the way. */
	private Vec3 center = Vec3.ZERO;
	private boolean clearing;

	private long clickedCell;
	private BooleanSupplier clickFailed = () -> false;
	/** Whether the last click was on or for an anchor, not a crystal. */
	private boolean usedAnchor;
	private String lastAction = "none";
	private int explosions;

	CrystalAttack(final ApexBot bot) {
		this.bot = bot;
		this.blasts = new Blasts(bot);
	}

	void reset() {
		this.avoidUntil.clear();
		this.clickFailed = () -> false;
	}

	/** How many the bot has set off. */
	int explosions() {
		return this.explosions;
	}

	/** Near the target, but for a while nothing useful has been in reach or in sight. */
	boolean isStalled() {
		return this.bot.now() - this.busyAt > STALLED_TICKS;
	}

	/** For a while the bot has done nothing that worked, near the target or not. */
	boolean isIdle() {
		return this.bot.now() - this.actedAt > STALLED_TICKS;
	}

	/**
	 * @param clearing blow up whatever is between the bot and the target
	 * @return true if the bot clicked on something
	 */
	boolean tick(final LivingEntity target, final boolean clearing) {
		long now = this.bot.now();
		Vec3 eye = this.bot.player().getEyePosition();
		// Nothing near the target would be in reach
		double range = this.bot.player().blockInteractionRange() + Blasts.MAX_FROM_TARGET + 1.0;
		Vec3 way = target.position().subtract(this.bot.position());
		this.clearing = clearing;
		this.center = clearing && way.length() > CLEARING_DISTANCE ? this.bot.position().add(way.normalize().scale(CLEARING_DISTANCE)) : target.position();
		if (eye.distanceToSqr(this.center) > range * range) {
			this.busyAt = now;
			return false;
		}

		if (now < this.nextAt) {
			return false;
		}

		if (this.clickFailed.getAsBoolean()) {
			if (this.avoidUntil.size() >= MAX_AVOIDED) {
				this.avoidUntil.clear();
			}

			this.avoidUntil.put(this.clickedCell, now + AVOID_TICKS);
		} else {
			this.actedAt = this.clickedAt;
		}

		this.clickFailed = () -> false;
		if (!this.act(target, eye)) {
			return false;
		}

		this.busyAt = now;
		this.clickedAt = now;
		this.nextAt = now + (this.usedAnchor ? this.bot.tuning().cpAnchorDelay : this.bot.tuning().cpDelay);
		return true;
	}

	private boolean act(final LivingEntity target, final Vec3 eye) {
		this.usedAnchor = false;
		List<Vec3> allies = this.blasts.alliesNear(this.center);
		if (this.hitCrystal(target, eye, allies)) {
			return true;
		}

		this.search(eye, allies);
		if (this.detonate(target) || this.charge(target) || this.placeAnchor(target)) {
			this.usedAnchor = true;
			return true;
		}

		return this.bot.fetch(Hotbar.CRYSTAL, BotItems.CRYSTAL) && (this.placeCrystal(target) || this.placeObsidian(target));
	}

	// ---- What is worth it ----

	/** Would an explosion there hurt the target, and not the bot or its friends too much? When clearing, only the latter matters. */
	private boolean isWorthIt(final Vec3 explosion, final List<Vec3> allies) {
		return this.clearing
			? this.bot.position().distanceTo(explosion) >= CLEARING_MIN_SELF && this.bot.health() >= Blasts.MIN_HEALTH && Blasts.sparesAllies(explosion, allies)
			: this.blasts.isWorthIt(this.center, explosion, allies);
	}

	private boolean canHurt(final LivingEntity target, final Spot spot) {
		return this.clearing || this.blasts.canHurt(target, spot.explosion, spot.cell);
	}

	private double score(final Vec3 explosion) {
		return this.center.distanceTo(explosion) - 0.4 * this.bot.position().distanceTo(explosion);
	}

	/** Finds everything around the target that can be used, best first. */
	private void search(final Vec3 eye, final List<Vec3> allies) {
		List.of(this.charged, this.uncharged, this.bases, this.free).forEach(List::clear);
		BlockPos feet = BlockPos.containing(this.clearing ? this.bot.position() : this.center);
		int sideways = this.clearing ? CLEARING_REACH : SIDEWAYS;
		int down = this.clearing ? CLEARING_REACH : DOWN;
		int up = this.clearing ? CLEARING_REACH : UP;
		// Anchors do not know who set them off, so they hurt teammates too
		boolean anchors = !RespawnAnchorBlock.canSetSpawn(this.level(), feet) && allies.stream().noneMatch(ally -> ally.closerThan(this.center, ALLY_ANCHOR_DISTANCE));
		// As far as a face of a block in reach can be from its middle
		double range = this.bot.player().blockInteractionRange() + 0.9;
		for (BlockPos cell : BlockPos.betweenClosed(feet.offset(-sideways, -down, -sideways), feet.offset(sideways, up, sideways))) {
			if (cell.distToCenterSqr(eye) > range * range || this.avoidUntil.get(cell.asLong()) > this.bot.now()) {
				continue;
			}

			BlockState state = this.blasts.state(cell);
			if (state.is(Blocks.RESPAWN_ANCHOR)) {
				if (anchors) {
					this.add(state.getValue(RespawnAnchorBlock.CHARGE) > 0 ? this.charged : this.uncharged, cell, 0.5, allies);
				}
			} else if (state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK)) {
				if (this.blasts.state(cell.above()).isAir()) {
					this.add(this.bases, cell, 1.0, allies);
				}
			} else if (this.blasts.isFree(cell) && this.blasts.state(cell.above()).isAir()) {
				this.add(this.free, cell, 1.0, allies);
			}
		}

		List.of(this.charged, this.uncharged, this.bases, this.free).forEach(spots -> spots.sort(Comparator.comparingDouble(Spot::score)));
		if (!anchors) {
			this.nextAnchorAt = this.bot.now() + this.bot.tuning().cpAnchorCd;
		}
	}

	private void add(final List<Spot> spots, final BlockPos cell, final double height, final List<Vec3> allies) {
		Vec3 explosion = Vec3.atLowerCornerWithOffset(cell, 0.5, height, 0.5);
		if (this.isWorthIt(explosion, allies)) {
			spots.add(new Spot(this.score(explosion), cell.immutable(), explosion));
		}
	}

	// ---- The six things to do ----

	private boolean hitCrystal(final LivingEntity target, final Vec3 eye, final List<Vec3> allies) {
		List<EndCrystal> crystals = this.level().getEntitiesOfClass(EndCrystal.class, AABB.ofSize(this.clearing ? this.bot.position() : this.center, 10.0, 8.0, 10.0));
		if (crystals.isEmpty()) {
			return false;
		}

		crystals = new ArrayList<>(crystals);
		crystals.sort(Comparator.comparingDouble(crystal -> this.score(crystal.position())));
		double range = this.bot.player().entityInteractionRange();
		for (EndCrystal crystal : crystals) {
			AABB box = crystal.getBoundingBox();
			if (box.distanceToSqr(eye) > range * range || !this.isWorthIt(crystal.position(), allies)
				|| !this.canHurt(target, new Spot(0.0, crystal.blockPosition(), crystal.position()))) {
				continue;
			}

			// The middle, or if that is too far or hidden, whatever is closest
			AABB inside = box.deflate(0.05);
			Vec3 nearest = new Vec3(Math.clamp(eye.x, inside.minX, inside.maxX), Math.clamp(eye.y, inside.minY, inside.maxY), Math.clamp(eye.z, inside.minZ, inside.maxZ));
			if (this.canHit(crystal, crystal.position().add(0.0, 0.8, 0.0)) || this.canHit(crystal, nearest)) {
				this.bot.controls().attack();
				this.lastAction = "hit a crystal";
				this.explosions++;
				return true;
			}
		}

		return false;
	}

	private boolean canHit(final Entity entity, final Vec3 point) {
		this.bot.lookAt(point);
		return this.bot.controls().crosshair() instanceof EntityHitResult hit && hit.getEntity() == entity;
	}

	private boolean detonate(final LivingEntity target) {
		for (Spot spot : this.charged) {
			if (this.canHurt(target, spot) && this.blasts.canClick(spot.cell, 0.6)) {
				this.click(Hotbar.SWORD, spot.cell, "blew up an anchor");
				this.explosions++;
				this.clickFailed = () -> this.blasts.state(spot.cell).is(Blocks.RESPAWN_ANCHOR);
				return true;
			}
		}

		return false;
	}

	private boolean charge(final LivingEntity target) {
		for (Spot spot : this.uncharged) {
			if (this.canHurt(target, spot) && this.blasts.canClick(spot.cell, 0.6)) {
				if (!this.bot.fetch(Hotbar.GLOWSTONE, BotItems.GLOWSTONE)) {
					return false;
				}

				this.click(Hotbar.GLOWSTONE, spot.cell, "charged an anchor");
				return true;
			}
		}

		return false;
	}

	private boolean placeAnchor(final LivingEntity target) {
		if (this.bot.now() < this.nextAnchorAt || !this.bot.fetch(Hotbar.ANCHOR, BotItems.ANCHOR) || !this.bot.fetch(Hotbar.GLOWSTONE, BotItems.GLOWSTONE)) {
			return false;
		}

		if (!this.place(target, Hotbar.ANCHOR, "placed an anchor")) {
			return false;
		}

		this.nextAnchorAt = this.bot.now() + this.bot.tuning().cpAnchorCd;
		return true;
	}

	private boolean placeCrystal(final LivingEntity target) {
		for (Spot spot : this.bases) {
			if (this.blasts.isEmpty(new AABB(spot.cell.above()).expandTowards(0.0, 1.0, 0.0)) && this.canHurt(target, spot) && this.blasts.canClick(spot.cell, 0.95)) {
				this.click(Hotbar.CRYSTAL, spot.cell, "placed a crystal");
				return true;
			}
		}

		return false;
	}

	/** Only if there is nothing to put a crystal on, or no way to click on it. */
	private boolean placeObsidian(final LivingEntity target) {
		return (this.isStalled() || this.bases.stream().noneMatch(spot -> this.blasts.isEmpty(new AABB(spot.cell.above()).expandTowards(0.0, 1.0, 0.0))))
			&& this.bot.fetch(Hotbar.OBSIDIAN, BotItems.OBSIDIAN)
			&& this.place(target, Hotbar.OBSIDIAN, "placed obsidian");
	}

	private boolean place(final LivingEntity target, final int slot, final String action) {
		for (Spot spot : this.free) {
			if (this.blasts.isEmpty(new AABB(spot.cell).deflate(0.01)) && this.canHurt(target, spot) && this.blasts.canPlaceAt(spot.cell)) {
				this.click(slot, spot.cell, action);
				return true;
			}
		}

		return false;
	}

	// ---- Clicking ----

	private void click(final int slot, final BlockPos cell, final String action) {
		int count = this.bot.item(slot).getCount();
		this.clickedCell = cell.asLong();
		this.clickFailed = () -> this.bot.item(slot).getCount() == count;
		this.lastAction = action;
		this.bot.useSlot(slot);
	}

	private ServerLevel level() {
		return this.bot.player().level();
	}

	void describe(final BotReport report) {
		report.topic("Explosions")
			.add("last", this.lastAction)
			.ready("next", this.nextAt)
			.ready("anchor", this.nextAnchorAt)
			.add("near the target", this.bases.size() + " bases, " + (this.charged.size() + this.uncharged.size()) + " anchors, " + this.free.size() + " free places");
	}
}
