package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import dev.apexbot.network.TeamPackets.TeamList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;

/** All teams, and how they are doing. Their gamerules and difficulty are on the {@link GamerulesPage} and the {@link DifficultiesPage}. */
final class TeamsPage extends BoxesPage {
	private static final int MAX_COLUMNS = 5;
	private static final int REFRESH_TICKS = 20;

	private List<TeamBox> boxes = List.of();
	private int ticks;

	TeamsPage(final MainScreen screen) {
		super(screen, "Teams", "Create a team", "Makes a team without members. Bots in it fight together, and not each other", TeamBox.WIDTH, TeamBox.HEIGHT, MAX_COLUMNS);
	}

	/** Asks the server for the teams, which calls {@link #show} with them. */
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.showBoxes(Optional.of("Teams are kept on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	/** So that one can watch a fight. */
	@Override
	void tick() {
		if (++this.ticks % REFRESH_TICKS == 0 && MainMenu.canAsk()) {
			this.refresh();
		}
	}

	void show(final TeamList list) {
		if (!this.boxes.isEmpty() && this.names().equals(list.teams().stream().map(Entry::name).toList())) {
			// New boxes would lose what is selected with the keyboard
			for (int i = 0; i < this.boxes.size(); i++) {
				this.boxes.get(i).show(list.teams().get(i));
			}
		} else {
			this.boxes = list.teams().stream().map(team -> new TeamBox(this, team)).toList();
			this.showBoxes(list.problem(), this.boxes, "There are no teams yet. Create one with the button above.");
		}
	}

	/** Those the server has told of. */
	List<String> names() {
		return this.boxes.stream().map(box -> box.team().name()).toList();
	}

	@Override
	Screen createScreen() {
		return new AskScreen(this, this.screen, "Create a team", AskScreen.TEAM_NAME, "", "Create", name -> MainMenu.ask(new Ask(Action.CREATE, name, "")));
	}
}