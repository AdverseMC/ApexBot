package dev.apexbot.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The {@link Options} and the {@link Tuning} they lead to, for every combat mode and difficulty. */
public final class Profiles {
	public static final String DEFAULT_DIFFICULTY = "medium";
	/** Instead of a mode or difficulty: applies to all of them. */
	static final String ALL = "all";
	private static final String FILE = "/apexbot/profiles.json";

	private record Profile(Options options, Tuning tuning) {
	}

	private final Map<String, Map<String, Profile>> byMode = new LinkedHashMap<>();

	/**
	 * Starts with what is built in. {@code overrides} has {@link Options} by mode and difficulty, and may have {@code "all"} in place of a mode or a
	 * difficulty. The one for all modes also has values of its own, for all difficulties. The more specific value wins, and a
	 * mode counts more than a difficulty.
	 */
	Profiles(final JsonObject overrides, final Collection<String> problems) {
		JsonObject builtIn = builtIn();
		JsonObject forAllModes = Config.section(overrides, ALL, Config.TUNING, problems);
		JsonObject forEverything = forAllModes.deepCopy();
		builtIn.asMap().values().forEach(levels -> levels.getAsJsonObject().keySet().forEach(forEverything::remove));
		for (String mode : builtIn.keySet()) {
			Map<String, Profile> levels = new LinkedHashMap<>();
			Ladder ladder = new Ladder(mode, builtIn.getAsJsonObject(mode));
			JsonObject modeOverrides = Config.section(overrides, mode, Config.TUNING, problems);
			for (String level : ladder.difficulties()) {
				Options options = ladder.defaults(level);
				Settings.apply(options, forEverything, Config.TUNING + "." + ALL, problems);
				apply(options, forAllModes, level, Config.TUNING + "." + ALL, problems);
				apply(options, modeOverrides, ALL, Config.TUNING + "." + mode, problems);
				apply(options, modeOverrides, level, Config.TUNING + "." + mode, problems);
				levels.put(level, new Profile(options, ladder.tune(level, options)));
			}

			Config.reportUnknown(modeOverrides, levels.keySet(), Config.TUNING + "." + mode, "difficulty", problems);
			this.byMode.put(mode, levels);
		}

		Config.reportUnknown(overrides, this.byMode.keySet(), Config.TUNING, "combat mode", problems);
	}

	private static void apply(final Options options, final JsonObject json, final String name, final String where, final Collection<String> problems) {
		Settings.apply(options, Config.section(json, name, where, problems), where + "." + name, problems);
	}

	/** Falls back to medium for a difficulty the mode does not have. */
	public Tuning get(final String mode, final String difficulty) {
		return this.profile(mode, difficulty).tuning;
	}

	Options options(final String mode, final String difficulty) {
		return this.profile(mode, difficulty).options;
	}

	private Profile profile(final String mode, final String difficulty) {
		Map<String, Profile> levels = this.byMode.get(mode);
		if (levels == null) {
			throw new IllegalArgumentException("No profile for combat mode " + mode);
		}

		Profile profile = levels.get(difficulty);
		return profile != null ? profile : levels.get(DEFAULT_DIFFICULTY);
	}

	public List<String> modes() {
		return List.copyOf(this.byMode.keySet());
	}

	public List<String> difficulties() {
		return this.byMode.values().stream().flatMap(levels -> levels.keySet().stream()).distinct().toList();
	}

	/** What the mod comes with, without the defaults in {@link Tuning}. What the file has for all modes is already in each of them. */
	private static JsonObject builtIn() {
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
