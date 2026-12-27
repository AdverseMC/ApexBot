package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A button with more on it than a text, drawn in the same way on every Minecraft version. Since 26.4, the graphics know the mouse position. */
abstract class DrawnButton extends AbstractButton {
	DrawnButton(final int width, final int height, final Component name) {
		super(0, 0, width, height, name);
	}

	/** The empty button. */
	void drawBackground(final GuiGraphicsExtractor graphics) {
		this.extractDefaultSprite(graphics);
	}

	/** Called after the empty button is drawn. */
	abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	@Override
	protected void extractContents(final GuiGraphicsExtractor graphics) {
		this.drawBackground(graphics);
		this.draw(graphics, graphics.mouseX(), graphics.mouseY());
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
