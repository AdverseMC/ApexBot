package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Asks for something, and explains what will happen. */
final class ExplainedAskScreen extends AskScreen {
	private final Component explanation;

	ExplainedAskScreen(
		final BoxesPage page, final Screen lastScreen, final String title, final Component explanation, final Question question, final String suggestion, final String doneText, final Consumer<String> done
	) {
		super(page, lastScreen, title, question, suggestion, doneText, done);
		this.explanation = explanation;
	}

	@Override
	void fillTop() {
		this.addText(this.explanation);
	}
}
