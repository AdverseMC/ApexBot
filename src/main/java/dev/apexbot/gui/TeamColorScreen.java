package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.TeamColor;

/** Chooses one of Minecraft's colors for a team. */
final class TeamColorScreen extends MenuScreen {
	private static final int CELL_WIDTH = 96;
	private static final int COLUMNS = 4;

	private final Entry team;
	private final WidgetGrid grid = new WidgetGrid(CELL_WIDTH, 20, COLUMNS);

	TeamColorScreen(final EditTeamScreen lastScreen, final Entry team) {
		super(lastScreen.page, lastScreen, "Color of team " + team.name());
		this.team = team;
	}

	@Override
	void fill() {
		this.addFrame();
		this.layout.addToContents(this.grid);
		List<Button> buttons = new ArrayList<>();
		TeamColor.VALUES.forEach(color -> buttons.add(this.button(Optional.of(color))));
		buttons.add(this.button(Optional.empty()));
		this.grid.show(buttons, CommonComponents.EMPTY);
	}

	private Button button(final Optional<TeamColor> color) {
		String name = color.map(TeamColor::getSerializedName).orElse("none");
		Component text = color.<Component>map(its -> Component.literal(SettingText.name(name)).withStyle(style -> style.withColor(its.textColor()))).orElse(Component.literal("No color"));
		Button button = Button.builder(text, clicked -> MainMenu.ask(new Ask(Action.SET_COLOR, this.team.name(), name))).width(CELL_WIDTH).build();
		// Nothing would change
		button.active = !color.equals(this.team.color());
		return button;
	}

	@Override
	protected void repositionElements() {
		this.grid.place(this.width, this.layout.getContentHeight(), this.layout.getHeaderHeight());
		super.repositionElements();
	}
}