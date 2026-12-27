package dev.apexbot.build;

import com.google.gson.JsonObject;
import dev.apexbot.config.IconFolder;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.SequencedSet;
import net.minecraft.core.HolderLookup;
import org.jspecify.annotations.Nullable;

/** The builds people have saved. */
public final class Builds extends IconFolder<Build> {
	private final BuildFormat format;
	private final BuildList list;
	/** The names of those that somebody wants to see in the list, but that have to be read first. */
	private final SequencedSet<String> unread = new LinkedHashSet<>();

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
		super(folder, "build_icons.json");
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

	public void tick() {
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
		Summary summary = this.contains(name) ? this.list.get(name, this.stamp(this.realName(name))) : null;
		boolean renamed = super.rename(name, newName);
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
			this.list(this.realName(name), Summary.of(build));
		}

		return saved;
	}
}
