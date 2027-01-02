package dev.apexbot;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import dev.apexbot.ai.BotManager;
import dev.apexbot.api.BotBodies;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.config.JsonFile;
import dev.apexbot.config.Profiles;
import dev.apexbot.health.HealthDisplay;
import dev.apexbot.network.SkinLookup.Account;
import dev.apexbot.nick.Nicknames;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Remembers the bots of a world: their settings, and for those that are in it, where they are and what they look like.
 * What they carry, their health and their effects are in vanilla's player data. Teams have their own file.
 */
final class BotFile {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final String RULES = "gamerules";
	private static final String DIFFICULTY = "difficulty";
	private static final String HEALTH_DISPLAY = "health_display";
	private static final String BOTS = "bots";
	private static final String PLACE = "in_world";
	private static final String SKIN = "skin";
	private static final String NICKNAME = "nickname";
	private static final String NAME = "name";
	private static final String TEXTURES = "textures";

	private final MinecraftServer server;
	private final BotBodies bodies;
	private final BotManager manager;
	private final Nicknames nicknames;
	private final HealthDisplay healthDisplay;
	private final JsonFile file;
	private boolean worthSaving;

	BotFile(final MinecraftServer server, final BotBodies bodies, final BotManager manager, final Nicknames nicknames, final HealthDisplay healthDisplay, final Path path) {
		this.server = server;
		this.bodies = bodies;
		this.manager = manager;
		this.nicknames = nicknames;
		this.healthDisplay = healthDisplay;
		this.file = new JsonFile(path);
	}

	/** Call this when nothing is left to remember. The next save then makes no file, as in a new world. */
	void startOver() {
		this.worthSaving = false;
	}

	void save() {
		Map<String, JsonObject> bots = this.manager.saveSettings();
		for (BotBody body : this.bodies.all()) {
			if (body.player().isAlive()) {
				// Taken out first, because the map would keep the old upper and lower case of the name otherwise
				JsonObject known = bots.remove(body.name());
				JsonObject bot = known == null ? new JsonObject() : known;
				bots.put(body.name(), bot);
				bot.add(PLACE, place(body.player()));
				skin(this.nicknames.original(body.player())).ifPresent(skin -> bot.add(SKIN, write(skin)));
				if (this.nicknames.hasNickname(body.player())) {
					GameProfile shown = body.player().getGameProfile();
					JsonObject nickname = new JsonObject();
					nickname.addProperty(NAME, shown.name());
					skin(shown).ifPresent(skin -> nickname.add(SKIN, write(skin)));
					bot.add(NICKNAME, nickname);
				}
			}
		}

		JsonObject botsJson = new JsonObject();
		bots.forEach(botsJson::add);
		JsonObject rules = this.manager.globalRules().toJson();
		String difficulty = this.manager.sharedDifficulty();
		// Worlds without bots don't get a file
		this.worthSaving |= !botsJson.isEmpty() || !rules.isEmpty() || !difficulty.equals(Profiles.DEFAULT_DIFFICULTY) || !this.healthDisplay.isOn();
		if (this.worthSaving) {
			JsonObject json = new JsonObject();
			json.add(RULES, rules);
			json.addProperty(DIFFICULTY, difficulty);
			json.addProperty(HEALTH_DISPLAY, this.healthDisplay.isOn());
			json.add(BOTS, botsJson);
			this.file.write(json);
		}
	}

	private static JsonObject place(final ServerPlayer player) {
		JsonObject json = new JsonObject();
		json.addProperty("dimension", player.level().dimension().identifier().toString());
		json.addProperty("x", player.getX());
		json.addProperty("y", player.getY());
		json.addProperty("z", player.getZ());
		json.addProperty("yaw", player.getYRot());
		json.addProperty("pitch", player.getXRot());
		return json;
	}

	private static Optional<Property> skin(final GameProfile profile) {
		return profile.properties().get(TEXTURES).stream().findFirst();
	}

	private static JsonObject write(final Property skin) {
		JsonObject json = new JsonObject();
		json.addProperty("value", skin.value());
		if (skin.hasSignature()) {
			json.addProperty("signature", skin.signature());
		}

		return json;
	}

	/** Reads all settings, and puts the bots back into the world. */
	void load() {
		JsonObject json = this.file.read();
		if (json == null) {
			return;
		}

		this.worthSaving = true;
		if (json.get(RULES) instanceof JsonObject rules) {
			this.manager.globalRules().read(rules);
		}

		if (json.get(DIFFICULTY) instanceof JsonPrimitive difficulty) {
			this.manager.loadSharedDifficulty(difficulty.getAsString());
		}

		if (json.get(HEALTH_DISPLAY) instanceof JsonPrimitive on && on.isBoolean()) {
			this.healthDisplay.load(on.getAsBoolean());
		}

		if (!(json.get(BOTS) instanceof JsonObject bots)) {
			return;
		}

		Map<String, JsonObject> inWorld = new TreeMap<>();
		bots.asMap().forEach((name, value) -> {
			if (value instanceof JsonObject bot) {
				this.manager.loadSettings(name, bot);
				if (bot.get(PLACE) instanceof JsonObject) {
					inWorld.put(name, bot);
				}
			}
		});
		int restored = 0;
		for (Map.Entry<String, JsonObject> bot : inWorld.entrySet()) {
			try {
				BotBody body = this.bodies.restore(this.readRequest(bot.getKey(), bot.getValue()));
				this.manager.of(body);
				if (bot.getValue().get(NICKNAME) instanceof JsonObject nickname) {
					this.nicknames.set(body.player(), new Account(nickname.get(NAME).getAsString(), readSkin(nickname)));
				}

				restored++;
			} catch (BotSpawnException | RuntimeException e) {
				// One bad entry must not keep the others, or the server, from starting
				LOGGER.warn("Could not bring back bot {}", bot.getKey(), e);
			}
		}

		LOGGER.info("Brought back {} of {} bots", restored, inWorld.size());
	}

	private BotSpawnRequest readRequest(final String name, final JsonObject bot) {
		JsonObject place = bot.getAsJsonObject(PLACE);
		String dimension = place.get("dimension").getAsString();
		ServerLevel level = this.server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(dimension)));
		if (level == null) {
			throw new IllegalArgumentException("There is no dimension " + dimension);
		}

		Vec3 position = new Vec3(place.get("x").getAsDouble(), place.get("y").getAsDouble(), place.get("z").getAsDouble());
		return BotSpawnRequest.of(name, level, position, place.get("yaw").getAsFloat(), place.get("pitch").getAsFloat()).withSkin(readSkin(bot));
	}

	private static Optional<Property> readSkin(final JsonObject from) {
		return from.get(SKIN) instanceof JsonObject json
			? Optional.of(new Property(TEXTURES, json.get("value").getAsString(), json.has("signature") ? json.get("signature").getAsString() : null))
			: Optional.empty();
	}
}
