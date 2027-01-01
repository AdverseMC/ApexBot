package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.TeamColor;

/** Chooses one of Minecraft's colors for a team. */
final class TeamColorScreen extends MenuScreen {
	private static final int CELL_WIDTH = 86;
	private static final int COLUMNS = 3;

	private final Entry team;

	TeamColorScreen(final EditTeamScreen lastScreen, final Entry team) {
		super(lastScreen.page, lastScreen, "Color of team " + team.name());
		this.team = team;
	}

	@Override
	void fill() {
		List<MenuButton> buttons = new ArrayList<>();
		TeamColor.VALUES.forEach(color -> buttons.add(this.button(Optional.of(color))));
		buttons.add(this.button(Optional.empty()));
		for (int from = 0; from < buttons.size(); from += COLUMNS) {
			LinearLayout row = this.contents.addChild(LinearLayout.horizontal().spacing(Page.GAP));
			buttons.subList(from, Math.min(from + COLUMNS, buttons.size())).forEach(row::addChild);
		}

		this.footer.addChild(this.backButton("Back"));
	}

	private MenuButton button(final Optional<TeamColor> color) {
		String name = color.map(TeamColor::getSerializedName).orElse("none");
		MenuButton button = new MenuButton("", CELL_WIDTH, () -> MainMenu.ask(new Ask(Action.SET_COLOR, this.team.name(), name)));
		button.setMessage(color.<Component>map(its -> Component.literal(SettingText.name(name)).withStyle(style -> style.withColor(its.textColor()))).orElse(Component.literal("No color")));
		// Nothing would change
		button.active = !color.equals(this.team.color());
		return button;
	}
}
