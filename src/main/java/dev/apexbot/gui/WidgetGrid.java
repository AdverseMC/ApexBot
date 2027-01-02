package dev.apexbot.gui;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Widgets of the same size in rows and columns, which scroll if there are too many. As many next to each other as there is room for. They
 * can be in two {@link Fold}s: those that came with the world, and one's own.
 */
final class WidgetGrid extends PageList {
	private final int cellWidth;
	private final int rowHeight;
	private final boolean isStretched;
	private List<? extends AbstractWidget> cells = List.of();
	private Component emptyText = CommonComponents.EMPTY;
	/** Empty if everything is together. */
	private List<Fold> folds = List.of();
	private @Nullable Fold ofWorld;
	private @Nullable Fold own;
	/** The names of one's own. Null as long as nothing is known. */
	private @Nullable Set<String> ownNames;
	/** How far open the folds were when the rows were made, together. */
	private double openness;
	/** Where the one that is opening starts and ends, from the top of the list. */
	private int openingTop;
	private int openingBottom;

	/** @param isStretched whether the widgets get wider until nothing is left free. Otherwise they are in the middle */
	WidgetGrid(final int cellWidth, final int cellHeight, final boolean isStretched) {
		super(cellHeight + WidgetRow.GAP);
		this.cellWidth = cellWidth;
		this.rowHeight = cellHeight + WidgetRow.GAP;
		this.isStretched = isStretched;
	}

	/** @param textIfEmpty shown if there are no widgets */
	void show(final List<? extends AbstractWidget> newCells, final Component textIfEmpty) {
		this.cells = newCells;
		this.emptyText = textIfEmpty;
		this.folds = List.of();
		this.arrange();
	}

	/**
	 * In two folds if the world has any, or else together.
	 *
	 * @param kind what one of them is called, such as "kit"
	 * @param textIfEmpty shown if there are none at all
	 */
	void show(final String kind, final List<? extends AbstractWidget> cellsOfWorld, final List<? extends AbstractWidget> ownCells, final Component textIfEmpty) {
		Set<String> names = ownCells.stream().map(cell -> cell.getMessage().getString()).collect(Collectors.toSet());
		boolean hasNew = this.ownNames != null && !this.ownNames.containsAll(names);
		this.ownNames = cellsOfWorld.isEmpty() && ownCells.isEmpty() ? null : names;
		if (cellsOfWorld.isEmpty()) {
			this.show(ownCells, textIfEmpty);
			return;
		}

		if (this.ofWorld == null) {
			this.ofWorld = new Fold("This world", kind + " of world", true);
			this.own = new Fold("Own", kind, false);
		}

		this.ofWorld.show(cellsOfWorld, count(cellsOfWorld.size(), kind));
		this.own.show(ownCells, count(ownCells.size(), kind));
		if (hasNew) {
			// Whoever has just made one wants to see it
			this.own.setOpen(true);
		}

		this.emptyText = Component.literal("You have no " + kind + "s of your own yet.");
		this.folds = List.of(this.ofWorld, this.own);
		this.arrange();
	}

	private static String count(final int count, final String kind) {
		return count + " " + kind + (count == 1 ? "" : "s");
	}

	@Override
	void fill() {
		if (this.folds.isEmpty()) {
			this.addCells(this.cells, Integer.MAX_VALUE);
			if (this.cells.isEmpty()) {
				this.addText(this.emptyText);
			}

			return;
		}

		this.openness = this.opennessNow();
		this.openingBottom = 0;
		int top = 0;
		for (Fold fold : this.folds) {
			fold.setWidth(this.rowWidth());
			this.addEntry(new WidgetRow(List.of(fold), this.rowWidth(), 0), Fold.HEIGHT + WidgetRow.GAP);
			int start = top;
			top += Fold.HEIGHT + WidgetRow.GAP;
			double share = fold.openness();
			if (!fold.cells().isEmpty()) {
				int height = Math.ceilDiv(fold.cells().size(), this.columns()) * this.rowHeight;
				int visible = (int)Math.round(height * share);
				this.addCells(fold.cells(), visible);
				top += visible;
			} else if (share == 1.0) {
				TextRow text = new TextRow(Minecraft.getInstance().font, this.emptyText, this.rowWidth(), 4);
				this.addEntry(text, text.height());
				top += text.height();
			}

			if (fold.isOpen() && share < 1.0) {
				this.openingTop = start;
				this.openingBottom = top;
			}
		}
	}

	private double opennessNow() {
		return this.folds.stream().mapToDouble(Fold::openness).sum();
	}

	private int columns() {
		return Math.max((this.rowWidth() + WidgetRow.GAP) / (this.cellWidth + WidgetRow.GAP), 1);
	}

	/** @param visible how much of them can be seen, from the top */
	private void addCells(final List<? extends AbstractWidget> all, final int visible) {
		int room = this.rowWidth() + WidgetRow.GAP;
		int columns = this.columns();
		int width = this.isStretched ? room / columns - WidgetRow.GAP : this.cellWidth;
		int left = this.isStretched ? 0 : (room - columns * (this.cellWidth + WidgetRow.GAP)) / 2;
		all.forEach(cell -> cell.setWidth(width));
		int rest = visible;
		for (int from = 0; from < all.size() && rest > 0; from += columns) {
			WidgetRow row = new WidgetRow(all.subList(from, Math.min(from + columns, all.size())), width, left);
			int height = Math.min(rest, this.rowHeight);
			if (height < this.rowHeight) {
				row.cutOffAt(height);
			}

			this.addEntry(row, height);
			rest -= height;
		}
	}

	/** While a fold opens or closes, there are other rows in every frame. */
	@Override
	void glide() {
		if (!this.folds.isEmpty() && this.opennessNow() != this.openness) {
			Row focused = this.getFocused();
			this.arrange();
			this.folds.stream().filter(AbstractWidget::isFocused).findFirst().ifPresent(fold -> this.focusAgain(focused, fold));
			if (this.openingBottom > 0) {
				// What opens below the end of the list comes into view, but never so far that its bar is gone
				this.setScrollAmount(Math.max(this.scrollAmount(), Math.min(this.openingTop, this.openingBottom + 2 * WidgetRow.GAP - this.height)));
			}
		}

		super.glide();
	}

	/** Its row is a new one. */
	private void focusAgain(final @Nullable Row before, final Fold fold) {
		if (before != null) {
			this.children().stream().filter(row -> row.children().contains(fold)).findFirst().ifPresent(row -> {
				row.setFocused(fold);
				this.setFocused(row);
			});
		}
	}
}
