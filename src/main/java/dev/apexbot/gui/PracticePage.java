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

/** Everything that can be practised, each with bots of its own. The boxes come from {@link Practice}. */
final class PracticePage extends IconsPage<State> {
	private static final int ARMOR_SLOTS = 4;

	private final MenuButton removeButton = new MenuButton("Remove all", 0, this::removeAll).explain("Takes all its bots out of the world. To remove only one, edit it");
	/** Those in the world, of every practice. */
	private List<State> bots = List.of();

	PracticePage(final MainScreen screen) {
		super(screen, "Practice", Items.TARGET);
		this.addButtons(new MenuButton("Spawn", 0, () -> this.ask(Action.SPAWN)).explain("Puts another bot where you look").main(() -> true));
		this.addButtons(new MenuButton("Edit...", 0, this::edit).explain("Changes what one of the bots is like, or those you will spawn, and what they carry"));
		this.addButtons(this.removeButton);
	}

	/** Null if the server has something that this game does not know. */
	static @Nullable Practice practice(final State state) {
		return Practice.byId(state.practice());
	}

	private void ask(final Action action) {
		MainMenu.ask(new Ask(action, this.selected().id(), ""));
	}

	private void removeAll() {
		int count = this.bots(this.selected()).size();
		if (count > 1) {
			QuestionScreen.ask(this.screen, "Remove all " + count + " bots?", "What you have changed about them is lost.", "Remove", () -> {
				open(this.screen);
				this.ask(Action.REMOVE);
			});
		} else {
			this.ask(Action.REMOVE);
		}
	}

	private void edit() {
		State all = this.selected();
		open(this.bots(all).isEmpty() ? new EditPracticeScreen(this, this.screen, all) : new PracticeBotsScreen(this, all, this.bots(all)));
	}

	/** The bots in the world for the same practice. */
	private List<State> bots(final State state) {
		return this.bots.stream().filter(bot -> bot.practice().equals(state.practice())).toList();
	}

	@Override
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.showAll(Optional.of("The bots to practice against are on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	void show(final PracticeList list) {
		this.bots = list.states().stream().filter(State::isBot).toList();
		List<State> known = list.states().stream().filter(state -> !state.isBot() && practice(state) != null).toList();
		this.showAll(list.problem(), known, "There is nothing to practice yet.");
		if (this.isKnown()) {
			this.count(known.size(), "practice");
		}
	}

	@Override
	boolean canUse(final MenuButton button, final State state) {
		return button != this.removeButton || !this.bots(state).isEmpty();
	}

	@Override
	String title(final State practice) {
		return this.name(practice);
	}

	@Override
	String kind() {
		return "practice";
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
		int count = this.bots(state).size();
		return count == 0 ? "Not spawned" : count + (count == 1 ? " bot" : " bots");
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
