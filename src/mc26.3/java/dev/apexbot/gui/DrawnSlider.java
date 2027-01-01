package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** A slider in the style of the menu. Up to 26.3, the mouse position is handed from method to method. */
abstract class DrawnSlider extends AbstractSliderButton {
	DrawnSlider(final int width, final int height, final Component text, final double value) {
		super(0, 0, width, height, text, value);
	}

	/** Whether to show that it can be moved. */
	final boolean isLit() {
		return this.active && (this.isHovered() || this.isFocused());
	}

	abstract void draw(GuiGraphicsExtractor graphics);

	@Override
	public void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.draw(graphics);
		this.handleCursor(graphics);
	}
}
