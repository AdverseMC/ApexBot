package dev.apexbot.gui;

import dev.apexbot.network.TeamPackets.Entry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.TeamColor;

/** One team on the {@link TeamsPage}: its name in its color, how it is doing, and what can be done with it. */
final class TeamRow extends DrawnList.Row {
	static final int HEIGHT = 42;
	private static final int OPAQUE = 0xFF000000;
	/** Of the three columns of buttons. */
	private static final int[] BUTTON_WIDTHS = {56, 62, 72};
	private static final int BUTTON_GAP = 2;
	private static final int BUTTONS_WIDTH = 199;

	private final Info info;
	/** From left to right, then the second row. */
	private final List<MenuButton> buttons;
	private Entry team;

	TeamRow(final TeamsPage page, final Entry team) {
		this.team = team;
		this.info = new Info();
		String name = team.name();
		this.buttons = List.of(
			button(0, "Attack...", "Its bots fight other teams or players", () -> page.attack(name)),
			button(1, "Members...", "Choose who is in this team", () -> BoxesPage.open(new MembersScreen(page, name))),
			button(2, "Spawn bots...", "New bots appear where you stand, and join this team", () -> page.spawn(name)),
			button(0, "Stop", "Its bots stop fighting. If somebody still hits them, they hit back, unless you turn off the gamerule Fight back", () -> page.stop(name)),
			button(1, "Give kit...", "Replaces everything its members have with a kit", () -> BoxesPage.open(new ChooseKitScreen(page, name, page.screen.kits().kits()))),
			button(2, "Edit...", "Edit this team", () -> BoxesPage.open(new EditTeamScreen(page, this.team)))
		);
		this.explain();
	}

	private static MenuButton button(final int column, final String text, final String explanation, final Runnable action) {
		return new MenuButton(text, BUTTON_WIDTHS[column], action).explain(explanation);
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
		this.info.setTooltip(Tooltip.create(Component.literal(
			this.team.name()
				+ "\nAlive: " + this.team.alive() + " of " + this.team.members()
				+ "\nKills: " + this.team.kills()
				+ "\nDeaths: " + this.team.deaths()
				+ "\nDifficulty: " + this.team.difficulty()
				+ "\nAttacking: " + (this.team.targets().isEmpty() ? "nobody" : this.team.targets())
		)));
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
		int x = this.getContentX();
		int y = this.getContentY();
		int right = this.getContentRight();
		Style.panel(graphics, x, y, right - x, HEIGHT);
		this.info.place(x, y, right - x - BUTTONS_WIDTH);
		drawing.accept(this.info);
		int left = right - BUTTONS_WIDTH;
		for (int i = 0; i < this.buttons.size(); i++) {
			if (i == BUTTON_WIDTHS.length) {
				left = right - BUTTONS_WIDTH;
			}

			MenuButton button = this.buttons.get(i);
			button.setPosition(left, y + (i < BUTTON_WIDTHS.length ? 3 : 21));
			drawing.accept(button);
			left = button.getRight() + BUTTON_GAP;
		}
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return this.widgets();
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return this.widgets();
	}

	private List<AbstractWidget> widgets() {
		List<AbstractWidget> all = new ArrayList<>(this.buttons);
		all.add(this.info);
		return all;
	}

	/** Everything left of the buttons. */
	private final class Info extends DrawnWidget {
		private static final int LEFT = 14;
		private static final int MAX_BAR_WIDTH = 152;
		private static final int KILLS_LEFT = 106;
		private static final int KILLS_WIDTH = 46;
		private static final ItemStack SWORD = new ItemStack(Items.NETHERITE_SWORD);

		private Info() {
			super(0, HEIGHT, Component.literal(TeamRow.this.team.name()));
		}

		private void place(final int x, final int y, final int width) {
			this.setPosition(x, y);
			this.setSize(width, HEIGHT);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			Font font = Minecraft.getInstance().font;
			Entry now = TeamRow.this.team;
			int color = now.color().map(TeamColor::rgb).orElse(Style.PALE) | OPAQUE;
			int x = this.getX() + LEFT;
			int y = this.getY();
			int width = Math.min(this.getWidth() - LEFT - 4, MAX_BAR_WIDTH);
			graphics.fill(this.getX() + 2, y + 2, this.getX() + 7, y + HEIGHT - 2, color);
			String name = Box.shorten(now.name(), width);
			graphics.text(font, name, x, y + 6, color);
			int stateLeft = font.width(name) + 6;
			String state = now.members() == 0 ? "empty" : now.targets().isEmpty() ? now.difficulty() : "attacks " + now.targets();
			if (width - stateLeft > 24) {
				graphics.text(font, Box.shorten(state, width - stateLeft), x + stateLeft, y + 6, Style.LILAC);
			}

			Style.progress(graphics, x, y + 17, width, now.members() == 0 ? 0.0 : (double)now.alive() / now.members(), color);
			graphics.text(font, Box.shorten(now.alive() + " of " + now.members() + " alive", width), x, y + 29, Style.WHITE);
			if (width >= KILLS_LEFT + KILLS_WIDTH) {
				graphics.item(SWORD, x + KILLS_LEFT - LEFT, y + 25);
				graphics.text(font, Integer.toString(now.kills()), x + KILLS_LEFT - LEFT + 18, y + 29, Style.WHITE);
			}
		}
	}
}
