package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.context.CommandContext;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.BotReport;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Gamerules;
import dev.apexbot.team.BotTeams;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

/** {@code /apexbot team stats}: how a team is doing, and what its bots are set to. */
final class TeamStats {
	private TeamStats() {
	}

	/** Members who are in the world, players included. */
	static List<ServerPlayer> online(final CommandSourceStack source, final PlayerTeam team) {
		return source.getServer().getPlayerList().getPlayers().stream().filter(player -> player.getTeam() == team).toList();
	}

	/** @return how many are alive */
	static int show(final CommandContext<CommandSourceStack> context, final PlayerTeam team) {
		List<ServerPlayer> alive = online(context.getSource(), team).stream().filter(LivingEntity::isAlive).toList();
		List<ApexBot> bots = Difficulties.bots(mod(context), team);
		BotTeams.Score score = mod(context).teams().score(team);
		long people = alive.stream().filter(player -> !(player instanceof BotBody)).count();
		int missing = team.getPlayers().size() - (int)alive.stream().map(Entity::getScoreboardName).distinct().count();
		BotReport report = new BotReport("Team " + BotTeams.displayName(team), 0L);
		report.topic("Alive").add(alive.size() + " (" + count(alive.size() - people, "bot") + ", " + count(people, "player") + ")" + (missing > 0 ? ", " + missing + " dead or not here" : ""));
		report.topic("Kills").add(String.valueOf(score.kills()));
		report.topic("Deaths").add(String.valueOf(score.deaths()));
		report.topic("Difficulty").add(TeamCommand.describeDifficulty(mod(context), team, bots));
		if (!bots.isEmpty()) {
			report.topic("Combat mode").add(describeAll(bots, bot -> value(bot.modeLabel())));
		}

		String targets = describeTargets(context.getSource(), team, bots);
		report.topic("Targets").add(targets.isEmpty() ? "none" : targets);
		report.topic("Gamerules");
		report.line(name(Gamerule.FRIENDLY_FIRE.id()) + " = " + GameruleCommand.describe(team.isAllowFriendlyFire()));
		Gamerules own = mod(context).teams().rules(team);
		for (Gamerule rule : Gamerule.ofBots()) {
			if (!bots.isEmpty() || own.isSet(rule)) {
				String value = bots.isEmpty() ? GameruleCommand.describe(own.get(rule)) : describeAll(bots, bot -> GameruleCommand.describe(bot.rules().get(rule)));
				report.line(name(rule.id()) + " = " + value + (own.isSet(rule) ? note(" (this team)") : ""));
			}
		}

		CommandText.show(context.getSource(), report.text());
		return alive.size();
	}

	private static String count(final long number, final String what) {
		return number + " " + what + (number == 1 ? "" : "s");
	}

	/** One word if it is the same for all bots, or else how many have what. */
	private static String describeAll(final List<ApexBot> bots, final Function<ApexBot, String> what) {
		Map<String, Long> counts = bots.stream().collect(Collectors.groupingBy(what, TreeMap::new, Collectors.counting()));
		return counts.size() == 1 ? counts.keySet().iterator().next() : counts.entrySet().stream().map(entry -> entry.getKey() + " for " + entry.getValue()).collect(Collectors.joining(", "));
	}

	/** The teams the bots are after, with how many of each are left, then everyone else. Empty if there is nobody. */
	static String describeTargets(final CommandSourceStack source, final PlayerTeam own, final List<ApexBot> bots) {
		Set<UUID> targets = new HashSet<>();
		bots.forEach(bot -> targets.addAll(bot.targets()));
		Map<String, Integer> teams = new TreeMap<>();
		int others = 0;
		for (UUID id : targets) {
			if (!(source.getLevel().getEntityInAnyDimension(id) instanceof LivingEntity target) || !target.isAlive() || target.getTeam() == own) {
				continue;
			}

			Team team = BotTeams.of(target);
			if (team == null) {
				others++;
			} else {
				teams.merge(BotTeams.displayName(team), 1, Integer::sum);
			}
		}

		List<String> parts = new ArrayList<>();
		teams.forEach((team, left) -> parts.add("team " + name(team) + " (" + left + " left)"));
		if (others > 0) {
			parts.add(others + " without a team");
		}

		return String.join(", ", parts);
	}
}