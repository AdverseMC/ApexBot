package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;

/** A list that is drawn in the same way on every Minecraft version. Up to 26.3, the mouse position is handed from method to method. */
abstract class DrawnList extends ContainerObjectSelectionList<DrawnList.Row> {
	DrawnList(final Minecraft minecraft, final int width, final int height, final int y, final int rowHeight) {
		super(minecraft, width, height, y, rowHeight);
	}

	/** Called after the list is drawn. */
	abstract void drawTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	@Override
	public void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
		this.drawTooltip(graphics, mouseX, mouseY);
	}

	abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
		/** @param widgets draws a widget that belongs to this row */
		abstract void draw(GuiGraphicsExtractor graphics, Consumer<AbstractWidget> widgets);

		@Override
		public void extractContent(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final boolean hovered, final float partialTick) {
			this.draw(graphics, widget -> widget.extractRenderState(graphics, mouseX, mouseY, partialTick));
		}
	}
}
