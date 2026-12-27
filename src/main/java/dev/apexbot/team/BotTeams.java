package dev.apexbot.team;

import dev.apexbot.config.Gamerules;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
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
	/** By the full names of the teams. Not saved. */
	private final Map<String, Score> scores = new HashMap<>();
	private final Gamerules sharedRules;
	private final Runnable onChange;
	/** What the bots of a team may do, by the full names of the teams. */
	private final Map<String, Gamerules> rules = new HashMap<>();
	/** What became of teams that got another name, for whoever still has the old one. */
	private final Map<PlayerTeam, PlayerTeam> renamed = new HashMap<>();

	/** @param kills players and bots of other teams, or of none */
	public record Score(int kills, int deaths) {
	}

	/**
	 * @param sharedRules for bots without a team, and for what a team has not set
	 * @param onChange called whenever a gamerule of a team has changed
	 */
	public BotTeams(final MinecraftServer server, final Gamerules sharedRules, final Runnable onChange) {
		this.scoreboard = server.getScoreboard();
		this.sharedRules = sharedRules;
		this.onChange = onChange;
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

	/** On the screen. Commands take longer ones too. */
	public static final int MAX_NAME_LENGTH = 32;

	public static boolean isValidName(final String name) {
		return name.matches("[A-Za-z0-9_]+");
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
		this.rules.remove(team.getName());
		this.resetScore(team);
		this.setFriendlyFire(team, null);
		return team;
	}

	/**
	 * Minecraft cannot do that, so another team takes its place, with the same members and settings.
	 *
	 * @param newName not taken yet
	 */
	public PlayerTeam rename(final PlayerTeam team, final String newName) {
		Boolean allowed = this.ownFriendlyFire(team);
		PlayerTeam replacement = this.create(newName);
		String before = team.getName();
		String after = replacement.getName();
		this.setFriendlyFire(replacement, allowed);
		move(this.difficulties, before, after);
		move(this.rules, before, after);
		move(this.scores, before, after);
		// What can be set with vanilla's /team
		replacement.setColor(team.getColor());
		replacement.setPlayerPrefix(team.getPlayerPrefix());
		replacement.setPlayerSuffix(team.getPlayerSuffix());
		replacement.setSeeFriendlyInvisibles(team.canSeeFriendlyInvisibles());
		replacement.setNameTagVisibility(team.getNameTagVisibility());
		replacement.setDeathMessageVisibility(team.getDeathMessageVisibility());
		replacement.setCollisionRule(team.getCollisionRule());
		List.copyOf(team.getPlayers()).forEach(member -> this.scoreboard.addPlayerToTeam(member, replacement));
		this.delete(team);
		this.renamed.put(team, replacement);
		return replacement;
	}

	private static <T> void move(final Map<String, T> values, final String from, final String to) {
		T value = values.remove(from);
		if (value != null) {
			values.put(to, value);
		}
	}

	/** What a team is now, if it was renamed since. Null if it is gone. */
	public @Nullable PlayerTeam current(final PlayerTeam team) {
		PlayerTeam now = team;
		while (this.renamed.containsKey(now)) {
			now = this.renamed.get(now);
		}

		return this.scoreboard.getPlayerTeam(now.getName()) == now ? now : null;
	}

	// ---- Gamerules ----

	/** For the bots in the team, now and later. Friendly fire is not in there, see below. */
	public Gamerules rules(final Team team) {
		return this.rules.computeIfAbsent(team.getName(), name -> new Gamerules(() -> this.sharedRules, this.onChange));
	}

	/** What a bot goes by if it has no rule of its own. */
	public Gamerules rulesFor(final Entity bot) {
		Team team = of(bot);
		return team == null ? this.sharedRules : this.rules(team);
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

	/** For when one was set for all bots. */
	public void forgetDifficulties() {
		this.difficulties.clear();
	}

	/** Null if none was set for the team. */
	public @Nullable String difficulty(final PlayerTeam team) {
		return this.difficulties.get(team.getName());
	}

	// ---- Kills ----

	/** Since the last fight of the team began. */
	public Score score(final Team team) {
		return this.scores.getOrDefault(team.getName(), new Score(0, 0));
	}

	public void resetScore(final Team team) {
		this.scores.remove(team.getName());
	}

	/** Counts players and bots. If something else gave them the rest, such as a fall, it was whoever hit them last. */
	public void onDeath(final LivingEntity dead, final DamageSource source) {
		if (!(dead instanceof ServerPlayer)) {
			return;
		}

		Entity killer = source.getEntity() instanceof ServerPlayer player ? player : dead.getKillCredit();
		if (killer instanceof ServerPlayer && killer != dead && of(killer) instanceof Team team && !areAllies(killer, dead)) {
			this.scores.put(team.getName(), new Score(this.score(team).kills + 1, this.score(team).deaths));
		}

		if (of(dead) instanceof Team team) {
			this.scores.put(team.getName(), new Score(this.score(team).kills, this.score(team).deaths + 1));
		}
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
		this.rules.remove(team.getName());
		this.resetScore(team);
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
