package dev.apexbot.nick;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.apexbot.api.BotBody;
import dev.apexbot.health.HealthDisplay;
import dev.apexbot.network.SkinLookup.Account;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.jspecify.annotations.Nullable;

/**
 * Players and bots who go by another name and skin, or just another skin.
 *
 * <p>The profile of the player itself is replaced, so everything uses the nickname: chat, death messages, selectors, the
 * Tab list. The UUID stays, and with it inventory, statistics, operator rights and bans. Minecraft keeps teams and scores
 * by name, so those move along.
 */
public final class Nicknames {
	private final MinecraftServer server;
	private final Map<UUID, Nickname> nicknames = new HashMap<>();
	/** Nicknames that were in a team before anyone went by them, because the real owner is a member. */
	private final Set<String> realMembers = new HashSet<>();

	private record Nickname(GameProfile original, boolean tookScores) {
	}

	public Nicknames(final MinecraftServer server) {
		this.server = server;
	}

	// ---- Who is who ----

	/** The real name and skin, whether there is a nickname or not. */
	public GameProfile original(final ServerPlayer player) {
		Nickname nickname = this.nicknames.get(player.getUUID());
		return nickname == null ? player.getGameProfile() : nickname.original;
	}

	/** Or just another skin. */
	public boolean hasNickname(final ServerPlayer player) {
		return this.nicknames.containsKey(player.getUUID());
	}

	/** Everyone online who goes by that name now or, if nobody does, whoever really has it. Ignores case. */
	public List<ServerPlayer> named(final String name) {
		List<ServerPlayer> players = this.server.getPlayerList().getPlayers();
		List<ServerPlayer> now = players.stream().filter(player -> player.getGameProfile().name().equalsIgnoreCase(name)).toList();
		return now.isEmpty() ? players.stream().filter(player -> this.original(player).name().equalsIgnoreCase(name)).toList() : now;
	}

	/** Teams are saved with these, because nicknames of players end when they leave. */
	public Collection<String> realNames(final String member) {
		if (this.nicknames.isEmpty()) {
			return List.of(member);
		}

		List<String> names = new ArrayList<>();
		boolean real = this.realMembers.contains(member);
		for (ServerPlayer player : this.server.getPlayerList().getPlayers()) {
			if (player.getGameProfile().name().equals(member)) {
				if (this.hasNickname(player)) {
					names.add(this.original(player).name());
				} else {
					real = true;
				}
			}
		}

		if (real || names.isEmpty()) {
			names.add(member);
		}

		return names;
	}

	/** Whether setting this name and skin would change nothing. */
	public boolean isShownAs(final ServerPlayer player, final Account account) {
		GameProfile shown = player.getGameProfile();
		return this.hasNickname(player) && shown.name().equals(account.name()) && shown.properties().equals(account.skin().map(Nicknames::properties).orElse(PropertyMap.EMPTY));
	}

	// ---- Changing it ----

	/** @return why these players cannot all go by that name, or null if they can */
	public @Nullable String problem(final List<ServerPlayer> players, final String name) {
		List<ServerPlayer> holders = this.server.getPlayerList().getPlayers().stream()
			.filter(player -> !players.contains(player) && player.getGameProfile().name().equals(name)).toList();
		Set<PlayerTeam> teams = new HashSet<>();
		players.forEach(player -> teams.add(player.getTeam()));
		PlayerTeam there = this.server.getScoreboard().getPlayersTeam(name);
		boolean alreadyTheirs = players.stream().anyMatch(player -> player.getGameProfile().name().equals(name));
		if (!holders.isEmpty() || there != null && !alreadyTheirs) {
			teams.add(there);
		}

		if (teams.size() > 1) {
			return "Minecraft goes by names for teams, so everyone named " + name + " has to be in the same team, or all in none";
		}

		// Singleplayer knows its owner by name alone. Someone else with that name could use commands, and close the world by leaving
		List<ServerPlayer> all = new ArrayList<>(players);
		all.addAll(holders);
		GameProfile owner = this.server.getSingleplayerProfile();
		boolean ownerIncluded = owner != null && (name.equalsIgnoreCase(owner.name()) || all.stream().anyMatch(player -> player.getUUID().equals(owner.id())));
		if (ownerIncluded && all.stream().anyMatch(
			player -> !player.getUUID().equals(owner.id()) && (!(player instanceof BotBody) || this.original(player).name().equalsIgnoreCase(name))
		)) {
			return "The owner of a singleplayer world cannot share the name " + name + " with another player";
		}

		return null;
	}

	/** Replaces an earlier nickname. Check for a {@link #problem} first. */
	public void set(final ServerPlayer player, final Account account) {
		this.end(player);
		GameProfile original = player.getGameProfile();
		PropertyMap properties = account.skin().map(Nicknames::properties).orElse(PropertyMap.EMPTY);
		String name = account.name();
		ServerScoreboard scoreboard = this.server.getScoreboard();
		boolean nameInUse = this.isUsedByOthers(player, name);
		if (!name.equals(original.name()) && !nameInUse && scoreboard.getPlayersTeam(name) != null) {
			this.realMembers.add(name);
		}

		boolean takeScores = !nameInUse
			&& !this.isUsedByOthers(player, original.name())
			&& scoreboard.listPlayerScores(ScoreHolder.forNameOnly(name)).keySet().stream().allMatch(objective -> objective.getCriteria().isReadOnly());
		this.change(player, new GameProfile(original.id(), name, properties), takeScores);
		this.nicknames.put(player.getUUID(), new Nickname(original, takeScores));
		ProfileUpdate.send(player);
	}

	/** Keeps the name, whether that is a nickname or not. */
	public void setSkin(final ServerPlayer player, final Property skin) {
		GameProfile shown = player.getGameProfile();
		this.nicknames.putIfAbsent(player.getUUID(), new Nickname(shown, false));
		this.change(player, new GameProfile(shown.id(), shown.name(), properties(skin)), false);
		ProfileUpdate.send(player);
	}

	/** The one that shows whenever there is no nickname. */
	public void setOwnSkin(final ServerPlayer player, final Property skin) {
		GameProfile original = this.original(player);
		GameProfile profile = new GameProfile(original.id(), original.name(), properties(skin));
		if (this.nicknames.computeIfPresent(player.getUUID(), (id, nickname) -> new Nickname(profile, nickname.tookScores)) == null) {
			this.change(player, profile, false);
			ProfileUpdate.send(player);
		}
	}

	private static PropertyMap properties(final Property skin) {
		return new PropertyMap(ImmutableMultimap.of(skin.name(), skin));
	}

	/** @return false if there was no nickname */
	public boolean remove(final ServerPlayer player) {
		if (!this.end(player)) {
			return false;
		}

		ProfileUpdate.send(player);
		return true;
	}

	/** Call when a player leaves. Nobody needs to be told, because they are gone in a moment. */
	public void onPlayerLeft(final ServerPlayer player) {
		this.end(player);
	}

	private boolean end(final ServerPlayer player) {
		Nickname nickname = this.nicknames.remove(player.getUUID());
		if (nickname == null) {
			return false;
		}

		String name = player.getGameProfile().name();
		this.change(player, nickname.original, nickname.tookScores);
		if (!this.isUsedByOthers(player, name)) {
			this.realMembers.remove(name);
		}

		return true;
	}

	private void change(final ServerPlayer player, final GameProfile profile, final boolean moveScores) {
		ServerScoreboard scoreboard = this.server.getScoreboard();
		String before = player.getGameProfile().name();
		String after = profile.name();
		if (!before.equals(after)) {
			if (moveScores) {
				this.moveScores(before, after);
			} else if (!this.isUsedByOthers(player, before)) {
				// Nobody is left whose health this could be
				scoreboard.listPlayerScores(ScoreHolder.forNameOnly(before)).keySet().stream().filter(objective -> objective.getCriteria() == ObjectiveCriteria.HEALTH).toList()
					.forEach(objective -> scoreboard.resetSinglePlayerScore(ScoreHolder.forNameOnly(before), objective));
			}

			PlayerTeam team = scoreboard.getPlayersTeam(before);
			if (team != null) {
				if (!this.realMembers.contains(before) && !this.isUsedByOthers(player, before)) {
					scoreboard.removePlayerFromTeam(before, team);
				}

				scoreboard.addPlayerToTeam(after, team);
			}
		}

		// Vanilla's owner of a singleplayer world is whoever has the right name
		boolean owner = this.server.getSingleplayerProfile() instanceof GameProfile singleplayer && singleplayer.id().equals(profile.id());
		player.gameProfile = profile;
		// After a respawn, vanilla still completes commands for the player object from before. With a name that no longer belongs to
		// the owner of the world, that one may not use any command, and Tab offers nothing
		player.connection.commandSuggestionsProvider.player.gameProfile = profile;
		if (owner) {
			this.server.setSingleplayerProfile(profile);
		}

		if (!before.equals(after)) {
			HealthDisplay.update(player);
		}
	}

	private void moveScores(final String from, final String to) {
		ServerScoreboard scoreboard = this.server.getScoreboard();
		ScoreHolder before = ScoreHolder.forNameOnly(from);
		ScoreHolder after = ScoreHolder.forNameOnly(to);
		scoreboard.listPlayerScores(before).forEach((objective, score) -> scoreboard.getOrCreatePlayerScore(after, objective, true).set(score));
		scoreboard.resetAllPlayerScores(before);
	}

	private boolean isUsedByOthers(final ServerPlayer player, final String name) {
		return this.server.getPlayerList().getPlayers().stream().anyMatch(other -> other != player && other.getGameProfile().name().equals(name));
	}
}
