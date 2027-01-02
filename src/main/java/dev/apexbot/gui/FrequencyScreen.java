package dev.apexbot.gui;

import dev.apexbot.config.Shelves;
import dev.apexbot.gui.FrequencyRow.Entry;
import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Bot;
import dev.apexbot.network.MovePackets.Pupil;
import dev.apexbot.network.MovePackets.Pupils;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** How often each bot uses a move in its fights. Several at once can be changed in the rows above. */
final class FrequencyScreen extends MenuScreen {
	private final String move;
	private final RowList list = new RowList(FrequencyRow.HEIGHT + WidgetRow.GAP);
	private @Nullable EditBox search;
	private List<Entry> entries = List.of();
	/** Of the entries that are shown. */
	private List<FrequencyRow> rows = List.of();
	private boolean isKnown;

	FrequencyScreen(final MovesPage page, final String move) {
		super(page, page.screen, "How often bots use " + Shelves.bare(move));
		this.move = move;
	}

	@Override
	void fill() {
		this.search = this.addBox("Search", "Search...", text -> {
			this.showRows();
			this.list.setScrollAmount(0.0);
		});
		this.contents.addChild(this.list);
		this.fillWith(this.list::place);
		this.footer.addChild(this.backButton("Back"));
		MainMenu.ask(new Ask(Action.PUPILS, this.move, ""));
	}

	void show(final Pupils pupils) {
		if (!pupils.move().equals(this.move)) {
			return;
		}

		List<Entry> now = arrange(pupils);
		boolean isSame = this.isKnown && bots(now).equals(bots(this.entries));
		this.isKnown = true;
		this.entries = now;
		if (isSame) {
			// New rows would take the slider away from the mouse
			List<Entry> shown = this.shown();
			for (int i = 0; i < shown.size(); i++) {
				this.rows.get(i).show(shown.get(i));
			}
		} else {
			this.showRows();
		}
	}

	private static Map<String, List<String>> bots(final List<Entry> entries) {
		// Names of teams start with "Team ", and names of bots have no spaces
		return entries.stream().collect(Collectors.toMap(Entry::name, Entry::bots));
	}

	/** All of them, then teams, then every bot. */
	private static List<Entry> arrange(final Pupils pupils) {
		Map<String, Pupil> knowing = pupils.knowing().stream().collect(Collectors.toMap(Pupil::name, Function.identity()));
		List<Bot> bots = pupils.bots().stream().filter(bot -> knowing.containsKey(bot.name())).toList();
		Map<String, List<Pupil>> teams = new TreeMap<>();
		bots.stream().filter(bot -> !bot.team().isEmpty()).forEach(bot -> teams.computeIfAbsent(bot.team(), team -> new ArrayList<>()).add(knowing.get(bot.name())));
		List<Entry> result = new ArrayList<>();
		// Groups of one would only say the same again
		if (bots.size() > 1) {
			result.add(entry("All bots", bots.stream().map(bot -> knowing.get(bot.name())).toList()));
		}

		teams.forEach((team, members) -> {
			if (members.size() > 1 && members.size() < bots.size()) {
				result.add(entry("Team " + team, members));
			}
		});
		bots.forEach(bot -> result.add(entry(bot.name(), List.of(knowing.get(bot.name())))));
		return result;
	}

	private static Entry entry(final String name, final List<Pupil> pupils) {
		Pupil first = pupils.getFirst();
		boolean isSame = pupils.stream().allMatch(pupil -> pupil.seconds() == first.seconds() && pupil.isAutomatic() == first.isAutomatic());
		return new Entry(name, pupils.stream().map(Pupil::name).toList(), isSame ? first.seconds() : null, pupils.stream().allMatch(Pupil::isAutomatic));
	}

	private List<Entry> shown() {
		String typed = this.search == null ? "" : this.search.getValue().toLowerCase(Locale.ROOT).trim();
		return this.entries.stream().filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(typed)).toList();
	}

	private void showRows() {
		this.rows = this.shown().stream()
			.map(entry -> new FrequencyRow(this.move, entry, seconds -> MainMenu.askInParts(entry.bots(), lines -> new Ask(Action.FREQUENCY, this.move, seconds + "\n" + lines))))
			.toList();
		String nobody = !this.isKnown ? "" : this.entries.isEmpty() ? "No bot knows " + Shelves.bare(this.move) + " yet. Teach it to some first, with the button Teach..." : "Nobody is called that";
		this.list.show(this.rows, Component.literal(nobody));
	}
}
