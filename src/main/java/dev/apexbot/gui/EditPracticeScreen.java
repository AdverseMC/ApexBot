package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import dev.apexbot.network.PracticePackets.Action;
import dev.apexbot.network.PracticePackets.Ask;
import dev.apexbot.network.PracticePackets.PracticeList;
import dev.apexbot.network.PracticePackets.State;
import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetting;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.Identifier;

/** Changes what a bot for practising is like, or those that are still to be spawned. A bot in the world has the changes once they are applied. */
final class EditPracticeScreen extends MenuScreen {
	private static final int FOOTER_WIDTH = 76;
	/** A bot in the world has two buttons more. */
	private static final int SMALL_WIDTH = 40;
	private static final int MEDIUM_WIDTH = 62;
	private static final int APPLY_WIDTH = 84;

	private final Practice practice;
	private final RowList list = new RowList(BoxRow.HEIGHT + WidgetRow.GAP);
	private final Map<PracticeSetting, ToggleBox> toggles = new EnumMap<>(PracticeSetting.class);
	private final Map<PracticeSetting, NumberRow> numbers = new EnumMap<>(PracticeSetting.class);
	private State state;
	/** The bot will be gone. */
	private boolean isRemoving;

	EditPracticeScreen(final PracticePage page, final Screen lastScreen, final State state) {
		super(page, lastScreen, "Edit " + label(state));
		this.practice = PracticePage.practice(state);
		this.state = state;
		List<DrawnList.Row> rows = new ArrayList<>();
		for (PracticeSetting setting : this.practice.settings()) {
			if (setting.isSwitch()) {
				ToggleBox box = new ToggleBox(
					BuiltInRegistries.ITEM.getValue(Identifier.parse(setting.icon())), setting.label(), setting.text(), this.practice.explanation(setting), () -> this.set(setting, 1 - this.value(setting))
				);
				this.toggles.put(setting, box);
				rows.add(new BoxRow(box, List.of()));
			} else {
				NumberRow row = new NumberRow(setting, value -> this.set(setting, value));
				this.numbers.put(setting, row);
				rows.add(row);
			}
		}

		this.list.show(rows, CommonComponents.EMPTY);
		this.display();
	}

	private static String label(final State state) {
		return state.isBot() ? state.id() : "new " + PracticePage.practice(state).botName() + "s";
	}

	@Override
	void fill() {
		this.contents.addChild(this.list);
		this.fillWith(this.list::place);
		boolean isBot = this.state.isBot();
		if (isBot) {
			this.footer.addChild(new MenuButton("Apply changes", APPLY_WIDTH, () -> this.ask(Action.APPLY, "")).explain(
				"Respawns the bot where it is now, with everything you have changed. Also helps if something is wrong with it"
			).main(() -> this.state.isWaiting()));
		}

		this.footer.addChild(new MenuButton("Inventory...", isBot ? MEDIUM_WIDTH : FOOTER_WIDTH, () -> this.ask(Action.EDIT_ITEMS, "")).explain("Opens what it carries, like a chest. Put in and take out what you want. You are back here once you close it"));
		this.footer.addChild(new MenuButton(isBot ? "Kit..." : "Use a kit...", isBot ? SMALL_WIDTH : FOOTER_WIDTH, () -> BoxesPage.open(new PracticeKitScreen(this, label(this.state), this.state.id(), this.page.screen.kits().kits()))).explain("Replaces everything it carries with a kit"));
		this.footer.addChild(new MenuButton("Reset", isBot ? SMALL_WIDTH : FOOTER_WIDTH, () -> this.askFirst(
			"Reset " + label(this.state) + "?", "All its settings and items will be as they were at first.", "Reset", () -> this.ask(Action.RESET, "")
		)).explain("Everything as it was at first"));
		if (isBot) {
			this.footer.addChild(new MenuButton("Remove", SMALL_WIDTH, () -> {
				this.isRemoving = true;
				this.ask(Action.REMOVE, "");
			}).explain("Takes this bot out of the world"));
		}

		this.footer.addChild(new MenuButton("Back", isBot ? SMALL_WIDTH : FOOTER_WIDTH, this::onClose));
	}

	/** Also when coming back from choosing a kit. */
	@Override
	public void added() {
		super.added();
		this.ask(Action.LIST, "");
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.state.id(), detail));
	}

	private int value(final PracticeSetting setting) {
		return this.state.values().getOrDefault(setting.id(), setting.defaultValue());
	}

	private void set(final PracticeSetting setting, final int value) {
		this.ask(Action.SET, setting.id() + "=" + value);
	}

	/** What the server says, also after every change. */
	void show(final PracticeList now) {
		now.states().stream().filter(one -> one.id().equals(this.state.id())).findFirst().ifPresent(one -> {
			this.state = one;
			this.display();
		});
	}

	private void display() {
		this.toggles.forEach((setting, box) -> box.show(this.value(setting) != 0));
		this.numbers.forEach((setting, row) -> row.show(this.value(setting)));
	}

	/** Stays open, because there may be more to change. */
	@Override
	void answered(final Answer answer) {
		if (answer.worked() && !this.isRemoving) {
			this.page.tell(answer.text());
			this.minecraft.gui.setScreen(this);
			this.ask(Action.LIST, "");
		} else {
			this.isRemoving = false;
			super.answered(answer);
		}
	}
}
