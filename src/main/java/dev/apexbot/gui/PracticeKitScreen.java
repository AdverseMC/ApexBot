package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.PracticePackets.Action;
import dev.apexbot.network.PracticePackets.Ask;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Chooses the kit that a bot to practice against carries. */
final class PracticeKitScreen extends MenuScreen {
	private final EditPracticeScreen editScreen;
	private final String id;
	private final List<Entry> kits;
	private final WidgetGrid grid = new WidgetGrid(IconBox.WIDTH, IconBox.HEIGHT, true);

	/** @param id of what gets the kit, as in {@link dev.apexbot.network.PracticePackets.State} */
	PracticeKitScreen(final EditPracticeScreen editScreen, final String label, final String id, final List<Entry> kits) {
		super(editScreen.page, editScreen, "Give " + label + " a kit");
		this.editScreen = editScreen;
		this.id = id;
		this.kits = kits;
	}

	@Override
	void fill() {
		this.contents.addChild(this.grid);
		this.footer.addChild(this.backButton("Back"));
		this.fillWith(this.grid::place);
		this.grid.show("kit", this.boxes(true), this.boxes(false), Component.literal("There are no kits yet. Create one on the Kits page."));
	}

	private List<KitBox> boxes(final boolean isOfWorld) {
		return this.kits.stream().filter(kit -> kit.isOfWorld() == isOfWorld).map(kit -> new KitBox(kit, () -> false, () -> MainMenu.ask(new Ask(Action.USE_KIT, this.id, kit.name())))).toList();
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
