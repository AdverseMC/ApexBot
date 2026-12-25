package dev.apexbot.kit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** The contents of a whole inventory: hotbar, main inventory, armor and offhand. */
public record Kit(List<ItemStack> items) {
	/** 0-8 hotbar, 9-35 main inventory, 36-39 armor from the feet up, 40 offhand. */
	public static final int SIZE = Inventory.SLOT_OFFHAND + 1;

	public Kit {
		items = List.copyOf(items);
	}

	public static Kit copyOf(final ServerPlayer player) {
		List<ItemStack> items = new ArrayList<>(SIZE);
		for (int slot = 0; slot < SIZE; slot++) {
			items.add(player.getInventory().getItem(slot).copy());
		}

		return new Kit(items);
	}

	/** Replaces everything the player has. */
	public void giveTo(final ServerPlayer player) {
		player.stopUsingItem();
		player.getInventory().clearContent();
		for (int slot = 0; slot < SIZE; slot++) {
			player.getInventory().setItem(slot, this.items.get(slot).copy());
		}
	}
}
