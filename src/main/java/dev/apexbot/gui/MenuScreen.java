package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import net.minecraft.client.gui.screens.Screen;

/** A screen that asks the server to do something, opened from a {@link BoxesPage}. Goes back there once it is done. */
abstract class MenuScreen extends LayoutScreen {
	final BoxesPage page;

	MenuScreen(final BoxesPage page, final Screen lastScreen, final String title) {
		super(lastScreen, title);
		this.page = page;
	}

	/** For what cannot be undone. */
	final void askFirst(final String question, final String warning, final String yesText, final Runnable action) {
		QuestionScreen.ask(this, question, warning, yesText, action);
	}

	/** Where to go after the message that something did not work. */
	Screen afterProblem() {
		return this;
	}

	void answered(final Answer answer) {
		if (answer.worked()) {
			this.page.tell(answer.text());
			this.minecraft.gui.setScreen(this.page.screen);
		} else {
			QuestionScreen.tell(this.afterProblem(), "That did not work", SettingText.warning(answer.text()));
		}
	}
}
