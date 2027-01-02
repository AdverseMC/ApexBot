package dev.apexbot.kit;

import com.mojang.brigadier.StringReader;
import dev.apexbot.config.Shelves;
import dev.apexbot.config.Shelves.Spot;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.HolderLookup;
import org.jspecify.annotations.Nullable;

/** The kits people have made, by name. The mod comes with none. They are in a file shared by all worlds, and in another one if the world has its own, see {@link Shelves}. */
public final class Kits {
	/** Commands cannot read spaces, so to them "My sword" is Mysword. That is why both are the same kit. */
	public static final Comparator<String> NAME_ORDER = Comparator.comparing(Kits::commandName, String.CASE_INSENSITIVE_ORDER);
	/** On the screen. Commands take longer ones too. */
	public static final int MAX_NAME_LENGTH = 32;

	private final Shelves<KitFile> files;

	public Kits(final Path path, final HolderLookup.Provider registries) {
		this(path, null, registries);
	}

	/** @param worldPath of the file that comes with the world. Null if there is none */
	public Kits(final Path path, final @Nullable Path worldPath, final HolderLookup.Provider registries) {
		this.files = new Shelves<>(new KitFile(path, registries), worldPath == null ? null : new KitFile(worldPath, registries));
	}

	/** Which name belongs to which of them. */
	public Shelves<?> shelves() {
		return this.files;
	}

	/** Those of the world first. */
	public List<String> names() {
		return this.files.names();
	}

	public boolean contains(final String name) {
		return this.files.contains(name);
	}

	/** Null if there is none, or it cannot be used, see {@link #problem(String)}. */
	public @Nullable Kit get(final String name) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().get(spot.name());
	}

	/** What is wrong with a kit that is in the file, or with the file itself. Null if nothing is. */
	public @Nullable String problem(final String name) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().problem(spot.name());
	}

	/**
	 * Replaces a kit, or adds one for all worlds.
	 *
	 * @return false if it could not be saved, so it will be gone after a restart
	 */
	public boolean put(final String name, final Kit kit) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().put(spot.name(), kit);
	}

	/** @return false if this could not be saved */
	public boolean remove(final String name) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().remove(spot.name());
	}

	/**
	 * Gives a kit that is there another name, which nobody else has. The icon stays.
	 *
	 * @param newName see {@link Shelves#renamed}
	 * @return false if this could not be saved
	 */
	public boolean rename(final String name, final String newName) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().rename(spot.name(), this.files.nameOnShelf(spot, newName));
	}

	/** Like {@link #rename}, but the old one stays too, and the new one is for all worlds. @param newName see {@link Shelves#newName} */
	public boolean duplicate(final String name, final String newName) {
		Spot<KitFile> spot = this.files.find(name);
		Spot<KitFile> copy = this.files.find(newName);
		return copy.shelf().putCopy(copy.name(), spot.shelf(), spot.name());
	}

	/** The id of the item that stands for a kit: the one that was chosen, or else the first one in it. */
	public String icon(final String name) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().icon(spot.name());
	}

	/** @return false if this could not be saved */
	public boolean setIcon(final String name, final String item) {
		Spot<KitFile> spot = this.files.find(name);
		return spot.shelf().setIcon(spot.name(), item);
	}

	/** Whether commands can read it as one word, once the spaces are gone. */
	public static boolean isValidName(final String name) {
		String word = commandName(name);
		return !word.isEmpty() && name.equals(name.strip()) && name.length() <= MAX_NAME_LENGTH && word.chars().allMatch(c -> StringReader.isAllowedInUnquotedString((char)c));
	}

	/** How to type it in a command. */
	public static String commandName(final String name) {
		return name.replace(" ", "");
	}

	public static boolean isSameName(final String name, final String other) {
		return NAME_ORDER.compare(name, other) == 0;
	}
}
