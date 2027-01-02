package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Bot;
import dev.apexbot.network.MovePackets.Entry;
import dev.apexbot.network.MovePackets.MoveList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** All recorded moves, and what can be done with the selected one. */
final class MovesPage extends IconsPage<Entry> {
	private static final int TEXT_WIDTH = 108;

	private final MenuButton editButton = new MenuButton("Edit...", 0, () -> open(new EditMoveScreen(this, this.selected()))).explain("Edit this move");
	private List<Bot> bots = List.of();

	MovesPage(final MainScreen screen) {
		super(screen, "Moves", Items.WRITABLE_BOOK, "+ Record a move", "Records what you do in a fight, so that bots can do it too", 100);
		this.addButtons(new MenuButton("Teach...", 0, () -> open(new TeachScreen(this, this.selected().name()))).explain("Choose which bots use this move in their fights").main(() -> true));
		this.addButtons(new MenuButton("Frequency...", 0, () -> open(new FrequencyScreen(this, this.selected().name()))).explain("Choose how often each bot uses this move in its fights"));
		this.addButtons(new MenuButton("Use...", 0, () -> this.choose(
			"Who uses " + this.selected().title(), "Use", "Those that are fighting do it as soon as it fits, whether they know it or not", Action.USE
		)).explain("Bots that are fighting do this move as soon as it fits, within 20 seconds"), new MenuButton("Items...", 0, () -> this.choose(
			"Give the items for " + this.selected().title() + " to", "Give", "They keep what they have. Bots that do not know the move may throw some of the items away", Action.GIVE
		)).explain("Gives bots what they lack for this move"));
		this.addButtons(
			new MenuButton("Preview", 0, () -> MainMenu.ask(new Ask(Action.PREVIEW, this.selected().name(), ""))).explain("Plays this move, and shows every step of it"), this.editButton
		);
	}

	/** Asks the server for the moves, which calls {@link #show} with them. */
	@Override
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.showAll(Optional.of("Moves are kept on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	void show(final MoveList list) {
		this.bots = list.bots();
		this.showAll(list.problem(), list.moves(), "There are no moves yet. Record one with the button above, then teach it to your bots.");
		if (this.isKnown()) {
			this.count(list.moves().size(), "move");
		}
	}

	/** Those that can fight. */
	List<Bot> bots() {
		return this.bots;
	}

	private void choose(final String title, final String doneText, final String doneTooltip, final Action action) {
		String move = this.selected().name();
		open(new ChooseWhoScreen(this, title, doneText, doneTooltip, this::choices, who -> MainMenu.ask(new Ask(action, move, who))));
	}

	/** Teams with bots, then every bot. If a team and a bot have the same name, commands take it for the bot. */
	private Map<String, String> choices() {
		Map<String, String> result = new LinkedHashMap<>();
		if (!this.bots.isEmpty()) {
			result.put(ChooseWhoScreen.EVERYONE, "All bots");
		}

		this.bots.stream().map(Bot::team).filter(team -> !team.isEmpty() && this.bots.stream().noneMatch(bot -> bot.name().equalsIgnoreCase(team))).distinct().sorted().forEach(team -> result.put(team, "Team " + team));
		this.bots.forEach(bot -> result.put(bot.name(), bot.name()));
		return result;
	}

	@Override
	Screen createScreen() {
		return new ExplainedAskScreen(
			this, this.screen, "Record a move", Component.literal("Look where your opponent should stand. Do the move once, then press ").append(MainMenu.KEY.getTranslatedKeyMessage()).append("."),
			AskScreen.MOVE_NAME, "", "Record",
			name -> MainMenu.ask(new Ask(Action.RECORD, name, ""))
		);
	}

	@Override
	boolean canUse(final MenuButton button, final Entry move) {
		return button == this.editButton || super.canUse(button, move);
	}

	@Override
	String name(final Entry move) {
		return move.name();
	}

	@Override
	String title(final Entry move) {
		return move.title();
	}

	@Override
	String kind() {
		return "move";
	}

	@Override
	ItemStack icon(final Entry move) {
		return MoveBox.icon(move);
	}

	@Override
	boolean isOfWorld(final Entry move) {
		return move.isOfWorld();
	}

	@Override
	Optional<String> problem(final Entry move) {
		return move.problem();
	}

	@Override
	IconBox box(final Entry move, final BooleanSupplier isSelected, final Runnable selecting) {
		return new MoveBox(move, isSelected, selecting);
	}

	@Override
	String subtitle(final Entry move) {
		return move.problem().isPresent() ? "" : String.format(Locale.ROOT, "%.1f seconds", move.seconds());
	}

	@Override
	void drawDetails(final GuiGraphicsExtractor graphics, final Entry move, final int x, final int y, final int bottom, final int mouseX, final int mouseY) {
		int lines = (bottom - y) / Style.LINE_HEIGHT;
		// The last line is for those who know it. If something is missing, the box says it all
		int used = Style.text(graphics, labeled("Needs: ", move.items()), x, y, TEXT_WIDTH, lines - 1, Style.PALE);
		Style.text(graphics, labeled("Known by: ", MoveBox.pupils(move)), x, y + used * Style.LINE_HEIGHT + 2, TEXT_WIDTH, lines - used, Style.PALE);
	}

	private static Component labeled(final String label, final String text) {
		return Component.empty().append(Component.literal(label).withColor(Style.LILAC)).append(text);
	}
}
