package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/** Widgets of the same size in rows and columns, which scroll if there are too many. As many next to each other as there is room for. */
final class WidgetGrid extends DrawnList {
	private static final int GAP = 4;
	/** Minecraft leaves this free around what is in a row. */
	private static final int ROW_PADDING = 2;
	/** On both sides together, for the scrollbar. */
	private static final int MARGIN = 40;

	private final int cellWidth;
	private final int maxColumns;
	private List<? extends AbstractWidget> cells = List.of();
	private Component emptyText = Component.empty();

	WidgetGrid(final int cellWidth, final int cellHeight, final int maxColumns) {
		super(Minecraft.getInstance(), 0, 0, 0, cellHeight + GAP);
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
			this.addEntry(new CellRow(this.cells.subList(from, Math.min(from + columns, this.cells.size()))));
		}

		if (this.cells.isEmpty()) {
			this.addEntry(new TextRow(Minecraft.getInstance().font, this.emptyText, this.getRowWidth(), 4));
		}

		this.setScrollAmount(scroll);
	}

	private int columns() {
		return Math.clamp((this.width - MARGIN + GAP) / (this.cellWidth + GAP), 1, this.maxColumns);
	}

	@Override
	public int getRowWidth() {
		return this.columns() * (this.cellWidth + GAP) - GAP + 2 * ROW_PADDING;
	}

	/** Where the first column starts. */
	int left() {
		return this.getRowLeft() + ROW_PADDING;
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		// The widgets have their own
	}

	private final class CellRow extends Row {
		private final List<? extends AbstractWidget> widgets;

		private CellRow(final List<? extends AbstractWidget> widgets) {
			this.widgets = widgets;
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
			int x = this.getContentX();
			for (AbstractWidget widget : this.widgets) {
				widget.setPosition(x, this.getContentY());
				drawing.accept(widget);
				x += WidgetGrid.this.cellWidth + GAP;
			}
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return this.widgets;
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return this.widgets;
		}
	}

}
