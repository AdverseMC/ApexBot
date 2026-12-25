package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.anyone;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.someone;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.PlayerTeam;

/** {@code /apexbot team}. */
final class TeamCommand {
	private TeamCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("team")
			.then(Commands.literal("create").then(Commands.argument("team", Arguments.word()).executes(TeamCommand::createTeam)))
			.then(Commands.literal("delete").then(word("team", TeamCommand::teamNames).executes(TeamCommand::deleteTeam)))
			.then(
				Commands.literal("add")
					.then(word("team", TeamCommand::teamNames).then(words("who", CommandArguments::anyone).executes(TeamCommand::addToTeam)))
			)
			.then(
				Commands.literal("remove")
					.then(word("team", TeamCommand::teamNames).then(words("who", TeamCommand::anyMember).executes(TeamCommand::removeFromTeam)))
			)
			.then(
				Commands.literal("mass_spawn")
					.then(MassSpawnCommand.count().then(word("team", TeamCommand::teamNames).executes(context -> MassSpawnCommand.spawn(context, team(context)))))
			)
			.then(
				Commands.literal("kit").then(word("kit", KitCommand::kitNames).then(word("team", TeamCommand::teamNames).executes(TeamCommand::giveKit)))
			)
			.then(
				Commands.literal("difficulty")
					.then(
						Commands.literal("list")
							.executes(context -> listDifficulties(context, mod(context).teams().all()))
							.then(word("team", TeamCommand::teamNames).executes(context -> listDifficulties(context, List.of(team(context)))))
					)
					.then(
						word("level", server -> ApexBots.of(server).manager().profiles().difficulties())
							.executes(context -> setDifficulty(context, ownTeam(context)))
							.then(word("team", TeamCommand::teamNames).executes(context -> setDifficulty(context, team(context))))
					)
			)
			.then(
				Commands.literal("start")
					.then(word("team", TeamCommand::teamNames).then(words("other_teams", TeamCommand::teamNames).executes(TeamCommand::startFighting)))
			)
			.then(Commands.literal("list").executes(TeamCommand::listTeams));
	}

	/** All bots of a team fight everyone who is in the other teams right now. */
	private static int startFighting(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		PlayerTeam team = team(context);
		Set<PlayerTeam> others = new LinkedHashSet<>();
		for (String name : PlayerList.split(text(context, "other_teams"))) {
			others.add(team(context, name));
		}

		if (others.contains(team)) {
			throw error("Team " + BotTeams.displayName(team) + " cannot attack itself");
		}

		List<ApexBot> bots = botsOf(context, team);
		if (bots.isEmpty()) {
			throw error("Team " + BotTeams.displayName(team) + " has no bots here that can fight");
		}

		List<UUID> targets = context.getSource().getServer().getPlayerList().getPlayers().stream().filter(player -> others.contains(player.getTeam())).map(Entity::getUUID).toList();
		List<String> names = others.stream().map(BotTeams::displayName).toList();
		if (targets.isEmpty()) {
			throw error("Nobody of " + String.join(", ", names) + " is here");
		}

		bots.forEach(bot -> bot.startFighting(targets));
		reply(
			context.getSource(),
			"Team " + name(BotTeams.displayName(team)) + " (" + bots.size() + (bots.size() == 1 ? " bot" : " bots") + ") is attacking " + Paint.names(names) + " (" + targets.size() + (targets.size() == 1 ? " target)" : " targets)")
		);
		return bots.size();
	}

	private static List<String> teamNames(final MinecraftServer server) {
		return ApexBots.of(server).teams().all().stream().map(BotTeams::displayName).toList();
	}

	private static List<String> anyMember(final MinecraftServer server) {
		return Stream.concat(anyone(server).stream(), ApexBots.of(server).teams().all().stream().flatMap(team -> team.getPlayers().stream())).distinct().toList();
	}

	private static PlayerTeam team(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return team(context, text(context, "team"));
	}

	private static PlayerTeam team(final CommandContext<CommandSourceStack> context, final String name) throws CommandSyntaxException {
		PlayerTeam team = mod(context).teams().get(name);
		if (team == null) {
			throw error("There is no team named " + name);
		}

		return team;
	}

	/** For when no team is given: the one of the player, or the only one. */
	private static PlayerTeam ownTeam(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		if (context.getSource().getEntity() != null && BotTeams.of(context.getSource().getEntity()) instanceof PlayerTeam own) {
			return own;
		}

		List<PlayerTeam> teams = mod(context).teams().all();
		if (teams.size() != 1) {
			throw error(teams.isEmpty() ? "There are no teams" : "Say which team: " + teams.stream().map(BotTeams::displayName).collect(Collectors.joining(", ")));
		}

		return teams.getFirst();
	}

	/** Bots take on the difficulty of their new team, if it has one. */
	static void join(final ApexBots mod, final PlayerTeam team, final Entity member) {
		mod.teams().add(team, member);
		String difficulty = mod.teams().difficulty(team);
		if (member instanceof BotBody bot && difficulty != null && mod.manager().profiles().difficulties().contains(difficulty)) {
			ApexBot fighter = mod.manager().of(bot);
			if (fighter.hasBrain()) {
				mod.manager().setDifficulty(fighter, difficulty);
			}
		}
	}

	/** Those that can fight. Others may be in the team too, as targets. */
	private static List<ApexBot> botsOf(final CommandContext<CommandSourceStack> context, final PlayerTeam team) {
		return mod(context).manager().all().stream().filter(bot -> bot.hasBrain() && bot.body().player().getTeam() == team).toList();
	}

	private static int giveKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		PlayerTeam team = team(context);
		String kit = text(context, "kit");
		List<ServerPlayer> members = context.getSource().getServer().getPlayerList().getPlayers().stream().filter(player -> player.getTeam() == team).toList();
		if (members.isEmpty()) {
			throw error("Nobody of team " + BotTeams.displayName(team) + " is here");
		}

		int given = KitCommand.give(context, members);
		List<ApexBot> bots = botsOf(context, team);
		String modes = bots.isEmpty() ? "" : ". Combat mode: " + bots.stream().map(ApexBot::modeLabel).distinct().sorted().map(Paint::value).collect(Collectors.joining(", "));
		reply(context.getSource(), "Gave kit " + name(kit) + " to team " + name(BotTeams.displayName(team)) + ", " + given + (given == 1 ? " player" : " players") + modes);
		return given;
	}

	private static int setDifficulty(final CommandContext<CommandSourceStack> context, final PlayerTeam team) throws CommandSyntaxException {
		String level = ApexBotCommand.difficulty(context);
		List<ApexBot> bots = botsOf(context, team);
		mod(context).teams().setDifficulty(team, level);
		bots.forEach(bot -> mod(context).manager().setDifficulty(bot, level));
		reply(
			context.getSource(),
			"Difficulty of team " + name(BotTeams.displayName(team)) + " is now " + value(level) + (bots.isEmpty() ? ", for bots that join it" : ", for " + bots.size() + (bots.size() == 1 ? " bot" : " bots"))
		);
		return Math.max(1, bots.size());
	}

	private static int listDifficulties(final CommandContext<CommandSourceStack> context, final List<PlayerTeam> teams) {
		show(
			context.getSource(),
			teams.isEmpty() ? "There are no teams" : teams.stream().map(team -> name(BotTeams.displayName(team)) + ": " + describeDifficulty(context, team)).collect(Collectors.joining("\n"))
		);
		return teams.size();
	}

	/** One word, unless somebody has given single bots a difficulty of their own. */
	private static String describeDifficulty(final CommandContext<CommandSourceStack> context, final PlayerTeam team) {
		Map<String, Long> counts = botsOf(context, team).stream().collect(Collectors.groupingBy(ApexBot::difficulty, TreeMap::new, Collectors.counting()));
		if (counts.isEmpty()) {
			String difficulty = mod(context).teams().difficulty(team);
			return (difficulty == null ? "not set" : value(difficulty)) + note(" (no bots)");
		} else if (counts.size() == 1) {
			return value(counts.keySet().iterator().next());
		}

		return "mixed (" + counts.entrySet().stream().map(entry -> entry.getValue() + " " + value(entry.getKey())).collect(Collectors.joining(", ")) + ")";
	}

	private static int createTeam(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String name = text(context, "team");
		if (!name.matches("[A-Za-z0-9_]+")) {
			throw error("Use only letters, digits and _ in team names");
		}

		PlayerTeam team = mod(context).teams().create(name);
		if (team == null) {
			throw error("There already is a team named " + name);
		}

		reply(context.getSource(), "Created team " + name(BotTeams.displayName(team)));
		return 1;
	}

	private static int deleteTeam(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		PlayerTeam team = team(context);
		mod(context).teams().delete(team);
		reply(context.getSource(), "Deleted team " + name(BotTeams.displayName(team)));
		return 1;
	}

	private static int addToTeam(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		PlayerTeam team = team(context);
		List<Entity> members = someone(context, "who").stream().filter(ServerPlayer.class::isInstance).toList();
		if (members.isEmpty()) {
			throw error("Only players and bots can join a team");
		}

		members.forEach(member -> join(mod(context), team, member));
		reply(context.getSource(), "Added " + entityNames(members) + " to team " + name(BotTeams.displayName(team)));
		return members.size();
	}

	/** Names of members who are offline are fine here. */
	private static int removeFromTeam(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		PlayerTeam team = team(context);
		List<String> removed = new ArrayList<>();
		List<String> others = new ArrayList<>();
		for (String word : PlayerList.split(text(context, "who"))) {
			(mod(context).teams().remove(team, word) || removeByRealName(context, team, word) ? removed : others).add(word);
		}

		if (others.stream().anyMatch(word -> word.startsWith("@") || word.startsWith("!"))) {
			for (Entity member : PlayerList.resolve(context.getSource(), others, List.of())) {
				if (mod(context).teams().remove(team, member.getScoreboardName())) {
					removed.add(member.getScoreboardName());
				}
			}
		}

		if (removed.isEmpty()) {
			throw error("None of those are in team " + BotTeams.displayName(team));
		}

		reply(context.getSource(), "Removed " + Paint.names(removed) + " from team " + name(BotTeams.displayName(team)));
		return removed.size();
	}

	/** The team only knows a member's nickname. */
	private static boolean removeByRealName(final CommandContext<CommandSourceStack> context, final PlayerTeam team, final String name) {
		return mod(context).nicknames().named(name).stream().anyMatch(player -> mod(context).teams().remove(team, player.getScoreboardName()));
	}

	private static int listTeams(final CommandContext<CommandSourceStack> context) {
		List<PlayerTeam> teams = mod(context).teams().all();
		net.minecraft.server.players.PlayerList online = context.getSource().getServer().getPlayerList();
		show(
			context.getSource(),
			teams.isEmpty() ? "There are no teams" : teams.stream()
				.map(team -> name(BotTeams.displayName(team)) + " (" + team.getPlayers().size() + (team.isAllowFriendlyFire() ? ", friendly fire" : "") + "): " + team.getPlayers()
					.stream()
					.map(member -> online.getPlayerByName(member) == null ? note(member + " (offline)") : member)
					.collect(Collectors.joining(", ")))
				.collect(Collectors.joining("\n"))
		);
		return teams.size();
	}

	private static String entityNames(final Collection<Entity> entities) {
		return Paint.names(entities.stream().map(Entity::getScoreboardName).toList());
	}
}
