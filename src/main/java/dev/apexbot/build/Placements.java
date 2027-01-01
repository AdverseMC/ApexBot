package dev.apexbot.build;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Who is looking for a place to have something built, after a click on "Show in the world". They see how much room it takes where they look. */
public final class Placements {
	private static final double DISTANCE = 100.0;
	private static final int HINT_TICKS = 5;

	/** After dying, a player is another object with the same id, and has to start again. */
	private final Map<ServerPlayer, Placement> placements = new IdentityHashMap<>();
	/** Told who no longer is. */
	private final Consumer<ServerPlayer> ending;

	/**
	 * What somebody wants to have built.
	 *
	 * @param build turned already
	 */
	public record Placement(ServerLevel level, String name, Build build, Rotation turn, boolean isCreative, int bots) {
	}

	public Placements(final Consumer<ServerPlayer> ending) {
		this.ending = ending;
	}

	public void start(final ServerPlayer player, final Placement placement) {
		this.placements.put(player, placement);
	}

	public @Nullable Placement of(final ServerPlayer player) {
		return this.placements.get(player);
	}

	public void end(final ServerPlayer player) {
		if (this.placements.remove(player) != null) {
			this.ending.accept(player);
		}
	}

	/** On top of the block that the player looks at, or in front of it. Null if there is none nearby. */
	public static @Nullable BlockPos center(final ServerPlayer player) {
		if (!(player.pick(DISTANCE, 1.0F, false) instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
			return null;
		}

		boolean isInTheWay = !player.level().getBlockState(hit.getBlockPos()).canBeReplaced();
		return isInTheWay ? hit.getBlockPos().relative(hit.getDirection()) : hit.getBlockPos();
	}

	/** Their screen is gone too. */
	public void forget(final ServerPlayer player) {
		this.placements.remove(player);
	}

	public void tick(final int now, final Outlines outlines) {
		for (ServerPlayer player : List.copyOf(this.placements.keySet())) {
			Placement placement = this.placements.get(player);
			if (!player.isAlive() || player.level() != placement.level) {
				this.end(player);
			} else {
				show(player, placement, now % HINT_TICKS == 0, outlines);
			}
		}
	}

	/** @param withHint whether to say again what to do, because that fades */
	private static void show(final ServerPlayer player, final Placement placement, final boolean withHint, final Outlines outlines) {
		BlockPos center = center(player);
		if (center != null) {
			Selection room = placement.build.at(placement.level, center);
			outlines.show(player, new Outlines.Box(Optional.of(room.low()), Optional.of(room.high()), false));
		}

		if (withHint) {
			hint(player, placement, center);
		}
	}

	private static void hint(final ServerPlayer player, final Placement placement, final @Nullable BlockPos center) {
		if (center == null) {
			player.sendOverlayMessage(Component.literal("Look at a block to build " + placement.name + " there"));
			return;
		}

		Component key = Component.keybind("key.apexbot.menu");
		player.sendOverlayMessage(Component.literal("").append(key).append(": build " + placement.name + " at " + center.toShortString() + ". Sneak + ").append(key).append(": back to the menu"));
	}
}
