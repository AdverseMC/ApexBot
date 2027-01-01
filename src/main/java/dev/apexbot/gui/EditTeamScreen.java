package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;

/** Changes a team. */
final class EditTeamScreen extends MenuScreen {
	private final Entry team;

	EditTeamScreen(final TeamsPage page, final Entry team) {
		super(page, page.screen, "Edit team " + team.name());
		this.team = team;
	}

	@Override
	void fill() {
		this.addButton("Rename", "Gives this team another name. Members and settings stay", () -> this.minecraft.gui.setScreen(new AskScreen(
			this.page, this, "Rename team " + this.team.name(), AskScreen.TEAM_NAME, this.team.name(), "Rename", name -> this.ask(Action.RENAME, name)
		)));
		this.addButton("Color", "Colors the names of its members, above their heads and in the player list", () -> this.minecraft.gui.setScreen(new TeamColorScreen(this, this.team)));
		this.addButton("Remove bots...", "Some bots of this team leave the game. Players stay", () -> this.minecraft.gui.setScreen(new AskScreen(
			this.page, this, "Remove bots from team " + this.team.name(), AskScreen.BOT_COUNT, "", "Remove", count -> this.ask(Action.REMOVE_BOTS, count)
		)));
		this.addButton("Delete", "Removes this team, but not its members", () -> this.askFirst(
			"Delete team " + this.team.name() + "?", "Its members stay, but without a team. Its settings will be gone for good.", "Delete", () -> this.ask(Action.DELETE, "")
		));
		this.footer.addChild(this.backButton("Back"));
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.team.name(), detail));
	}
}
