package dev.apexbot.teach;

import com.google.gson.JsonObject;
import dev.apexbot.config.IconFolder;
import java.nio.file.Path;
import java.util.Set;
import net.minecraft.core.HolderLookup;

/** The moves people have recorded. */
public final class Recordings extends IconFolder<Recording> {
	/** They mean something else after {@code /apexbot move record}. */
	private static final Set<String> COMMANDS = Set.of("stop", "cancel");

	private final RecordingFormat format;

	public Recordings(final Path folder, final HolderLookup.Provider registries) {
		super(folder, "move_icons.json");
		this.format = new RecordingFormat(registries);
	}

	@Override
	protected Recording read(final JsonObject json) {
		return this.format.read(json);
	}

	@Override
	protected JsonObject write(final Recording recording) {
		return this.format.write(recording);
	}

	public static boolean isValidName(final String name) {
		return isWord(name) && !COMMANDS.contains(name);
	}
}
