package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Entry;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.TeamColor;

/** One team on the {@link TeamsPage}: its name in its color, and how it is doing. */
final class TeamBox extends Box {
	static final int WIDTH = 92;
	static final int HEIGHT = 44;
	private static final int MARGIN = 7;
	private static final int LINE_HEIGHT = 11;
	private static final int OPAQUE = 0xFF000000;

	private final TeamsPage page;
	private final String shownName;
	private Entry team;

	TeamBox(final TeamsPage page, final Entry team) {
		super(WIDTH, HEIGHT, team.name(), "Edit this team");
		this.page = page;
		this.shownName = shorten(team.name(), WIDTH - MARGIN - DOTS_SIZE);
		this.team = team;
		this.explain();
	}

	Entry team() {
		return this.team;
	}

	/** Takes over what has changed about the same team. */
	void show(final Entry now) {
		if (!now.equals(this.team)) {
			this.team = now;
			this.explain();
		}
	}

	private void explain() {
		this.setTooltip(Tooltip.create(Component.literal(
			(this.shownName.equals(this.team.name()) ? "" : this.team.name() + "\n")
				+ "Alive: " + this.team.alive() + " of " + this.team.members()
				+ "\nKills: " + this.team.kills()
				+ "\nDeaths: " + this.team.deaths()
				+ "\nDifficulty: " + this.team.difficulty()
				+ "\nAttacking: " + (this.team.targets().isEmpty() ? "nobody" : this.team.targets())
		)));
	}

	@Override
	void open() {
		BoxesPage.open(new TeamScreen(this.page, this.team));
	}

	@Override
	void edit() {
		BoxesPage.open(new EditTeamScreen(this.page, this.team));
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Font font) {
		int x = this.getX() + MARGIN;
		int y = this.getY() + MARGIN;
		graphics.text(font, this.shownName, x, y, this.team.color().map(TeamColor::rgb).orElse(WHITE) | OPAQUE);
		if (this.team.members() == 0) {
			graphics.text(font, "empty", x, y + LINE_HEIGHT, GRAY);
		} else {
			graphics.text(font, this.team.alive() + " of " + this.team.members(), x, y + LINE_HEIGHT, WHITE);
			graphics.text(font, this.team.kills() + (this.team.kills() == 1 ? " kill" : " kills"), x, y + 2 * LINE_HEIGHT, WHITE);
		}
	}
}