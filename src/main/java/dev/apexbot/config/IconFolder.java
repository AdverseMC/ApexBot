package dev.apexbot.config;

import com.mojang.brigadier.StringReader;
import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

/** Things that people have saved and that have icons in the menu: moves and builds. */
public abstract class IconFolder<T> extends JsonFolder<T> {
	/** On the screen. Commands take longer ones too. */
	public static final int MAX_NAME_LENGTH = 32;

	private final IconFile icons;

	/** @param iconFile its name. It is next to the folder */
	protected IconFolder(final Path folder, final String iconFile) {
		super(folder);
		this.icons = new IconFile(folder.resolveSibling(iconFile), String.CASE_INSENSITIVE_ORDER);
	}

	/** Whether commands can read it as one word. Nothing else can become the name of a file. */
	public static boolean isWord(final String name) {
		return !name.isEmpty() && name.length() <= MAX_NAME_LENGTH && name.chars().allMatch(c -> StringReader.isAllowedInUnquotedString((char)c));
	}

	/** The id of an item, or null if none was chosen. */
	public @Nullable String icon(final String name) {
		return this.icons.get(name);
	}

	/**
	 * @param item null for none
	 * @return false if this could not be saved
	 */
	public boolean setIcon(final String name, final @Nullable String item) {
		return this.icons.set(name, item);
	}

	/** The icon stays. */
	@Override
	public boolean rename(final String name, final String newName) {
		String icon = this.icons.get(name);
		return super.rename(name, newName) && this.icons.set(name, null) & this.icons.set(newName, icon);
	}

	@Override
	public boolean remove(final String name) {
		return super.remove(name) && this.icons.set(name, null);
	}
}
