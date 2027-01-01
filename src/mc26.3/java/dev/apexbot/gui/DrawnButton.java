package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** A button with more on it than a text, drawn in the same way on every Minecraft version. Up to 26.3, the mouse position is handed from method to method. */
abstract class DrawnButton extends AbstractButton {
	DrawnButton(final int width, final int height, final Component name) {
		super(0, 0, width, height, name);
	}

	/** Whether to show that a click would hit it. After one, it keeps the focus, but only with the keyboard does that say where one is. */
	final boolean isLit() {
		return this.active && (this.isHovered() || this.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard());
	}

	/** The empty button. */
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.button(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.active, this.isLit(), false);
	}

	/** Called after the empty button is drawn. */
	abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	@Override
	protected void extractContents(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.drawBackground(graphics);
		this.draw(graphics, mouseX, mouseY);
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		this.defaultButtonNarrationText(output);
	}
}
