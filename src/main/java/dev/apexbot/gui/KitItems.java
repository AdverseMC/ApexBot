package dev.apexbot.gui;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** What is in a kit, arranged as in an inventory: armor and the offhand item at the top, then the inventory, then the hotbar. */
final class KitItems extends DrawnWidget {
	private static final int COLUMNS = 9;
	private static final int GAP = 4;
	/** Slots of a {@link dev.apexbot.kit.Kit}. */
	static final int BOOTS = 36;
	static final int HELMET = 39;
	static final int OFFHAND = 40;

	private final Supplier<List<ItemStack>> items;

	/** @param items in the order of a {@link dev.apexbot.kit.Kit}. Asked for again whenever it is drawn. */
	KitItems(final Supplier<List<ItemStack>> items) {
		super(COLUMNS * Style.SLOT_SIZE, 5 * Style.SLOT_SIZE + 2 * GAP, Component.literal("Items in this kit"));
		this.items = items;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		List<ItemStack> kit = this.items.get();
		for (int slot = 0; slot < kit.size(); slot++) {
			drawSlot(graphics, kit.get(slot), this.getX() + column(slot) * Style.SLOT_SIZE, this.getY() + top(slot), mouseX, mouseY);
		}
	}

	/** With the item in it, and what that is if the mouse is over it. */
	static void drawSlot(final GuiGraphicsExtractor graphics, final ItemStack item, final int x, final int y, final int mouseX, final int mouseY) {
		Font font = Minecraft.getInstance().font;
		boolean isHovered = !item.isEmpty() && mouseX >= x && mouseX < x + Style.SLOT_SIZE && mouseY >= y && mouseY < y + Style.SLOT_SIZE;
		Style.slot(graphics, x, y, isHovered);
		graphics.item(item, x + 1, y + 1);
		graphics.itemDecorations(font, item, x + 1, y + 1);
		if (isHovered) {
			graphics.setTooltipForNextFrame(font, item, mouseX, mouseY);
		}
	}

	private static int column(final int slot) {
		return slot == OFFHAND ? COLUMNS - 1 : slot >= BOOTS ? HELMET - slot : slot % COLUMNS;
	}

	private static int top(final int slot) {
		if (slot >= BOOTS) {
			return 0;
		}

		// The hotbar comes first in the kit, but is at the bottom
		return slot < COLUMNS ? 4 * Style.SLOT_SIZE + 2 * GAP : slot / COLUMNS * Style.SLOT_SIZE + GAP;
	}
}
