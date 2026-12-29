package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;

/** What the {@link MainScreen} shows for one category. To add one, put it into the list there. */
abstract class Page implements Edits {
	/** Between buttons next to each other. */
	static final int GAP = 4;

	final String title;
	/** Everything on the page. Each page puts it in its place itself. */
	final LinearLayout layout = LinearLayout.vertical().spacing(8);

	Page(final String title) {
		this.title = title;
	}

	/** Puts everything in its place. @param area between the categories and the button that closes the menu */
	abstract void doLayout(ScreenRectangle area);

	/** Most pages change nothing, or do so at once. */
	@Override
	public List<String> edits() {
		return List.of();
	}

	@Override
	public void applyEdits() {
	}

	@Override
	public void discardEdits() {
	}

	/** Next to the button that closes the menu. @param x where it starts, seen from the middle */
	static void placeInFooter(final Button button, final ScreenRectangle area, final int x) {
		button.setPosition(area.left() + area.width() / 2 + x, area.bottom() + (MainScreen.FOOTER_HEIGHT - button.getHeight()) / 2);
	}

	/** Called 20 times a second while this page is shown. */
	void tick() {
	}

	/** Called before anything else on the screen gets a click. @return whether nobody else should */
	boolean mouseClicked(final double x, final double y) {
		return false;
	}

	/** Called before anything else on the screen gets a key. @return whether nobody else should */
	boolean keyPressed(final KeyEvent event) {
		return false;
	}

	final void visitWidgets(final Consumer<AbstractWidget> widgets) {
		this.layout.visitWidgets(widgets);
	}
}
