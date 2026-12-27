package dev.apexbot.build;

import com.google.gson.JsonObject;
import dev.apexbot.build.Builds.Summary;
import dev.apexbot.config.JsonFile;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * What the menu shows of each build. Kept in a file of its own, because reading all builds completely only for that could take long. The file
 * can be deleted: whatever is not in it, or has changed since, is read again.
 */
final class BuildList {
	private final JsonFile file;
	/** By the name of the build. */
	private final Map<String, Entry> entries = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	/** @param stamp of the file of the build, see {@link JsonFile#stamp(Path)} */
	private record Entry(String stamp, Summary summary) {
	}

	BuildList(final Path path) {
		this.file = new JsonFile(path);
		JsonObject json = this.file.read();
		if (json == null) {
			return;
		}

		json.asMap().forEach((name, value) -> {
			try {
				JsonObject entry = value.getAsJsonObject();
				this.entries.put(name, new Entry(
					entry.get("file").getAsString(), new Summary(entry.get("size").getAsString(), entry.get("blocks").getAsInt(), entry.get("icon").getAsString(), null)
				));
			} catch (RuntimeException e) {
				// It will be read again
				this.entries.remove(name);
			}
		});
	}

	/** Null if that is not known, or no longer true. */
	@Nullable Summary get(final String name, final String stamp) {
		Entry entry = this.entries.get(name);
		return entry == null || !entry.stamp.equals(stamp) ? null : entry.summary;
	}

	/** @param names of all builds there are now. The others are forgotten */
	void put(final String name, final String stamp, final Summary summary, final Collection<String> names) {
		this.entries.keySet().removeIf(known -> names.stream().noneMatch(known::equalsIgnoreCase));
		this.entries.put(name, new Entry(stamp, summary));
		JsonObject json = new JsonObject();
		this.entries.forEach((known, entry) -> {
			// Another version of the game may be able to read it
			if (entry.summary.problem() == null) {
				JsonObject line = new JsonObject();
				line.addProperty("file", entry.stamp);
				line.addProperty("size", entry.summary.size());
				line.addProperty("blocks", entry.summary.blocks());
				line.addProperty("icon", entry.summary.icon());
				json.add(known, line);
			}
		});
		// If this fails, the builds are read again next time
		this.file.write(json);
	}
}
