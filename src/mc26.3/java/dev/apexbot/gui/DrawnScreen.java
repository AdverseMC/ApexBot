package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen that is drawn in the same way on every Minecraft version. Up to 26.3, the mouse position is handed from method to method. */
abstract class DrawnScreen extends Screen {
	DrawnScreen(final Component title) {
		super(title);
	}

	/**
	 * @param widgets draws all those added as renderable
	 * @param drawing draws any other widget
	 */
	abstract void draw(GuiGraphicsExtractor graphics, Runnable widgets, Consumer<AbstractWidget> drawing);

	/** @param background draws Minecraft's own */
	abstract void drawBackground(GuiGraphicsExtractor graphics, Runnable background);

	/** Draws it while it is no longer the one on the screen. */
	final void drawAgain(final GuiGraphicsExtractor graphics) {
		this.extractRenderState(graphics, -1, -1, 0.0F);
	}

	@Override
	public final void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.draw(graphics, () -> super.extractRenderState(graphics, mouseX, mouseY, partialTick), widget -> widget.extractRenderState(graphics, mouseX, mouseY, partialTick));
	}

	@Override
	public final void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.drawBackground(graphics, () -> super.extractBackground(graphics, mouseX, mouseY, partialTick));
	}
}
