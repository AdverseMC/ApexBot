package dev.apexbot.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.apexbot.config.Gamerules;
import dev.apexbot.config.Profiles;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/** What has been set for one bot. It outlives the bot, until {@code /apexbot kill}. */
final class BotSettings {
	String difficulty = Profiles.DEFAULT_DIFFICULTY;
	/** Null for {@code auto}. */
	@Nullable CombatMode mode;
	/** False for bots from {@code /bot spawn}: they only do what they are told, and nothing else in here counts. */
	boolean brain = true;
	/** Forgotten once the bot is gone. */
	boolean temporary;
	final Gamerules rules;
	/** The names of the moves it was taught. */
	final Set<String> moves = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

	BotSettings(final Gamerules rules) {
		this.rules = rules;
	}

	/** Only what differs from the defaults. */
	JsonObject toJson() {
		JsonObject json = new JsonObject();
		if (!this.difficulty.equals(Profiles.DEFAULT_DIFFICULTY)) {
			json.addProperty("difficulty", this.difficulty);
		}

		if (this.mode != null) {
			json.addProperty("combat_mode", this.mode.id());
		}

		if (!this.brain) {
			json.addProperty("brain", false);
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
			this.moves.forEach(names::add);
			json.add("moves", names);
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
		this.temporary = "true".equals(text(json, "temporary"));
		if (json.get("moves") instanceof JsonArray names) {
			names.forEach(name -> this.moves.add(name.getAsString()));
		}

		if (json.get("gamerules") instanceof JsonObject rulesJson) {
			this.rules.read(rulesJson);
		}
	}

	private static @Nullable String text(final JsonObject json, final String name) {
		JsonElement value = json.get(name);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}
}
