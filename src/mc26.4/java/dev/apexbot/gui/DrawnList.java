package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;

/** A list that is drawn in the same way on every Minecraft version. Since 26.4, the graphics know the mouse position. */
abstract class DrawnList extends SmoothList<DrawnList.Row> {
	DrawnList(final Minecraft minecraft, final int width, final int height, final int y, final int rowHeight) {
		super(minecraft, width, height, y, rowHeight);
	}

	/** Called after the list is drawn. */
	abstract void drawTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY);

	@Override
	public void extractWidgetRenderState(final GuiGraphicsExtractor graphics) {
		this.glide();
		super.extractWidgetRenderState(graphics);
		this.drawTooltip(graphics, graphics.mouseX(), graphics.mouseY());
	}

	@Override
	protected void extractScrollbar(final GuiGraphicsExtractor graphics) {
		this.drawScrollbar(graphics);
	}

	@Override
	protected void extractListItems(final GuiGraphicsExtractor graphics) {
		this.drawRows(graphics, () -> super.extractListItems(graphics), row -> row.extractContent(graphics, false));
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
		public void extractContent(final GuiGraphicsExtractor graphics, final boolean hovered) {
			this.draw(graphics, widget -> widget.extractRenderState(graphics));
		}
	}
}
