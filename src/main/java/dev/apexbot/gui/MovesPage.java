package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Bot;
import dev.apexbot.network.MovePackets.MoveList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** All recorded moves. */
final class MovesPage extends BoxesPage {
	private static final int MAX_COLUMNS = 7;

	private List<Bot> bots = List.of();

	MovesPage(final MainScreen screen) {
		super(screen, "Moves", "Record a move", "Records what you do in a fight, so that bots can do it too", IconBox.WIDTH, MoveBox.HEIGHT, MAX_COLUMNS);
	}

	/** Asks the server for the moves, which calls {@link #show} with them. */
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.showBoxes(Optional.of("Moves are kept on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	void show(final MoveList list) {
		this.bots = list.bots();
		this.showBoxes(
			list.problem(),
			list.moves().stream().map(move -> new MoveBox(move, () -> open(new MoveScreen(this, move)), () -> open(new EditMoveScreen(this, move)))).toList(),
			"There are no moves yet. Record one with the button above, then teach it to your bots."
		);
	}

	/** Those that can fight. */
	List<Bot> bots() {
		return this.bots;
	}

	@Override
	Screen createScreen() {
		return new ExplainedAskScreen(
			this, this.screen, "Record a move", Component.literal("Look where your opponent should stand. Do the move once, then press ").append(MainMenu.KEY.getTranslatedKeyMessage()).append("."),
			AskScreen.MOVE_NAME, "", "Record",
			name -> MainMenu.ask(new Ask(Action.RECORD, name, ""))
		);
	}
}