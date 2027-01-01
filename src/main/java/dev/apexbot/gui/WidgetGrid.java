package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Widgets of the same size in rows and columns, which scroll if there are too many. As many next to each other as there is room for. */
final class WidgetGrid extends PageList {
	private final int cellWidth;
	private final boolean isStretched;
	private List<? extends AbstractWidget> cells = List.of();
	private Component emptyText = CommonComponents.EMPTY;

	/** @param isStretched whether the widgets get wider until nothing is left free. Otherwise they are in the middle */
	WidgetGrid(final int cellWidth, final int cellHeight, final boolean isStretched) {
		super(cellHeight + WidgetRow.GAP);
		this.cellWidth = cellWidth;
		this.isStretched = isStretched;
	}

	/** @param textIfEmpty shown if there are no widgets */
	void show(final List<? extends AbstractWidget> newCells, final Component textIfEmpty) {
		this.cells = newCells;
		this.emptyText = textIfEmpty;
		this.arrange();
	}

	@Override
	void fill() {
		int room = this.rowWidth() + WidgetRow.GAP;
		int columns = Math.max(room / (this.cellWidth + WidgetRow.GAP), 1);
		int width = this.isStretched ? room / columns - WidgetRow.GAP : this.cellWidth;
		int left = this.isStretched ? 0 : (room - columns * (this.cellWidth + WidgetRow.GAP)) / 2;
		this.cells.forEach(cell -> cell.setWidth(width));
		for (int from = 0; from < this.cells.size(); from += columns) {
			this.addEntry(new WidgetRow(this.cells.subList(from, Math.min(from + columns, this.cells.size())), width, left));
		}

		if (this.cells.isEmpty()) {
			this.addText(this.emptyText);
		}
	}
}
