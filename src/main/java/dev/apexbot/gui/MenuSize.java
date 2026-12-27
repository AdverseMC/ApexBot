package dev.apexbot.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.blaze3d.platform.Window;
import dev.apexbot.config.JsonFile;
import java.util.Arrays;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * How big the menu is, compared with everything else. Minecraft only has one scale at a time, so it is changed
 * while the menu is open, and goes back to the one from the video settings afterwards.
 */
enum MenuSize {
	SAME("Same as game", 0),
	SMALLER("Smaller", -1),
	BIGGER("Bigger", 1);

	private static final String KEY = "size";
	private static final JsonFile FILE = new JsonFile(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("menu.json"));
	private static MenuSize chosen = load();
	private static boolean isMenuOpen;

	final String label;
	private final int steps;

	MenuSize(final String label, final int steps) {
		this.label = label;
		this.steps = steps;
	}

	private static MenuSize load() {
		JsonObject json = FILE.read();
		String name = json != null && json.get(KEY) instanceof JsonPrimitive value ? value.getAsString() : "";
		return Arrays.stream(values()).filter(size -> size.name().equalsIgnoreCase(name)).findFirst().orElse(SAME);
	}

	static MenuSize chosen() {
		return chosen;
	}

	/** The scale without the menu. */
	private static int normalScale() {
		Minecraft client = Minecraft.getInstance();
		return client.getWindow().calculateScale(client.options.guiScale().get(), client.isEnforceUnicode());
	}

	/** The nearest to what was meant that the window has room for. */
	private int scale() {
		int normal = normalScale();
		// That font is only sharp with even scales
		int step = Minecraft.getInstance().isEnforceUnicode() ? 2 : 1;
		int scale = normal + this.steps * step;
		return scale < 1 || scale > Minecraft.getInstance().getWindow().calculateScale(0, false) ? normal : scale;
	}

	/** Whether the window has room for it. */
	boolean fits() {
		return this == SAME || this.scale() != normalScale();
	}

	/** Remembers the next one that fits, and changes the open screen to it. */
	static void chooseNext() {
		do {
			chosen = values()[(chosen.ordinal() + 1) % values().length];
		} while (!chosen.fits());

		JsonObject json = new JsonObject();
		json.addProperty(KEY, chosen.name().toLowerCase(Locale.ROOT));
		FILE.write(json);
		resizeScreen();
	}

	private static void resizeScreen() {
		Window window = Minecraft.getInstance().getWindow();
		window.setGuiScale(chosen.scale());
		Screen screen = Minecraft.getInstance().gui.screen();
		if (screen != null) {
			screen.resize(window.getGuiScaledWidth(), window.getGuiScaledHeight());
		}
	}

	/** Call this when a screen of the menu is added. Only after that, Minecraft looks how much room there is. */
	static void begin() {
		isMenuOpen = true;
		Minecraft.getInstance().getWindow().setGuiScale(chosen.scale());
	}

	/** Back to the size from the video settings. */
	static void end() {
		if (isMenuOpen) {
			isMenuOpen = false;
			Minecraft.getInstance().resizeGui();
		}
	}

	/** Something else may have taken the place of the menu, such as the screen after dying. And resizing the window sets Minecraft's own scale again. */
	static void tick() {
		if (!isMenuOpen) {
			return;
		}

		Screen screen = Minecraft.getInstance().gui.screen();
		if (!(screen instanceof MainScreen || screen instanceof MenuScreen || screen instanceof ConfigScreen || screen instanceof ConfirmScreen || screen instanceof AlertScreen)) {
			end();
		} else if (Minecraft.getInstance().getWindow().getGuiScale() != chosen.scale()) {
			resizeScreen();
		}
	}
}
