package dev.apexbot.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.Gamerules;
import dev.apexbot.config.Profiles;
import dev.apexbot.practice.Practice;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** What has been set for one bot. It outlives the bot, until {@code /apexbot kill}. */
final class BotSettings {
	/** Null to go with the one for all bots. */
	@Nullable String difficulty;
	/** Null for {@code auto}. */
	@Nullable CombatMode mode;
	/** False for bots from {@code /bot spawn}: they only do what they are told, and nothing else in here counts. */
	boolean brain = true;
	/** What somebody practises against this bot, until it is gone. Null for all others. */
	@Nullable Practice practice;
	/** How it is set up for that, in the format of {@link dev.apexbot.practice.PracticeSetups}. Null for a bot from before each had its own. */
	@Nullable JsonObject practiceSetup;
	/** Forgotten once the bot is gone. */
	boolean temporary;
	final Gamerules rules;
	/** The moves it was taught, and how often it uses each, see {@link TaughtMoves#frequency}. */
	final Map<String, Integer> moves = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	/** Whoever has these settings, once it was in the world. */
	@Nullable BotBody body;

	/** @param sharedRules what counts for a body without rules of its own */
	BotSettings(final Function<@Nullable BotBody, Gamerules> sharedRules, final Runnable onChange) {
		this.rules = new Gamerules(() -> sharedRules.apply(this.body), onChange);
	}

	/** Only what differs from the defaults. */
	JsonObject toJson() {
		JsonObject json = new JsonObject();
		if (this.difficulty != null) {
			json.addProperty("difficulty", this.difficulty);
		}

		if (this.mode != null) {
			json.addProperty("combat_mode", this.mode.id());
		}

		if (!this.brain) {
			json.addProperty("brain", false);
		}

		if (this.practice != null) {
			json.addProperty("practice", this.practice.id());
			if (this.practiceSetup != null) {
				json.add("practice_setup", this.practiceSetup);
			}
		}

		if (this.temporary) {
			json.addProperty("temporary", true);
		}

		JsonObject rulesJson = this.rules.toJson();
		if (!rulesJson.isEmpty()) {
			json.add("gamerules", rulesJson);
		}

		if (!this.moves.isEmpty()) {
			JsonArray names = new JsonArray();
			JsonObject frequencies = new JsonObject();
			this.moves.forEach((name, seconds) -> {
				names.add(name);
				if (seconds != TaughtMoves.AUTOMATIC) {
					frequencies.addProperty(name, seconds);
				}
			});
			json.add("moves", names);
			if (!frequencies.isEmpty()) {
				json.add("move_frequencies", frequencies);
			}
		}

		return json;
	}

	/** Whatever is missing or no longer exists stays at its default. */
	void read(final JsonObject json, final Profiles profiles) {
		String savedDifficulty = text(json, "difficulty");
		if (savedDifficulty != null && profiles.difficulties().contains(savedDifficulty)) {
			this.difficulty = savedDifficulty;
		}

		String savedMode = text(json, "combat_mode");
		this.mode = savedMode == null ? null : CombatMode.byId(savedMode);

		this.brain = !"false".equals(text(json, "brain"));
		String savedPractice = text(json, "practice");
		this.practice = savedPractice == null ? null : Practice.byId(savedPractice);
		this.practiceSetup = json.get("practice_setup") instanceof JsonObject savedSetup ? savedSetup : null;
		this.temporary = "true".equals(text(json, "temporary"));
		if (json.get("moves") instanceof JsonArray names) {
			JsonObject frequencies = json.get("move_frequencies") instanceof JsonObject known ? known : new JsonObject();
			names.forEach(name -> this.moves.put(name.getAsString(), seconds(frequencies.get(name.getAsString()))));
		}

		if (json.get("gamerules") instanceof JsonObject rulesJson) {
			this.rules.read(rulesJson);
		}
	}

	private static int seconds(final @Nullable JsonElement saved) {
		boolean isNumber = saved instanceof JsonPrimitive value && value.isNumber();
		return isNumber ? Math.clamp(saved.getAsInt(), TaughtMoves.AUTOMATIC, TaughtMoves.MAX_SECONDS) : TaughtMoves.AUTOMATIC;
	}

	private static @Nullable String text(final JsonObject json, final String name) {
		JsonElement value = json.get(name);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}
}
