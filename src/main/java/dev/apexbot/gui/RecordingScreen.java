package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Recorded;
import java.util.Locale;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Opened by the key of the menu while the player is recorded. That ends the recording, and here they decide what happens with it. */
final class RecordingScreen extends MenuScreen {
	private static final int TEXT_WIDTH = 280;

	private final String move;
	private @Nullable MultiLineTextWidget text;
	private @Nullable Button saveButton;
	/** Whether the server has one that the player has not discarded. */
	private boolean hasRecording;
	/** Whether the server has been told what to do with it. */
	private boolean isDecided;

	RecordingScreen(final MainScreen menu, final String move) {
		super(menu.moves(), menu, "Recording of " + move);
		this.move = move;
		menu.startWith(menu.moves());
	}

	@Override
	void fill() {
		this.layout.addTitleHeader(this.title, this.font);
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		this.text = buttons.addChild(new MultiLineTextWidget(Component.literal(" "), this.font).setMaxWidth(TEXT_WIDTH).setCentered(true));
		this.saveButton = buttons.addChild(this.button("Save", "Keeps this recording. A move of the same name is replaced", Action.SAVE));
		this.saveButton.active = false;
		buttons.addChild(this.button("Try again", "Forgets this recording and starts another", Action.RECORD_AGAIN));
		buttons.addChild(this.button("Discard", "Forgets this recording", Action.DISCARD));
		MainMenu.ask(new Ask(Action.FINISH, "", ""));
	}

	private Button button(final String text, final String explanation, final Action action) {
		return Button.builder(Component.literal(text), button -> {
			this.isDecided = true;
			this.hasRecording &= action != Action.DISCARD;
			MainMenu.ask(new Ask(action, this.move, ""));
		}).tooltip(Tooltip.create(Component.literal(explanation))).width(BUTTON_WIDTH).build();
	}

	void show(final Recorded recorded) {
		this.hasRecording = true;
		if (this.text != null && this.saveButton != null) {
			this.text.setMessage(recorded.problem().isPresent() ? SettingText.warning(recorded.problem().get()) : Component.literal(String.format(Locale.ROOT, "%.1f seconds", recorded.seconds())));
			this.saveButton.active = recorded.problem().isEmpty();
			this.repositionElements();
		}
	}

	/** There may still be something to decide, or not. */
	@Override
	Screen afterProblem() {
		return this.hasRecording ? this : this.page.screen;
	}

	@Override
	public void added() {
		super.added();
		this.isDecided = false;
	}

	/** So that a recording is not lost by accident. */
	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	/** Something else has taken its place, such as the screen after dying. */
	@Override
	public void removed() {
		super.removed();
		if (!this.isDecided) {
			this.isDecided = true;
			MainMenu.ask(new Ask(Action.SAVE, "", ""));
		}
	}
}