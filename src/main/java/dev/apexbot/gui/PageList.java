package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/** A list in a window. Its rows are as wide as the list, and make room for the scrollbar if there is one. */
abstract class PageList extends DrawnList {
	/** Minecraft leaves this free around what is in a row. */
	private static final int ROW_PADDING = 2;
	/** Minecraft leaves this free above the first row. */
	private static final int TOP_PADDING = 4;
	/** At the right, for the scrollbar. */
	private static final int BAR_MARGIN = 8;

	private boolean hasScrollbar;

	/** @param rowHeight with what is free below a row */
	PageList(final int rowHeight) {
		super(Minecraft.getInstance(), 0, 0, 0, rowHeight);
	}

	/** Adds all rows. They can be {@link #rowWidth} wide. */
	abstract void fill();

	void place(final ScreenRectangle area) {
		this.updateSizeAndPosition(area.width(), area.height() + TOP_PADDING, area.left(), area.top() - TOP_PADDING);
		this.arrange();
	}

	/** Fills it anew. Stays where it is scrolled to, as far as that is still possible. */
	final void arrange() {
		double scroll = this.scrollAmount();
		this.setFocused(null);
		this.fill(false);
		if (this.scrollable()) {
			this.fill(true);
		}

		this.setScrollAmount(scroll);
	}

	private void fill(final boolean withScrollbar) {
		this.hasScrollbar = withScrollbar;
		this.clearEntries();
		this.fill();
	}

	/** Before it is placed, there is no room for anything. */
	final int rowWidth() {
		return Math.max(this.width - (this.hasScrollbar ? BAR_MARGIN : 0), 1);
	}

	/** Text instead of anything else. */
	final void addText(final Component text) {
		TextRow row = new TextRow(Minecraft.getInstance().font, text, this.rowWidth(), 4);
		this.addEntry(row, row.height());
	}

	@Override
	public int getRowWidth() {
		return this.rowWidth() + 2 * ROW_PADDING;
	}

	@Override
	public int getRowLeft() {
		return this.getX() - ROW_PADDING;
	}

	@Override
	protected int scrollBarX() {
		return this.getRight() - this.scrollbarWidth() + 1;
	}

	/** Most rows have their own. */
	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
	}
}
