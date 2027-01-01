package dev.apexbot.gui;

import java.util.List;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Rows of the same height below each other. */
final class RowList extends PageList {
	private List<? extends DrawnList.Row> rows = List.of();
	private Component emptyText = CommonComponents.EMPTY;

	RowList(final int rowHeight) {
		super(rowHeight);
	}

	/** @param textIfEmpty shown if there are no rows */
	void show(final List<? extends DrawnList.Row> newRows, final Component textIfEmpty) {
		this.rows = newRows;
		this.emptyText = textIfEmpty;
		this.arrange();
	}

	@Override
	void fill() {
		this.rows.forEach(this::addEntry);
		if (this.rows.isEmpty()) {
			this.addText(this.emptyText);
		}
	}
}
