package dev.apexbot.gui;

import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The icon of a kit or move, half as large again as in an inventory. As a widget, it is above the buttons of a screen that changes that kit or move. */
final class BigIcon extends DrawnWidget {
	private static final float SCALE = 1.5F;
	static final int SIZE = 24;

	private final ItemStack icon;

	BigIcon(final String name, final ItemStack icon) {
		super(SIZE, SIZE, Component.literal(name));
		this.icon = icon;
	}

	/** A barrier if there is a problem, or this game does not know the item. */
	static ItemStack item(final String icon, final Optional<String> problem) {
		Identifier id = problem.isPresent() ? null : Identifier.tryParse(icon);
		return MenuItems.of(id == null ? Items.BARRIER : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.BARRIER));
	}

	static void draw(final GuiGraphicsExtractor graphics, final ItemStack icon, final int x, final int y) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(SCALE, SCALE);
		graphics.item(icon, 0, 0);
		graphics.pose().popMatrix();
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		draw(graphics, this.icon, this.getX(), this.getY());
	}
}