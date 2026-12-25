package dev.apexbot.entity;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PotentSulfurBlock;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.PotentSulfurBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The geysers of sulfur springs. For a real player, vanilla runs the same code twice: on the server, and on the player's own computer,
 * which is what launches them. A bot has both velocities, so here the code runs a second time for the one it moves with.
 */
public final class Geysers {
	/** Vanilla's limit: six blocks for each block of water. */
	private static final int MAX_HEIGHT = 6 * PotentSulfurBlock.ALLOWED_WATER_BLOCKS_ABOVE;

	private Geysers() {
	}

	/** Once, when the game starts. Blocks look up what to do each tick when they are loaded or change. */
	public static void install() {
		BlockEntityTicker<PotentSulfurBlockEntity> vanilla = PotentSulfurBlockEntity.LAUNCH_ENTITY_TICKER;
		PotentSulfurBlockEntity.LAUNCH_ENTITY_TICKER = (level, pos, state, geyser) -> launch(vanilla, level, pos, state, geyser);
	}

	private static void launch(
		final BlockEntityTicker<PotentSulfurBlockEntity> vanilla, final Level level, final BlockPos pos, final BlockState state, final PotentSulfurBlockEntity geyser
	) {
		vanilla.tick(level, pos, state, geyser);
		if (level.isClientSide()) {
			return;
		}

		AABB column = new AABB(pos.above()).expandTowards(0.0, MAX_HEIGHT - 1, 0.0);
		List<FakeServerPlayer> bots = level.getEntitiesOfClass(FakeServerPlayer.class, column);
		if (bots.isEmpty()) {
			return;
		}

		// Everything else has had its push
		List<Before> others = level.getEntitiesOfClass(Entity.class, column, entity -> !(entity instanceof FakeServerPlayer)).stream().map(Before::of).toList();
		bots.forEach(FakeServerPlayer::startActingAsClient);
		try {
			vanilla.tick(level, pos, state, geyser);
		} finally {
			bots.forEach(FakeServerPlayer::stopActingAsClient);
			others.forEach(Before::restore);
		}
	}

	private record Before(Entity entity, Vec3 velocity, double fallDistance) {
		static Before of(final Entity entity) {
			return new Before(entity, entity.getDeltaMovement(), entity.fallDistance);
		}

		void restore() {
			this.entity.setDeltaMovement(this.velocity);
			this.entity.fallDistance = this.fallDistance;
		}
	}
}