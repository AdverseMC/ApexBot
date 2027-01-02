package dev.apexbot.ai;

import com.google.gson.JsonObject;
import dev.apexbot.ai.nav.PathFinder;
import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.api.BotBodies;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.Config;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Gamerules;
import dev.apexbot.config.JunkRules;
import dev.apexbot.config.Profiles;
import dev.apexbot.config.ServerSettings;
import dev.apexbot.crowd.NearestPlayers;
import dev.apexbot.practice.Practice;
import dev.apexbot.team.BotTeams;
import dev.apexbot.teach.Recordings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Runs the AI of every bot on a server, and remembers their settings by name for when they are spawned again. */
public final class BotManager {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final int COST_TICKS = 100;

	/** So long, one click on a door is enough for everyone. */
	private static final int DOOR_TICKS = 10;

	private final MinecraftServer server;
	private final BotBodies bodies;
	private final Config config;
	private final JunkRules junkRules;
	private final CraftingBook craftingBook;
	private final Gamerules globalRules;
	private final Function<ServerPlayer, Gamerules> sharedRules;
	private final Runnable onChange;
	private final MoveBook moveBook;
	/** What the last ticks cost, in a ring. */
	private final long[] nanos = new long[COST_TICKS];
	private final int[] nodes = new int[COST_TICKS];
	private final PathFinder pathFinder = new PathFinder();
	private final Map<ServerLevel, Terrain> terrains = new IdentityHashMap<>();
	private final Map<ServerLevel, Terrain> fireproofTerrains = new IdentityHashMap<>();

	/** When a bot last clicked on a door. */
	private final Map<BlockPos, Long> doorClicks = new HashMap<>();

	private final List<ApexBot> bots = new ArrayList<>();
	private final TargetLists targetLists = new TargetLists();
	/** Where everyone is in this tick. */
	private final Map<ServerLevel, NearestPlayers> players = new IdentityHashMap<>();
	private final Map<UUID, ApexBot> byId = new HashMap<>();
	private final Map<String, BotSettings> settings = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	/** For bots without one of their own. */
	private String sharedDifficulty = Profiles.DEFAULT_DIFFICULTY;

	/**
	 * @param globalRules for all bots
	 * @param sharedRules what a bot goes by if it has no rule of its own: those of its team, or the global ones
	 * @param onChange called whenever a setting has changed
	 */
	public BotManager(
		final MinecraftServer server, final BotBodies bodies, final Config config, final JunkRules junkRules, final Recordings moves, final Gamerules globalRules, final Function<ServerPlayer, Gamerules> sharedRules, final Runnable onChange
	) {
		this.server = server;
		this.bodies = bodies;
		this.config = config;
		this.junkRules = junkRules;
		this.craftingBook = new CraftingBook(server);
		this.onChange = onChange;
		this.moveBook = new MoveBook(moves);
		this.globalRules = globalRules;
		this.sharedRules = sharedRules;
	}

	// ---- Bots ----

	/** The AI of a bot. Every bot has one from the moment it is first asked for. */
	public ApexBot of(final BotBody body) {
		ApexBot known = this.byId.get(body.uuid());
		if (known != null && known.body() == body) {
			return known;
		}

		if (known != null) {
			this.bots.remove(known);
		}

		BotSettings saved = this.settingsOf(body.name());
		saved.body = body;
		ApexBot bot = saved.brain
			? new ApexBot(this, body, true, saved.difficulty != null ? saved.difficulty : this.sharedDifficulty, saved.mode, saved.rules, saved.moves)
			: new ApexBot(this, body, false, Profiles.DEFAULT_DIFFICULTY, CombatMode.DEFAULT, saved.rules, saved.moves);
		this.bots.add(bot);
		this.targetLists.forgetHunted();
		this.byId.put(body.uuid(), bot);
		return bot;
	}

	/**
	 * Call this for every new bot that somebody asked for.
	 *
	 * @param brain whether it fights and looks after itself, or only does what it is told with {@code /bot}
	 */
	public ApexBot spawned(final BotBody body, final boolean brain) {
		this.settingsOf(body.name()).brain = brain;
		// If something has asked for it already, that was without knowing this
		if (this.byId.remove(body.uuid()) instanceof ApexBot early) {
			this.bots.remove(early);
		}

		this.onChange.run();
		return this.of(body);
	}

	/** The next one of that name may be spawned another way. Whatever else was set for the name stays. */
	public void left(final String name) {
		if (this.settings.get(name) instanceof BotSettings known) {
			known.brain = true;
			known.practice = null;
			known.practiceSetup = null;
		}
	}

	/** Remembers what a bot is for. What it does then is its {@link Drill}. @param setup as it is saved */
	public void setPractice(final ApexBot bot, final Practice practice, final JsonObject setup) {
		BotSettings known = this.settingsOf(bot.name());
		known.practice = practice;
		known.practiceSetup = setup;
		this.onChange.run();
	}

	/** Null if nothing was saved about it. */
	public @Nullable JsonObject practiceSetupOf(final ApexBot bot) {
		return this.settingsOf(bot.name()).practiceSetup;
	}

	/** Null if it is not for practising. */
	public @Nullable Practice practiceOf(final ApexBot bot) {
		return this.settingsOf(bot.name()).practice;
	}

	/** Null for real players and unknown names. */
	public @Nullable ApexBot get(final String name) {
		BotBody body = this.bodies.get(name);
		return body == null ? null : this.of(body);
	}

	public List<ApexBot> all() {
		return this.bodies.all().stream().map(this::of).toList();
	}

	/** Forgets the bot's difficulty, combat mode and gamerules. */
	public void forgetSettings(final String name) {
		this.settings.remove(name);
		this.onChange.run();
	}

	/** Forgets everything that was set, also for bots that are not in the world. Call this once all of them are gone. */
	public void startOver() {
		this.settings.clear();
		this.sharedDifficulty = Profiles.DEFAULT_DIFFICULTY;
		this.globalRules.reset();
	}

	public boolean hasSettings(final String name) {
		return this.settings.containsKey(name);
	}

	/** For bots with random names. Nobody spawns them again, so nothing should be left of them. */
	public void setTemporary(final String name) {
		this.settingsOf(name).temporary = true;
		this.onChange.run();
	}

	public boolean isTemporary(final String name) {
		BotSettings known = this.settings.get(name);
		return known != null && known.temporary;
	}

	private BotSettings settingsOf(final String name) {
		return this.settings.computeIfAbsent(name, key -> new BotSettings(body -> body == null ? this.globalRules : this.sharedRules.apply(body.player()), this.onChange));
	}

	/** Settings that differ from the defaults, by bot name. The bots do not have to be in the world. */
	public Map<String, JsonObject> saveSettings() {
		Map<String, JsonObject> saved = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		this.settings.forEach((name, value) -> {
			JsonObject json = value.toJson();
			if (!json.isEmpty()) {
				saved.put(name, json);
			}
		});
		return saved;
	}

	/** Must happen before the bot is spawned. */
	public void loadSettings(final String name, final JsonObject json) {
		this.settingsOf(name).read(json, this.profiles());
	}

	public void setDifficulty(final ApexBot bot, final String difficulty) {
		this.settingsOf(bot.name()).difficulty = difficulty;
		bot.setDifficulty(difficulty);
		this.onChange.run();
	}

	/** For every bot there is, was and will be. Those that had one of their own lose it. */
	public void setSharedDifficulty(final String difficulty) {
		this.sharedDifficulty = difficulty;
		this.settings.values().forEach(known -> known.difficulty = null);
		this.all().stream().filter(ApexBot::hasBrain).forEach(bot -> bot.setDifficulty(difficulty));
		this.onChange.run();
	}

	public String sharedDifficulty() {
		return this.sharedDifficulty;
	}

	/** Must happen before any bot is spawned. */
	public void loadSharedDifficulty(final String difficulty) {
		if (this.profiles().difficulties().contains(difficulty)) {
			this.sharedDifficulty = difficulty;
		}
	}

	/** @param mode null for {@code auto} */
	public void setMode(final ApexBot bot, final @Nullable CombatMode mode) {
		this.settingsOf(bot.name()).mode = mode;
		bot.setMode(mode);
		this.onChange.run();
	}

	/** @return false if the bot knew that already */
	public boolean teach(final ApexBot bot, final String move) {
		boolean isNew = this.settingsOf(bot.name()).moves.putIfAbsent(move, TaughtMoves.AUTOMATIC) == null;
		this.onChange.run();
		return isNew;
	}

	/** @return false if the bot did not know it anyway */
	public boolean unteach(final ApexBot bot, final String move) {
		boolean known = this.settingsOf(bot.name()).moves.remove(move) != null;
		this.onChange.run();
		return known;
	}

	/**
	 * How often a bot uses one of its moves.
	 *
	 * @param seconds from one time to the next, or {@link TaughtMoves#AUTOMATIC}
	 * @return false if the bot does not know the move
	 */
	public boolean setFrequency(final ApexBot bot, final String move, final int seconds) {
		boolean known = this.settingsOf(bot.name()).moves.replace(move, seconds) != null;
		if (known) {
			bot.moves().onFrequencyChanged(move);
			this.onChange.run();
		}

		return known;
	}

	/** Call this after the recording has another name. Bots that are not in the world right now know it by the new one too. */
	public void renameMove(final String name, final String newName) {
		for (BotSettings known : this.settings.values()) {
			Integer seconds = known.moves.remove(name);
			if (seconds != null) {
				// It may still know a deleted one with other capital letters
				known.moves.remove(newName);
				known.moves.put(newName, seconds);
			}
		}

		this.bots.forEach(bot -> bot.moves().rename(name, newName));
		this.onChange.run();
	}

	public MoveBook moveBook() {
		return this.moveBook;
	}

	public Gamerules globalRules() {
		return this.globalRules;
	}

	public Profiles profiles() {
		return this.config.profiles();
	}

	/** See {@link JunkRules#get}. */
	@Nullable Boolean junkRule(final ItemStack item) {
		return this.junkRules.isEmpty() ? null : this.junkRules.get(BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
	}

	CraftingBook craftingBook() {
		return this.craftingBook;
	}

	ServerSettings settings() {
		return this.config.server();
	}

	/** Call when the config was read again. */
	public void onConfigReloaded() {
		this.bots.forEach(bot -> bot.setDifficulty(bot.difficulty()));
	}

	// ---- The tick ----

	public void tick() {
		long start = System.nanoTime();
		this.pathFinder.startTick(this.settings().pathNodesPerTick);
		this.tickBots();
		int entry = Math.floorMod(this.server.getTickCount(), COST_TICKS);
		this.nanos[entry] = System.nanoTime() - start;
		this.nodes[entry] = this.pathFinder.used();
	}

	/** How many bots there are, what they do, and what that costs. */
	public Component describe() {
		Map<BotState, Integer> states = new EnumMap<>(BotState.class);
		this.all().forEach(bot -> states.merge(bot.state(), 1, Integer::sum));
		BotReport report = new BotReport(this.bodies.all().size() + " bots", this.now());
		if (!states.isEmpty()) {
			report.topic("Doing");
			states.forEach((state, count) -> report.add(count + " " + state.id()));
		}

		report.topic("Server").add(String.format(Locale.ROOT, "%.1f ms per tick", this.server.getAverageTickTimeNanos() / 1.0E6));
		report.topic("AI")
			.add(String.format(Locale.ROOT, "%.2f ms per tick", Arrays.stream(this.nanos).average().orElse(0.0) / 1.0E6))
			.add(String.format(Locale.ROOT, "%.2f ms at worst", Arrays.stream(this.nanos).max().orElse(0L) / 1.0E6));
		report.topic("Finding routes")
			.add(String.format(Locale.ROOT, "%.0f positions per tick", Arrays.stream(this.nodes).average().orElse(0.0)))
			.add(Arrays.stream(this.nodes).max().orElse(0) + " at most")
			.add("limit", this.settings().pathNodesPerTick);
		return report.text();
	}

	private void tickBots() {
		this.bots.removeIf(bot -> {
			boolean gone = !bot.body().isSpawned();
			if (gone) {
				this.byId.remove(bot.body().uuid(), bot);
			}

			return gone;
		});
		if (this.bots.isEmpty()) {
			return;
		}

		this.players.clear();
		this.terrains.values().forEach(Terrain::startTick);
		this.fireproofTerrains.values().forEach(Terrain::startTick);
		// Start with a different bot each tick, so that it isn't always the same ones that run out of pathfinding time
		int count = this.bots.size();
		int first = this.server.getTickCount() % count;
		boolean log = this.settings().logBotStates;
		for (int i = 0; i < count; i++) {
			ApexBot bot = this.bots.get((first + i) % count);
			BotState before = log ? bot.state() : null;
			try {
				bot.tick();
				if (log && bot.state() != before) {
					LOGGER.info("Bot {}: {} -> {}, health {}, {} targets", bot.name(), before.id(), bot.state().id(), bot.health(), bot.targets().size());
				}
			} catch (RuntimeException e) {
				LOGGER.error("The AI of bot {} failed, so it stops everything", bot.name(), e);
				bot.stopFighting();
				bot.orders().clear();
			}
		}
	}

	long now() {
		return this.server.getTickCount();
	}

	TargetLists targetLists() {
		return this.targetLists;
	}

	/** Only while bots are being ticked: they do not move then. */
	NearestPlayers players(final ServerLevel level) {
		return this.players.computeIfAbsent(level, key -> new NearestPlayers(key.players()));
	}

	PathFinder pathFinder() {
		return this.pathFinder;
	}

	/** @return false if a bot has clicked on this door just now */
	boolean mayOpen(final BlockPos door) {
		this.doorClicks.values().removeIf(clickedAt -> this.now() - clickedAt > DOOR_TICKS);
		return this.doorClicks.putIfAbsent(door.immutable(), this.now()) == null;
	}

	/** @param ignoreFire for bots that do not mind walking through it */
	Terrain terrain(final ServerLevel level, final boolean ignoreFire) {
		return (ignoreFire ? this.fireproofTerrains : this.terrains).computeIfAbsent(level, key -> new Terrain(key, ignoreFire));
	}

	/** Call when datapacks were reloaded. */
	public void onDataReloaded() {
		this.terrains.values().forEach(Terrain::forgetBlockTypes);
		this.fireproofTerrains.values().forEach(Terrain::forgetBlockTypes);
		this.craftingBook.forget();
	}

	// ---- Who fights whom ----

	/** Revenge: whoever hurts a bot is hunted by it, and whoever hurts a member of a team by all bots in that team. */
	public void onDamage(final LivingEntity victim, final DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer attacker) || !(victim instanceof ServerPlayer) || attacker == victim || BotTeams.areAllies(victim, attacker)) {
			return;
		}

		ApexBot victimBot = this.byId.get(victim.getUUID());
		if (victimBot != null && victimBot.hasBrain() && !victimBot.rule(Gamerule.REVENGE)) {
			return;
		}

		Team team = BotTeams.of(victim);
		if (team == null) {
			if (victimBot != null) {
				this.targetLists.add(attacker.getUUID(), List.of(victimBot), bot -> true);
			}

			return;
		}

		this.targetLists.hunt(team, attacker.getUUID(), this.bots, this.now());
	}

	/** The dead are left alone. A player keeps their UUID, so bots would otherwise go on once they respawn. */
	public void onDeath(final LivingEntity dead) {
		this.targetLists.remove(dead.getUUID(), this.bots);
	}
}
