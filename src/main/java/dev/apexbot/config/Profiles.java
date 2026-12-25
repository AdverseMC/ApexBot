package dev.apexbot.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The {@link Tuning} for every combat mode and difficulty. */
public final class Profiles {
	public static final String DEFAULT_DIFFICULTY = "medium";
	/** Instead of a mode or difficulty: applies to all of them. */
	static final String ALL = "all";
	private static final String FILE = "/apexbot/profiles.json";

	private final Map<String, Map<String, Tuning>> byMode = new LinkedHashMap<>();

	/**
	 * Starts with what is built in. {@code overrides} looks the same, and may have {@code "all"} in place of a mode or a
	 * difficulty. The one for all modes also has values of its own, for all difficulties. The more specific value wins, and a
	 * mode counts more than a difficulty.
	 */
	Profiles(final JsonObject overrides, final Collection<String> problems) {
		JsonObject builtIn = builtIn();
		JsonObject forAllModes = Config.section(overrides, ALL, Config.TUNING, problems);
		JsonObject forEverything = forAllModes.deepCopy();
		builtIn.asMap().values().forEach(levels -> levels.getAsJsonObject().keySet().forEach(forEverything::remove));
		for (String mode : builtIn.keySet()) {
			Map<String, Tuning> levels = new LinkedHashMap<>();
			JsonObject modeJson = builtIn.getAsJsonObject(mode);
			JsonObject modeOverrides = Config.section(overrides, mode, Config.TUNING, problems);
			for (String level : modeJson.keySet()) {
				Tuning tuning = new Tuning();
				List<String> mistakes = new ArrayList<>();
				Settings.apply(tuning, modeJson.getAsJsonObject(level), mode + "." + level, mistakes);
				if (!mistakes.isEmpty()) {
					throw new IllegalStateException("Wrong in the mod's own profiles: " + mistakes);
				}

				Settings.apply(tuning, forEverything, Config.TUNING + "." + ALL, problems);
				apply(tuning, forAllModes, level, Config.TUNING + "." + ALL, problems);
				apply(tuning, modeOverrides, ALL, Config.TUNING + "." + mode, problems);
				apply(tuning, modeOverrides, level, Config.TUNING + "." + mode, problems);
				levels.put(level, tuning);
			}

			Config.reportUnknown(modeOverrides, levels.keySet(), Config.TUNING + "." + mode, "difficulty", problems);
			this.byMode.put(mode, levels);
		}

		Config.reportUnknown(overrides, this.byMode.keySet(), Config.TUNING, "combat mode", problems);
	}

	private static void apply(final Tuning tuning, final JsonObject json, final String name, final String where, final Collection<String> problems) {
		Settings.apply(tuning, Config.section(json, name, where, problems), where + "." + name, problems);
	}

	/** Falls back to medium for a difficulty the mode does not have. */
	public Tuning get(final String mode, final String difficulty) {
		Map<String, Tuning> levels = this.byMode.get(mode);
		if (levels == null) {
			throw new IllegalArgumentException("No profile for combat mode " + mode);
		}

		Tuning tuning = levels.get(difficulty);
		return tuning != null ? tuning : levels.get(DEFAULT_DIFFICULTY);
	}

	public List<String> modes() {
		return List.copyOf(this.byMode.keySet());
	}

	public List<String> difficulties() {
		return this.byMode.values().stream().flatMap(levels -> levels.keySet().stream()).distinct().toList();
	}

	/** What the mod comes with, without the defaults in {@link Tuning}. What the file has for all modes is already in each of them. */
	static JsonObject builtIn() {
		try (InputStream stream = Profiles.class.getResourceAsStream(FILE)) {
			if (stream == null) {
				throw new IllegalStateException("Missing from the mod: " + FILE);
			}

			JsonObject json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
			JsonObject forAllModes = json.remove(ALL).getAsJsonObject();
			for (String mode : json.keySet()) {
				JsonObject levels = json.getAsJsonObject(mode);
				for (String level : levels.keySet()) {
					JsonObject merged = forAllModes.getAsJsonObject(level).deepCopy();
					levels.getAsJsonObject(level).asMap().forEach(merged::add);
					levels.add(level, merged);
				}
			}

			return json;
		} catch (IOException e) {
			throw new IllegalStateException("Could not read " + FILE, e);
		}
	}
}
