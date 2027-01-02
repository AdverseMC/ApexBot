package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.PracticePackets.Action;
import dev.apexbot.network.PracticePackets.Ask;
import dev.apexbot.practice.Practice;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Chooses the kit that a bot to practice against carries. */
final class PracticeKitScreen extends MenuScreen {
	private final EditPracticeScreen editScreen;
	private final Practice practice;
	private final List<Entry> kits;
	private final WidgetGrid grid = new WidgetGrid(IconBox.WIDTH, IconBox.HEIGHT, true);

	PracticeKitScreen(final EditPracticeScreen editScreen, final Practice practice, final List<Entry> kits) {
		super(editScreen.page, editScreen, "Give " + practice.botName() + " a kit");
		this.editScreen = editScreen;
		this.practice = practice;
		this.kits = kits;
	}

	@Override
	void fill() {
		this.contents.addChild(this.grid);
		this.footer.addChild(this.backButton("Back"));
		this.fillWith(this.grid::place);
		this.grid.show(
			this.kits.stream().map(kit -> new KitBox(kit, () -> false, () -> MainMenu.ask(new Ask(Action.USE_KIT, this.practice.id(), kit.name())))).toList(),
			Component.literal("There are no kits yet. Create one on the Kits page.")
		);
	}

	@Override
	void answered(final Answer answer) {
		if (answer.worked()) {
			this.editScreen.answered(answer);
		} else {
			super.answered(answer);
		}
	}
}
