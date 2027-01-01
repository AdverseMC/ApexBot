package dev.apexbot.spawn;

import com.mojang.authlib.properties.Property;
import dev.apexbot.ai.BotManager;
import dev.apexbot.api.BotBodies;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.network.SkinLookup.Account;
import dev.apexbot.network.SkinLookup.Answer;
import dev.apexbot.network.SkinLookup.Lookup;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Spawns crowds of bots that go by the names and skins of random Minecraft accounts, a few per tick, so that the server
 * keeps running. They come in as soon as it is known that their accounts exist, and put on their skins as those arrive.
 * Mojang gives out about 200 skins per minute. Whoever is left over when that is used up has to wait longer.
 */
public final class MassSpawner {
	/** At once. */
	public static final int MAX_COUNT = 1000;
	/** How many names are looked up at the same time. */
	private static final int LOOKUPS = 200;
	/** After this many lookups without an answer, the others will not get one either. */
	private static final int GIVE_UP_AFTER = 10;
	private static final long NANOS_PER_TICK = 30_000_000L;
	/** Slower than Mojang allows, so that other commands get answers too. */
	private static final int LATE_SKIN_TICKS = 10;
	/** Higher, because SkinLookup does not ask again for a while after it got no answer. */
	private static final int GIVE_UP_LATE_AFTER = 400;

	private final MinecraftServer server;
	private final BotBodies bodies;
	private final BotManager manager;
	private final RandomSource random = RandomSource.create();
	private final List<Crowd> crowds = new ArrayList<>();
	private final BiConsumer<BotBody, Property> changeSkin;
	private Queue<LateSkin> lateSkins = new ArrayDeque<>();
	private int lateFailures;

	/**
	 * Where names and skins come from.
	 *
	 * @param lookup asks for several names together
	 * @param known those from earlier
	 */
	public record Accounts(Function<List<String>, List<Lookup>> lookup, KnownAccounts known) {
	}

	private record LateSkin(String bot, Accounts accounts) {
	}

	/** Bots that have been sent for. */
	public interface Arrival {
		/** Whether some of them are not here yet. */
		boolean isComing();

		/** Those who are here already stay. */
		void cancel();
	}

	/** @param skin still on its way, or null if there is nothing to wait for */
	private record Candidate(Account account, @Nullable CompletableFuture<Answer> skin) {
	}

	/**
	 * @param plain how many of them have a default skin because Mojang did not answer
	 * @param more whether those will get their own later
	 */
	public record Result(int spawned, int plain, boolean more) {
	}

	/** @param changeSkin for skins that arrive after the bot */
	public MassSpawner(final MinecraftServer server, final BotBodies bodies, final BotManager manager, final BiConsumer<BotBody, Property> changeSkin) {
		this.changeSkin = changeSkin;
		this.server = server;
		this.bodies = bodies;
		this.manager = manager;
	}

	/**
	 * @param middle of the square they stand in
	 * @param accounts null to use random names with default skins
	 * @param onSpawn called for each bot
	 * @param onDone called when all are there and it is known who has to wait for a skin. Not if they are {@linkplain Arrival#cancel cancelled}
	 */
	public Arrival spawn(
		final int count, final ServerLevel level, final Vec3 middle, final float yaw, final @Nullable Accounts accounts, final Consumer<BotBody> onSpawn,
		final Consumer<Result> onDone
	) {
		return this.spawn(null, count, level, middle, yaw, accounts, onSpawn, onDone);
	}

	/** @param purpose what they come for, such as a team, so that {@link #sendFewer} finds them */
	public Arrival spawn(
		final @Nullable Object purpose, final int count, final ServerLevel level, final Vec3 middle, final float yaw, final @Nullable Accounts accounts,
		final Consumer<BotBody> onSpawn, final Consumer<Result> onDone
	) {
		Crowd crowd = new Crowd(purpose, count, new SpawnGrid(level, middle, count), level, yaw, accounts, onSpawn, onDone);
		this.crowds.add(crowd);
		return crowd;
	}

	/**
	 * Some of those who are still on their way do not come, the last ones first.
	 *
	 * @param isMeant gets the purpose they were sent for
	 * @return how many
	 */
	public int sendFewer(final Predicate<Object> isMeant, final int most) {
		int fewer = 0;
		for (Crowd crowd : this.crowds.reversed()) {
			if (crowd.purpose != null && isMeant.test(crowd.purpose)) {
				int now = Math.min(most - fewer, Math.max(0, crowd.count - crowd.spawned));
				crowd.count -= now;
				fewer += now;
			}
		}

		return fewer;
	}

	public void tick() {
		if (!this.lateSkins.isEmpty() && this.server.getTickCount() % LATE_SKIN_TICKS == 0) {
			this.lookUpLateSkin(this.lateSkins.remove(), this.lateSkins);
		}

		if (this.crowds.isEmpty()) {
			return;
		}

		long end = System.nanoTime() + NANOS_PER_TICK;
		List<Crowd> done = new ArrayList<>();
		for (Crowd crowd : List.copyOf(this.crowds)) {
			crowd.tick(end);
			if (crowd.isDone()) {
				done.add(crowd);
			}
		}

		this.crowds.removeAll(done);
		for (Crowd crowd : done) {
			// Without any answer at all there is no connection to Mojang
			boolean more = crowd.anyFound && !crowd.plain.isEmpty();
			if (more) {
				this.lateFailures = 0;
				crowd.plain.forEach(name -> this.lateSkins.add(new LateSkin(name, crowd.accounts)));
			}

			if (crowd.accounts != null) {
				crowd.accounts.known.save();
			}

			crowd.onDone.accept(new Result(crowd.spawned, crowd.plain.size(), more));
		}
	}

	/** @param queue where it goes for another try. A cancelled one is no longer looked at */
	private void lookUpLateSkin(final LateSkin late, final Queue<LateSkin> queue) {
		if (this.bodies.get(late.bot) == null) {
			return;
		}

		late.accounts.lookup.apply(List.of(late.bot)).getFirst().account().thenAcceptAsync(answer -> {
			if (answer.account() != null) {
				this.lateFailures = 0;
				this.putOn(late.bot, answer.account(), late.accounts.known);
				if (queue.isEmpty()) {
					late.accounts.known.save();
				}
			} else if (answer.exists()) {
				queue.add(late);
				if (++this.lateFailures >= GIVE_UP_LATE_AFTER) {
					queue.clear();
				}
			}
		}, this.server);
	}

	private void putOn(final String name, final Account account, final KnownAccounts known) {
		known.add(account);
		BotBody bot = this.bodies.get(name);
		if (bot != null) {
			account.skin().ifPresent(skin -> this.changeSkin.accept(bot, skin));
		}
	}

	/** Whether somebody typed a number of bots that is allowed. */
	public static boolean isValidCount(final String typed) {
		return typed.matches("[1-9][0-9]{0,3}") && Integer.parseInt(typed) <= MAX_COUNT;
	}

	/** Those who are here already stay. */
	public void cancelAll() {
		this.crowds.clear();
		this.lateSkins = new ArrayDeque<>();
	}

	/** Not taken by anyone who is here, or whom the bots know. */
	private boolean isFree(final String name) {
		return this.server.getPlayerList().getPlayerByName(name) == null && !this.manager.hasSettings(name)
			&& this.server.getScoreboard().getPlayersTeam(name) == null;
	}

	private final class Crowd implements Arrival {
		private final @Nullable Object purpose;
		private int count;
		private final SpawnGrid places;
		private final ServerLevel level;
		private final float yaw;
		private final @Nullable Accounts accounts;
		private final Consumer<BotBody> onSpawn;
		private final Consumer<Result> onDone;
		private final Set<String> tried = new HashSet<>();
		private final Queue<Candidate> ready = new ArrayDeque<>();
		private int lookingUp;
		private int failures;
		private int spawned;
		/** How many of the spawned will soon know whether they get their skin. */
		private int waitingForSkin;
		private boolean anyFound;
		/** Bots whose skins Mojang did not tell. */
		private final List<String> plain = new ArrayList<>();

		private Crowd(
			final @Nullable Object purpose, final int count, final SpawnGrid places, final ServerLevel level, final float yaw, final @Nullable Accounts accounts, final Consumer<BotBody> onSpawn,
			final Consumer<Result> onDone
		) {
			this.purpose = purpose;
			this.count = count;
			this.places = places;
			this.level = level;
			this.yaw = yaw;
			this.accounts = accounts;
			this.onSpawn = onSpawn;
			this.onDone = onDone;
			if (accounts != null) {
				for (Account account : accounts.known.pick(count, MassSpawner.this::isFree)) {
					this.tried.add(account.name().toLowerCase(Locale.ROOT));
					this.ready.add(new Candidate(account, null));
				}
			}
		}

		@Override
		public boolean isComing() {
			return this.spawned < this.count && MassSpawner.this.crowds.contains(this);
		}

		@Override
		public void cancel() {
			MassSpawner.this.crowds.remove(this);
		}

		private boolean isDone() {
			return this.spawned >= this.count && this.waitingForSkin == 0;
		}

		private void tick(final long end) {
			this.findNames();
			do {
				if (this.spawned >= this.count) {
					// Some of them are no longer wanted
					return;
				}

				Candidate candidate = this.ready.poll();
				if (candidate == null) {
					return;
				}

				this.spawn(candidate);
			} while (System.nanoTime() < end);
		}

		private void findNames() {
			List<String> names = new ArrayList<>();
			for (int i = this.spawned + this.ready.size() + this.lookingUp; i < this.count && this.lookingUp + names.size() < LOOKUPS; i++) {
				names.add(this.newName());
			}

			if (names.isEmpty()) {
				return;
			}

			if (this.accounts == null || this.failures >= GIVE_UP_AFTER) {
				names.forEach(name -> this.ready.add(new Candidate(new Account(name, Optional.empty()), null)));
				return;
			}

			this.lookingUp += names.size();
			List<Lookup> lookups = this.accounts.lookup.apply(names);
			for (int i = 0; i < names.size(); i++) {
				String name = names.get(i);
				Lookup lookup = lookups.get(i);
				lookup.name().thenAcceptAsync(answer -> this.answered(name, answer, lookup.account()), MassSpawner.this.server);
			}
		}

		private String newName() {
			while (true) {
				String name = RandomNames.next(MassSpawner.this.random);
				if (this.tried.add(name.toLowerCase(Locale.ROOT)) && MassSpawner.this.isFree(name)) {
					return name;
				}
			}
		}

		/** If there is no such account, the next tick tries another name. */
		private void answered(final String name, final Answer answer, final CompletableFuture<Answer> skin) {
			this.lookingUp--;
			if (answer.account() != null) {
				this.failures = 0;
				this.anyFound = true;
				this.ready.add(new Candidate(answer.account(), skin));
			} else if (answer.exists()) {
				this.failures++;
				this.ready.add(new Candidate(new Account(name, Optional.empty()), null));
			}
		}

		private void spawn(final Candidate candidate) {
			String name = candidate.account.name();
			// Someone of that name may have joined since. The next tick tries another one
			if (!MassSpawner.this.isFree(name)) {
				return;
			}

			Answer answer = candidate.skin == null ? null : candidate.skin.getNow(null);
			Account account = answer == null || answer.account() == null ? candidate.account : answer.account();
			BotBody body;
			try {
				body = MassSpawner.this.bodies.spawn(BotSpawnRequest.of(name, this.level, this.places.next(), this.yaw, 0.0F).withSkin(account.skin()));
			} catch (BotSpawnException e) {
				return;
			}

			this.spawned++;
			if (this.accounts != null) {
				if (candidate.skin != null && answer == null) {
					this.waitingForSkin++;
					candidate.skin.thenAcceptAsync(late -> this.skinAnswered(name, late), MassSpawner.this.server);
				} else if (answer != null && answer.account() != null) {
					this.accounts.known.add(account);
				} else if (account.skin().isEmpty()) {
					this.plain.add(name);
				}
			}

			MassSpawner.this.manager.of(body);
			MassSpawner.this.manager.setTemporary(body.name());
			this.onSpawn.accept(body);
		}

		private void skinAnswered(final String name, final Answer answer) {
			this.waitingForSkin--;
			if (answer.account() != null) {
				MassSpawner.this.putOn(name, answer.account(), this.accounts.known);
			} else {
				this.plain.add(name);
			}
		}
	}
}
