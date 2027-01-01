package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;

/** A list that is drawn in the same way on every Minecraft version. Up to 26.3, the mouse position is handed from method to method. */
abstract class DrawnList extends SmoothList<DrawnList.Row> {
	DrawnList(final Minecraft minecraft, final int width, final int height, final int y, final int rowHeight) {
		super(minecraft, width, height, y, rowHeight);
	}

	/** Called after the list is drawn. */
	abstract void drawTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	@Override
	public void extractWidgetRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.glide();
		super.extractWidgetRenderState(graphics, mouseX, mouseY, partialTick);
		this.drawTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void extractScrollbar(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		this.drawScrollbar(graphics);
	}

	@Override
	protected void extractListItems(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partialTick) {
		this.drawRows(graphics, () -> super.extractListItems(graphics, mouseX, mouseY, partialTick), row -> row.extractContent(graphics, mouseX, mouseY, false, partialTick));
	}

	/**
	 * @param rows draws all those in the list
	 * @param drawing draws any other row
	 */
	void drawRows(final GuiGraphicsExtractor graphics, final Runnable rows, final Consumer<Row> drawing) {
		rows.run();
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
