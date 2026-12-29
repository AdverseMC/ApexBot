package dev.apexbot.config;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Things of one kind that people have saved under a name, one file each, for all worlds. Files can be added, replaced and deleted at any time.
 */
public abstract class JsonFolder<T> {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final String ENDING = ".json";

	private final Path folder;
	private final Map<String, Entry<T>> known = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	private static final class Entry<T> {
		private final JsonFile file;
		private @Nullable T content;
		private @Nullable String problem;

		Entry(final JsonFile file) {
			this.file = file;
		}
	}

	protected JsonFolder(final Path folder) {
		this.folder = folder;
	}

	/** @throws RuntimeException if something in it is missing or wrong */
	protected abstract T read(JsonObject json);

	protected abstract JsonObject write(T content);

	/** Upper and lower case as in the names of the files. */
	public List<String> names() {
		if (!Files.isDirectory(this.folder)) {
			return List.of();
		}

		try (Stream<Path> files = Files.list(this.folder)) {
			return files.map(file -> file.getFileName().toString())
				.filter(file -> file.endsWith(ENDING))
				.map(file -> file.substring(0, file.length() - ENDING.length()))
				.sorted(String.CASE_INSENSITIVE_ORDER)
				.toList();
		} catch (IOException e) {
			LOGGER.error("Could not list {}", this.folder, e);
			return List.of();
		}
	}

	/** As the file is called, whichever case was typed. */
	protected final String realName(final String name) {
		return this.names().stream().filter(name::equalsIgnoreCase).findFirst().orElse(name);
	}

	/** Different after every change of its file. @param name one of {@link #names()} */
	protected final String stamp(final String name) {
		return JsonFile.stamp(this.folder.resolve(name + ENDING));
	}

	/** Whether it is in memory, or was not worth keeping there. */
	protected final boolean isLoaded(final String name) {
		return this.known.containsKey(name);
	}

	/** The next {@link #get} reads it again. */
	protected final void unload(final String name) {
		this.known.remove(name);
	}

	public boolean contains(final String name) {
		return this.names().stream().anyMatch(name::equalsIgnoreCase);
	}

	private Entry<T> entry(final String name) {
		return this.known.computeIfAbsent(name, key -> new Entry<>(new JsonFile(this.folder.resolve(this.realName(key) + ENDING))));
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
					LOGGER.warn("{} in {} cannot be used", name, this.folder, e);
				}
			}
		}

		return entry.content;
	}

	/** For another thread: reads it without keeping it. That fails if it cannot be used. @param name one of {@link #names()} */
	protected final Supplier<T> reader(final String name) {
		JsonFile file = new JsonFile(this.folder.resolve(name + ENDING));
		return () -> this.read(Objects.requireNonNull(file.read()));
	}

	public @Nullable String problem(final String name) {
		return this.entry(name).problem;
	}

	/** @return false if it could not be saved */
	public boolean put(final String name, final T content) {
		Entry<T> entry = this.entry(name);
		boolean saved = entry.file.write(this.write(content));
		entry.content = content;
		entry.problem = null;
		return saved;
	}

	/** Never onto another one. @return false if this did not work */
	public boolean rename(final String name, final String newName) {
		if (!name.equalsIgnoreCase(newName) && this.contains(newName)) {
			return false;
		}

		try {
			// Any other way, Windows does nothing if only capital letters change
			Files.move(this.folder.resolve(this.realName(name) + ENDING), this.folder.resolve(newName + ENDING), StandardCopyOption.ATOMIC_MOVE);
			this.known.remove(name);
			this.known.remove(newName);
			return true;
		} catch (IOException e) {
			LOGGER.error("Could not rename {} in {} to {}", name, this.folder, newName, e);
			return false;
		}
	}

	/** @return false if this did not work */
	public boolean remove(final String name) {
		try {
			boolean deleted = Files.deleteIfExists(this.folder.resolve(this.realName(name) + ENDING));
			this.known.remove(name);
			return deleted;
		} catch (IOException e) {
			LOGGER.error("Could not delete {} in {}", name, this.folder, e);
			return false;
		}
	}
}
