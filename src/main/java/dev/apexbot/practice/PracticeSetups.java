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

/** How the bots of the Practice page are set up, for all worlds. The file appears with the first change. */
public final class PracticeSetups {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final String SETTINGS = "settings";
	private static final String ITEMS = "items";

	private final JsonFile file;
	private final KitFormat format;
	private final Map<Practice, PracticeSetup> setups = new EnumMap<>(Practice.class);
	/** What is in the file but cannot be read, such as items of another mod. It stays there until somebody chooses other items. */
	private final Map<Practice, JsonElement> unreadable = new EnumMap<>(Practice.class);

	public PracticeSetups(final Path path, final HolderLookup.Provider registries) {
		this.file = new JsonFile(path);
		this.format = new KitFormat(registries);
		JsonObject json = this.file.read();
		for (Practice practice : Practice.values()) {
			PracticeSetup setup = new PracticeSetup(practice);
			this.setups.put(practice, setup);
			if (json != null && json.get(practice.id()) instanceof JsonObject saved) {
				this.read(setup, saved);
			}
		}
	}

	private void read(final PracticeSetup setup, final JsonObject saved) {
		if (saved.get(SETTINGS) instanceof JsonObject settings) {
			for (PracticeSetting setting : setup.practice().settings()) {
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
				LOGGER.warn("The items for {} cannot be used, {}", setup.practice().id(), e.getMessage());
				this.unreadable.put(setup.practice(), items);
			}
		}
	}

	private boolean save() {
		JsonObject json = new JsonObject();
		this.setups.forEach((practice, setup) -> {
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
			JsonElement itemsJson = items != null ? this.format.write(items) : this.unreadable.get(practice);
			if (itemsJson != null) {
				saved.add(ITEMS, itemsJson);
			}

			json.add(practice.id(), saved);
		});
		return this.file.write(json);
	}

	public PracticeSetup of(final Practice practice) {
		return this.setups.get(practice);
	}

	/** Settings that do not belong to the practice are left out. @return false if it could not be saved. The reason is in the log. */
	public boolean set(final Practice practice, final Map<PracticeSetting, Integer> changes) {
		changes.forEach((setting, value) -> {
			if (practice.settings().contains(setting)) {
				this.of(practice).set(setting, value);
			}
		});
		return this.save();
	}

	/** @return false if it could not be saved */
	public boolean setItems(final Practice practice, final @Nullable Kit items) {
		this.unreadable.remove(practice);
		this.of(practice).setItems(items);
		return this.save();
	}

	/** Everything as it was at first. @return false if it could not be saved */
	public boolean reset(final Practice practice) {
		this.unreadable.remove(practice);
		this.of(practice).reset();
		return this.save();
	}
}
