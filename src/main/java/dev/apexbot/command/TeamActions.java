package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.TeamColor;

/** What can be done with a team, for {@link TeamCommand} and for the menu. */
final class TeamActions {
	static final String NO_COLOR = "none";

	private TeamActions() {
	}

	private static ApexBots mod(final CommandSourceStack source) {
		return ApexBots.of(source.getServer());
	}

	static PlayerTeam team(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		PlayerTeam team = mod(source).teams().get(name);
		if (team == null) {
			throw error("There is no team named " + name);
		}

		return team;
	}

	// ---- The team itself ----

	static Done create(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		checkNewName(source, name);
		return new Done(1, "Created team " + name(BotTeams.displayName(mod(source).teams().create(name))));
	}

	static Done rename(final CommandSourceStack source, final PlayerTeam team, final String newName) throws CommandSyntaxException {
		checkNewName(source, newName);
		String before = BotTeams.displayName(team);
		return new Done(1, "Renamed team " + name(before) + " to " + name(BotTeams.displayName(mod(source).teams().rename(team, newName))));
	}

	private static void checkNewName(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		if (!BotTeams.isValidName(name)) {
			throw error("Use only letters, digits and _ in team names");
		} else if (mod(source).teams().get(name) != null) {
			throw error("There already is a team named " + name);
		}
	}

	/** @param color as Minecraft calls it, or {@link #NO_COLOR} */
	static Done setColor(final PlayerTeam team, final String color) throws CommandSyntaxException {
		TeamColor found = TeamColor.CODEC.byName(color);
		if (found == null && !color.equals(NO_COLOR)) {
			throw error("Unknown color " + color + ". Use one of: " + String.join(", ", colors()));
		}

		team.setColor(Optional.ofNullable(found));
		return new Done(1, "Team " + name(BotTeams.displayName(team)) + (found == null ? " has no color now" : " is " + value(color.replace('_', ' ')) + " now"));
	}

	static List<String> colors() {
		List<String> colors = new ArrayList<>(List.of(NO_COLOR));
		TeamColor.VALUES.forEach(color -> colors.add(color.getSerializedName()));
		return colors;
	}

	static Done delete(final CommandSourceStack source, final PlayerTeam team) {
		mod(source).teams().delete(team);
		return new Done(1, "Deleted team " + name(BotTeams.displayName(team)));
	}

	// ---- Members ----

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

	static Done giveKit(final CommandSourceStack source, final PlayerTeam team, final String kit) throws CommandSyntaxException {
		List<ServerPlayer> members = TeamStats.online(source, team);
		if (members.isEmpty()) {
			throw error("Nobody of team " + BotTeams.displayName(team) + " is here");
		}

		int given = KitCommand.give(source, kit, members);
		List<ApexBot> bots = Difficulties.bots(mod(source), team);
		String modes = bots.isEmpty() ? "" : ". Combat mode: " + bots.stream().map(ApexBot::modeLabel).distinct().sorted().map(Paint::value).collect(Collectors.joining(", "));
		return new Done(given, "Gave " + KitCommand.which(mod(source).kits().shelves(), "kit", kit) + " to team " + name(BotTeams.displayName(team)) + ", " + given + (given == 1 ? " player" : " players") + modes);
	}

	/**
	 * Removes some bots from the game, those without settings of their own first, and of these the last ones. Those still on their way count too. Players stay.
	 */
	static Done removeBots(final CommandSourceStack source, final PlayerTeam team, final int count) throws CommandSyntaxException {
		if (count < 1 || count > MassSpawner.MAX_COUNT) {
			throw error("Choose from 1 to " + MassSpawner.MAX_COUNT + " bots");
		}

		ApexBots mod = mod(source);
		int coming = mod.massSpawner().sendFewer(purpose -> purpose instanceof PlayerTeam meant && mod.teams().current(meant) == team, count);
		List<ApexBot> bots = Difficulties.bots(mod, team);
		List<ApexBot> leaving = bots.reversed().stream().sorted(Comparator.comparing(bot -> !mod.manager().isTemporary(bot.name()))).limit(count - coming).toList();
		int removed = coming + leaving.size();
		if (removed == 0) {
			throw error("Team " + BotTeams.displayName(team) + " has no bots");
		}

		for (ApexBot bot : leaving) {
			// Leaving ends the nickname, by which the team knows it
			String member = bot.body().player().getScoreboardName();
			ApexBotCommand.remove(mod, bot);
			mod.teams().remove(team, member);
		}

		return new Done(removed, "Removed " + MassSpawnCommand.bots(removed) + " from team " + name(BotTeams.displayName(team)) + ", which has " + MassSpawnCommand.bots(bots.size() - leaving.size()) + " now");
	}

	// ---- Fighting ----

	/**
	 * All bots of a team fight whoever is named, or is in one of the teams that are named, right now.
	 *
	 * @param who teams, names and selectors, see {@link PlayerList}
	 */
	static Done start(final CommandSourceStack source, final PlayerTeam team, final String who) throws CommandSyntaxException {
		ApexBots mod = mod(source);
		List<String> words = PlayerList.split(who);
		if (words.stream().anyMatch(word -> mod.teams().get(word) == team)) {
			throw error("Team " + BotTeams.displayName(team) + " cannot attack itself");
		}

		List<ApexBot> bots = botsOf(source, team);
		List<UUID> targets = PlayerList.resolve(words, source.getServer().getPlayerList().getPlayers(), word -> teamOrPlayers(source, word))
			.stream()
			.filter(entity -> entity instanceof LivingEntity && entity.getTeam() != team)
			.map(Entity::getUUID)
			.toList();
		if (targets.isEmpty()) {
			throw error("That leaves nobody to fight");
		}

		if (bots.stream().noneMatch(ApexBot::isFighting)) {
			// More targets for a fight that is still going on do not start a new one
			mod.teams().resetScore(team);
		}

		bots.forEach(bot -> bot.startFighting(targets));
		return new Done(
			bots.size(),
			"Team " + name(BotTeams.displayName(team)) + " (" + MassSpawnCommand.bots(bots.size()) + ") is attacking " + describeTargets(mod, words) + " (" + targets.size() + (targets.size() == 1 ? " target)" : " targets)")
		);
	}

	static Done stop(final CommandSourceStack source, final PlayerTeam team) throws CommandSyntaxException {
		List<ApexBot> bots = botsOf(source, team);
		bots.forEach(ApexBot::stopFighting);
		return new Done(bots.size(), "Team " + name(BotTeams.displayName(team)) + " (" + MassSpawnCommand.bots(bots.size()) + ") stopped fighting");
	}

	/** Those that can fight. Others may be in the team too, as targets. */
	private static List<ApexBot> botsOf(final CommandSourceStack source, final PlayerTeam team) throws CommandSyntaxException {
		List<ApexBot> bots = Difficulties.bots(mod(source), team);
		if (bots.isEmpty()) {
			throw error("Team " + BotTeams.displayName(team) + " has no bots here that can fight");
		}

		return bots;
	}

	/** As typed, but teams as they are really written. */
	private static String describeTargets(final ApexBots mod, final List<String> words) {
		List<String> included = new ArrayList<>();
		List<String> excluded = new ArrayList<>();
		for (String word : words) {
			String bare = word.startsWith("!") ? word.substring(1) : word;
			PlayerTeam team = mod.teams().get(bare);
			(word.startsWith("!") ? excluded : included).add(team == null ? bare : BotTeams.displayName(team));
		}

		return (included.isEmpty() ? "everyone" : Paint.names(included.stream().distinct().toList())) + (excluded.isEmpty() ? "" : " except " + Paint.names(excluded.stream().distinct().toList()));
	}

	/** If a team and a player have the same name, it is the team. */
	private static Collection<? extends Entity> teamOrPlayers(final CommandSourceStack source, final String word) throws CommandSyntaxException {
		PlayerTeam team = mod(source).teams().get(word);
		if (team != null) {
			return TeamStats.online(source, team);
		}

		try {
			return PlayerList.find(source, word);
		} catch (CommandSyntaxException e) {
			throw word.startsWith("@") ? e : error("There is no team or player named " + word + " here");
		}
	}
}
