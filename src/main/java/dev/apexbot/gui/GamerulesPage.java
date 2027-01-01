package dev.apexbot.gui;

import dev.apexbot.config.Gamerule;
import dev.apexbot.network.GamerulePackets.Action;
import dev.apexbot.network.GamerulePackets.Ask;
import dev.apexbot.network.GamerulePackets.RuleState;
import dev.apexbot.network.GamerulePackets.Rules;
import dev.apexbot.network.Whose;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** What bots may do: all of them, those of a team, or a single one. The server only hears of a change once it is applied. */
final class GamerulesPage extends Page {
	/** Above the groups, for whose rules these are. */
	private static final int BAR_HEIGHT = 35;
	private static final int DIVIDER_LEFT = SideList.WIDTH + 4;
	/** A list leaves this free above its first row. */
	private static final int LIST_PADDING = 4;

	private final MainScreen screen;
	private final WhoseBar bar;
	private final MenuButton resetButton;
	private final GameruleList list = new GameruleList(Gamerule::byId, this::change);
	private final SideList groups = new SideList(Arrays.stream(Gamerule.values()).map(Gamerule::group).distinct().toList(), this.list::open);
	private final Shape divider = new Shape(Style::divider);
	/** What was changed for whom. */
	private final Map<Whose, RuleEdits> edits = new LinkedHashMap<>();
	private final MenuButton applyButton = this.applyButton();
	/** What the server says. Null until it has answered. */
	private @Nullable Rules known;

	GamerulesPage(final MainScreen screen) {
		super("Gamerules", Items.COMPARATOR);
		this.screen = screen;
		this.bar = new WhoseBar(screen, this::chosen, this::opened);
		this.resetButton = new MenuButton("Reset all", SideList.WIDTH, this::askToReset).explain("Resets every rule that was changed here, in all groups");
		this.resetButton.active = false;
		this.list.open(this.groups.open());
		this.bar.addTo(this.layout, () -> {
			this.layout.addChild(this.divider);
			this.groups.addTo(this.layout);
			this.layout.addChild(this.applyButton);
			this.layout.addChild(this.resetButton);
			this.layout.addChild(this.list);
		});
	}

	/** Asks the server for the rules, which calls {@link #show} with them. */
	void refresh() {
		this.bar.forgetQuestions();
		this.ask(Action.SHOW, this.bar.whose(), "", Optional.empty());
	}

	private void chosen() {
		// Until the answer comes, it still shows the rules of somebody else
		this.known = null;
		this.refresh();
	}

	private void ask(final Action action, final Whose whose, final String rule, final Optional<Boolean> value) {
		if (MainMenu.ask(new Ask(action, whose, rule, value))) {
			this.bar.asked();
		} else {
			this.list.show(List.of(), Set.of(), Optional.of(SettingText.warning("Gamerules are kept on the server, and this one does not have the same version of ApexBot.")));
		}
	}

	void show(final Rules rules) {
		if (!this.bar.show(rules.choices(), rules.problem().isPresent())) {
			return;
		}

		this.known = rules;
		// Some may be gone
		this.edits.keySet().removeIf(whose -> !this.bar.has(whose));
		this.display();
	}

	/** What the server says, with what was changed since. */
	private void display() {
		if (this.known != null) {
			RuleEdits own = this.edits.getOrDefault(this.bar.whose(), new RuleEdits());
			List<RuleState> rules = this.known.rules().stream().map(own::edit).toList();
			this.list.show(rules, own.values().keySet(), this.known.problem().map(SettingText::warning));
			this.showGroups();
			this.resetButton.active = rules.stream().anyMatch(RuleState::isOwn);
		}

		this.updateApplyButton(this.applyButton);
	}

	/** A single bot has no rules for teams. */
	private void showGroups() {
		List<String> there = this.list.groups();
		this.groups.show(there);
		if (!there.isEmpty()) {
			this.list.open(this.groups.open());
		}
	}

	private RuleEdits ownEdits() {
		return this.edits.computeIfAbsent(this.bar.whose(), whose -> new RuleEdits());
	}

	private void change(final String rule, final Optional<Boolean> value) {
		if (this.known != null) {
			this.known.rules().stream().filter(state -> state.rule().equals(rule)).findFirst().ifPresent(state -> this.ownEdits().set(state, value));
			this.display();
		}
	}

	private void resetAll() {
		if (this.known != null) {
			this.ownEdits().resetAll(this.known.rules().stream().anyMatch(RuleState::isOwn));
			this.display();
		}
	}

	@Override
	public List<String> edits() {
		return this.edits.entrySet().stream().flatMap(entry -> RuleBox.describe(entry.getValue(), Gamerule::byId).stream().map(text -> WhoseBar.name(entry.getKey()) + ": " + text)).toList();
	}

	@Override
	public void applyEdits() {
		this.edits.forEach((whose, changed) -> {
			if (changed.isReset()) {
				this.ask(Action.RESET_ALL, whose, "", Optional.empty());
			}

			changed.values().forEach((rule, value) -> this.ask(Action.SET, whose, rule, value));
		});
		this.edits.clear();
		this.updateApplyButton(this.applyButton);
		// Until the last answer comes, it is not known what a click would change. The ones above may be about others
		this.known = null;
		this.ask(Action.SHOW, this.bar.whose(), "", Optional.empty());
	}

	@Override
	public void discardEdits() {
		this.edits.clear();
		this.display();
	}

	private void opened(final boolean isOpen) {
		// Otherwise it would get the clicks on what covers it
		this.list.active = !isOpen;
		this.groups.setUsable(!isOpen);
		if (isOpen) {
			// There may be new teams
			this.refresh();
		}
	}

	private void askToReset() {
		Whose whose = this.bar.whose();
		String who = switch (whose.kind()) {
			case ALL -> "all bots";
			case TEAM -> "team " + whose.name();
			case BOT -> whose.name();
		};
		String effect = switch (whose.kind()) {
			case ALL -> "They all go back to their defaults. Teams and bots with rules of their own keep those.";
			case TEAM -> "The team will have the same rules as all bots again. Bots with rules of their own keep those.";
			case BOT -> "The bot will have the same rules as its team or all bots again.";
		} + "\n\nThis only counts once you apply it.";
		QuestionScreen.ask(this.screen, "Reset the gamerules for " + who + "?", effect, "Reset", this::resetAll);

	}

	@Override
	boolean mouseClicked(final double x, final double y) {
		return this.bar.mouseClicked(x, y);
	}

	@Override
	boolean keyPressed(final KeyEvent event) {
		return this.bar.keyPressed(event);
	}

	@Override
	void doLayout(final ScreenRectangle area) {
		this.bar.placeBelow(area.left(), area.top(), SideList.WIDTH);
		this.groups.place(area.left(), area.top() + BAR_HEIGHT);
		this.divider.place(area.left() + DIVIDER_LEFT, area.top(), 2, area.height());
		this.list.place(new ScreenRectangle(area.left() + SIDE_WIDTH, area.top() - LIST_PADDING, area.width() - SIDE_WIDTH, area.height() + LIST_PADDING));
		placeInFooter(this.resetButton, area, 0);
		placeApplyButton(this.applyButton, area);
	}
}
