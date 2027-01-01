package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A page, or a part of the settings, where nothing that is changed counts before the player applies it. */
interface Edits {
	/** More than this would not fit on small screens. */
	int MAX_LINES = 6;

	/** What was changed but not applied, in words, such as "All bots: Doors OFF". */
	List<String> edits();

	void applyEdits();

	/** Shows everything as it was. */
	void discardEdits();

	/** False while something is wrong with the edits, or while they cannot be sent. */
	default boolean canApply() {
		return true;
	}

	/** Call this after every change. */
	static void update(final MenuButton applyButton, final Edits edits) {
		applyButton.active = !edits.edits().isEmpty() && edits.canApply();
		applyButton.setMessage(Component.literal(edits.edits().isEmpty() ? "Nothing changed" : "Apply changes"));
	}

	/** Asks what to do with the edits first, if there are any. @param leaving goes on to wherever the player wants */
	static void leave(final Screen screen, final Edits edits, final Runnable leaving) {
		if (edits.edits().isEmpty()) {
			leaving.run();
			return;
		}

		Minecraft client = Minecraft.getInstance();
		client.gui.setScreen(new QuestionScreen(screen, "Apply your changes?", Component.literal(describe(edits.edits())).withColor(Style.PALE)).with("Apply", true, () -> {
			client.gui.setScreen(screen);
			edits.applyEdits();
			// Otherwise it now says why they could not be applied
			if (client.gui.screen() == screen) {
				leaving.run();
			}
		}).usable(edits.canApply()).with("Discard", false, () -> {
			client.gui.setScreen(screen);
			edits.discardEdits();
			leaving.run();
		}).withBack("Keep editing"));
	}

	private static String describe(final List<String> all) {
		String some = String.join("\n", all.subList(0, Math.min(all.size(), MAX_LINES)));
		return all.size() <= MAX_LINES ? some : some + "\nand " + (all.size() - MAX_LINES) + " more";
	}
}
