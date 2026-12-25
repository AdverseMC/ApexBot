package dev.apexbot.ai;

import dev.apexbot.team.BotTeams;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** What all attacks with explosions have in common: whom one would hurt, and placing things exactly where they belong. */
final class Blasts {
	/** Further away than this from the target, an explosion does too little. */
	static final double MAX_FROM_TARGET = 4.5;
	/** The target may be better protected, so the bot can be this much closer to the explosion, but no more. */
	private static final double MAX_DISADVANTAGE = 0.5;
	/** Without a totem, the bot blows things up only above this health. */
	static final double MIN_HEALTH = 14.0;
	private static final double ALLY_DISTANCE = 5.0;
	private static final double[] BODY = {0.1, 0.5, 0.9};

	private final ApexBot bot;

	Blasts(final ApexBot bot) {
		this.bot = bot;
	}

	// ---- What is worth it ----

	/** Where the bot's teammates are that an explosion near this point could hurt. */
	List<Vec3> alliesNear(final Vec3 center) {
		if (BotTeams.of(this.bot.player()) == null) {
			return List.of();
		}

		return this.level()
			.getEntitiesOfClass(ServerPlayer.class, AABB.ofSize(center, 1.0, 2.0, 1.0).inflate(MAX_FROM_TARGET + ALLY_DISTANCE), player -> player != this.bot.player() && BotTeams.areAllies(this.bot.player(), player))
			.stream()
			.map(Entity::position)
			.toList();
	}

	static boolean sparesAllies(final Vec3 explosion, final List<Vec3> allies) {
		return allies.stream().noneMatch(ally -> ally.closerThan(explosion, ALLY_DISTANCE));
	}

	/** Would an explosion there hurt a target at the center, and not the bot or its friends too much? */
	boolean isWorthIt(final Vec3 center, final Vec3 explosion, final List<Vec3> allies) {
		double mine = this.bot.position().distanceTo(explosion);
		double theirs = center.distanceTo(explosion);
		return theirs <= MAX_FROM_TARGET
			&& mine >= this.bot.tuning().cpMinSelf
			&& mine >= theirs - MAX_DISADVANTAGE
			&& (this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM) || this.bot.health() >= MIN_HEALTH)
			&& sparesAllies(explosion, allies);
	}

	/**
	 * Blocks shield from explosions, such as the edge of the last crater. Without this, a bot could go on forever doing no damage.
	 *
	 * @param cell a block there does not count, because it is gone when it explodes
	 */
	boolean canHurt(final LivingEntity target, final Vec3 explosion, final BlockPos cell) {
		for (double height : BODY) {
			BlockHitResult hit = this.level().clip(new ClipContext(target.position().add(0.0, target.getBbHeight() * height, 0.0), explosion, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target));
			if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(cell)) {
				return true;
			}
		}

		return false;
	}

	// ---- Placing and clicking ----

	/** Turns to a block. @return whether it is what the bot sees there */
	boolean canClick(final BlockPos cell, final double height) {
		this.bot.lookAt(Vec3.atLowerCornerWithOffset(cell, 0.5, height, 0.5));
		return this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(cell);
	}

	/** Turns to the top of the block below. @return whether a block placed there would end up in this cell */
	boolean canPlaceAt(final BlockPos cell) {
		this.bot.lookAt(Vec3.atLowerCornerWithOffset(cell, 0.5, -0.02, 0.5));
		return this.bot.controls().crosshair() instanceof BlockHitResult hit
			&& hit.getType() == HitResult.Type.BLOCK
			&& (hit.getBlockPos().equals(cell) || hit.getDirection() == Direction.UP && hit.getBlockPos().equals(cell.below()));
	}

	/** Whether there is room for a block, and something to put it on. */
	boolean isFree(final BlockPos cell) {
		return isReplaceable(this.state(cell)) && this.canPlaceOn(cell.below());
	}

	static boolean isReplaceable(final BlockState state) {
		return state.canBeReplaced() && state.getFluidState().isEmpty();
	}

	/** Clicking on a chest or an anchor would use it instead. */
	private boolean canPlaceOn(final BlockPos floor) {
		BlockState state = this.state(floor);
		return this.bot.terrain().isSolid(floor.getX(), floor.getY(), floor.getZ()) && !state.is(Blocks.RESPAWN_ANCHOR) && state.getMenuProvider(this.level(), floor) == null;
	}

	/** Whether no entity is in the way. */
	boolean isEmpty(final AABB space) {
		return this.level().getEntities((Entity)null, space).isEmpty();
	}

	BlockState state(final BlockPos cell) {
		return this.bot.terrain().state(cell.getX(), cell.getY(), cell.getZ());
	}

	private ServerLevel level() {
		return this.bot.player().level();
	}
}
