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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.Identifier;

/** Changes what the bot of a practice is like. Every change counts at once, also for a bot that is in the world already. */
final class EditPracticeScreen extends MenuScreen {
	private static final int FOOTER_WIDTH = 76;

	private final Practice practice;
	private final RowList list = new RowList(BoxRow.HEIGHT + WidgetRow.GAP);
	private final Map<PracticeSetting, ToggleBox> toggles = new EnumMap<>(PracticeSetting.class);
	private final Map<PracticeSetting, NumberRow> numbers = new EnumMap<>(PracticeSetting.class);
	private State state;

	EditPracticeScreen(final PracticePage page, final State state) {
		super(page, page.screen, "Edit " + PracticePage.practice(state).botName());
		this.practice = PracticePage.practice(state);
		this.state = state;
		List<DrawnList.Row> rows = new ArrayList<>();
		for (PracticeSetting setting : this.practice.settings()) {
			if (setting.isSwitch()) {
				ToggleBox box = new ToggleBox(
					BuiltInRegistries.ITEM.getValue(Identifier.parse(setting.icon())), setting.label(), setting.text(), setting.explanation(), () -> this.set(setting, 1 - this.value(setting))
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

	@Override
	void fill() {
		this.contents.addChild(this.list);
		this.fillWith(this.list::place);
		this.footer.addChild(new MenuButton("Inventory...", FOOTER_WIDTH, () -> this.ask(Action.EDIT_ITEMS, "")).explain("Opens what it carries, like a chest. Put in and take out what you want, then close it"));
		this.footer.addChild(new MenuButton("Use a kit...", FOOTER_WIDTH, () -> BoxesPage.open(new PracticeKitScreen(this, this.practice, this.page.screen.kits().kits()))).explain("Replaces everything it carries with a kit"));
		this.footer.addChild(new MenuButton("Reset", FOOTER_WIDTH, () -> this.askFirst(
			"Reset " + this.practice.botName() + "?", "All its settings and items will be as they were at first.", "Reset", () -> this.ask(Action.RESET, "")
		)).explain("Everything as it was at first"));
		this.footer.addChild(new MenuButton("Back", FOOTER_WIDTH, this::onClose));
	}

	/** Also when coming back from choosing a kit. */
	@Override
	public void added() {
		super.added();
		this.ask(Action.LIST, "");
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.practice.id(), detail));
	}

	private int value(final PracticeSetting setting) {
		return this.state.values().getOrDefault(setting.id(), setting.defaultValue());
	}

	private void set(final PracticeSetting setting, final int value) {
		this.ask(Action.SET, setting.id() + "=" + value);
	}

	/** What the server says, also after every change. */
	void show(final PracticeList now) {
		now.practices().stream().filter(one -> one.practice().equals(this.practice.id())).findFirst().ifPresent(one -> {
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
		if (answer.worked()) {
			this.page.tell(answer.text());
			this.minecraft.gui.setScreen(this);
			this.ask(Action.LIST, "");
		} else {
			super.answered(answer);
		}
	}
}
