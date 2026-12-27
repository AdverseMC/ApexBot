package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** What the {@link MainScreen} shows for one category. To add one, put it into the list there. */
abstract class Page implements Tab {
	private final Component title;
	/** Everything on the page. Each page puts it in its place itself. */
	final LinearLayout layout = LinearLayout.vertical().spacing(8);

	Page(final String title) {
		this.title = Component.literal(title);
	}

	// Since 26.4, a tab no longer needs these two, so they cannot be marked as overriding anything
	public Component getTabTitle() {
		return this.title;
	}

	public Component getTabExtraNarration() {
		return Component.empty();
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

	@Override
	public void visitChildren(final Consumer<AbstractWidget> widgets) {
		this.layout.visitWidgets(widgets);
	}

	@Override
	public Layout getLayout() {
		return this.layout;
	}
}
