package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Something to look at that cannot be clicked, drawn in the same way on every Minecraft version. Since 26.4, the graphics know the mouse position. */
abstract class DrawnWidget extends AbstractWidget {
	DrawnWidget(final int width, final int height, final Component name) {
		super(0, 0, width, height, name);
		this.active = false;
	}

	abstract void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	@Override
	protected void extractWidgetRenderState(final GuiGraphicsExtractor graphics) {
		this.draw(graphics, graphics.mouseX(), graphics.mouseY());
	}

	@Override
	protected void updateWidgetNarration(final NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, this.getMessage());
	}
}
