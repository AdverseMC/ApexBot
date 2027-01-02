package dev.apexbot.command;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Somebody else's inventory, which looks like a large chest to the client. From the top: three rows of
 * main inventory, the hotbar, then helmet, chestplate, leggings, boots, a gap and the offhand. The rest is filled with glass.
 *
 * <p>The slots are the target's own, not copies. So vanilla handles every kind of click, changes are seen by both sides at
 * once, and nothing can be lost or doubled in between. That needs two different players: with the same inventory in
 * both halves, a stack could be merged with itself.
 */
class InvseeMenu extends AbstractContainerMenu {
	private static final int COLUMNS = 9;
	/** The part that shift-clicking fills: main inventory and hotbar. */
	private static final int CARRIED_SLOTS = Inventory.INVENTORY_SIZE;
	private static final int TARGET_SLOTS = 6 * COLUMNS;
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	private static final int OFFHAND_COLUMN = 5;

	private final ServerPlayer target;

	InvseeMenu(final int containerId, final Inventory viewer, final ServerPlayer target) {
		this(containerId, viewer, target.getInventory(), target);
		if (viewer.player == target) {
			throw new IllegalArgumentException("Nobody can look at their own inventory with this");
		}
	}

	/** @param inventory with as many slots as that of a player @param target decides which armor fits */
	InvseeMenu(final int containerId, final Inventory viewer, final Container inventory, final ServerPlayer target) {
		super(MenuType.GENERIC_9x6, containerId);
		this.target = target;
		// The client knows where the slots of a chest are, so positions do not matter
		this.addStandardInventorySlots(inventory, 0, 0);
		SimpleContainer filler = new SimpleContainer(1);
		ItemStack glass = new ItemStack(Items.STAINED_GLASS_PANE.gray());
		glass.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
		filler.setItem(0, glass);
		for (int i = 0; i < TARGET_SLOTS - CARRIED_SLOTS; i++) {
			if (i < ARMOR.length) {
				this.addSlot(new WornSlot(inventory, target, ARMOR[i], ARMOR[i].getIndex(Inventory.INVENTORY_SIZE)));
			} else if (i == OFFHAND_COLUMN) {
				this.addSlot(new WornSlot(inventory, target, EquipmentSlot.OFFHAND, Inventory.SLOT_OFFHAND));
			} else {
				this.addSlot(new FillerSlot(filler));
			}
		}

		this.addStandardInventorySlots(viewer, 0, 0);
	}

	/** Closes the screen when the target dies or leaves. */
	@Override
	public boolean stillValid(final Player player) {
		return this.target.isAlive() && !this.target.hasDisconnected();
	}

	@Override
	public ItemStack quickMoveStack(final Player player, final int slotIndex) {
		Slot slot = this.slots.get(slotIndex);
		if (!slot.hasItem()) {
			return ItemStack.EMPTY;
		}

		ItemStack stack = slot.getItem();
		ItemStack before = stack.copy();
		boolean moved = slotIndex < TARGET_SLOTS
			? this.moveItemStackTo(stack, TARGET_SLOTS, this.slots.size(), true)
			: this.moveItemStackTo(stack, 0, CARRIED_SLOTS, false);
		if (!moved) {
			return ItemStack.EMPTY;
		}

		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY, before);
		} else {
			slot.setChanged();
		}

		return before;
	}

	/** Armor or offhand. Unlike in one's own inventory, cursed armor can be taken off. */
	private static final class WornSlot extends ChestSlot {
		private final ServerPlayer owner;
		private final EquipmentSlot type;

		WornSlot(final Container inventory, final ServerPlayer owner, final EquipmentSlot type, final int slot) {
			super(inventory, slot);
			this.owner = owner;
			this.type = type;
		}

		@Override
		public void setByPlayer(final ItemStack itemStack, final ItemStack previous) {
			this.owner.onEquipItem(this.type, previous, itemStack);
			super.setByPlayer(itemStack, previous);
		}

		@Override
		public boolean mayPlace(final ItemStack itemStack) {
			return this.type == EquipmentSlot.OFFHAND || this.owner.isEquippableInSlot(itemStack, this.type);
		}

		@Override
		public int getMaxStackSize() {
			return this.type == EquipmentSlot.OFFHAND ? super.getMaxStackSize() : 1;
		}
	}

	/** Can be looked at, and nothing else. */
	private static final class FillerSlot extends ChestSlot {
		FillerSlot(final SimpleContainer filler) {
			super(filler, 0);
		}

		@Override
		public boolean mayPlace(final ItemStack itemStack) {
			return false;
		}

		@Override
		public boolean mayPickup(final Player player) {
			return false;
		}

		/** Middle click in creative mode. */
		@Override
		public ItemStack safeClone(final Player player) {
			return ItemStack.EMPTY;
		}
	}
}
