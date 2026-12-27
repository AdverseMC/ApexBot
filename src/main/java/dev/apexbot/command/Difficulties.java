package dev.apexbot.command;

import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.value;

import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.team.BotTeams;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/** Chooses how well bots fight, for the commands and the menu. Whatever was chosen last counts. Each method that changes something returns what to tell people. */
final class Difficulties {
	private Difficulties() {
	}

	/** Those that can fight, of a team, or of all if it is null. */
	static List<ApexBot> bots(final ApexBots mod, final @Nullable PlayerTeam team) {
		return mod.manager().all().stream().filter(bot -> bot.hasBrain() && (team == null || bot.body().player().getTeam() == team)).toList();
	}

	/** Also for those that are spawned later. */
	static String setForAll(final ApexBots mod, final String level) {
		mod.teams().forgetDifficulties();
		mod.manager().setSharedDifficulty(level);
		return "Difficulty is now " + value(level) + " for all bots, also new ones";
	}

	/** Also for those that join later. */
	static String set(final ApexBots mod, final PlayerTeam team, final String level) {
		List<ApexBot> bots = bots(mod, team);
		mod.teams().setDifficulty(team, level);
		bots.forEach(bot -> mod.manager().setDifficulty(bot, level));
		return "Difficulty of team " + name(BotTeams.displayName(team)) + " is now " + value(level) + (bots.isEmpty() ? ", for bots that join it" : ", for " + bots.size() + (bots.size() == 1 ? " bot" : " bots"));
	}

	static String set(final ApexBots mod, final List<ApexBot> bots, final String level) {
		bots.forEach(bot -> mod.manager().setDifficulty(bot, level));
		return "Difficulty is now " + value(level) + " for " + CommandArguments.names(bots);
	}

	/** How many bots have which, from the easiest on. */
	static Map<String, Long> count(final ApexBots mod, final List<ApexBot> bots) {
		List<String> order = mod.manager().profiles().difficulties();
		return bots.stream().collect(Collectors.groupingBy(ApexBot::difficulty, () -> new TreeMap<>(Comparator.comparingInt(order::indexOf)), Collectors.counting()));
	}
}
