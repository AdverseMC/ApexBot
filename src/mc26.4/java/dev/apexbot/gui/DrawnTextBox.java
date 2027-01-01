package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A box to type in, in the style of the menu. Since 26.4, the graphics know the mouse position. */
final class DrawnTextBox extends EditBox {
	static final int HEIGHT = 18;
	/** On both sides of the text together, as in Minecraft's own boxes. */
	private static final int PADDING = 8;

	DrawnTextBox(final int width, final Component name) {
		super(Minecraft.getInstance().font, width, HEIGHT, name);
		this.setTextColor(Style.WHITE);
	}

	/** Otherwise Minecraft would draw its own box. The text stays where it is in one. */
	@Override
	public boolean isBordered() {
		return false;
	}

	@Override
	public int getInnerWidth() {
		return this.width - PADDING;
	}

	@Override
	public void extractWidgetRenderState(final GuiGraphicsExtractor graphics) {
		Style.field(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isFocused());
		super.extractWidgetRenderState(graphics);
	}
}
