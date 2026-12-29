package dev.apexbot.gui;

import dev.apexbot.config.Gamerule;
import dev.apexbot.network.GamerulePackets.Action;
import dev.apexbot.network.GamerulePackets.Ask;
import dev.apexbot.network.GamerulePackets.RuleState;
import dev.apexbot.network.GamerulePackets.Rules;
import dev.apexbot.network.Whose;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** What bots may do: all of them, those of a team, or a single one. The server only hears of a change once it is applied. */
final class GamerulesPage extends Page {
	private static final int TOOLBAR_HEIGHT = 28;
	private static final int BAR_WIDTH = 206;
	private static final int RESET_WIDTH = 70;

	private final MainScreen screen;
	private final WhoseBar bar;
	private final Button resetButton;
	private final Button applyButton = Edits.applyButton(this);
	private final GameruleList list = new GameruleList(Gamerule::byId, this::change);
	/** What was changed for whom. */
	private final Map<Whose, RuleEdits> edits = new LinkedHashMap<>();
	/** What the server says. Null until it has answered. */
	private @Nullable Rules known;

	GamerulesPage(final MainScreen screen) {
		super("Gamerules");
		this.screen = screen;
		this.bar = new WhoseBar(screen, this::chosen, this::opened);
		this.resetButton = Button.builder(Component.literal("Reset all"), button -> this.askToReset()).tooltip(Tooltip.create(Component.literal("Resets every rule that was changed here"))).width(RESET_WIDTH).build();
		this.resetButton.active = false;
		this.bar.addTo(this.layout, () -> {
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
			this.resetButton.active = rules.stream().anyMatch(RuleState::isOwn);
		}

		Edits.update(this.applyButton, this);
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
		Edits.update(this.applyButton, this);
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
		Minecraft.getInstance().gui.setScreen(new ConfirmScreen(yes -> {
			Minecraft.getInstance().gui.setScreen(this.screen);
			if (yes) {
				this.resetAll();
			}
		}, Component.literal("Reset the gamerules for " + who + "?"), SettingText.warning(effect), Component.translatable("controls.reset"), CommonComponents.GUI_CANCEL));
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
		this.list.place(area.width(), area.height() - TOOLBAR_HEIGHT, area.top() + TOOLBAR_HEIGHT);
		this.bar.place(area.left() + (area.width() - BAR_WIDTH) / 2, area.top() + GAP, BAR_WIDTH, area.bottom());
		placeInFooter(this.applyButton, area, -MainScreen.DONE_WIDTH / 2 - GAP - BUTTON_WIDTH);
		placeInFooter(this.resetButton, area, MainScreen.DONE_WIDTH / 2 + GAP);
	}
}
