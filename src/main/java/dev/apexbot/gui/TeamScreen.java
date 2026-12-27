package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import dev.apexbot.team.BotTeams;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.multiplayer.PlayerInfo;

/** What can be done with a team: after a click on its box. */
final class TeamScreen extends MenuScreen {
	private final TeamsPage teams;
	private final String team;

	TeamScreen(final TeamsPage page, final Entry team) {
		super(page, page.screen, "Team " + team.name());
		this.teams = page;
		this.team = team.name();
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		this.addButton(buttons, "Attack...", "Its bots fight other teams or players", () -> this.minecraft.gui.setScreen(new ChooseWhoScreen(
			this, "Team " + this.team + " attacks", "Attack", "The bots of this team fight everyone chosen, wherever they are now", this::enemies, who -> this.ask(Action.ATTACK, who)
		)));
		this.addButton(buttons, "Stop", "Its bots stop fighting. If somebody still hits them, they hit back, unless you turn off the gamerule Fight back", () -> this.ask(Action.STOP, ""));
		this.addButton(buttons, "Members...", "Choose who is in this team", () -> this.minecraft.gui.setScreen(new MembersScreen(this, this.team)));
		this.addButton(buttons, "Spawn bots...", "New bots appear where you stand, and join this team", () -> this.minecraft.gui.setScreen(
			new AskScreen(this.page, this, "Spawn bots in team " + this.team, AskScreen.BOT_COUNT, "", "Spawn", count -> this.ask(Action.SPAWN, count))
		));
		this.addButton(buttons, "Give kit...", "Replaces everything its members have with a kit", () -> this.minecraft.gui.setScreen(new ChooseKitScreen(this, this.team, this.page.screen.kits().kits())));
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.team, detail));
	}

	/** Other teams, then everyone who is not in this one. If a team and a player have the same name, commands take it for the team. */
	private Map<String, String> enemies() {
		Map<String, String> result = new LinkedHashMap<>();
		this.teams.names().stream().filter(name -> !name.equals(this.team)).forEach(name -> result.put(name, "Team " + name));
		ChooseWhoScreen.players(player -> !this.isMember(player)).forEach(result::putIfAbsent);
		return result;
	}

	private boolean isMember(final PlayerInfo player) {
		return BotTeams.isBotTeam(player.getTeam()) && BotTeams.displayName(player.getTeam()).equals(this.team);
	}
}