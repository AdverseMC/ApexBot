package dev.apexbot.build;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What builders in survival mode are given: their share of the blocks at the start, and more of whatever they run out of. */
public final class Supplies {
	/** What they need for every build, and never put away. */
	private static final Set<Item> BASICS = Set.of(Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, Items.DIAMOND_SHOVEL, Items.SCAFFOLDING, Items.DIRT);
	/** For what they pick up. */
	private static final int FREE_SLOTS = 3;

	private Supplies() {
	}

	/**
	 * Gives one builder everything it needs. If that is more than it can carry, it gets some of everything, as far as possible.
	 *
	 * @param materials for the whole build
	 * @param builders how many share the work
	 */
	public static void giveShare(final Inventory inventory, final Map<Item, Integer> materials, final int builders) {
		BASICS.forEach(item -> give(inventory, item));
		List<Map.Entry<Item, Integer>> wanted = new ArrayList<>(materials.entrySet());
		wanted.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
		for (int given = 0; !wanted.isEmpty(); given++) {
			int round = given;
			wanted.removeIf(entry -> entry.getValue() <= (long)round * entry.getKey().getDefaultMaxStackSize() * builders);
			for (Map.Entry<Item, Integer> entry : wanted) {
				if (countFree(inventory) <= FREE_SLOTS) {
					return;
				}

				give(inventory, entry.getKey());
			}
		}
	}

	/** Gives a whole stack. If there is no room, it replaces something that the builder can get again. */
	public static void give(final Inventory inventory, final Item item) {
		int slot = inventory.getFreeSlot();
		for (int i = Inventory.INVENTORY_SIZE - 1; slot < 0 && i >= 0; i--) {
			slot = BASICS.contains(inventory.getItem(i).getItem()) ? -1 : i;
		}

		inventory.setItem(slot, new ItemStack(item, item.getDefaultMaxStackSize()));
	}

	private static int countFree(final Inventory inventory) {
		int count = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			count += inventory.getItem(slot).isEmpty() ? 1 : 0;
		}

		return count;
	}
}