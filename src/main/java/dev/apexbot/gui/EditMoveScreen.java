package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Entry;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

/** Changes a move: after a click on the three dots of its box. */
final class EditMoveScreen extends MenuScreen {
	private final Entry move;

	EditMoveScreen(final MovesPage page, final Entry move) {
		super(page, page.screen, "Edit move " + move.name());
		this.move = move;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		buttons.addChild(new BigIcon(this.move.name(), MoveBox.icon(this.move)));
		this.addButton(buttons, "Set icon", "Choose any item to stand for this move", () -> this.minecraft.gui.setScreen(
			new IconScreen(this, "Icon of move " + this.move.name(), item -> this.ask(Action.SET_ICON, item))
		));
		this.addButton(buttons, "Rename", "Gives this move another name", () -> this.minecraft.gui.setScreen(new ExplainedAskScreen(
			this.page, this, "Rename move " + this.move.name(), Component.literal("Bots in this world still know it. Those in your other worlds have to be taught it again."), AskScreen.MOVE_NAME, this.move.name(), "Rename",
			name -> this.ask(Action.RENAME, name)
		)));
		this.addButton(buttons, "Record again", "Starts a recording. This move stays as it is until you save the new one", () -> this.ask(Action.RECORD_AGAIN, ""));
		this.addButton(buttons, "Delete", "Removes this move for good", () -> this.askFirst(
			"Delete move " + this.move.name() + "?", "It will be gone for good, in all worlds.", Component.literal("Delete"), () -> this.ask(Action.DELETE, "")
		));
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.move.name(), detail));
	}
}