package dev.apexbot.team;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;

/**
 * Teams of bots and players. They are ordinary scoreboard teams whose names start with {@code pb_}, so vanilla saves
 * them, shows them, and stops their members from hurting each other unless friendly fire is on.
 */
public final class BotTeams {
	static final String PREFIX = "pb_";

	private final ServerScoreboard scoreboard;
	/** By the full names of the teams that have a setting of their own. */
	private final Map<String, Boolean> friendlyFire = new HashMap<>();
	/** What bots are set to when they join, by the full names of the teams that have one. */
	private final Map<String, String> difficulties = new HashMap<>();
	private boolean defaultFriendlyFire;

	public BotTeams(final MinecraftServer server) {
		this.scoreboard = server.getScoreboard();
	}

	public static boolean isBotTeam(final @Nullable Team team) {
		return team != null && team.getName().startsWith(PREFIX);
	}

	/** The bot team of a player, or null if they are in none. */
	public static @Nullable Team of(final Entity entity) {
		Team team = entity.getTeam();
		return isBotTeam(team) ? team : null;
	}

	public static boolean areAllies(final Entity first, final Entity second) {
		Team team = of(first);
		return team != null && team == second.getTeam();
	}

	/** The name without the prefix. */
	public static String displayName(final Team team) {
		return team.getName().substring(PREFIX.length());
	}

	public List<PlayerTeam> all() {
		return this.scoreboard.getPlayerTeams().stream().filter(BotTeams::isBotTeam).toList();
	}

	public @Nullable PlayerTeam get(final String name) {
		return this.scoreboard.getPlayerTeam(PREFIX + name.toLowerCase(Locale.ROOT));
	}

	/** @return null if there already is one */
	public @Nullable PlayerTeam create(final String name) {
		if (this.get(name) != null) {
			return null;
		}

		PlayerTeam team = this.scoreboard.addPlayerTeam(PREFIX + name.toLowerCase(Locale.ROOT));
		// Vanilla's /team remove does not tell
		this.difficulties.remove(team.getName());
		this.setFriendlyFire(team, null);
		return team;
	}

	// ---- Friendly fire ----

	/** What applies to every team without a setting of its own. */
	public void setDefaultFriendlyFire(final boolean allowed) {
		if (allowed != this.defaultFriendlyFire) {
			this.noticeFriendlyFire();
			this.defaultFriendlyFire = allowed;
			this.all().forEach(team -> team.setAllowFriendlyFire(this.friendlyFire.getOrDefault(team.getName(), allowed)));
		}
	}

	/** @param allowed null to go with the default */
	public void setFriendlyFire(final PlayerTeam team, final @Nullable Boolean allowed) {
		if (allowed == null) {
			this.friendlyFire.remove(team.getName());
		} else {
			this.friendlyFire.put(team.getName(), allowed);
		}

		team.setAllowFriendlyFire(allowed == null ? this.defaultFriendlyFire : allowed);
	}

	/** The team's own setting, or null if it goes with the default. */
	public @Nullable Boolean ownFriendlyFire(final PlayerTeam team) {
		this.noticeFriendlyFire();
		return this.friendlyFire.get(team.getName());
	}

	/** A change made with vanilla's {@code /team modify} becomes the team's own setting. */
	private void noticeFriendlyFire() {
		for (PlayerTeam team : this.all()) {
			boolean allowed = team.isAllowFriendlyFire();
			if (allowed != this.friendlyFire.getOrDefault(team.getName(), this.defaultFriendlyFire)) {
				this.friendlyFire.put(team.getName(), allowed);
			}
		}
	}

	// ---- Difficulty ----

	/** Only remembers it. The bots are somebody else's business. */
	public void setDifficulty(final PlayerTeam team, final String difficulty) {
		this.difficulties.put(team.getName(), difficulty);
	}

	/** Null if none was set for the team. */
	public @Nullable String difficulty(final PlayerTeam team) {
		return this.difficulties.get(team.getName());
	}

	// ---- Members ----

	/** Creates the team if needed. Members do not have to be online. */
	PlayerTeam setMembers(final String name, final Collection<String> members) {
		PlayerTeam team = this.get(name);
		if (team == null) {
			team = this.create(name);
		}

		for (String member : List.copyOf(team.getPlayers())) {
			if (!members.contains(member)) {
				this.scoreboard.removePlayerFromTeam(member, team);
			}
		}

		for (String member : members) {
			this.scoreboard.addPlayerToTeam(member, team);
		}

		return team;
	}

	public void delete(final PlayerTeam team) {
		this.friendlyFire.remove(team.getName());
		this.difficulties.remove(team.getName());
		this.scoreboard.removePlayerTeam(team);
	}

	public void add(final PlayerTeam team, final Entity member) {
		this.scoreboard.addPlayerToTeam(member.getScoreboardName(), team);
	}

	/**
	 * Also works for members who are offline.
	 *
	 * @return false if there is no such member
	 */
	public boolean remove(final PlayerTeam team, final String member) {
		for (String name : team.getPlayers()) {
			if (name.equalsIgnoreCase(member)) {
				this.scoreboard.removePlayerFromTeam(name, team);
				return true;
			}
		}

		return false;
	}
}
