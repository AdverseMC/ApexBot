package dev.apexbot.team;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.config.JsonFile;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.TeamColor;

/**
 * Remembers who is in which team, whether they are online or not: {@code {"pb_reds": {"members": ["Steve", "Bot1"]}}}, and
 * {@code "friendly_fire"}, {@code "difficulty"}, {@code "gamerules"} and {@code "color"} for teams that have their own. Vanilla saves
 * teams too, but only every few minutes, so after a crash this file is ahead of it.
 */
public final class TeamFile {
	private static final String MEMBERS = "members";
	private static final String FRIENDLY_FIRE = "friendly_fire";
	private static final String DIFFICULTY = "difficulty";
	private static final String GAMERULES = "gamerules";
	private static final String COLOR = "color";

	private final BotTeams teams;
	private final Function<String, Collection<String>> realNames;
	private final JsonFile file;
	private JsonObject saved = new JsonObject();

	public TeamFile(final BotTeams teams, final Path path) {
		this(teams, path, List::of);
	}

	/** @param realNames who is behind a name in a team, see {@code Nicknames} */
	public TeamFile(final BotTeams teams, final Path path, final Function<String, Collection<String>> realNames) {
		this.teams = teams;
		this.realNames = realNames;
		this.file = new JsonFile(path);
	}

	/** Makes the scoreboard match the file. Without one, the teams of the scoreboard stay as they are. */
	public void load() {
		JsonObject json = this.file.read();
		if (json == null) {
			return;
		}

		for (PlayerTeam team : this.teams.all()) {
			if (!json.has(team.getName())) {
				this.teams.delete(team);
			}
		}

		json.asMap().forEach((name, value) -> {
			if (!name.startsWith(BotTeams.PREFIX)) {
				return;
			}

			if (value instanceof JsonArray list) {
				// From before there was a setting for friendly fire. The scoreboard knows if vanilla's command turned it on
				this.teams.setMembers(name.substring(BotTeams.PREFIX.length()), names(list));
			} else if (value instanceof JsonObject saved) {
				PlayerTeam team = this.teams.setMembers(name.substring(BotTeams.PREFIX.length()), saved.get(MEMBERS) instanceof JsonArray list ? names(list) : List.of());
				this.teams.setFriendlyFire(team, saved.get(FRIENDLY_FIRE) instanceof JsonPrimitive allowed && allowed.isBoolean() ? allowed.getAsBoolean() : null);
				if (saved.get(DIFFICULTY) instanceof JsonPrimitive difficulty) {
					this.teams.setDifficulty(team, difficulty.getAsString());
				}

				if (saved.get(COLOR) instanceof JsonPrimitive color && TeamColor.CODEC.byName(color.getAsString()) instanceof TeamColor known) {
					team.setColor(Optional.of(known));
				}

				if (saved.get(GAMERULES) instanceof JsonObject rules) {
					this.teams.rules(team).read(rules);
				}
			}
		});
		this.saved = this.toJson();
	}

	/** Also notices changes made with vanilla's {@code /team}. Cheap if nothing has changed. */
	public void saveIfChanged() {
		JsonObject json = this.toJson();
		if (!json.equals(this.saved) && this.file.write(json)) {
			this.saved = json;
		}
	}

	private static List<String> names(final JsonArray list) {
		return list.asList().stream().filter(JsonElement::isJsonPrimitive).map(JsonElement::getAsString).toList();
	}

	private JsonObject toJson() {
		JsonObject json = new JsonObject();
		for (PlayerTeam team : this.teams.all()) {
			JsonArray members = new JsonArray();
			team.getPlayers().stream().flatMap(name -> this.realNames.apply(name).stream()).distinct().sorted().forEach(members::add);
			JsonObject saved = new JsonObject();
			saved.add(MEMBERS, members);
			Boolean friendlyFire = this.teams.ownFriendlyFire(team);
			if (friendlyFire != null) {
				saved.addProperty(FRIENDLY_FIRE, friendlyFire);
			}

			String difficulty = this.teams.difficulty(team);
			if (difficulty != null) {
				saved.addProperty(DIFFICULTY, difficulty);
			}

			team.getColor().ifPresent(color -> saved.addProperty(COLOR, color.getSerializedName()));
			JsonObject rules = this.teams.rules(team).toJson();
			if (!rules.isEmpty()) {
				saved.add(GAMERULES, rules);
			}

			json.add(team.getName(), saved);
		}

		return json;
	}
}
