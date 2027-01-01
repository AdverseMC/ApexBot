package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import org.jspecify.annotations.Nullable;

/** A list that glides when the mouse wheel is turned. Everything else, such as dragging the scrollbar, moves it at once. */
abstract class SmoothList<E extends ContainerObjectSelectionList.Entry<E>> extends ContainerObjectSelectionList<E> {
	private final Glide scroll = new Glide();
	private boolean isWheel;

	SmoothList(final Minecraft minecraft, final int width, final int height, final int y, final int rowHeight) {
		super(minecraft, width, height, y, rowHeight);
	}

	/** Otherwise the keyboard could get into a list that something else covers. */
	@Override
	public @Nullable ComponentPath nextFocusPath(final FocusNavigationEvent event) {
		return this.active ? super.nextFocusPath(event) : null;
	}

	@Override
	protected void extractListBackground(final GuiGraphicsExtractor graphics) {
		// It is on a window already
	}

	@Override
	protected void extractListSeparators(final GuiGraphicsExtractor graphics) {
		// The window has lines of its own
	}

	final void drawScrollbar(final GuiGraphicsExtractor graphics) {
		if (this.scrollable()) {
			// It is thinner than the part that can be clicked
			Style.scrollbar(graphics, this.scrollBarX() + 1, this.getY(), this.getHeight(), this.scrollBarY(), this.scrollerHeight());
		}
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		this.isWheel = true;
		boolean result = super.mouseScrolled(x, y, scrollX, scrollY);
		this.isWheel = false;
		return result;
	}

	@Override
	public void setScrollAmount(final double amount) {
		if (this.isWheel) {
			// Turning it further while it still moves adds up
			double target = Math.clamp(this.scroll.target(), 0.0, this.maxScrollAmount()) + amount - this.scrollAmount();
			this.scroll.start(this.scrollAmount(), Math.clamp(target, 0.0, this.maxScrollAmount()));
			this.glide();
		} else if (amount == this.scrollAmount() && this.scroll.isMoving()) {
			// Only new contents
			super.setScrollAmount(amount);
		} else {
			super.setScrollAmount(amount);
			this.scroll.jump(this.scrollAmount());
		}
	}

	/** Call this before drawing it. */
	void glide() {
		if (this.scroll.isMoving() || this.isWheel) {
			super.setScrollAmount(this.scroll.now());
		}
	}
}
