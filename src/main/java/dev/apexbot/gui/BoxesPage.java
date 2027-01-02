package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/** Things that are kept on the server, such as kits, what can be done with them, and mostly a button to create another. */
abstract class BoxesPage extends Page {
	/** Of the line above the boxes. */
	static final int TOP_HEIGHT = 22;
	private static final int TEXT_TOP = 5;

	final MainScreen screen;
	/** Null if nobody can create more of them. */
	final @Nullable MenuButton createButton;
	/** What was done last, or how many there are. */
	private final StringWidget news;
	private boolean hasNews;

	BoxesPage(final MainScreen screen, final String title, final Item icon, final String createText, final String createTooltip, final int createWidth) {
		super(title, icon);
		this.screen = screen;
		this.createButton = this.layout.addChild(new MenuButton(createText, createWidth, () -> open(this.createScreen())).explain(createTooltip));
		// Until the server says that they may
		this.createButton.active = false;
		this.news = this.layout.addChild(new StringWidget(CommonComponents.EMPTY, Minecraft.getInstance().font));
	}

	/** Without a button to create another. */
	BoxesPage(final MainScreen screen, final String title, final Item icon) {
		super(title, icon);
		this.screen = screen;
		this.createButton = null;
		this.news = this.layout.addChild(new StringWidget(CommonComponents.EMPTY, Minecraft.getInstance().font));
	}

	final void setCanCreate(final boolean canCreate) {
		if (this.createButton != null) {
			this.createButton.active = canCreate;
		}
	}

	/** Asks the server for everything on the page. */
	abstract void refresh();

	/** What the button opens. */
	Screen createScreen() {
		throw new UnsupportedOperationException("Nobody can create more of them");
	}

	static void open(final Screen screen) {
		Minecraft.getInstance().gui.setScreen(screen);
	}

	/** Shows what was done. */
	void tell(final String text) {
		this.hasNews = true;
		this.show(text, Style.PALE);
	}

	/** Only says how many there are as long as there is nothing else to say. @param name of one of them */
	final void count(final int number, final String name) {
		if (!this.hasNews) {
			this.show(number + " " + name + (number == 1 ? "" : "s"), Style.LILAC);
		}
	}

	private void show(final String text, final int color) {
		this.news.setMessage(Component.literal(text).withColor(color));
		// There may be no room for all of it
		this.news.setTooltip(this.hasNews ? Tooltip.create(Component.literal(text)) : null);
	}

	/** After a click on one of the buttons. */
	final void answered(final Answer answer) {
		if (answer.worked()) {
			this.tell(answer.text());
			this.refresh();
		} else {
			QuestionScreen.tell(this.screen, "That did not work", SettingText.warning(answer.text()));
		}
	}

	/** Why there is nothing, or what to do if there is nothing yet. */
	static Component emptyText(final Optional<String> problem, final String textIfEmpty) {
		return problem.map(SettingText::warning).orElse(Component.literal(textIfEmpty));
	}

	/** Puts the news and the button to create another into the line above the boxes. */
	final void placeTop(final int x, final int y, final int width) {
		int buttonWidth = this.createButton == null ? 0 : this.createButton.getWidth() + GAP;
		if (this.createButton != null) {
			this.createButton.setPosition(x + width - this.createButton.getWidth(), y);
		}

		this.news.setMaxWidth(width - buttonWidth);
		this.news.setPosition(x, y + TEXT_TOP);
	}
}
