package dev.apexbot.gui;

import dev.apexbot.network.PracticePackets.Action;
import dev.apexbot.network.PracticePackets.Ask;
import dev.apexbot.network.PracticePackets.PracticeList;
import dev.apexbot.network.PracticePackets.State;
import dev.apexbot.practice.Practice;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Everything that can be practised, each with a bot of its own. The boxes come from {@link Practice}. */
final class PracticePage extends IconsPage<State> {
	private static final int ARMOR_SLOTS = 4;

	private final MenuButton removeButton = new MenuButton("Remove", 0, () -> this.ask(Action.REMOVE)).explain("Takes the bot out of the world");

	PracticePage(final MainScreen screen) {
		super(screen, "Practice", Items.TARGET);
		this.addButtons(new MenuButton("Spawn", 0, () -> this.ask(Action.SPAWN)).explain("Puts the bot where you look. If it is there already, it moves").main(() -> true));
		this.addButtons(new MenuButton("Edit...", 0, () -> open(new EditPracticeScreen(this, this.selected()))).explain("Changes what the bot is like, and what it carries"));
		this.addButtons(this.removeButton);
	}

	/** Null if the server has something that this game does not know. */
	static @Nullable Practice practice(final State state) {
		return Practice.byId(state.practice());
	}

	private void ask(final Action action) {
		MainMenu.ask(new Ask(action, this.selected().practice(), ""));
	}

	@Override
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.showAll(Optional.of("The bots to practice against are on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	void show(final PracticeList list) {
		List<State> known = list.practices().stream().filter(state -> practice(state) != null).toList();
		this.showAll(list.problem(), known, "There is nothing to practice yet.");
		if (this.isKnown()) {
			this.count(known.size(), "practice");
		}
	}

	@Override
	boolean canUse(final MenuButton button, final State state) {
		return button != this.removeButton || state.isThere();
	}

	@Override
	String name(final State state) {
		return practice(state).label();
	}

	@Override
	ItemStack icon(final State state) {
		return BigIcon.item(practice(state).icon(), Optional.empty());
	}

	@Override
	Optional<String> problem(final State state) {
		return Optional.empty();
	}

	@Override
	IconBox box(final State state, final BooleanSupplier isSelected, final Runnable selecting) {
		return new PracticeBox(this.name(state), this.icon(state), practice(state).explanation(), isSelected, selecting);
	}

	@Override
	String subtitle(final State state) {
		return state.isThere() ? "In the world" : "Not spawned";
	}

	/** What it wears and holds, and what this is good for, as far as there is room. */
	@Override
	void drawDetails(final GuiGraphicsExtractor graphics, final State state, final int x, final int y, final int bottom, final int mouseX, final int mouseY) {
		for (int i = 0; i < ARMOR_SLOTS; i++) {
			KitItems.drawSlot(graphics, state.items().get(KitItems.HELMET - i), x + i * Style.SLOT_SIZE, y, mouseX, mouseY);
		}

		KitItems.drawSlot(graphics, state.items().get(KitItems.OFFHAND), x + (ARMOR_SLOTS + 1) * Style.SLOT_SIZE, y, mouseX, mouseY);
		int top = y + Style.SLOT_SIZE + 5;
		Style.text(graphics, Component.literal(practice(state).summary()), x, top, this.detailsWidth(), Math.max(0, (bottom - top) / Style.LINE_HEIGHT), Style.PALE);
	}

	private static final class PracticeBox extends IconBox {
		private PracticeBox(final String name, final ItemStack icon, final String explanation, final BooleanSupplier isSelected, final Runnable selecting) {
			super(name, icon, isSelected, selecting);
			this.explain(explanation);
		}
	}
}
