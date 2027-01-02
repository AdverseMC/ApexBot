package dev.apexbot.world;

import com.google.gson.JsonObject;
import dev.apexbot.config.JsonFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Changes several files of a folder, either all of them or none. First everything new is written next to them, which is where a full disk
 * would be noticed. Only then the files change places. Those from before are kept in a backup.
 */
final class FileChange implements AutoCloseable {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");

	private final Path folder;
	private final Path backup;
	private final Path waiting;
	/** By where each belongs in the folder: the new file, or nothing if the old one only goes. */
	private final Map<String, Optional<Path>> changes = new LinkedHashMap<>();
	private int newFiles;

	private interface Step {
		void undo() throws IOException;
	}

	/** @param backup a folder that does not exist yet. It only appears if something is replaced or deleted */
	FileChange(final Path folder, final Path backup) throws IOException {
		this.folder = folder;
		this.backup = backup;
		this.waiting = Files.createTempDirectory(Files.createDirectories(folder), "unfinished-");
	}

	private Path newFile(final String name) throws IOException {
		Path file = this.waiting.resolve(Integer.toString(this.newFiles++));
		this.changes.put(name, Optional.of(file));
		return file;
	}

	/** @param name where it belongs in the folder, such as "moves/flick.json" */
	void write(final String name, final JsonObject json) throws IOException {
		if (!new JsonFile(this.newFile(name)).write(json)) {
			throw new IOException(name + " cannot be written");
		}
	}

	void copy(final Path from, final String name) throws IOException {
		Files.copy(from, this.newFile(name));
	}

	void delete(final String name) {
		this.changes.put(name, Optional.empty());
	}

	/** @return whether there is a backup now. If this fails, everything is as it was before */
	boolean carryOut() throws IOException {
		boolean hasBackup = false;
		Deque<Step> done = new ArrayDeque<>();
		try {
			for (Map.Entry<String, Optional<Path>> change : this.changes.entrySet()) {
				Path file = this.folder.resolve(change.getKey());
				if (Files.exists(file)) {
					Path kept = this.backup.resolve(change.getKey());
					Files.createDirectories(kept.getParent());
					Files.move(file, kept);
					done.push(() -> Files.move(kept, file));
					hasBackup = true;
				}

				if (change.getValue().isPresent()) {
					Files.createDirectories(file.getParent());
					Files.move(change.getValue().get(), file);
					done.push(() -> Files.delete(file));
				}
			}

			return hasBackup;
		} catch (IOException e) {
			undo(done, e);
			throw e;
		}
	}

	private static void undo(final Deque<Step> done, final IOException reason) {
		for (Step step : done) {
			try {
				step.undo();
			} catch (IOException e) {
				// The file is still in the backup
				LOGGER.error("Could not undo a change", e);
				reason.addSuppressed(e);
			}
		}
	}

	/** Whatever was not used goes. */
	@Override
	public void close() {
		try (Stream<Path> files = Files.list(this.waiting)) {
			for (Path file : files.toList()) {
				Files.delete(file);
			}

			Files.delete(this.waiting);
		} catch (IOException e) {
			LOGGER.warn("Could not tidy up {}", this.waiting, e);
		}
	}
}
