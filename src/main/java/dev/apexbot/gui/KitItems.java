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
	private static final int BOOTS = 36;
	private static final int HELMET = 39;
	private static final int OFFHAND = 40;

	private final Supplier<List<ItemStack>> items;

	/** @param items in the order of a {@link dev.apexbot.kit.Kit}. Asked for again whenever it is drawn. */
	KitItems(final Supplier<List<ItemStack>> items) {
		super(COLUMNS * GuiParts.SLOT_SIZE, 5 * GuiParts.SLOT_SIZE + 2 * GAP, Component.literal("Items in this kit"));
		this.items = items;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		List<ItemStack> kit = this.items.get();
		Font font = Minecraft.getInstance().font;
		for (int slot = 0; slot < kit.size(); slot++) {
			int x = this.getX() + column(slot) * GuiParts.SLOT_SIZE;
			int y = this.getY() + top(slot);
			ItemStack item = kit.get(slot);
			GuiParts.drawSlot(graphics, x, y);
			graphics.item(item, x + 1, y + 1);
			graphics.itemDecorations(font, item, x + 1, y + 1);
			if (!item.isEmpty() && mouseX >= x && mouseX < x + GuiParts.SLOT_SIZE && mouseY >= y && mouseY < y + GuiParts.SLOT_SIZE) {
				graphics.setTooltipForNextFrame(font, item, mouseX, mouseY);
			}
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
		return slot < COLUMNS ? 4 * GuiParts.SLOT_SIZE + 2 * GAP : slot / COLUMNS * GuiParts.SLOT_SIZE + GAP;
	}
}
