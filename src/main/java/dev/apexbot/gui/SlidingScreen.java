package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A screen of the menu: a window with the game around it. What is opened slides in from below, and what was there before makes room at the top. The way back is the other way round. The menu itself only comes from a little below its place.
 * Only the categories of the {@link MainScreen} slide sideways.
 * Only the picture moves: everything can be clicked at once, where it will be.
 */
abstract class SlidingScreen extends DrawnScreen {
	/** How far below its place the menu starts when it opens, and ends when it closes, as a part of the screen. All the way would look hasty in such a short time. */
	private static final double OPENING_DISTANCE = 0.1;

	/** On a large screen, texts would otherwise be far away from what they belong to. */
	private static final int MAX_WIDTH = 480;
	private static final int MAX_HEIGHT = 300;
	private static final int WIDE_SCREEN = 400;
	/** Around the window. */
	private static final int WIDE_MARGIN = 14;
	static final int SMALL_MARGIN = 6;
	/** In the window, on both sides. */
	private static final int SIDE_PADDING = 10;
	private static final int SMALL_SIDE_PADDING = 5;

	/** The last one that was shown, until the menu is closed. */
	private static @Nullable SlidingScreen last;
	/** Already closed, but still on its way out. */
	private static @Nullable SlidingScreen closing;
	private static final Glide CLOSING = new Glide();
	private static int closingScale;

	/** 0 if it is in its place, and 1 or -1 if it is just out of sight. */
	private final Glide distance = new Glide();
	/** The one that makes room for it. Null if the menu was just opened. */
	private @Nullable SlidingScreen previous;

	SlidingScreen(final Component title) {
		super(title);
	}

	/** The screen that the way back leads to. */
	abstract @Nullable Screen parent();

	/** As big as makes sense. */
	final ScreenRectangle largeWindow() {
		int windowWidth = Math.min(this.width - 2 * (this.width < WIDE_SCREEN ? SMALL_MARGIN : WIDE_MARGIN), MAX_WIDTH);
		int windowHeight = Math.min(this.height - 2 * SMALL_MARGIN, MAX_HEIGHT);
		return new ScreenRectangle((this.width - windowWidth) / 2, (this.height - windowHeight) / 2, windowWidth, windowHeight);
	}

	/** What a large window has room for above a line of buttons. @param top where it starts */
	final ScreenRectangle areaBelow(final ScreenRectangle window, final int top) {
		int bottom = window.bottom() - SMALL_MARGIN - MenuButton.HEIGHT - Page.FOOTER_GAP;
		int padding = this.width < WIDE_SCREEN ? SMALL_SIDE_PADDING : SIDE_PADDING;
		return new ScreenRectangle(window.left() + padding, top, window.width() - 2 * padding, bottom - top);
	}

	/** The window and everything on it. */
	abstract void drawContents(GuiGraphicsExtractor graphics, Runnable widgets, Consumer<AbstractWidget> drawing);

	/** For {@link MenuSize}, once the menu is closed. */
	static void forgetLast() {
		last = null;
	}

	@Override
	public void added() {
		super.added();
		MenuSize.begin();
		closing = null;
		// It can also come back from one of Minecraft's own screens
		if (last != this) {
			this.previous = last;
			if (last != null) {
				last.stop();
			}

			this.distance.start(last == null ? OPENING_DISTANCE : this.parent() == last ? 1.0 : -1.0, 0.0);
			last = this;
		}
	}

	private void stop() {
		this.previous = null;
		this.distance.jump(0.0);
	}

	/** @param next null to close the menu */
	final void leaveTo(final @Nullable Screen next) {
		if (next == null) {
			this.slideOut();
		}

		this.minecraft.gui.setScreen(next);
		if (!(next instanceof SlidingScreen)) {
			MenuSize.end();
		}
	}

	/** Call this right before the menu is closed. It slides away while the player can already go on. */
	final void slideOut() {
		if (Glide.isOn()) {
			this.stop();
			closing = this;
			closingScale = this.minecraft.getWindow().getGuiScale();
			CLOSING.start(0.0, 1.0);
		}
	}

	/** Called when the screen is empty again. */
	static void drawClosing(final GuiGraphicsExtractor graphics) {
		SlidingScreen screen = closing;
		if (screen == null) {
			return;
		}

		double now = CLOSING.now();
		if (now == 1.0 || Minecraft.getInstance().gui.screen() != null) {
			closing = null;
			return;
		}

		graphics.pose().pushMatrix();
		// The menu can have another size than the game
		float scale = (float)closingScale / screen.minecraft.getWindow().getGuiScale();
		graphics.pose().scale(scale, scale);
		Style.dim(graphics, screen.width, screen.height, 1.0 - now);

		graphics.pose().translate(0.0F, (float)(now * OPENING_DISTANCE * screen.height));
		screen.drawAgain(graphics);
		graphics.pose().popMatrix();
	}

	@Override
	final void drawBackground(final GuiGraphicsExtractor graphics, final Runnable background) {
		if (this.minecraft.level != null) {
			Style.dim(graphics, this.width, this.height, this.previous == null ? 1.0 - this.distance.now() / OPENING_DISTANCE : 1.0);
		} else {
			// The picture behind the title screen
			background.run();
		}
	}

	@Override
	final void draw(final GuiGraphicsExtractor graphics, final Runnable widgets, final Consumer<AbstractWidget> drawing) {
		double now = this.distance.now();
		if (now == 0.0) {
			this.previous = null;
		}

		graphics.pose().pushMatrix();
		graphics.pose().translate(0.0F, (float)(now * this.height));
		this.drawContents(graphics, widgets, drawing);
		graphics.pose().popMatrix();
		if (this.previous != null) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(0.0F, (float)((now - Math.signum(now)) * this.height));
			this.previous.drawAgain(graphics);
			graphics.pose().popMatrix();
		}
	}
}
