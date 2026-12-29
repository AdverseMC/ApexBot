package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A screen of the menu. What is opened slides in from below, and what was there before makes room at the top. The way back is the other way round.
 * Only the categories of the {@link MainScreen} slide sideways.
 * Only the picture moves: everything can be clicked at once, where it will be.
 */
abstract class SlidingScreen extends DrawnScreen {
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

			this.distance.start(last == null || this.parent() == last ? 1.0 : -1.0, 0.0);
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
		graphics.pose().translate(0.0F, (float)(now * screen.height));
		screen.extractMenuBackground(graphics);
		screen.drawAgain(graphics);
		graphics.pose().popMatrix();
	}

	@Override
	final void drawBackground(final GuiGraphicsExtractor graphics, final Runnable background) {
		graphics.pose().pushMatrix();
		// Without a world, there is nothing behind it
		if (this.previous == null && this.minecraft.level != null) {
			graphics.pose().translate(0.0F, (float)(this.distance.now() * this.height));
		}

		background.run();
		graphics.pose().popMatrix();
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
