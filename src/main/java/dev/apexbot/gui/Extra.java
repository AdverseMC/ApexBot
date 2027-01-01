package dev.apexbot.gui;

import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What this mod adds to the player's own view of the game. Off until the player turns it on, on the {@link CustomizePart}. */
enum Extra {
	SATURATION(
		"saturation", Items.GOLDEN_APPLE, "Saturation", "On your hunger bar", "Shows your saturation as a golden outline on the hunger bar, how much a food in your hand would give you, and the same for every food in your inventory.", "appleskin"
	),
	EFFECT_TIMERS("effect_timers", Items.SPLASH_POTION, "Effect timers", "How long potions last", "Shows how long each potion effect lasts, and its level, on the icons in the corner.", "effecttimerplus", "statuseffecttimer"),
	ZOOM("zoom", Items.ENDER_PEARL, "Zoom", "Hold a key to look closer", "Hold Z to look closer, and turn the mouse wheel for more or less. The key can be changed in Minecraft's controls.", "zoomify", "ok_zoomer");

	private static final String ON = "on";

	final Item icon;
	final String label;
	/** What it is about, in a few words. */
	final String text;
	final String explanation;
	private final String key;
	/** Another mod that does the same. Both at once would get in each other's way. */
	private final String otherMod;
	private boolean isWanted;

	Extra(final String key, final Item icon, final String label, final String text, final String explanation, final String... otherMods) {
		this.key = key;
		this.icon = icon;
		this.label = label;
		this.text = text;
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
