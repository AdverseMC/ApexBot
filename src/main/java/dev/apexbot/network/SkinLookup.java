package dev.apexbot.network;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.GameProfileRepository;
import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.services.ProfileNotFoundException;
import com.mojang.authlib.services.ProfileResult;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.Services;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the Minecraft account with a given name and its skin, using the same Mojang services as the server itself.
 *
 * <p>It asks them directly instead of through the server's name cache, because in offline mode that cache makes up
 * accounts. Names that are asked for together are sent together, and answers are remembered, so a crowd of bots does
 * not run into Mojang's request limit more than necessary.
 */
public final class SkinLookup {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final int NAMES_PER_REQUEST = 10;
	private static final int THREADS = 16;
	private static final long KEEP_FOUND = Duration.ofHours(1).toNanos();
	private static final long KEEP_MISSING = Duration.ofMinutes(2).toNanos();
	private static final long KEEP_NO_ANSWER = Duration.ofSeconds(5).toNanos();
	/** Mojang gives out about 200 skins per minute, but does not mind if most of them are asked for within a few seconds. */
	private static final long NANOS_PER_SKIN = Duration.ofMillis(20).toNanos();
	private static final int SKINS_AT_ONCE = THREADS;
	/** After this many refusals in a row, the limit is used up. Asking on would only make it last longer. */
	private static final int REFUSALS = 10;
	private static final long PAUSE = Duration.ofSeconds(10).toNanos();
	private static final String TEXTURES = "textures";

	/** @param name as its owner writes it, with the right upper and lower case */
	public record Account(String name, Optional<Property> skin) {
	}

	/**
	 * @param account null if there is none, or if that is not known
	 * @param exists false only if Mojang says that there is no such account
	 */
	public record Answer(@Nullable Account account, boolean exists) {
	}

	/**
	 * Names are answered much sooner than skins.
	 *
	 * @param name whether there is such an account. Without its skin
	 * @param account the same with the skin
	 */
	public record Lookup(CompletableFuture<Answer> name, CompletableFuture<Answer> account) {
	}

	/** Mojang's servers cannot be reached, or have had too many requests. */
	public static final Answer NO_ANSWER = new Answer(null, true);
	public static final Answer NO_ACCOUNT = new Answer(null, false);

	private final @Nullable GameProfileRepository names;
	private final @Nullable SessionService profiles;
	private final ExecutorService executor = createExecutor();
	private final Map<String, Request> requests = new HashMap<>();
	private final Queue<String> waiting = new ArrayDeque<>();
	private long nextSkin = System.nanoTime() - SKINS_AT_ONCE * NANOS_PER_SKIN;
	private int refusals;
	private long pausedSince = System.nanoTime() - PAUSE;

	private static final class Request {
		private final CompletableFuture<Answer> name = new CompletableFuture<>();
		private final CompletableFuture<Answer> answer = new CompletableFuture<>();
		private volatile long expires = Long.MAX_VALUE;

		private void complete(final Answer answer) {
			this.expires = System.nanoTime() + (answer.account != null ? KEEP_FOUND : answer.exists ? KEEP_NO_ANSWER : KEEP_MISSING);
			this.name.complete(answer);
			this.answer.complete(answer);
		}
	}

	/** The threads are only there while there is something to look up. */
	private static ExecutorService createExecutor() {
		ThreadPoolExecutor executor = new ThreadPoolExecutor(
			THREADS, THREADS, 10L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), Thread.ofPlatform().daemon().name("ApexBot skins ", 0).factory()
		);
		executor.allowCoreThreadTimeOut(true);
		return executor;
	}

	public SkinLookup(final Services services) {
		this.names = services.profileRepository();
		this.profiles = services.sessionService();
	}

	/** Never completes exceptionally. */
	public CompletableFuture<Answer> findAccount(final String name) {
		return this.lookUp(name).account;
	}

	/** Asks for all of them together, which takes far fewer requests. */
	public synchronized List<Lookup> lookUp(final List<String> names) {
		return names.stream().map(this::lookUp).toList();
	}

	private Lookup lookUp(final String name) {
		if (this.names == null || this.profiles == null) {
			CompletableFuture<Answer> nothing = CompletableFuture.completedFuture(NO_ANSWER);
			return new Lookup(nothing, nothing);
		}

		String key = name.toLowerCase(Locale.ROOT);
		synchronized (this) {
			Request known = this.requests.get(key);
			if (known != null && (known.expires == Long.MAX_VALUE || known.expires - System.nanoTime() > 0)) {
				return new Lookup(known.name.copy(), known.answer.copy());
			}

			Request request = new Request();
			this.requests.put(key, request);
			this.waiting.add(key);
			this.executor.execute(this::askForNames);
			return new Lookup(request.name.copy(), request.answer.copy());
		}
	}

	private void askForNames() {
		Map<String, Request> batch = new HashMap<>();
		synchronized (this) {
			while (batch.size() < NAMES_PER_REQUEST && !this.waiting.isEmpty()) {
				String key = this.waiting.remove();
				batch.put(key, this.requests.get(key));
			}
		}

		if (batch.isEmpty()) {
			return;
		}

		Map<UUID, Request> found = new HashMap<>();
		Set<Request> missing = new HashSet<>();
		try {
			this.names.findProfilesByNames(batch.keySet().toArray(String[]::new), new ProfileLookupCallback() {
				@Override
				public void onProfileLookupSucceeded(final String name, final UUID id) {
					Request request = batch.get(name.toLowerCase(Locale.ROOT));
					if (request != null) {
						found.put(id, request);
						request.name.complete(new Answer(new Account(name, Optional.empty()), true));
					}
				}

				@Override
				public void onProfileLookupFailed(final String name, final Exception reason) {
					LOGGER.debug("No account found with the name {}", name, reason);
					if (reason instanceof ProfileNotFoundException) {
						missing.add(batch.get(name.toLowerCase(Locale.ROOT)));
					}
				}
			});
		} catch (RuntimeException e) {
			LOGGER.warn("Could not look up accounts: {}", e.toString());
		}

		for (Request request : batch.values()) {
			if (!found.containsValue(request)) {
				request.complete(missing.contains(request) ? NO_ACCOUNT : NO_ANSWER);
			}
		}

		found.forEach((id, request) -> this.executor.execute(() -> request.complete(this.fetchAccount(id))));
	}

	private void waitForTurn() throws InterruptedException {
		long wait;
		synchronized (this) {
			long now = System.nanoTime();
			this.nextSkin = Math.max(this.nextSkin - now, -SKINS_AT_ONCE * NANOS_PER_SKIN) + now + NANOS_PER_SKIN;
			wait = this.nextSkin - now;
		}

		if (wait > 0) {
			TimeUnit.NANOSECONDS.sleep(wait);
		}
	}

	private synchronized boolean isPaused() {
		return System.nanoTime() - this.pausedSince < PAUSE;
	}

	private synchronized void countRefusals(final boolean refused) {
		this.refusals = refused ? this.refusals + 1 : 0;
		if (this.refusals >= REFUSALS) {
			this.refusals = 0;
			this.pausedSince = System.nanoTime();
		}
	}

	private Answer fetchAccount(final UUID id) {
		try {
			this.waitForTurn();
			if (this.isPaused()) {
				return NO_ANSWER;
			}

			// "true" asks for Mojang's signature, without which clients ignore the skin
			ProfileResult result = this.profiles.fetchProfile(id, true);
			this.countRefusals(result == null);
			if (result == null) {
				return NO_ANSWER;
			}

			GameProfile profile = result.profile();
			return new Answer(new Account(profile.name(), profile.properties().get(TEXTURES).stream().findFirst()), true);
		} catch (RuntimeException e) {
			LOGGER.warn("Could not fetch a skin: {}", e.toString());
			this.countRefusals(true);
			return NO_ANSWER;
		} catch (InterruptedException e) {
			// The server is stopping
			return NO_ANSWER;
		}
	}

	public void close() {
		this.executor.shutdownNow();
	}
}
