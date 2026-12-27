package dev.apexbot.gui;

import dev.apexbot.build.Builds;
import dev.apexbot.kit.Kits;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.teach.Recordings;
import dev.apexbot.team.BotTeams;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Asks for one thing that has to be typed, such as a name. */
class AskScreen extends MenuScreen {
	static final Question KIT_NAME = new Question("Name of the kit:", Kits.MAX_NAME_LENGTH, c -> c == ' ' || Kits.isValidName(Character.toString(c)), Kits::isValidName);
	static final Question TEAM_NAME = new Question("Name of the team:", BotTeams.MAX_NAME_LENGTH, c -> BotTeams.isValidName(Character.toString(c)), BotTeams::isValidName);
	static final Question MOVE_NAME = new Question("Name of the move:", Recordings.MAX_NAME_LENGTH, c -> Recordings.isValidName(Character.toString(c)), Recordings::isValidName);
	static final Question BUILD_NAME = new Question("Name of the build:", Builds.MAX_NAME_LENGTH, c -> Builds.isWord(Character.toString(c)), Builds::isWord);
	static final Question BOT_COUNT = new Question("How many, up to " + MassSpawner.MAX_COUNT + ":", 4, c -> c >= '0' && c <= '9', MassSpawner::isValidCount);

	private final Question question;
	private final String suggestion;
	private final String doneText;
	private final Consumer<String> done;
	private @Nullable EditBox answer;
	private @Nullable Button doneButton;

	/**
	 * @param canType which characters it takes. The others are left out
	 * @param isValid what the server would accept
	 */
	record Question(String text, int maxLength, IntPredicate canType, Predicate<String> isValid) {
	}

	/**
	 * @param suggestion in the box at first
	 * @param doneText on the button
	 * @param done gets the answer
	 */
	AskScreen(final BoxesPage page, final Screen lastScreen, final String title, final Question question, final String suggestion, final String doneText, final Consumer<String> done) {
		super(page, lastScreen, title);
		this.question = question;
		this.suggestion = suggestion;
		this.doneText = doneText;
		this.done = done;
	}

	/** For anything above the question. */
	void fillTop(final LinearLayout contents) {
	}

	@Override
	void fill() {
		this.layout.addTitleHeader(this.title, this.font);
		LinearLayout contents = this.layout.addToContents(LinearLayout.vertical().spacing(5));
		contents.defaultCellSetting().alignHorizontallyCenter();
		this.fillTop(contents);
		contents.addChild(new StringWidget(Component.literal(this.question.text), this.font));
		this.answer = contents.addChild(new EditBox(this.font, BUTTON_WIDTH, 20, Component.literal(this.question.text)));
		this.answer.setMaxLength(this.question.maxLength);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		this.doneButton = footer.addChild(Button.builder(Component.literal(this.doneText), button -> this.finish()).width(BUTTON_WIDTH / 2).build());
		this.doneButton.active = false;
		footer.addChild(this.backButton(CommonComponents.GUI_CANCEL));
		this.answer.setResponder(this::typed);
		this.answer.setValue(this.suggestion);
	}

	private void typed(final String text) {
		if (this.answer == null || this.doneButton == null) {
			return;
		}

		String fixed = this.fix(text);
		if (fixed.equals(text)) {
			this.doneButton.active = this.question.isValid.test(text.strip());
		} else {
			// This calls the method again
			this.answer.setValue(fixed);
		}
	}

	private String fix(final String text) {
		StringBuilder result = new StringBuilder();
		text.codePoints().filter(this.question.canType).forEach(result::appendCodePoint);
		return result.toString();
	}

	private void finish() {
		if (this.answer != null) {
			this.done.accept(this.answer.getValue().strip());
		}
	}

	/** Back from the message that a name is taken, one can type at once. */
	@Override
	public void added() {
		super.added();
		if (this.answer != null) {
			this.setFocused(this.answer);
		}
	}

	@Override
	protected void setInitialFocus() {
		if (this.answer != null) {
			this.setInitialFocus(this.answer);
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.isConfirmation() && this.getFocused() == this.answer && this.doneButton != null && this.doneButton.active) {
			this.finish();
			return true;
		}

		return super.keyPressed(event);
	}
}
