package dev.apexbot.command;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;

/** A slot in a chest screen. The client knows where those are, so it has no position. */
abstract class ChestSlot extends Slot {
	ChestSlot(final Container container, final int slot) {
		super(container, slot, 0, 0, Slot.Section.CONTAINER);
	}
}
