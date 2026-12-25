package dev.apexbot.teach;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Something somebody did with their hands in a {@link Recording}. Positions are measured like those of a {@link Frame}.
 *
 * @param tick the index of the frame at whose start it happened
 * @param item what they held, empty for a bare hand
 * @param yaw where they looked in that very moment. With a quick flick of the mouse, that is in neither of the frames around it
 * @param spot the block under the crosshair, if that matters
 * @param victim whom or what they clicked on, if it was an entity
 * @param change what it did to the world, if anything
 * @param ticks how long the button was held, for {@link Kind#USE} and {@link Kind#DIG}
 * @param charge how charged the weapon was, for {@link Kind#ATTACK}
 */
public record Act(
	int tick, Kind kind, InteractionHand hand, ItemStack item, float yaw, float pitch, @Nullable Spot spot, @Nullable Victim victim, @Nullable Change change, int ticks, float charge
) {
	public enum Kind {
		/** Took something else in the hand. */
		HOLD,
		/** Used the item itself: threw, ate, drew or poured it. */
		USE,
		/** Used the item on a block or an entity, or clicked on one without an item. */
		CLICK,
		/** Hit an entity, or stabbed with a spear. */
		ATTACK,
		/** Broke a block. */
		DIG
	}

	public record Spot(BlockPos block, Direction face, Vec3 point, BlockState state) {
	}

	/** @param foe whether it was the opponent */
	public record Victim(String type, Vec3 at, boolean foe) {
	}

	public record Change(BlockPos cell, BlockState before, BlockState after) {
		/** Rather than opening a door, say. */
		public boolean isOtherBlock() {
			return !this.after.is(this.before.getBlock());
		}
	}

	Act at(final int newTick) {
		return new Act(newTick, this.kind, this.hand, this.item, this.yaw, this.pitch, this.spot, this.victim, this.change, this.ticks, this.charge);
	}
}
