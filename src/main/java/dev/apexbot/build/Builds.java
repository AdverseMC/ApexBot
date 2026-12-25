package dev.apexbot.build;

import com.google.gson.JsonObject;
import dev.apexbot.config.JsonFolder;
import java.nio.file.Path;
import net.minecraft.core.HolderLookup;

/** The builds people have saved. */
public final class Builds extends JsonFolder<Build> {
	private final BuildFormat format;

	public Builds(final Path folder, final HolderLookup.Provider registries) {
		super(folder);
		this.format = new BuildFormat(registries);
	}

	@Override
	protected Build read(final JsonObject json) {
		return this.format.read(json);
	}

	@Override
	protected JsonObject write(final Build build) {
		return this.format.write(build);
	}
}
