package dev.apexbot.gui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A box with an icon and a name, for {@link KitBox kits} and {@link MoveBox moves}. */
abstract class IconBox extends Box {
	static final int WIDTH = 61;
	static final int HEIGHT = 42;
	private static final int ICON_TOP = 4;
	private static final int NAME_TOP = 30;

	private final ItemStack icon;

	IconBox(final String name, final ItemStack icon, final BooleanSupplier isSelected, final Runnable selecting) {
		super(WIDTH, HEIGHT, name, isSelected, selecting);
		this.icon = icon;
		// There may be no room for all of it
		this.setTooltip(Tooltip.create(this.getMessage()));
	}

	/** Why it cannot be used. */
	final void warn(final String problem) {
		this.setTooltip(Tooltip.create(SettingText.warning(problem)));
	}

	final void explain(final String text) {
		this.setTooltip(Tooltip.create(Component.literal(text)));
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		BigIcon.draw(graphics, this.icon, this.getX() + (this.getWidth() - BigIcon.SIZE) / 2, this.getY() + ICON_TOP);
		this.drawName(graphics, NAME_TOP);
	}
}
