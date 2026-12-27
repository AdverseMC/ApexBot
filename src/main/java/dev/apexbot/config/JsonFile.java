package dev.apexbot.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A JSON file that people may edit too. It is replaced in one step, so a crash never leaves half a file, and one that
 * cannot be read is copied aside before it could be overwritten.
 */
public final class JsonFile {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final DateTimeFormatter BACKUP_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
	/** What {@link #stamp(Path)} is for a file that does not exist. */
	private static final String MISSING = "";

	private final Path path;
	private @Nullable String written;
	private @Nullable String lastStamp;
	private @Nullable String problem;

	public JsonFile(final Path path) {
		this.path = path;
	}

	/** Null if there is no such file, or it cannot be read. Then {@link #problem()} says why. */
	public @Nullable JsonObject read() {
		this.lastStamp = stamp(this.path);
		this.written = null;
		this.problem = null;
		if (this.lastStamp.equals(MISSING)) {
			return null;
		}

		try {
			String text = Files.readString(this.path);
			// Windows' Notepad may put this in front
			return JsonParser.parseString(text.startsWith("\uFEFF") ? text.substring(1) : text).getAsJsonObject();
		} catch (IOException | JsonParseException | IllegalStateException e) {
			this.problem = this.path.getFileName() + " cannot be read: " + e.getMessage();
			LOGGER.error("{} cannot be read", this.path, e);
			return null;
		}
	}

	public boolean exists() {
		return Files.exists(this.path);
	}

	/** @return false if this failed, so that the file must not be replaced */
	private boolean backUp() {
		Path backup = this.path.resolveSibling(this.path.getFileName() + ".broken-" + BACKUP_TIME.format(LocalDateTime.now()));
		try {
			Files.copy(this.path, backup);
			LOGGER.warn("Kept a copy of the broken {} as {}", this.path.getFileName(), backup.getFileName());
			return true;
		} catch (IOException e) {
			LOGGER.error("Could not make a copy of the broken {}, so it is not replaced", this.path, e);
			return false;
		}
	}

	/** Why the last {@link #read()} failed, or null. */
	public @Nullable String problem() {
		return this.problem;
	}

	/** Whether someone else has changed the file since it was last read or written here. */
	public boolean hasChanged() {
		return !stamp(this.path).equals(this.lastStamp);
	}

	/** Different after every change of a file. */
	static String stamp(final Path path) {
		try {
			return Files.exists(path) ? Files.getLastModifiedTime(path) + " " + Files.size(path) : MISSING;
		} catch (IOException e) {
			return MISSING;
		}
	}

	/**
	 * Does nothing if this is what was written last.
	 *
	 * @return false if it could not be saved. The reason is in the log.
	 */
	public boolean write(final JsonObject json) {
		String text = GSON.toJson(json);
		if (text.equals(this.written)) {
			return true;
		}

		if (this.problem != null && this.exists() && !this.backUp()) {
			return false;
		}

		Path temporary = this.path.resolveSibling(this.path.getFileName() + ".tmp");
		try {
			Files.createDirectories(this.path.getParent());
			Files.writeString(temporary, text);
			Files.move(temporary, this.path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("Could not save {}", this.path, e);
			return false;
		}

		this.written = text;
		this.lastStamp = stamp(this.path);
		this.problem = null;
		return true;
	}
}
