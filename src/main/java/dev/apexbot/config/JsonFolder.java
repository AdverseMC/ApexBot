package dev.apexbot.config;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Things of one kind that people have saved under a name, one file each. Files can be added, replaced and deleted at any time. They are in a
 * folder for all worlds, and in another one if the world has its own, see {@link Shelves}.
 */
public abstract class JsonFolder<T> {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final String ENDING = ".json";
	/** With nothing else in a name, it is safe to look for a file without reading the whole folder. */
	private static final String SAFE_SIGNS = "_-.+ ";

	private final Shelves<Folder> folders;
	private final Map<Path, Entry<T>> known = new HashMap<>();

	private static final class Entry<T> {
		private final JsonFile file;
		private @Nullable T content;
		private @Nullable String problem;

		Entry(final JsonFile file) {
			this.file = file;
		}
	}

	/** One of the two. */
	record Folder(Path path) implements Shelf {
		Path file(final String name) {
			return this.path.resolve(name + ENDING);
		}

		@Override
		public List<String> names() {
			if (!Files.isDirectory(this.path)) {
				return List.of();
			}

			try (Stream<Path> files = Files.list(this.path)) {
				return files.map(file -> file.getFileName().toString())
					.filter(file -> file.endsWith(ENDING))
					.map(file -> file.substring(0, file.length() - ENDING.length()))
					.sorted(String.CASE_INSENSITIVE_ORDER)
					.toList();
			} catch (IOException e) {
				LOGGER.error("Could not list {}", this.path, e);
				return List.of();
			}
		}

		@Override
		public @Nullable String realName(final String name) {
			boolean isSafe = name.chars().allMatch(c -> Character.isLetterOrDigit(c) || SAFE_SIGNS.indexOf(c) >= 0);
			return isSafe && Files.exists(this.file(name)) ? name : this.names().stream().filter(name::equalsIgnoreCase).findFirst().orElse(null);
		}
	}

	/** @param worldFolder where the world has its own. Null if there is no world */
	protected JsonFolder(final Path folder, final @Nullable Path worldFolder) {
		this.folders = new Shelves<>(new Folder(folder), worldFolder == null ? null : new Folder(worldFolder));
	}

	/** @throws RuntimeException if something in it is missing or wrong */
	protected abstract T read(JsonObject json);

	protected abstract JsonObject write(T content);

	/** Which name belongs to which of them. */
	public final Shelves<?> shelves() {
		return this.folders;
	}

	final Shelves<Folder> folders() {
		return this.folders;
	}

	/** Upper and lower case as in the names of the files. */
	public List<String> names() {
		return this.folders.names();
	}

	private Path file(final String name) {
		Shelves.Spot<Folder> spot = this.folders.find(name);
		return spot.shelf().file(spot.name());
	}

	/** Different after every change of its file. */
	protected final String stamp(final String name) {
		return JsonFile.stamp(this.file(name));
	}

	/** Whether it is in memory, or was not worth keeping there. */
	protected final boolean isLoaded(final String name) {
		return this.known.containsKey(this.file(name));
	}

	/** The next {@link #get} reads it again. */
	protected final void unload(final String name) {
		this.known.remove(this.file(name));
	}

	public boolean contains(final String name) {
		return this.folders.contains(name);
	}

	private Entry<T> entry(final String name) {
		return this.known.computeIfAbsent(this.file(name), file -> new Entry<>(new JsonFile(file)));
	}

	/** Null if there is none, or it cannot be used, see {@link #problem(String)}. The same object as long as the file does not change. */
	public @Nullable T get(final String name) {
		Entry<T> entry = this.entry(name);
		if (entry.file.hasChanged()) {
			JsonObject json = entry.file.read();
			entry.content = null;
			entry.problem = entry.file.problem();
			if (json != null) {
				try {
					entry.content = this.read(json);
				} catch (RuntimeException e) {
					entry.problem = e.getMessage();
					LOGGER.warn("{} cannot be used", this.file(name), e);
				}
			}
		}

		return entry.content;
	}

	/** For another thread: reads it without keeping it. That fails if it cannot be used. @param name one of {@link #names()} */
	protected final Supplier<T> reader(final String name) {
		JsonFile file = new JsonFile(this.file(name));
		return () -> this.read(Objects.requireNonNull(file.read()));
	}

	public @Nullable String problem(final String name) {
		return this.entry(name).problem;
	}

	/** In place of one that exists, or for all worlds. @return false if it could not be saved */
	public boolean put(final String name, final T content) {
		Entry<T> entry = this.entry(name);
		boolean saved = entry.file.write(this.write(content));
		entry.content = content;
		entry.problem = null;
		return saved;
	}

	/** Never onto another one. @param newName see {@link Shelves#renamed} @return false if this did not work */
	public boolean rename(final String name, final String newName) {
		if (!name.equalsIgnoreCase(newName) && this.contains(newName)) {
			return false;
		}

		Shelves.Spot<Folder> spot = this.folders.find(name);
		Path before = spot.shelf().file(spot.name());
		Path after = spot.shelf().file(this.folders.nameOnShelf(spot, newName));
		try {
			// Any other way, Windows does nothing if only capital letters change
			Files.move(before, after, StandardCopyOption.ATOMIC_MOVE);
			this.known.remove(before);
			this.known.remove(after);
			return true;
		} catch (IOException e) {
			LOGGER.error("Could not rename {} to {}", before, newName, e);
			return false;
		}
	}

	/** @return false if this did not work */
	public boolean remove(final String name) {
		Path file = this.file(name);
		try {
			boolean deleted = Files.deleteIfExists(file);
			this.known.remove(file);
			return deleted;
		} catch (IOException e) {
			LOGGER.error("Could not delete {}", file, e);
			return false;
		}
	}
}
