package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A box to type in, in the style of the menu. Up to 26.3, the mouse position is handed from method to method. */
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
	public void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		Style.field(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isFocused());
		super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
	}
}
