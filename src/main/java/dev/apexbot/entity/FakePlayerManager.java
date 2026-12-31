package dev.apexbot.entity;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;
import dev.apexbot.api.BotBackend;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.network.FakeConnection;
import dev.apexbot.network.SkinLookup;
import dev.apexbot.network.SkinLookup.Account;
import dev.apexbot.network.SkinLookup.Answer;
import dev.apexbot.network.SkinLookup.Lookup;
import dev.apexbot.team.BotTeams;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Spawns bots by logging them in through the vanilla player list, and forgets them when they leave. */
public final class FakePlayerManager implements BotBackend {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
	private static final int ALL_SKIN_LAYERS = 0x7F;
	/** A bot does not wait longer than this for its skin. */
	private static final int SKIN_TIMEOUT_SECONDS = 10;
	/** The lowest view distance vanilla accepts, and every skin layer visible. */
	private static final ClientInformation CLIENT_INFORMATION = new ClientInformation(
		"en_us", 2, ChatVisiblity.HIDDEN, false, ALL_SKIN_LAYERS, Player.DEFAULT_MAIN_HAND, false, true, ParticleStatus.MINIMAL
	);

	private final MinecraftServer server;
	private final Map<String, FakeServerPlayer> bots = new LinkedHashMap<>();
	private final SkinLookup skins;
	private final BooleanSupplier lookUpSkins;
	private final LocatorDots locatorDots;
	/** Names of bots that are still waiting for their skin. */
	private final Set<String> arriving = new HashSet<>();
	/** Made later, because there is no player list yet when the server starts. */
	private @Nullable BotSaves saves;
	private boolean stopping;
	/** All advancements, but nothing to do for them. Belongs to {@link #advancementsOf}. */
	private @Nullable ServerAdvancementManager advancements;
	private @Nullable ServerAdvancementManager advancementsOf;

	/**
	 * @param lookUpSkins whether bots may get the skin of the account with their name, and its upper and lower case
	 * @param hideCrowds whether large crowds stay off the locator bar
	 */
	public FakePlayerManager(final MinecraftServer server, final SkinLookup skins, final BooleanSupplier lookUpSkins, final BooleanSupplier hideCrowds) {
		this.server = server;
		this.lookUpSkins = lookUpSkins;
		this.locatorDots = new LocatorDots(hideCrowds);
		this.skins = skins;
	}

	@Override
	public CompletableFuture<BotBody> spawnWithSkin(final BotSpawnRequest request) {
		try {
			this.checkAvailable(request);
			if (!this.arriving.add(key(request.name()))) {
				throw new BotSpawnException(request.name() + " is already on its way");
			}
		} catch (BotSpawnException e) {
			return CompletableFuture.failedFuture(e);
		}

		CompletableFuture<Answer> none = CompletableFuture.completedFuture(SkinLookup.NO_ANSWER);
		Lookup lookup = this.lookUpSkins.getAsBoolean() ? this.skins.lookUp(List.of(request.name())).getFirst() : new Lookup(none, none);
		return lookup.account().completeOnTimeout(SkinLookup.NO_ANSWER, SKIN_TIMEOUT_SECONDS, TimeUnit.SECONDS).thenApplyAsync(answer -> {
			this.arriving.remove(key(request.name()));
			// Often known even if Mojang does not tell the skin
			Account account = answer.account() != null ? answer.account() : lookup.name().getNow(SkinLookup.NO_ANSWER).account();
			try {
				if (account == null) {
					return this.spawn(request);
				}

				BotBody bot = this.spawn(request.withName(account.name()).withSkin(account.skin()));
				this.keepTeam(request.name(), account.name());
				return bot;
			} catch (BotSpawnException e) {
				throw new CompletionException(e);
			}
		}, this.server);
	}

	/** So that a bot that was in a team as "dream" is still in it as "Dream". */
	private void keepTeam(final String before, final String name) {
		ServerScoreboard scoreboard = this.server.getScoreboard();
		PlayerTeam team = scoreboard.getPlayersTeam(before);
		if (!before.equals(name) && BotTeams.isBotTeam(team)) {
			scoreboard.removePlayerFromTeam(before, team);
			scoreboard.addPlayerToTeam(name, team);
		}
	}

	private void checkAvailable(final BotSpawnRequest request) throws BotSpawnException {
		if (this.stopping) {
			// It was still waiting for its skin
			throw new BotSpawnException("ApexBot was turned off before " + request.name() + " arrived");
		}

		PlayerList playerList = this.server.getPlayerList();
		String name = request.name();
		if (!VALID_NAME.matcher(name).matches()) {
			throw new BotSpawnException("Names must be 1-16 letters, digits or underscores: " + name);
		}

		if (playerList.getPlayerByName(name) != null || playerList.getPlayer(request.uuid()) != null) {
			throw new BotSpawnException("A player named " + name + " is already online");
		}
	}

	@Override
	public BotBody spawn(final BotSpawnRequest request) throws BotSpawnException {
		return this.logIn(request, false);
	}

	@Override
	public BotBody restore(final BotSpawnRequest request) throws BotSpawnException {
		return this.logIn(request, true);
	}

	private BotBody logIn(final BotSpawnRequest request, final boolean restore) throws BotSpawnException {
		this.checkAvailable(request);
		PlayerList playerList = this.server.getPlayerList();
		String name = request.name();
		PropertyMap properties = request.skin().map(skin -> new PropertyMap(ImmutableMultimap.of(skin.name(), skin))).orElse(PropertyMap.EMPTY);
		GameProfile profile = new GameProfile(request.uuid(), name, properties);
		this.prepareAdvancements(request.uuid());
		FakeServerPlayer bot = new FakeServerPlayer(this.server, request.level(), profile, CLIENT_INFORMATION, this.locatorDots);
		boolean restored = restore && this.loadData(bot);
		bot.absSnapTo(request.position().x, request.position().y, request.position().z, request.yaw(), request.pitch());
		bot.setYHeadRot(request.yaw());

		FakeConnection connection = new FakeConnection(bot);
		bot.setFakeConnection(connection);
		playerList.placeNewPlayer(connection, bot, CommonListenerCookie.createInitial(profile, false));
		bot.stopChunkSending();
		this.server.getConnection().getConnections().add(connection);
		this.bots.put(key(name), bot);

		if (!restored) {
			bot.setGameMode(request.gameType());
		}

		// Without this, players cannot be hurt for the first 60 ticks
		bot.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		return bot;
	}

	@Override
	public void saveAll(final boolean atOnce) {
		if (this.saves == null) {
			this.saves = new BotSaves(this.server.getPlayerList());
		}

		this.saves.save(this.bots.values(), atOnce);
	}

	@Override
	public void tick() {
		this.locatorDots.tick(this.bots.values());
		if (this.saves != null) {
			this.saves.tick();
		}
	}

	/**
	 * Bots do not work towards advancements, see {@link #onDataReloaded}. Vanilla prepares all of them for every player who logs in,
	 * which would be most of the work of spawning a bot, and uses this instead if it is there already.
	 */
	private void prepareAdvancements(final UUID id) {
		if (this.advancements == null || this.advancementsOf != this.server.getAdvancements()) {
			this.advancementsOf = this.server.getAdvancements();
			this.advancements = new ServerAdvancementManager(this.server.reloadableRegistries().lookup()) {
				@Override
				public Collection<AdvancementHolder> getAllAdvancements() {
					return List.of();
				}
			};
		}

		PlayerList playerList = this.server.getPlayerList();
		Path file = this.server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(id + ".json");
		playerList.advancements.put(id, new PlayerAdvancements(this.server.getFixerUpper(), playerList, this.advancements, file, null) {
			/** There is nothing in it. */
			@Override
			public void save() {
			}
		});
	}

	/** Vanilla saves bots along with all other players, but only reads that when a real one logs in. */
	private boolean loadData(final FakeServerPlayer bot) {
		try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(bot.problemPath(), LOGGER)) {
			Optional<CompoundTag> data = this.server.getPlayerList().loadPlayerData(bot.nameAndId());
			// Without health it died, and somebody of that name was spawned again afterwards
			if (data.isEmpty() || data.get().getFloatOr("Health", 0.0F) <= 0.0F) {
				return false;
			}

			bot.load(TagValueInput.create(problems, this.server.registryAccess(), data.get()));
			return true;
		}
	}

	@Override
	public @Nullable BotBody get(final String name) {
		return this.bots.get(key(name));
	}

	@Override
	public Collection<BotBody> all() {
		return List.copyOf(this.bots.values());
	}

	@Override
	public int despawnAll(final Component reason) {
		Collection<BotBody> all = this.all();
		all.forEach(bot -> bot.despawn(reason));
		return all.size();
	}

	@Override
	public void onPlayerLeft(final Player player) {
		if (player instanceof FakeServerPlayer bot && this.bots.remove(key(bot.name()), bot)) {
			if (this.stopping) {
				// Everyone comes back, with their scores and teams
				return;
			}

			ServerScoreboard scoreboard = this.server.getScoreboard();
			scoreboard.resetAllPlayerScores(bot);
			// Bots die all the time, so the teams made for them keep their members
			if (!BotTeams.isBotTeam(bot.getTeam())) {
				scoreboard.removePlayerFromTeam(bot.getScoreboardName());
			}
		}
	}

	/**
	 * A reload makes every player work towards advancements again. Bots do not: checking more than a thousand advancements
	 * and recipes on every change to an inventory costs more than the whole AI.
	 */
	@Override
	public void onDataReloaded() {
		this.bots.values().forEach(bot -> bot.getAdvancements().clearTriggers());
	}

	@Override
	public boolean isTakenByClosingWorld(final Player player) {
		return player instanceof FakeServerPlayer bot && bot.isSpawned();
	}

	@Override
	public void keepScoresAndTeams() {
		this.stopping = true;
	}

	private static String key(final String name) {
		return name.toLowerCase(Locale.ROOT);
	}
}
