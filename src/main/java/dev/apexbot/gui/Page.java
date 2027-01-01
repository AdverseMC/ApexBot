package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.Item;

/** What the {@link MainScreen} shows for one category. To add one, put it into the list there. */
abstract class Page implements Edits {
	/** Between buttons next to each other. */
	static final int GAP = 4;
	/** Between a page and the buttons below it. */
	static final int FOOTER_GAP = 6;
	/** Where the rest of a page starts that has a {@link SideList}. */
	static final int SIDE_WIDTH = SideList.WIDTH + 10;
	private static final int APPLY_WIDTH = 110;

	final String title;
	/** In the bar at the top. */
	final Item icon;
	/** Everything on the page. Each page puts it in its place itself. */
	final LinearLayout layout = LinearLayout.vertical().spacing(8);

	Page(final String title, final Item icon) {
		this.title = title;
		this.icon = icon;
	}

	/** Puts everything in its place. @param area between the categories and the button that closes the menu. That one is at the right */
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

	/** In the line with the button that closes the menu. @param x where it starts, seen from the left side */
	static void placeInFooter(final AbstractWidget button, final ScreenRectangle area, final int x) {
		button.setPosition(area.left() + x, area.bottom() + FOOTER_GAP);
	}

	/** For a page with something to apply. It has to hand it to {@link #updateApplyButton} after every change, and to {@link #placeApplyButton}. */
	final MenuButton applyButton() {
		MenuButton made = new MenuButton("", APPLY_WIDTH, this::applyEdits).main(() -> true);
		this.updateApplyButton(made);
		return made;
	}

	final void updateApplyButton(final MenuButton button) {
		Edits.update(button, this);
	}

	static void placeApplyButton(final MenuButton button, final ScreenRectangle area) {
		button.setWidth(Math.min(APPLY_WIDTH, area.width() - SIDE_WIDTH - MainScreen.DONE_WIDTH - GAP));
		placeInFooter(button, area, SIDE_WIDTH);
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

	/** @param drawing draws a widget */
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
		this.visitWidgets(drawing);
	}

	final void visitWidgets(final Consumer<AbstractWidget> widgets) {
		this.layout.visitWidgets(widgets);
	}
}
