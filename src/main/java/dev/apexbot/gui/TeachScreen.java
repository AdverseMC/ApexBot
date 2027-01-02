package dev.apexbot.gui;

import dev.apexbot.config.Shelves;
import dev.apexbot.network.MovePackets;
import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Bot;
import dev.apexbot.network.MovePackets.Pupils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Which bots know a move: teams first, then every bot. */
final class TeachScreen extends TickListScreen<TeachScreen.Pupil> {
	private static final Texts TEXTS = new Texts(
		"Teach shown", "Every bot the search finds uses this move in its fights", "Forget shown", "Every bot the search finds no longer uses this move", "There are no bots that can fight. Spawn some first."
	);

	private final String move;

	/**
	 * One tick.
	 *
	 * @param bots those it is about
	 * @param knowing how many of them know the move
	 */
	record Pupil(String name, boolean isTeam, List<String> bots, int knowing) {
	}

	TeachScreen(final MovesPage page, final String move) {
		super(page, "Who knows " + Shelves.bare(move), TEXTS);
		this.move = move;
	}

	@Override
	void refresh() {
		MainMenu.ask(new Ask(Action.PUPILS, this.move, ""));
	}

	void show(final Pupils pupils) {
		if (pupils.move().equals(this.move)) {
			this.show(arrange(pupils.bots(), pupils.knowing().stream().map(MovePackets.Pupil::name).collect(Collectors.toSet())));
		}
	}

	private static List<Pupil> arrange(final List<Bot> bots, final Set<String> knowing) {
		Map<String, List<String>> teams = new TreeMap<>();
		bots.stream().filter(bot -> !bot.team().isEmpty()).forEach(bot -> teams.computeIfAbsent(bot.team(), team -> new ArrayList<>()).add(bot.name()));
		List<Pupil> result = new ArrayList<>();
		teams.forEach((team, members) -> result.add(pupil(team, true, members, knowing)));
		bots.forEach(bot -> result.add(pupil(bot.name(), false, List.of(bot.name()), knowing)));
		return result;
	}

	private static Pupil pupil(final String name, final boolean isTeam, final List<String> bots, final Set<String> knowing) {
		return new Pupil(name, isTeam, bots, (int)bots.stream().filter(knowing::contains).count());
	}

	@Override
	String text(final Pupil pupil) {
		return pupil.isTeam() ? "Team " + pupil.name() + " (" + pupil.knowing() + " of " + pupil.bots().size() + ")" : pupil.name();
	}

	@Override
	boolean isTicked(final Pupil pupil) {
		return pupil.knowing() == pupil.bots().size();
	}

	@Override
	void change(final List<Pupil> pupils, final boolean isLearning) {
		List<String> names = pupils.stream().flatMap(pupil -> pupil.bots().stream()).distinct().toList();
		MainMenu.askInParts(names, lines -> new Ask(isLearning ? Action.TEACH : Action.FORGET, this.move, lines));
		Set<String> knowing = new HashSet<>();
		this.everyone().stream().filter(pupil -> !pupil.isTeam() && this.isTicked(pupil)).forEach(pupil -> knowing.add(pupil.name()));
		if (isLearning) {
			knowing.addAll(names);
		} else {
			names.forEach(knowing::remove);
		}

		this.expect(this.everyone().stream().map(pupil -> pupil(pupil.name(), pupil.isTeam(), pupil.bots(), knowing)).toList(), this.everyone().stream().anyMatch(Pupil::isTeam));
	}
}
