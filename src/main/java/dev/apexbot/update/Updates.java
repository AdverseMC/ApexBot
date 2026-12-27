package dev.apexbot.update;

import com.google.gson.JsonParser;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.SharedConstants;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds out whether there is a newer version of the mod. It asks the websites in the background, and never downloads the mod itself.
 * Only the websites' lists of versions are read, and nothing about the player is sent.
 */
public final class Updates {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final int MAX_BYTES = 2_000_000;
	private static final int MAX_CHANGELOG = 20_000;
	private static final int MAX_VERSION = 32;
	private static final long MILLIS_BEFORE_NEXT_TRY = 5 * 60 * 1000;

	/** What is known so far. */
	public sealed interface Result {
	}

	public record Looking() implements Result {
	}

	/** There is nothing newer for this Minecraft version. */
	public record Newest() implements Result {
	}

	public record Available(Release release) implements Result {
	}

	public record Failed(String problem) implements Result {
	}

	private final List<Site> sites;
	private final String installed;
	private final String minecraft;
	private final int secondsToWait;
	/** Changed by another thread. */
	private volatile Result result = new Looking();
	private boolean hasAsked;
	private long lastTry;

	Updates(final List<Site> sites, final String installed, final String minecraft, final int secondsToWait) {
		this.sites = sites;
		this.installed = installed;
		this.minecraft = minecraft;
		this.secondsToWait = secondsToWait;
	}

	/** For the version of the mod and of Minecraft that is running. */
	public static Updates create() {
		String version = FabricLoader.getInstance().getModContainer("apexbot").orElseThrow().getMetadata().getVersion().getFriendlyString();
		String minecraft = SharedConstants.getCurrentVersion().id();
		return new Updates(Site.all(minecraft), withoutMinecraft(version), minecraft, 15);
	}

	/** Such as 0.1.2. */
	public String installed() {
		return this.installed;
	}

	public List<Site> sites() {
		return this.sites;
	}

	public Result result() {
		return this.result;
	}

	/** Does nothing if it is known already, or has failed a moment ago. */
	public void look() {
		long now = System.currentTimeMillis();
		if (this.hasAsked && (!(this.result instanceof Failed) || now - this.lastTry < MILLIS_BEFORE_NEXT_TRY)) {
			return;
		}

		this.hasAsked = true;
		this.lastTry = now;
		this.result = new Looking();
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(this.secondsToWait)).followRedirects(HttpClient.Redirect.NORMAL).build();
		List<String> problems = new ArrayList<>();
		List<CompletableFuture<List<Release>>> answers = this.sites.stream().map(site -> this.ask(client, site).exceptionally(error -> {
			Throwable cause = error.getCause() == null ? error : error.getCause();
			LOGGER.info("Could not look for updates of ApexBot on {}: {}", site.name(), cause.toString());
			synchronized (problems) {
				problems.add(site.name() + " did not answer as expected.");
			}

			return List.of();
		})).toList();
		CompletableFuture.allOf(answers.toArray(CompletableFuture[]::new)).thenRun(() -> {
			Release newest = this.newest(answers.stream().flatMap(answer -> answer.join().stream()).toList());
			if (newest != null) {
				this.result = new Available(newest);
			} else if (problems.size() == this.sites.size()) {
				this.result = new Failed(String.join(" ", problems) + " Are you connected to the internet?");
			} else {
				this.result = new Newest();
			}

			client.shutdownNow();
		});
	}

	private CompletableFuture<List<Release>> ask(final HttpClient client, final Site site) {
		HttpRequest request = HttpRequest.newBuilder(site.api()).timeout(Duration.ofSeconds(this.secondsToWait)).header("User-Agent", "ApexBot/" + this.installed).build();
		return client.sendAsync(request, BodyHandlers.limiting(BodyHandlers.ofString(), MAX_BYTES))
			.orTimeout(this.secondsToWait, TimeUnit.SECONDS)
			.thenApply(answer -> site.reader().read(JsonParser.parseString(checked(answer)).getAsJsonArray(), this.minecraft, site.page()));
	}

	private static String checked(final HttpResponse<String> answer) {
		if (answer.statusCode() != 200) {
			throw new IllegalStateException("status " + answer.statusCode());
		}

		return answer.body();
	}

	/** The newest that is newer than the installed one, or null. Of the same version on two websites, the first. */
	private @Nullable Release newest(final List<Release> releases) {
		SemanticVersion newestVersion = parse(this.installed);
		Release newest = null;
		for (Release release : releases) {
			String number = withoutMinecraft(release.version());
			SemanticVersion version = parse(number);
			if (version != null && newestVersion != null && number.length() <= MAX_VERSION && version.compareTo((Version)newestVersion) > 0) {
				newestVersion = version;
				newest = new Release(number, clean(release.changelog()), release.page());
			}
		}

		return newest;
	}

	/** Null if it is no version. */
	private static @Nullable SemanticVersion parse(final String text) {
		try {
			return SemanticVersion.parse(text);
		} catch (VersionParsingException e) {
			return null;
		}
	}

	/** Such as 0.1.2 for 0.1.2+mc26.3. */
	private static String withoutMinecraft(final String version) {
		return version.replaceFirst("\\+.*", "");
	}

	/** Without Minecraft's own signs for colors, and not endless. */
	private static String clean(final String changelog) {
		return changelog.substring(0, Math.min(changelog.length(), MAX_CHANGELOG)).replace("\u00A7", "");
	}
}
