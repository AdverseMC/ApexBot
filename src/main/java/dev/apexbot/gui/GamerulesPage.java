package dev.apexbot.gui;

import dev.apexbot.network.GamerulePackets.Action;
import dev.apexbot.network.GamerulePackets.Ask;
import dev.apexbot.network.GamerulePackets.RuleState;
import dev.apexbot.network.GamerulePackets.Rules;
import dev.apexbot.network.Whose;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** What bots may do: all of them, those of a team, or a single one. Every click changes the rule on the server at once. */
final class GamerulesPage extends Page {
	private static final int TOOLBAR_HEIGHT = 28;
	private static final int BAR_WIDTH = 206;
	private static final int RESET_WIDTH = 70;

	private final MainScreen screen;
	private final WhoseBar bar;
	private final Button resetButton;
	private final GameruleList list = new GameruleList((rule, value) -> this.ask(Action.SET, rule.id(), value));

	GamerulesPage(final MainScreen screen) {
		super("Gamerules");
		this.screen = screen;
		this.bar = new WhoseBar(screen, this::refresh, this::opened);
		this.resetButton = Button.builder(Component.literal("Reset all"), button -> this.askToReset()).tooltip(Tooltip.create(Component.literal("Resets every rule that was changed here"))).width(RESET_WIDTH).build();
		this.resetButton.active = false;
		this.bar.addTo(this.layout, () -> {
			this.layout.addChild(this.resetButton);
			this.layout.addChild(this.list);
		});
	}

	/** Asks the server for the rules, which calls {@link #show} with them. */
	void refresh() {
		this.bar.forgetQuestions();
		this.ask(Action.SHOW, "", Optional.empty());
	}

	private void ask(final Action action, final String rule, final Optional<Boolean> value) {
		if (MainMenu.ask(new Ask(action, this.bar.whose(), rule, value))) {
			this.bar.asked();
		} else {
			this.list.show(List.of(), Optional.of(SettingText.warning("Gamerules are kept on the server, and this one does not have the same version of ApexBot.")));
		}
	}

	void show(final Rules rules) {
		if (!this.bar.show(rules.choices(), rules.problem().isPresent())) {
			return;
		}

		this.list.show(rules.rules(), rules.problem().map(SettingText::warning));
		this.resetButton.active = rules.rules().stream().anyMatch(RuleState::isOwn);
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
		};
		Minecraft.getInstance().gui.setScreen(new ConfirmScreen(yes -> {
			// Back there first, because it shows the answer
			Minecraft.getInstance().gui.setScreen(this.screen);
			if (yes) {
				this.ask(Action.RESET_ALL, "", Optional.empty());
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
		placeInFooter(this.resetButton, area, MainScreen.DONE_WIDTH / 2 + GAP);
	}
}
