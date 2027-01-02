package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Entry;
import net.minecraft.network.chat.Component;

/** Changes a move. */
final class EditMoveScreen extends MenuScreen {
	private final Entry move;

	EditMoveScreen(final MovesPage page, final Entry move) {
		super(page, page.screen, "Edit move " + move.title());
		this.move = move;
	}

	@Override
	void fill() {
		this.contents.addChild(new BigIcon(this.move.title(), MoveBox.icon(this.move)));
		this.addButton("Set icon", "Choose any item to stand for this move", () -> this.minecraft.gui.setScreen(
			new IconScreen(this, "Icon of move " + this.move.title(), item -> this.ask(Action.SET_ICON, item))
		));
		this.addButton("Rename", "Gives this move another name", () -> this.minecraft.gui.setScreen(new ExplainedAskScreen(
			this.page, this, "Rename move " + this.move.title(), Component.literal("Bots in this world still know it. Those in your other worlds have to be taught it again."), AskScreen.MOVE_NAME, this.move.title(), "Rename",
			name -> this.ask(Action.RENAME, name)
		)));
		this.addButton("Record again", "Starts a recording. This move stays as it is until you save the new one", () -> this.ask(Action.RECORD_AGAIN, ""));
		this.addButton("Delete", "Removes this move for good", () -> this.askFirst(
			"Delete move " + this.move.title() + "?", this.move.isOfWorld() ? "It will be gone for good from this world. Your own stay." : "It will be gone for good, in all worlds.", "Delete", () -> this.ask(Action.DELETE, "")
		));
		this.footer.addChild(this.backButton("Back"));
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.move.name(), detail));
	}
}
