package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import dev.apexbot.network.TeamPackets.TeamList;
import dev.apexbot.team.BotTeams;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.item.Items;

/** All teams, how they are doing, and what can be done with them. Their gamerules and difficulty are on the {@link GamerulesPage} and the {@link DifficultiesPage}. */
final class TeamsPage extends BoxesPage {
	private static final int REFRESH_TICKS = 20;

	private final RowList list = new RowList(TeamRow.HEIGHT + WidgetRow.GAP);
	private List<TeamRow> rows = List.of();
	private boolean isKnown;
	private int ticks;

	TeamsPage(final MainScreen screen) {
		super(screen, "Teams", Items.NAME_TAG, "+ Create a team", "Makes a team without members. Bots in it fight together, and not each other", 100);
		this.layout.addChild(this.list);
	}

	/** Asks the server for the teams, which calls {@link #show} with them. */
	@Override
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.show(new TeamList(Optional.of("Teams are kept on the server, and this one does not have the same version of ApexBot."), List.of()));
		}
	}

	/** So that one can watch a fight. */
	@Override
	void tick() {
		if (++this.ticks % REFRESH_TICKS == 0 && MainMenu.canAsk()) {
			this.refresh();
		}
	}

	void show(final TeamList now) {
		if (!this.rows.isEmpty() && this.names().equals(now.teams().stream().map(Entry::name).toList())) {
			// New rows would lose what is selected with the keyboard
			for (int i = 0; i < this.rows.size(); i++) {
				this.rows.get(i).show(now.teams().get(i));
			}
		} else {
			this.rows = now.teams().stream().map(team -> new TeamRow(this, team)).toList();
			this.list.show(this.rows, emptyText(now.problem(), "There are no teams yet. Create one with the button above."));
		}

		this.isKnown = now.problem().isEmpty();
		this.createButton.active = this.isKnown;
		if (this.isKnown) {
			this.count(this.rows.size(), "team");
		}
	}

	/** Whether the server has told. */
	boolean isKnown() {
		return this.isKnown;
	}

	/** Those the server has told of. */
	List<String> names() {
		return this.rows.stream().map(row -> row.team().name()).toList();
	}

	void attack(final String team) {
		open(new ChooseWhoScreen(
			this, "Team " + team + " attacks", "Attack", "The bots of this team fight everyone chosen, wherever they are now", () -> this.enemies(team), who -> MainMenu.ask(new Ask(Action.ATTACK, team, who))
		));
	}

	void stop(final String team) {
		MainMenu.ask(new Ask(Action.STOP, team, ""));
	}

	void spawn(final String team) {
		open(new AskScreen(this, this.screen, "Spawn bots in team " + team, AskScreen.BOT_COUNT, "", "Spawn", count -> MainMenu.ask(new Ask(Action.SPAWN, team, count))));
	}

	/** Other teams, then everyone who is not in this one. If a team and a player have the same name, commands take it for the team. */
	private Map<String, String> enemies(final String team) {
		Map<String, String> result = new LinkedHashMap<>();
		this.names().stream().filter(name -> !name.equals(team)).forEach(name -> result.put(name, "Team " + name));
		ChooseWhoScreen.players(player -> !isMember(player, team)).forEach(result::putIfAbsent);
		return result;
	}

	private static boolean isMember(final PlayerInfo player, final String team) {
		return BotTeams.isBotTeam(player.getTeam()) && BotTeams.displayName(player.getTeam()).equals(team);
	}

	@Override
	Screen createScreen() {
		return new AskScreen(this, this.screen, "Create a team", AskScreen.TEAM_NAME, "", "Create", name -> MainMenu.ask(new Ask(Action.CREATE, name, "")));
	}

	@Override
	void doLayout(final ScreenRectangle area) {
		this.placeTop(area.left(), area.top(), area.width());
		this.list.place(new ScreenRectangle(area.left(), area.top() + TOP_HEIGHT, area.width(), area.height() - TOP_HEIGHT));
	}
}
