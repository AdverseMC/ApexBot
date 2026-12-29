package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A page or screen where nothing that is changed counts before the player applies it. */
interface Edits {
	int BUTTON_WIDTH = 100;

	/** What was changed but not applied, in words, such as "All bots: Doors OFF". */
	List<String> edits();

	void applyEdits();

	/** Shows everything as it was. */
	void discardEdits();

	/** False while something is wrong with the edits, or while they cannot be sent. */
	default boolean canApply() {
		return true;
	}

	/** Whoever has it must turn it on and off, see {@link #update}. */
	static Button applyButton(final Edits edits) {
		Button made = Button.builder(Component.literal("Apply changes"), button -> edits.applyEdits()).width(BUTTON_WIDTH).build();
		made.active = false;
		return made;
	}

	/** Call this after every change. */
	static void update(final Button applyButton, final Edits edits) {
		applyButton.active = !edits.edits().isEmpty() && edits.canApply();
	}

	/** Asks what to do with the edits first, if there are any. @param leaving goes on to wherever the player wants */
	static void leave(final Screen screen, final Edits edits, final Runnable leaving) {
		if (edits.edits().isEmpty()) {
			leaving.run();
		} else {
			Minecraft.getInstance().gui.setScreen(new LeaveScreen(screen, edits, leaving));
		}
	}
}
