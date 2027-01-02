package dev.apexbot.gui;

import dev.apexbot.network.WorldPackets.Action;
import dev.apexbot.network.WorldPackets.Part;
import dev.apexbot.network.WorldPackets.State;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Chooses what to export, import or delete. */
final class WorldPartsScreen extends LayoutScreen {
	/** With the teams and gamerules, as in {@code /apexbot world delete bots}. */
	private static final String BOTS = "bots";
	private static final String SETTINGS = "settings";

	private final WorldScreen world;
	private final Action action;
	private final State state;
	private final Set<String> chosen = new LinkedHashSet<>();
	private @Nullable MenuButton doneButton;

	WorldPartsScreen(final WorldScreen world, final Action action, final State state) {
		super(world, switch (action) {
			case EXPORT -> "Export to world";
			case IMPORT -> "Import from world";
			default -> "Delete all data from world";
		});
		this.world = world;
		this.action = action;
		this.state = state;
		state.parts().stream().filter(part -> WorldScreen.has(part, action)).map(Part::id).forEach(this.chosen::add);
	}

	@Override
	void fill() {
		this.addText(Component.literal(switch (this.action) {
			case EXPORT -> "Copies these of yours into this world. Those of the same name there are replaced. If you change yours later, export them again.";
			case IMPORT -> "Copies these to your own, for all your worlds. If you have one of the same name, the new one gets a number.";
			default -> "Takes these out of this world. Your own stay.";
		}).withColor(Style.PALE));
		this.state.parts().stream().filter(part -> WorldScreen.has(part, this.action)).forEach(part -> {
			boolean isOwn = this.action == Action.EXPORT;
			this.addTick(part.id(), part.id().equals(SETTINGS) ? "Bot and practice settings" : WorldScreen.describe(part.id(), isOwn ? part.own() : part.inWorld(), isOwn ? part.ownBytes() : part.bytesInWorld()));
		});
		if (this.action == Action.DELETE) {
			this.addTick(BOTS, "Bots (" + this.state.bots() + "), teams (" + this.state.teams() + "), gamerules");
		}

		this.doneButton = this.footer.addChild(new MenuButton(this.action == Action.EXPORT ? "Export" : this.action == Action.IMPORT ? "Import" : "Delete", BUTTON_WIDTH / 2, this::finish).main(() -> this.action != Action.DELETE));
		this.footer.addChild(this.backButton("Cancel"));
		this.update();
	}

	private void addTick(final String id, final String text) {
		TickBox box = this.contents.addChild(new TickBox(text, this.chosen.contains(id), isTicked -> {
			if (isTicked) {
				this.chosen.add(id);
			} else {
				this.chosen.remove(id);
			}

			this.update();
		}));
		box.setWidth(BUTTON_WIDTH);
	}

	private void update() {
		if (this.doneButton != null) {
			this.doneButton.active = !this.chosen.isEmpty();
		}
	}

	private void finish() {
		String what = String.join(" ", this.chosen);
		if (this.action == Action.DELETE) {
			QuestionScreen.ask(
				this, "Delete this from the world?",
				(this.chosen.contains(BOTS) ? "All bots leave this world for good, and its teams and gamerules are gone.\n\n" : "") + "A copy is kept in config/apexbot/backups.", "Delete", () -> this.world.carryOut(this.action, what)
			);
		} else if (this.action == Action.IMPORT && this.chosen.contains(SETTINGS)) {
			QuestionScreen.ask(
				this, "Replace your own settings?", "Your bot config, the settings of new practice bots and those of the Apprentice become the ones of this world. A copy of yours is kept in config/apexbot/backups.",
				"Replace", () -> this.world.carryOut(this.action, what)
			);
		} else {
			this.world.carryOut(this.action, what);
		}
	}
}
