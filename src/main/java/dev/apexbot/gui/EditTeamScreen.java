package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

/** Changes a team: after a click on the three dots of its box. */
final class EditTeamScreen extends MenuScreen {
	private final Entry team;

	EditTeamScreen(final TeamsPage page, final Entry team) {
		super(page, page.screen, "Edit team " + team.name());
		this.team = team;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.addChild(Button.builder(Component.literal("Rename"), button -> this.minecraft.gui.setScreen(new AskScreen(
			this.page, this, "Rename team " + this.team.name(), AskScreen.TEAM_NAME, this.team.name(), "Rename", name -> MainMenu.ask(new Ask(Action.RENAME, this.team.name(), name))
		))).tooltip(Tooltip.create(Component.literal("Gives this team another name. Members and settings stay"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Color"), button -> this.minecraft.gui.setScreen(new TeamColorScreen(this, this.team)))
			.tooltip(Tooltip.create(Component.literal("Colors the names of its members, above their heads and in the player list"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Delete"), button -> this.askFirst(
			"Delete team " + this.team.name() + "?", "Its members stay, but without a team. Its settings will be gone for good.", Component.literal("Delete"), () -> MainMenu.ask(new Ask(Action.DELETE, this.team.name(), ""))
		)).tooltip(Tooltip.create(Component.literal("Removes this team, but not its members"))).width(BUTTON_WIDTH).build());
	}
}