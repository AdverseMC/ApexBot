package dev.apexbot.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Finding items, and turning to exactly the right part of a block, for everything that was taught. */
final class Clicks {
	/** From the point somebody else clicked on, to the middle of that side of the block. */
	private static final double[] TOWARDS_MIDDLE = {0.0, 0.3, 0.6, 1.0};
	/** Where else on a side to look if somebody stands in the way: close to its edges. */
	private static final double[] EDGES = {0.03, 0.5, 0.97};
	private static final double REACH = 4.5;

	private final ApexBot bot;

	Clicks(final ApexBot bot) {
		this.bot = bot;
	}

	private Level level() {
		return this.bot.player().level();
	}

	// ---- Looking ----

	/** The middle of one side of a block, whatever its shape is. The top of a pressure plate is hardly above the ground. */
	Vec3 middleOf(final BlockPos block, final Direction face) {
		AABB box = this.boxOf(block);
		Vec3 size = new Vec3(box.getXsize(), box.getYsize(), box.getZsize());
		return box.getCenter().add(face.getUnitVec3().multiply(size.scale(0.5)));
	}

	private AABB boxOf(final BlockPos block) {
		VoxelShape shape = this.level().getBlockState(block).getShape(this.level(), block);
		return shape.isEmpty() ? new AABB(block) : shape.bounds().move(block);
	}

	/** Turns to one side of a block, preferably to that point. @return whether the bot sees it */
	boolean aimAt(final BlockPos block, final Direction face, final Vec3 point) {
		Vec3 middle = this.middleOf(block, face);
		boolean blocked = false;
		for (double share : TOWARDS_MIDDLE) {
			if (this.sees(block, face, point.lerp(middle, share))) {
				return true;
			}

			blocked |= this.bot.controls().crosshair() instanceof EntityHitResult;
		}

		return blocked && this.aimPastSomebody(block, face);
	}

	private boolean sees(final BlockPos block, final Direction face, final Vec3 point) {
		this.bot.lookAt(point);
		return block.equals(this.blockInView()) && ((BlockHitResult)this.bot.controls().crosshair()).getDirection() == face;
	}

	/** The block under the crosshair, or null. */
	private @Nullable BlockPos blockInView() {
		return this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
	}

	/** The cell where a block would end up if the bot clicked right now, or null. */
	@Nullable BlockPos cellInView() {
		BlockPos block = this.blockInView();
		if (block == null || this.isRoomAt(block)) {
			return block;
		}

		return this.canClickOn(block) ? block.relative(((BlockHitResult)this.bot.controls().crosshair()).getDirection()) : null;
	}

	private boolean aimPastSomebody(final BlockPos block, final Direction face) {
		AABB box = this.boxOf(block);
		Vec3 middle = this.middleOf(block, face);
		for (double x : EDGES) {
			for (double y : EDGES) {
				for (double z : EDGES) {
					Vec3 inside = new Vec3(Mth.lerp(x, box.minX, box.maxX), Mth.lerp(y, box.minY, box.maxY), Mth.lerp(z, box.minZ, box.maxZ));
					Vec3 point = inside.with(face.getAxis(), middle.get(face.getAxis()));
					if (this.sees(block, face, point)) {
						return true;
					}
				}
			}
		}

		return false;
	}

	/** Turns to a block, whichever side of it the bot sees. */
	boolean aimAt(final BlockPos block, final Vec3 point) {
		for (double share : TOWARDS_MIDDLE) {
			this.bot.lookAt(point.lerp(Vec3.atCenterOf(block), share));
			if (this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block)) {
				return true;
			}
		}

		return false;
	}

	boolean aimAt(final Entity entity) {
		this.bot.lookAt(entity.getBoundingBox().getCenter());
		return this.bot.controls().crosshair() instanceof EntityHitResult hit && hit.getEntity() == entity;
	}

	/**
	 * Turns to a neighbour of a cell, so that a block used there ends up in the cell.
	 *
	 * @param face the side of the neighbour to click on, if possible. If not, one along the same axis is next, because logs and the like depend on it
	 * @param height where on that side, from 0 to 1. Decides between upper and lower slabs
	 */
	boolean aimToPlace(final BlockPos cell, final Direction face, final double height) {
		if (!cell.closerToCenterThan(this.bot.player().getEyePosition(), REACH + 1.0)) {
			return false;
		}

		List<Direction> faces = new ArrayList<>(List.of(face, face.getOpposite()));
		for (Direction other : Direction.values()) {
			if (!faces.contains(other)) {
				faces.add(other);
			}
		}

		double safeHeight = Math.clamp(height, 0.25, 0.75);
		for (Direction side : faces) {
			BlockPos neighbour = cell.relative(side.getOpposite());
			if (this.canClickOn(neighbour)) {
				Vec3 middle = this.middleOf(neighbour, side);
				if (this.aimAt(neighbour, side, side.getAxis().isVertical() ? middle : new Vec3(middle.x, neighbour.getY() + safeHeight, middle.z))) {
					return true;
				}
			}
		}

		return false;
	}

	/** And not open it, say. */
	private boolean canClickOn(final BlockPos pos) {
		BlockState state = this.level().getBlockState(pos);
		return !state.canBeReplaced() && (state.getMenuProvider(this.level(), pos) == null || this.bot.player().isShiftKeyDown());
	}

	/** Whether a block could be put there. */
	boolean isRoomAt(final BlockPos cell) {
		return this.level().getBlockState(cell).canBeReplaced();
	}

	// ---- Items ----

	/** How well an item can stand in for another: 0 not at all, and more for the same material and enchantments. */
	static int match(final ItemStack wanted, final ItemStack item) {
		if (item.isEmpty() || wanted.isEmpty()) {
			return 0;
		}

		if (ItemStack.isSameItemSameComponents(wanted, item)) {
			return 100;
		}

		boolean same = ItemStack.isSameItem(wanted, item);
		boolean potion = wanted.has(DataComponents.POTION_CONTENTS);
		if (same) {
			return potion ? 0 : 50 + sharedEnchantments(wanted, item);
		}

		return BotItems.TOOLS.stream().anyMatch(kind -> kind.test(wanted) && kind.test(item)) ? 10 + sharedEnchantments(wanted, item) : 0;
	}

	private static int sharedEnchantments(final ItemStack wanted, final ItemStack item) {
		return (int)wanted.getEnchantments().keySet().stream().filter(item.getEnchantments().keySet()::contains).count();
	}

	/** The slot with the best match among these, or -1. */
	int find(final ItemStack wanted, final int from, final int to) {
		int best = -1;
		int bestMatch = 0;
		for (int slot = from; slot < to; slot++) {
			int match = match(wanted, this.bot.item(slot));
			if (match > bestMatch) {
				best = slot;
				bestMatch = match;
			}
		}

		return best;
	}

	/** Takes an item in hand. An empty one means a free hand, if there is one. @return false if the bot has none */
	boolean take(final ItemStack wanted, final InteractionHand hand) {
		if (wanted.isEmpty()) {
			int free = this.bot.find(ItemStack::isEmpty, 0, Hotbar.MAIN_START);
			if (free >= 0 && !this.bot.item(this.bot.controls().selectedSlot()).isEmpty()) {
				this.bot.controls().selectSlot(free);
			}

			return true;
		}

		if (hand == InteractionHand.OFF_HAND) {
			if (match(wanted, this.bot.item(Hotbar.OFFHAND)) > 0) {
				return true;
			}

			int slot = this.find(wanted, 0, Hotbar.MAIN_END);
			return slot >= 0 && this.bot.controls().swapItems(slot, Hotbar.OFFHAND);
		}

		int selected = this.bot.controls().selectedSlot();
		if (ItemStack.isSameItemSameComponents(wanted, this.bot.item(selected))) {
			return true;
		}

		int slot = this.find(wanted, 0, Hotbar.MAIN_START);
		if (slot >= 0) {
			this.bot.controls().selectSlot(slot);
			return true;
		}

		int stored = this.find(wanted, Hotbar.MAIN_START, Hotbar.MAIN_END);
		if (stored >= 0) {
			return this.bot.controls().swapItems(stored, selected);
		}

		return this.bot.controls().takeFromCreative(wanted);
	}

	@Nullable Entity nearest(final String type, final Vec3 around, final double distance) {
		return this.level()
			.getEntities(this.bot.player(), AABB.ofSize(around, 2.0 * distance, 2.0 * distance, 2.0 * distance), entity -> type.equals(typeOf(entity)))
			.stream()
			.min(Comparator.comparingDouble(entity -> entity.distanceToSqr(around)))
			.orElse(null);
	}

	private static String typeOf(final Entity entity) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
	}
}
