package dev.apexbot;

import dev.apexbot.ai.BotManager;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.nav.JumpTable;
import dev.apexbot.api.BotBackend;
import dev.apexbot.api.BotBodies;
import dev.apexbot.api.BotBody;
import dev.apexbot.build.BuildSites;
import dev.apexbot.build.Builds;
import dev.apexbot.build.Outlines;
import dev.apexbot.build.Placements;
import dev.apexbot.build.Selections;
import dev.apexbot.command.RecordCommand;
import dev.apexbot.config.ApprenticeRules;
import dev.apexbot.config.Config;
import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Gamerules;
import dev.apexbot.config.JunkRules;
import dev.apexbot.entity.FakePlayerManager;
import dev.apexbot.health.HealthDisplay;
import dev.apexbot.kit.Kits;
import dev.apexbot.network.BuildPackets;
import dev.apexbot.network.SkinLookup;
import dev.apexbot.nick.Nicknames;
import dev.apexbot.practice.PracticeSetups;
import dev.apexbot.spawn.KnownAccounts;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.spawn.PracticeBots;
import dev.apexbot.teach.Recorders;
import dev.apexbot.teach.Recordings;
import dev.apexbot.team.BotTeams;
import dev.apexbot.team.TeamFile;
import dev.apexbot.world.WorldFiles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Everything the mod keeps for one running server. This is where the parts are put together. */
public final class ApexBots {
	/** Everything that is for all worlds. */
	static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("apexbot");
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final String TEAMS = "teams.json";
	private static final String BOTS = "bots.json";
	private static final String APPRENTICE = "apprentice.json";
	private static final String PRACTICE = "practice.json";
	private static final String JUNK = "junk.json";
	/** Null without a server, and while the mod is turned off. */
	private static @Nullable ApexBots current;

	private final MinecraftServer server;
	private final Config config;
	private final SkinLookup skins;
	private final Nicknames nicknames;
	private final HealthDisplay healthDisplay;
	private final BotBackend bodies;
	private final Recordings moves;
	private final Builds builds;
	private final Selections selections = new Selections(FOLDER.resolve("build_tool.json"));
	private final ApprenticeRules apprentice = new ApprenticeRules(FOLDER.resolve(APPRENTICE));
	private final JunkRules junkRules = new JunkRules(FOLDER.resolve(JUNK));
	private final Path worldFolder;
	private final WorldFiles worldFiles;
	private final Placements placements = new Placements(player -> ServerPlayNetworking.send(player, new BuildPackets.Placing("")));
	private final Outlines outlines = new Outlines(
		player -> ServerPlayNetworking.canSend(player, BuildPackets.Boxes.TYPE), (player, boxes) -> ServerPlayNetworking.send(player, new BuildPackets.Boxes(boxes))
	);
	private final BuildSites buildSites;
	private final Recorders recorders;
	private final BotManager manager;
	private final MassSpawner massSpawner;
	private final PracticeSetups practices;
	private final PracticeBots practiceBots;
	private final KnownAccounts knownAccounts;
	private final BotTeams teams;
	private final Kits kits;
	private final TeamFile teamFile;
	private final BotFile botFile;
	private boolean changed;
	private boolean loaded;
	private int saveIn;

	private ApexBots(final MinecraftServer server) {
		// Config and kits are for all worlds, but a world can have its own. Teams and bots always belong to one.
		Path configFolder = FOLDER;
		Path worldFolder = worldFolder(server);
		this.server = server;
		this.worldFolder = worldFolder;
		this.worldFiles = new WorldFiles(configFolder, worldFolder);
		this.config = new Config(configFolder);
		this.skins = new SkinLookup(server.services());
		this.nicknames = new Nicknames(server);
		this.healthDisplay = new HealthDisplay(server);
		this.bodies = new FakePlayerManager(server, this.skins, () -> this.config.server().lookUpSkins, () -> this.config.server().hideCrowdsOnLocatorBar);
		this.moves = new Recordings(configFolder.resolve("moves"), worldFolder.resolve("moves"), server.registryAccess());
		this.builds = new Builds(configFolder.resolve("builds"), worldFolder.resolve("builds"), server.registryAccess());
		this.recorders = new Recorders((recorder, recording) -> RecordCommand.saveAndTell(this, recorder, recording));
		Gamerules rules = new Gamerules(null, this::markChanged);
		this.teams = new BotTeams(server, rules, this::markChanged);
		this.manager = new BotManager(server, this.bodies, this.config, this.junkRules, this.moves, rules, this.teams::rulesFor, this::markChanged);
		this.buildSites = new BuildSites(() -> this.manager.all().stream().map(bot -> bot.orders().site()).filter(Objects::nonNull));
		this.massSpawner = new MassSpawner(server, this.bodies, this.manager, (bot, skin) -> {
			this.nicknames.setOwnSkin(bot.player(), skin);
			this.markChanged();
		});
		this.practices = new PracticeSetups(configFolder.resolve(PRACTICE), server.registryAccess());
		this.practiceBots = new PracticeBots(this.bodies, this.manager, this.practices);
		this.knownAccounts = new KnownAccounts(configFolder.resolve("known_accounts.json"));
		this.kits = new Kits(configFolder.resolve("kits.json"), worldFolder.resolve("kits.json"), server.registryAccess());
		this.teamFile = new TeamFile(this.teams, worldFolder.resolve(TEAMS), this.nicknames::realNames);
		this.botFile = new BotFile(server, this.bodies, this.manager, this.nicknames, this.healthDisplay, worldFolder.resolve(BOTS));
		this.chooseSettings();
	}

	private static Path worldFolder(final MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("apexbot");
	}

	/** Those of the world if it has any. Settings cannot be mixed like kits, because bots can only be one way. */
	private void chooseSettings() {
		boolean isOfWorld = WorldFiles.hasSettings(this.worldFolder);
		Path folder = isOfWorld ? this.worldFolder : FOLDER;
		this.config.useWorld(isOfWorld ? this.worldFolder : null);
		this.practices.open(folder.resolve(PRACTICE));
		this.apprentice.open(folder.resolve(APPRENTICE));
		this.junkRules.open(folder.resolve(JUNK));
		this.useConfig();
	}

	/** Call this after files were copied into the world or deleted there. Kits, moves and builds notice it themselves. */
	public void worldFilesChanged() {
		this.chooseSettings();
	}

	/** For the file that is in use in a world on this computer, whether the mod is turned on or not. */
	public static ConfigEditor editor(final MinecraftServer server) {
		Path world = worldFolder(server);
		return new ConfigEditor(FOLDER, WorldFiles.hasSettings(world) ? world : null);
	}

	/** Does nothing if the mod is turned off. */
	static void start(final MinecraftServer server) {
		if (Config.isEnabled(FOLDER)) {
			current = new ApexBots(server);
		} else {
			// The world may have been saved with it
			new HealthDisplay(server).hide();
		}
	}

	/**
	 * Turns the mod on or off if that has changed in the config. Only while the server reloads its data, because that is when it also makes
	 * its commands anew, with or without those of the mod.
	 */
	static void turnOnOrOff(final MinecraftServer server) {
		boolean enabled = Config.isEnabled(FOLDER);
		if (enabled && current == null) {
			start(server);
			current.started();
		} else if (!enabled && current != null) {
			ApexBots mod = current;
			// As when the world closes, so that everyone is back when it is turned on again
			mod.stopping();
			List.copyOf(server.getPlayerList().getPlayers()).forEach(mod.nicknames::remove);
			mod.healthDisplay.hide();
			stopped();
		} else {
			return;
		}

		// Reloading alone does not tell players which commands there are now
		server.getPlayerList().getPlayers().forEach(server.getCommands()::sendCommands);
	}

	/** Call after the file has changed. */
	public static void configSaved(final MinecraftServer server) {
		if (current != null) {
			current.reloadConfig();
		} else if (Config.isEnabled(FOLDER)) {
			reloadData(server);
		}
	}

	private static void reloadData(final MinecraftServer server) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "reload");
	}

	/** The worlds are ready: bring everyone back. */
	void started() {
		JumpTable.prepare();
		this.teamFile.load();
		this.botFile.load();
		this.practiceBots.takeOver();
		this.healthDisplay.start();
		this.useFriendlyFireRule();
		this.loaded = true;
		this.changed = false;
	}

	/** Something about the bots has changed that should be saved soon. */
	public void markChanged() {
		this.changed = true;
		this.useFriendlyFireRule();
	}

	/** It is a gamerule like the others, but the teams carry it out. Does nothing if it is the same as before. */
	private void useFriendlyFireRule() {
		this.teams.setDefaultFriendlyFire(Boolean.TRUE.equals(this.manager.globalRules().get(Gamerule.FRIENDLY_FIRE)));
	}

	void tick() {
		// First, so that it sees the tick as it was
		this.recorders.tick();
		this.manager.tick();
		this.bodies.tick();
		this.massSpawner.tick();
		this.practiceBots.tick();
		this.selections.tick(this.outlines);
		this.placements.tick(this.server.getTickCount(), this.outlines);
		this.outlines.tick(this.server.getTickCount(), this.server.getPlayerList());
		this.buildSites.tick(this.server.getTickCount());
		this.builds.tick(this.server);
		// Bots can die by the dozen, and one save is enough for all of them
		if (--this.saveIn <= 0) {
			this.saveIn = this.config.server().saveInterval;
			this.teamFile.saveIfChanged();
			if (this.changed) {
				this.save();
			}
		}
	}

	/** @param atOnce because somebody has typed {@code /save-all}. Otherwise it is an autosave, and should not stop the game */
	void worldSaved(final boolean atOnce) {
		// Together, so that positions fit to what else is saved about the same bots
		this.save();
		this.bodies.saveAll(atOnce);
	}

	/**
	 * Takes all bots and teams out of this world and forgets what was set for them, as if the mod had never been used in it.
	 *
	 * @param backup where to keep the files
	 * @return false if the files could not be copied there. Then nothing happens
	 */
	public boolean startOver(final Path backup) {
		this.save();
		try {
			for (String file : List.of(TEAMS, BOTS)) {
				if (Files.exists(this.worldFolder.resolve(file))) {
					Files.createDirectories(backup);
					Files.copy(this.worldFolder.resolve(file), backup.resolve(file));
				}
			}
		} catch (IOException e) {
			LOGGER.error("Could not copy the bots and teams of this world", e);
			return false;
		}

		this.recorders.endAll();
		this.massSpawner.cancelAll();
		this.practiceBots.removeAll();
		for (BotBody bot : List.copyOf(this.bodies.all())) {
			bot.forgetWhenGone();
			bot.despawn(Component.literal("Deleted from this world"));
		}

		List.copyOf(this.teams.all()).forEach(this.teams::delete);
		this.manager.startOver();
		this.healthDisplay.set(true);
		this.botFile.startOver();
		this.save();
		try {
			Files.deleteIfExists(this.worldFolder.resolve(TEAMS));
			Files.deleteIfExists(this.worldFolder.resolve(BOTS));
		} catch (IOException e) {
			// They say that there is nobody
			LOGGER.warn("Could not delete the files of the bots and teams", e);
		}

		return true;
	}

	void save() {
		// Not if starting failed halfway: that would replace the files with nothing
		if (this.loaded) {
			this.changed = false;
			this.teamFile.saveIfChanged();
			this.botFile.save();
		}
	}

	void playerLeft(final ServerPlayer player) {
		// First, so that the opponent they practised on is not saved with the world
		this.recorders.endAll(player);

		if (this.bodies.isTakenByClosingWorld(player)) {
			this.saveForGood();
		}

		this.selections.forget(player);
		this.placements.forget(player);
		this.nicknames.onPlayerLeft(player);
		this.bodies.onPlayerLeft(player);
		// Not when the world closes: then they come back
		if (this.loaded && player instanceof BotBody bot) {
			this.practiceBots.onPlayerLeft(player);
			this.manager.left(bot.name());
			if (this.manager.isTemporary(bot.name())) {
				bot.forgetWhenGone();
				this.manager.forgetSettings(bot.name());
				this.teams.all().forEach(team -> this.teams.remove(team, bot.name()));
			}
		}

		this.markChanged();
	}

	/** Must happen before vanilla disconnects everyone: a bot leaves instantly, and vanilla's loop would skip whoever is next. */
	void stopping() {
		this.recorders.endAll();
		this.saveForGood();
		this.bodies.despawnAll(Component.translatable("multiplayer.disconnect.server_shutdown"));
	}

	/** Saves while everyone is still there. After that nothing is saved any more, because the world only gets emptier. */
	private void saveForGood() {
		if (!this.loaded) {
			return;
		}

		// Armor taken off for repairs goes back on, and so on
		this.manager.all().forEach(ApexBot::stopFighting);
		this.save();
		this.loaded = false;
		this.bodies.keepScoresAndTeams();
	}

	/** @return what is wrong in the config, see {@link Config#reload()} */
	public List<String> reloadConfig() {
		List<String> problems = this.useConfig();
		if (!this.config.server().enabled) {
			reloadData(this.server);
		}

		return problems;
	}

	private List<String> useConfig() {
		List<String> problems = this.config.reload();
		this.junkRules.reload();
		this.manager.onConfigReloaded();
		return problems;
	}

	void dataReloaded() {
		this.useConfig();
		this.bodies.onDataReloaded();
		this.manager.onDataReloaded();
	}

	static void stopped() {
		if (current != null) {
			current.skins.close();
			current = null;
		}
	}

	/** Null if the mod is turned off. */
	public static @Nullable ApexBots ifRunning() {
		return current;
	}

	public static ApexBots of(final MinecraftServer server) {
		if (current == null) {
			throw new IllegalStateException("No server is running, or the mod is turned off");
		}

		return current;
	}

	public Config config() {
		return this.config;
	}

	/** What this world has of its own. */
	public WorldFiles worldFiles() {
		return this.worldFiles;
	}

	public BotBodies bodies() {
		return this.bodies;
	}

	public SkinLookup skins() {
		return this.skins;
	}

	public Nicknames nicknames() {
		return this.nicknames;
	}

	public HealthDisplay healthDisplay() {
		return this.healthDisplay;
	}

	public BotManager manager() {
		return this.manager;
	}

	/** What was recorded for fights. */
	public Recordings moves() {
		return this.moves;
	}

	/** What was saved for building. */
	public Builds builds() {
		return this.builds;
	}

	public Selections selections() {
		return this.selections;
	}

	public ApprenticeRules apprentice() {
		return this.apprentice;
	}

	public JunkRules junkRules() {
		return this.junkRules;
	}

	public Placements placements() {
		return this.placements;
	}

	public BuildSites buildSites() {
		return this.buildSites;
	}

	public Recorders recorders() {
		return this.recorders;
	}

	public MassSpawner massSpawner() {
		return this.massSpawner;
	}

	/** How the bots for practising are set up. */
	public PracticeSetups practices() {
		return this.practices;
	}

	public PracticeBots practiceBots() {
		return this.practiceBots;
	}

	public KnownAccounts knownAccounts() {
		return this.knownAccounts;
	}

	public BotTeams teams() {
		return this.teams;
	}

	public Kits kits() {
		return this.kits;
	}
}
