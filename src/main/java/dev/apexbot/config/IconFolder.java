package dev.apexbot.config;

import com.mojang.brigadier.StringReader;
import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

/** Things that people have saved and that have icons in the menu: moves and builds. */
public abstract class IconFolder<T> extends JsonFolder<T> {
	/** On the screen. Commands take longer ones too. */
	public static final int MAX_NAME_LENGTH = 32;

	private final IconFile icons;
	/** Null if there is no world. */
	private final @Nullable IconFile worldIcons;

	/**
	 * @param worldFolder where the world has its own. Null if there is no world
	 * @param iconFile its name. It is next to the folder
	 */
	protected IconFolder(final Path folder, final @Nullable Path worldFolder, final String iconFile) {
		super(folder, worldFolder);
		this.icons = new IconFile(folder.resolveSibling(iconFile), String.CASE_INSENSITIVE_ORDER);
		this.worldIcons = worldFolder == null ? null : new IconFile(worldFolder.resolveSibling(iconFile), String.CASE_INSENSITIVE_ORDER);
	}

	private IconFile icons(final String name) {
		return this.worldIcons != null && this.folders().isInWorld(name) ? this.worldIcons : this.icons;
	}
	/** Whether commands can read it as one word. Nothing else can become the name of a file. */
	public static boolean isWord(final String name) {
		return !name.isEmpty() && name.length() <= MAX_NAME_LENGTH && name.chars().allMatch(c -> StringReader.isAllowedInUnquotedString((char)c));
	}

	/** The id of an item, or null if none was chosen. */
	public @Nullable String icon(final String name) {
		return this.icons(name).get(this.folders().find(name).name());
	}

	/**
	 * @param item null for none
	 * @return false if this could not be saved
	 */
	public boolean setIcon(final String name, final @Nullable String item) {
		return this.icons(name).set(this.folders().find(name).name(), item);
	}

	/** The icon stays. */
	@Override
	public boolean rename(final String name, final String newName) {
		Shelves.Spot<Folder> spot = this.folders().find(name);
		String after = this.folders().nameOnShelf(spot, newName);
		IconFile file = this.icons(name);
		String icon = file.get(spot.name());
		return super.rename(name, newName) && file.set(spot.name(), null) & file.set(after, icon);
	}

	@Override
	public boolean remove(final String name) {
		String known = this.folders().find(name).name();
		IconFile file = this.icons(name);
		return super.remove(name) && file.set(known, null);
	}
}
