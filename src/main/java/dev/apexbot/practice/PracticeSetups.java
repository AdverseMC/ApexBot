package dev.apexbot.practice;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.config.JsonFile;
import dev.apexbot.kit.Kit;
import dev.apexbot.kit.KitFormat;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * How new bots of the Practice page are set up, for all worlds or for one. Each bot then has a copy of its own, which is saved with its world. The file
 * appears with the first change.
 */
public final class PracticeSetups {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final String SETTINGS = "settings";
	private static final String ITEMS = "items";

	private JsonFile file;
	private final KitFormat format;
	private final Map<Practice, Kit> firstItems = new EnumMap<>(Practice.class);
	private final Map<Practice, PracticeSetup> setups = new EnumMap<>(Practice.class);

	public PracticeSetups(final Path path, final HolderLookup.Provider registries) {
		this.format = new KitFormat(registries);
		for (Practice practice : Practice.values()) {
			this.firstItems.put(practice, PracticeSetup.firstItems(practice, registries));
		}

		this.open(path);
	}

	/** Goes on with another file, or reads the same one again. */
	public void open(final Path path) {
		this.file = new JsonFile(path);
		JsonObject json = this.file.read();
		for (Practice practice : Practice.values()) {
			this.setups.put(practice, this.read(practice, json != null && json.get(practice.id()) instanceof JsonObject saved ? saved : new JsonObject()));
		}
	}

	/** What {@link #write} has made. Whatever is missing or makes no sense is as it was at first. */
	public PracticeSetup read(final Practice practice, final JsonObject saved) {
		PracticeSetup setup = new PracticeSetup(practice, this.firstItems.get(practice));
		if (saved.get(SETTINGS) instanceof JsonObject settings) {
			for (PracticeSetting setting : practice.settings()) {
				if (settings.get(setting.id()) instanceof JsonPrimitive value && (setting.isSwitch() ? value.isBoolean() : value.isNumber())) {
					setup.set(setting, !setting.isSwitch() ? value.getAsInt() : value.getAsBoolean() ? 1 : 0);
				}
			}
		}

		JsonElement items = saved.get(ITEMS);
		if (items != null) {
			try {
				setup.setItems(this.format.read(items));
			} catch (IllegalArgumentException e) {
				LOGGER.warn("The items for {} cannot be used, {}", practice.id(), e.getMessage());
				setup.setUnreadable(items);
			}
		}

		return setup;
	}

	/** Only what was changed. */
	public JsonObject write(final PracticeSetup setup) {
		JsonObject settings = new JsonObject();
		setup.changed().forEach((setting, value) -> {
			if (setting.isSwitch()) {
				settings.addProperty(setting.id(), value != 0);
			} else {
				settings.addProperty(setting.id(), value);
			}
		});
		JsonObject saved = new JsonObject();
		saved.add(SETTINGS, settings);
		Kit items = setup.changedItems();
		@Nullable JsonElement itemsJson = items != null ? this.format.write(items) : setup.unreadable();
		if (itemsJson != null) {
			saved.add(ITEMS, itemsJson);
		}

		return saved;
	}

	/** For new bots. Call {@link #save} after changing it. */
	public PracticeSetup of(final Practice practice) {
		return this.setups.get(practice);
	}

	/** @return false if it could not be saved. The reason is in the log. */
	public boolean save() {
		JsonObject json = new JsonObject();
		this.setups.forEach((practice, setup) -> json.add(practice.id(), this.write(setup)));
		return this.file.write(json);
	}
}
