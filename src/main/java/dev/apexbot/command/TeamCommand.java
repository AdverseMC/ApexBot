package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.anyone;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.position;
import static dev.apexbot.command.CommandArguments.someone;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandBlocks.once;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.report;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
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
			.then(Commands.literal("create").then(Commands.argument("team", Arguments.word()).executes(context -> report(context, TeamActions.create(context.getSource(), text(context, "team"))))))
			.then(Commands.literal("delete").then(word("team", TeamCommand::teamNames).executes(context -> report(context, TeamActions.delete(context.getSource(), team(context))))))
			.then(
				Commands.literal("rename")
					.then(word("team", TeamCommand::teamNames).then(Commands.argument("new_name", Arguments.word()).executes(context -> report(context, TeamActions.rename(context.getSource(), team(context), text(context, "new_name"))))))
			)
			.then(
				Commands.literal("color")
					.then(word("color", server -> TeamActions.colors()).then(word("team", TeamCommand::teamNames).executes(context -> report(context, TeamActions.setColor(team(context), text(context, "color"))))))
			)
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
					.then(
						MassSpawnCommand.count()
							.then(
								word("team", TeamCommand::teamNames)
									.executes(once(context -> MassSpawnCommand.spawn(context, context.getSource().getPosition(), team(context))))
									.then(Commands.argument("position", Vec3Argument.vec3()).executes(once(context -> MassSpawnCommand.spawn(context, position(context), team(context)))))
							)
					)
			)
			.then(
				Commands.literal("mass_remove")
					.then(MassSpawnCommand.count().then(word("team", TeamCommand::teamNames).executes(once(
						context -> report(context, TeamActions.removeBots(context.getSource(), team(context), context.getArgument("number_of_bots", Integer.class)))
					))))
			)
			.then(
				Commands.literal("kit").then(word("kit", KitCommand::kitNames).then(word("team", TeamCommand::teamNames).executes(context -> report(context, TeamActions.giveKit(context.getSource(), team(context), text(context, "kit"))))))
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
				Commands.literal("stats").executes(context -> TeamStats.show(context, ownTeam(context))).then(word("team", TeamCommand::teamNames).executes(context -> TeamStats.show(context, team(context))))
			)
			.then(
				Commands.literal("start")
					.then(word("team", TeamCommand::teamNames).then(words("targets", TeamCommand::teamsAndPlayers).executes(context -> report(context, TeamActions.start(context.getSource(), team(context), text(context, "targets"))))))
			)
			.then(Commands.literal("stop").then(word("team", TeamCommand::teamNames).executes(context -> report(context, TeamActions.stop(context.getSource(), team(context))))))
			.then(Commands.literal("list").executes(TeamCommand::listTeams));
	}

	private static List<String> teamsAndPlayers(final MinecraftServer server) {
		return Stream.of(teamNames(server), List.of("@e"), anyone(server)).flatMap(List::stream).distinct().toList();
	}

	static List<String> teamNames(final MinecraftServer server) {
		return ApexBots.of(server).teams().all().stream().map(BotTeams::displayName).toList();
	}

	private static List<String> anyMember(final MinecraftServer server) {
		return Stream.concat(anyone(server).stream(), ApexBots.of(server).teams().all().stream().flatMap(team -> team.getPlayers().stream())).distinct().toList();
	}

	private static PlayerTeam team(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return TeamActions.team(context.getSource(), text(context, "team"));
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

	private static int setDifficulty(final CommandContext<CommandSourceStack> context, final PlayerTeam team) throws CommandSyntaxException {
		String level = ApexBotCommand.difficulty(context);
		reply(context.getSource(), Difficulties.set(mod(context), team, level));
		return Math.max(1, Difficulties.bots(mod(context), team).size());
	}

	private static int listDifficulties(final CommandContext<CommandSourceStack> context, final List<PlayerTeam> teams) {
		show(
			context.getSource(),
			teams.isEmpty() ? "There are no teams" : teams.stream().map(team -> name(BotTeams.displayName(team)) + ": " + describeDifficulty(mod(context), team, Difficulties.bots(mod(context), team))).collect(Collectors.joining("\n"))
		);
		return teams.size();
	}

	/** One word, unless somebody has given single bots a difficulty of their own. @param bots those of the team */
	static String describeDifficulty(final ApexBots mod, final PlayerTeam team, final List<ApexBot> bots) {
		Map<String, Long> counts = Difficulties.count(mod, bots);
		if (counts.isEmpty()) {
			String difficulty = mod.teams().difficulty(team);
			return (difficulty == null ? "not set" : value(difficulty)) + note(" (no bots)");
		} else if (counts.size() == 1) {
			return value(counts.keySet().iterator().next());
		}

		return "mixed (" + counts.entrySet().stream().map(entry -> entry.getValue() + " " + value(entry.getKey())).collect(Collectors.joining(", ")) + ")";
	}

	private static int addToTeam(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		PlayerTeam team = team(context);
		List<Entity> members = someone(context, "who").stream().filter(ServerPlayer.class::isInstance).toList();
		if (members.isEmpty()) {
			throw error("Only players and bots can join a team");
		}

		members.forEach(member -> TeamActions.join(mod(context), team, member));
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
