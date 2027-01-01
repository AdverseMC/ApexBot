package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.network.Answer;
import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import dev.apexbot.network.TeamPackets.Entry;
import dev.apexbot.network.TeamPackets.Member;
import dev.apexbot.network.TeamPackets.Members;
import dev.apexbot.network.TeamPackets.TeamList;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

/** Does what players ask for on the teams page. The same as {@code /apexbot team}, for the same people. */
public final class TeamRequests {
	private static final int MAX_NAMES = 5;

	private TeamRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static CustomPacketPayload answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "manage teams");
		if (refusal != null) {
			return ask.action() == Action.LIST ? new TeamList(Optional.of(refusal), List.of()) : new Answer(false, refusal);
		}

		CommandSourceStack source = player.createCommandSourceStack();
		try {
			return switch (ask.action()) {
				case LIST -> list(source);
				case MEMBERS -> members(source, TeamActions.team(source, ask.team()));
				case ADD, REMOVE -> {
					PlayerTeam team = TeamActions.team(source, ask.team());
					changeMembers(player, team, ask.detail().lines().toList(), ask.action() == Action.ADD);
					yield members(source, team);
				}
				// Says it in the chat by itself
				case SPAWN -> new Answer(true, plain(MassSpawnCommand.spawn(source, count(ask.detail()), source.getPosition(), TeamActions.team(source, ask.team()))));
				default -> {
					String done = carryOut(source, ask);
					CommandText.reply(source, done);
					yield new Answer(true, plain(done));
				}
			};
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	private static String plain(final String marked) {
		return Paint.text(marked, Paint.PLAIN).getString();
	}

	private static String carryOut(final CommandSourceStack source, final Ask ask) throws CommandSyntaxException {
		if (ask.action() == Action.CREATE) {
			return TeamActions.create(source, ask.team()).text();
		}

		PlayerTeam team = TeamActions.team(source, ask.team());
		return switch (ask.action()) {
			case RENAME -> TeamActions.rename(source, team, ask.detail()).text();
			case SET_COLOR -> TeamActions.setColor(team, ask.detail()).text();
			case DELETE -> TeamActions.delete(source, team).text();
			case ATTACK -> TeamActions.start(source, team, ask.detail()).text();
			case STOP -> TeamActions.stop(source, team).text();
			case REMOVE_BOTS -> TeamActions.removeBots(source, team, count(ask.detail())).text();
			case GIVE_KIT -> TeamActions.giveKit(source, team, ask.detail()).text();
			default -> throw new IllegalArgumentException("Not something to carry out: " + ask.action());
		};
	}

	private static int count(final String typed) throws CommandSyntaxException {
		if (!MassSpawner.isValidCount(typed)) {
			throw error("Say how many bots, from 1 to " + MassSpawner.MAX_COUNT);
		}

		return Integer.parseInt(typed);
	}

	private static TeamList list(final CommandSourceStack source) {
		ApexBots mod = ApexBots.of(source.getServer());
		Map<Team, Integer> alive = new HashMap<>();
		source.getServer().getPlayerList().getPlayers().stream().filter(player -> player.isAlive() && player.getTeam() != null).forEach(player -> alive.merge(player.getTeam(), 1, Integer::sum));
		Map<Team, List<ApexBot>> bots = new HashMap<>();
		for (ApexBot bot : Difficulties.bots(mod, null)) {
			if (bot.body().player().getTeam() instanceof Team team) {
				bots.computeIfAbsent(team, its -> new ArrayList<>()).add(bot);
			}
		}

		return new TeamList(Optional.empty(), mod.teams().all().stream().map(team -> {
			List<ApexBot> its = bots.getOrDefault(team, List.of());
			BotTeams.Score score = mod.teams().score(team);
			int here = alive.getOrDefault(team, 0);
			// With nicknames, several members can have the same name
			int members = Math.max(here, team.getPlayers().size());
			return new Entry(
				BotTeams.displayName(team), team.getColor(), here, members, score.kills(), score.deaths(), plain(TeamCommand.describeDifficulty(mod, team, its)), plain(TeamStats.describeTargets(source, team, its))
			);
		}).sorted(Comparator.comparing(Entry::name)).toList());
	}

	private static Members members(final CommandSourceStack source, final PlayerTeam chosen) {
		Map<String, Member> everyone = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		chosen.getPlayers().forEach(name -> everyone.put(name, new Member(name, BotTeams.displayName(chosen), false)));
		for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
			Team team = player.getTeam();
			String teamName = team == null ? "" : BotTeams.isBotTeam(team) ? BotTeams.displayName(team) : team.getName();
			everyone.put(player.getScoreboardName(), new Member(player.getScoreboardName(), teamName, true));
		}

		return new Members(BotTeams.displayName(chosen), List.copyOf(everyone.values()));
	}

	/** Whoever has left in the meantime is skipped. */
	private static void changeMembers(final ServerPlayer player, final PlayerTeam team, final List<String> names, final boolean isJoining) {
		ApexBots mod = ApexBots.of(player.level().getServer());
		List<String> changed = new ArrayList<>();
		for (String name : names) {
			if (isJoining) {
				List<ServerPlayer> found = mod.nicknames().named(name);
				found.forEach(member -> TeamActions.join(mod, team, member));
				if (!found.isEmpty()) {
					changed.add(name);
				}
			} else if (mod.teams().remove(team, name)) {
				changed.add(name);
			}
		}

		if (!changed.isEmpty()) {
			String who = changed.size() > MAX_NAMES ? changed.size() + " players" : Paint.names(changed);
			MenuRequests.tellOthers(player, (isJoining ? "Added " + who + " to team " : "Removed " + who + " from team ") + name(BotTeams.displayName(team)));
		}
	}
}
