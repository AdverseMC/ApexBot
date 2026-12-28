package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Widgets of the same size in rows and columns, which scroll if there are too many. As many next to each other as there is room for. */
final class WidgetGrid extends DrawnList {
	/** Minecraft leaves this free around what is in a row. */
	private static final int ROW_PADDING = 2;
	/** On both sides together, for the scrollbar. */
	private static final int MARGIN = 40;

	private final int cellWidth;
	private final int maxColumns;
	private List<? extends AbstractWidget> cells = List.of();
	private Component emptyText = Component.empty();

	WidgetGrid(final int cellWidth, final int cellHeight, final int maxColumns) {
		super(Minecraft.getInstance(), 0, 0, 0, cellHeight + WidgetRow.GAP);
		this.cellWidth = cellWidth;
		this.maxColumns = maxColumns;
	}

	/**
	 * Stays where it is scrolled to, as far as that is still possible.
	 *
	 * @param textIfEmpty shown if there are no widgets
	 */
	void show(final List<? extends AbstractWidget> newCells, final Component textIfEmpty) {
		this.cells = newCells;
		this.emptyText = textIfEmpty;
		this.arrange();
	}

	void place(final int width, final int height, final int y) {
		this.updateSizeAndPosition(width, height, y);
		this.arrange();
	}

	private void arrange() {
		double scroll = this.scrollAmount();
		int columns = this.columns();
		this.setFocused(null);
		this.clearEntries();
		for (int from = 0; from < this.cells.size(); from += columns) {
			this.addEntry(new WidgetRow(this.cells.subList(from, Math.min(from + columns, this.cells.size())), this.cellWidth, false));
		}

		if (this.cells.isEmpty()) {
			this.addEntry(new TextRow(Minecraft.getInstance().font, this.emptyText, this.getRowWidth(), 4));
		}

		this.setScrollAmount(scroll);
	}

	private int columns() {
		return Math.clamp((this.width - MARGIN + WidgetRow.GAP) / (this.cellWidth + WidgetRow.GAP), 1, this.maxColumns);
	}

	@Override
	public int getRowWidth() {
		return this.columns() * (this.cellWidth + WidgetRow.GAP) - WidgetRow.GAP + 2 * ROW_PADDING;
	}

	/** Where the first column starts. */
	int left() {
		return this.getRowLeft() + ROW_PADDING;
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		// The widgets have their own
	}
}
