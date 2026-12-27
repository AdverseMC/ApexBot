package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Bot;
import dev.apexbot.network.MovePackets.Entry;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.layouts.LinearLayout;

/** What can be done with a move: after a click on its box. */
final class MoveScreen extends MenuScreen {
	private final MovesPage moves;
	private final Entry move;

	MoveScreen(final MovesPage page, final Entry move) {
		super(page, page.screen, "Move " + move.name());
		this.moves = page;
		this.move = move;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		buttons.addChild(new BigIcon(this.move.name(), MoveBox.icon(this.move)));
		this.addButton(buttons, "Teach...", "Choose which bots use this move in their fights", () -> this.minecraft.gui.setScreen(new TeachScreen(this, this.move.name())));
		this.addButton(buttons, "Use now...", "Bots that are fighting do this move as soon as it fits, within 20 seconds", () -> this.choose(
			"Who uses " + this.move.name(), "Use", "Those that are fighting do it as soon as it fits, whether they know it or not", Action.USE
		));
		this.addButton(buttons, "Give items...", "Gives bots what they lack for this move", () -> this.choose(
			"Give the items for " + this.move.name() + " to", "Give", "They keep what they have. Bots that do not know the move may throw some of the items away", Action.GIVE
		));
		this.addButton(buttons, "Details", "Shows every step, the items it takes, and how often it worked", () -> MainMenu.ask(new Ask(Action.DETAILS, this.move.name(), "")));
	}

	private void choose(final String title, final String doneText, final String doneTooltip, final Action action) {
		this.minecraft.gui.setScreen(new ChooseWhoScreen(this, title, doneText, doneTooltip, this::choices, who -> MainMenu.ask(new Ask(action, this.move.name(), who))));
	}

	/** Teams with bots, then every bot. If a team and a bot have the same name, commands take it for the bot. */
	private Map<String, String> choices() {
		List<Bot> bots = this.moves.bots();
		Map<String, String> result = new LinkedHashMap<>();
		if (!bots.isEmpty()) {
			result.put(ChooseWhoScreen.EVERYONE, "All bots");
		}

		bots.stream().map(Bot::team).filter(team -> !team.isEmpty() && bots.stream().noneMatch(bot -> bot.name().equalsIgnoreCase(team))).distinct().sorted().forEach(team -> result.put(team, "Team " + team));
		bots.forEach(bot -> result.put(bot.name(), bot.name()));
		return result;
	}
}