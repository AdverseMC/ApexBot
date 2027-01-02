package dev.apexbot.gui;

import dev.apexbot.network.PracticePackets.Action;
import dev.apexbot.network.PracticePackets.Ask;
import dev.apexbot.network.PracticePackets.PracticeList;
import dev.apexbot.network.PracticePackets.State;
import dev.apexbot.practice.Practice;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.CommonComponents;

/** Chooses which bot of a practice to edit, or those that are still to be spawned. */
final class PracticeBotsScreen extends MenuScreen {
	/** Their names differ at the end, so there has to be room for all of it. */
	private static final int BOX_WIDTH = 86;
	private static final String NEW_ICON = "minecraft:writable_book";

	private final PracticePage practicePage;
	private final Practice practice;
	private final WidgetGrid grid = new WidgetGrid(BOX_WIDTH, IconBox.HEIGHT, true);

	/** @param all those still to be spawned */
	PracticeBotsScreen(final PracticePage page, final State all, final List<State> bots) {
		super(page, page.screen, "Which " + PracticePage.practice(all).botName() + "?");
		this.practicePage = page;
		this.practice = PracticePage.practice(all);
		this.show(all, bots);
	}

	@Override
	void fill() {
		this.contents.addChild(this.grid);
		this.fillWith(this.grid::place);
		this.footer.addChild(this.backButton("Back"));
	}

	/** One of them may be gone by now. */
	@Override
	public void added() {
		super.added();
		MainMenu.ask(new Ask(Action.LIST, "", ""));
	}

	void show(final PracticeList list) {
		List<State> mine = list.states().stream().filter(state -> state.practice().equals(this.practice.id())).toList();
		mine.stream().filter(state -> !state.isBot()).findFirst().ifPresent(all -> this.show(all, mine.stream().filter(State::isBot).toList()));
	}

	private void show(final State all, final List<State> bots) {
		List<BotBox> boxes = new ArrayList<>();
		bots.forEach(bot -> boxes.add(new BotBox(bot.id(), this.practice.icon(), bot.isWaiting() ? "Has changes that are not applied yet" : "Changes only this bot", () -> this.edit(bot))));
		boxes.add(new BotBox("New ones", NEW_ICON, "How each bot is that you spawn from now on. Those that are there stay as they are", () -> this.edit(all)));
		this.grid.show(boxes, CommonComponents.EMPTY);
	}

	private void edit(final State state) {
		BoxesPage.open(new EditPracticeScreen(this.practicePage, this, state));
	}

	private static final class BotBox extends IconBox {
		private BotBox(final String name, final String icon, final String explanation, final Runnable selecting) {
			super(name, BigIcon.item(icon, Optional.empty()), () -> false, selecting);
			this.explain(explanation);
		}
	}
}
