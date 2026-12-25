package dev.apexbot.teach;

import com.google.gson.JsonObject;
import dev.apexbot.config.JsonFolder;
import java.nio.file.Path;
import net.minecraft.core.HolderLookup;

/** The moves people have recorded. */
public final class Recordings extends JsonFolder<Recording> {
	private final RecordingFormat format;

	public Recordings(final Path folder, final HolderLookup.Provider registries) {
		super(folder);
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
}
