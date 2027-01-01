package dev.apexbot.gui;

import com.mojang.blaze3d.Blaze3D;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Asks or tells the player something, with a button for each answer. Escape only goes back. */
final class QuestionScreen extends LayoutScreen {
	/** Three of them fit into the smallest window. */
	private static final int ANSWER_WIDTH = 92;

	private final Component text;
	private final List<MenuButton> answers = new ArrayList<>();

	QuestionScreen(final @Nullable Screen lastScreen, final String title, final Component text) {
		super(lastScreen, title);
		this.text = text;
	}

	/** Adds a button. */
	QuestionScreen with(final String answer, final boolean isMain, final Runnable action) {
		this.answers.add(new MenuButton(answer, ANSWER_WIDTH, action).main(() -> isMain));
		return this;
	}

	/** Adds a button that only goes back. */
	QuestionScreen withBack(final String answer) {
		return this.with(answer, false, this::onClose);
	}

	/** So that there is no way to choose the last answer now. */
	QuestionScreen usable(final boolean isUsable) {
		this.answers.getLast().active = isUsable;
		return this;
	}

	private static void show(final Screen screen) {
		Minecraft.getInstance().gui.setScreen(screen);
	}

	/** Before something that cannot be undone. @param action called back on the screen it was asked from */
	static void ask(final Screen screen, final String question, final String warning, final String yesText, final Runnable action) {
		show(new QuestionScreen(screen, question, SettingText.warning(warning)).with(yesText, false, () -> {
			// Back there first, because this is what gets the answer of the server
			show(screen);
			action.run();
		}).withBack("Cancel"));
	}

	/** @param screen where to go back to. Null for the game */
	static void tell(final @Nullable Screen screen, final String title, final Component text) {
		show(new QuestionScreen(screen, title, text).withBack("Back"));
	}

	/** So that nobody is sent to a website by surprise. */
	static void askToOpen(final Screen screen, final URI address) {
		show(new QuestionScreen(screen, "Open this page in your browser?", Component.literal(address.toString()).withColor(Style.PALE)).with("Open", true, () -> {
			show(screen);
			Blaze3D.openUri(address);
		}).with("Copy link", false, () -> {
			Minecraft.getInstance().keyboardHandler.setClipboard(address.toString());
			show(screen);
		}).withBack("Cancel"));
	}

	@Override
	void fill() {
		this.addText(this.text);
		this.answers.forEach(this.footer::addChild);
	}

	@Override
	protected void setInitialFocus() {
		// Otherwise Enter or space would choose the first answer by accident
	}
}
