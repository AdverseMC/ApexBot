package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/** What the {@link SettingsScreen} shows for one line of its list. To add one, put it into the list there. */
abstract class SettingsPart implements Edits {
	final SettingsScreen screen;
	final String name;

	SettingsPart(final SettingsScreen screen, final String name) {
		this.screen = screen;
		this.name = name;
	}

	/** At the right. */
	abstract DrawnList list();

	/** Called whenever the screen is opened, also when coming back from another one. */
	abstract void refresh();

	/** Puts the list into its place. */
	abstract void place(ScreenRectangle area);

	/** Below the names of the parts, or in the line with the button that closes the screen. Only there while this part is open. */
	List<AbstractWidget> sideWidgets() {
		return List.of();
	}

	/** @param x and y where the room for them starts */
	void placeSide(final int x, final int y, final ScreenRectangle area) {
	}
}
