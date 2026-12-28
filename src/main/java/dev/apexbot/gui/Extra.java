package dev.apexbot.gui;

import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** What this mod adds to the player's own view of the game. Off until the player turns it on, on the {@link CustomizeScreen}. */
enum Extra {
	SATURATION(
		"saturation", "Saturation", "Shows your saturation as a golden outline on the hunger bar, how much a food in your hand would give you, and the same for every food in your inventory.", "appleskin"
	),
	EFFECT_TIMERS("effect_timers", "Effect timers", "Shows how long each potion effect lasts, and its level, on the icons in the corner.", "effecttimerplus", "statuseffecttimer"),
	ZOOM("zoom", "Zoom", "Hold Z to look closer, and turn the mouse wheel for more or less. The key can be changed in Minecraft's controls.", "zoomify", "ok_zoomer");

	private static final String ON = "on";

	final String label;
	final String explanation;
	private final String key;
	/** Another mod that does the same. Both at once would get in each other's way. */
	private final String otherMod;
	private boolean isWanted;

	Extra(final String key, final String label, final String explanation, final String... otherMods) {
		this.key = key;
		this.label = label;
		this.explanation = explanation;
		this.otherMod = List.of(otherMods).stream().flatMap(id -> FabricLoader.getInstance().getModContainer(id).stream()).map(mod -> mod.getMetadata().getName()).findFirst().orElse("");
		this.isWanted = MenuFile.get(key).equals(ON);
	}

	boolean isOn() {
		return this.isWanted && this.otherMod.isEmpty();
	}

	/** Empty if there is none. */
	String otherMod() {
		return this.otherMod;
	}

	void toggle() {
		this.isWanted = !this.isWanted;
		MenuFile.set(this.key, this.isWanted ? ON : "off");
	}
}
