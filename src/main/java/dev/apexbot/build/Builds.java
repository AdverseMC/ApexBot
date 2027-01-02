package dev.apexbot.build;

import com.google.gson.JsonObject;
import dev.apexbot.config.IconFolder;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.SequencedSet;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** The builds people have saved. */
public final class Builds extends IconFolder<Build> {
	private final BuildFormat format;
	private final BuildList list;
	/** The names of those that somebody wants to see in the list, but that have to be read first. */
	private final SequencedSet<String> unread = new LinkedHashSet<>();
	private final Map<String, Small> small = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	/** The names of those that still have to be made small. */
	private final SequencedSet<String> big = new LinkedHashSet<>();
	/** One at a time, because big ones take a lot of memory. */
	private CompletableFuture<Void> making = CompletableFuture.completedFuture(null);

	/**
	 * A build as an icon.
	 *
	 * @param stamp of the file it was made from
	 * @param number no other one has the same
	 * @param build null if it could not be made
	 */
	public record Small(String stamp, int number, @Nullable Build build) {
		private static final AtomicInteger LAST_NUMBER = new AtomicInteger();
	}

	/**
	 * What the menu shows of a build.
	 *
	 * @param size in words, such as "21 x 15 x 21"
	 * @param icon the id of the most common block, as an item
	 * @param problem why the build cannot be used, or null. Then nothing else is known
	 */
	public record Summary(String size, int blocks, String icon, @Nullable String problem) {
		static Summary of(final Build build) {
			return new Summary(Selections.describe(build.size()), build.blocks().size(), build.mainItem(), null);
		}
	}

	public Builds(final Path folder, final HolderLookup.Provider registries) {
		this(folder, null, registries);
	}

	/** @param worldFolder for those that come with the world. Null if there is none */
	public Builds(final Path folder, final @Nullable Path worldFolder, final HolderLookup.Provider registries) {
		super(folder, worldFolder, "build_icons.json");
		this.format = new BuildFormat(registries);
		this.list = new BuildList(folder.resolveSibling("build_list.json"));
	}

	@Override
	protected Build read(final JsonObject json) {
		return this.format.read(json);
	}

	@Override
	protected JsonObject write(final Build build) {
		return this.format.write(build);
	}

	/**
	 * What the menu shows of a build. Null if it has to be read first. That happens within the next ticks, one build in each.
	 *
	 * @param name one of {@link #names()}
	 */
	public @Nullable Summary summary(final String name) {
		Summary summary = this.list.get(name, this.stamp(name));
		if (summary == null) {
			this.unread.add(name);
		}

		return summary;
	}

	/** Null as long as it is being made. @param name one of {@link #names()} */
	public @Nullable Small small(final String name) {
		Small known = this.small.get(name);
		if (known != null && known.stamp.equals(this.stamp(name))) {
			return known;
		}

		this.big.add(name);
		return null;
	}

	/** Beside the game, because reading a big build takes long. */
	private void makeSmall(final MinecraftServer server) {
		String name = this.big.removeFirst();
		String stamp = this.stamp(name);
		Build loaded = this.isLoaded(name) ? this.get(name) : null;
		Supplier<Build> reader = this.reader(name);
		this.making = CompletableFuture.supplyAsync(() -> (loaded == null ? reader.get() : loaded).small(), Util.backgroundExecutor())
			.exceptionally(problem -> null)
			.thenAcceptAsync(build -> this.small.put(name, new Small(stamp, Small.LAST_NUMBER.incrementAndGet(), build)), server);
	}

	public void tick(final MinecraftServer server) {
		if (this.making.isDone() && !this.big.isEmpty()) {
			this.makeSmall(server);
		}

		if (this.unread.isEmpty()) {
			return;
		}

		String name = this.unread.removeFirst();
		if (this.contains(name)) {
			// The list needs little of it, and all of them together would take a lot of memory
			boolean wasLoaded = this.isLoaded(name);
			Build build = this.get(name);
			this.list(name, build == null ? new Summary("", 0, "", String.valueOf(this.problem(name))) : Summary.of(build));
			if (!wasLoaded) {
				this.unload(name);
			}
		}
	}

	/** The file stays as it is, so it need not be read again. */
	@Override
	public boolean rename(final String name, final String newName) {
		Summary summary = this.contains(name) ? this.list.get(name, this.stamp(name)) : null;
		Small icon = this.small.get(name);
		boolean renamed = super.rename(name, newName);
		if (renamed && icon != null) {
			this.small.put(newName, icon);
		}

		if (renamed && summary != null) {
			this.list(newName, summary);
		}

		return renamed;
	}

	private void list(final String name, final Summary summary) {
		this.list.put(name, this.stamp(name), summary, this.names());
	}

	@Override
	public boolean put(final String name, final Build build) {
		boolean saved = super.put(name, build);
		if (saved) {
			this.list(this.shelves().listedName(name), Summary.of(build));
		}

		return saved;
	}
}
