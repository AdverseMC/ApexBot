package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Asks whether to apply or discard what was changed, when the player leaves without doing either. See {@link Edits#leave}. */
final class LeaveScreen extends ConfirmScreen {
	/** More than this would not fit on small screens. */
	private static final int MAX_LINES = 6;
	private static final int BUTTON_WIDTH = 100;

	private final Screen screen;
	private final Edits edits;

	LeaveScreen(final Screen screen, final Edits edits, final Runnable leaving) {
		super(isApplying -> {
			Minecraft client = Minecraft.getInstance();
			client.gui.setScreen(screen);
			if (isApplying) {
				edits.applyEdits();
			} else {
				edits.discardEdits();
			}

			// Otherwise it now says why they could not be applied
			if (client.gui.screen() == screen) {
				leaving.run();
			}
		}, Component.literal("Apply your changes?"), Component.literal(describe(edits.edits())), Component.literal("Apply"), Component.literal("Discard"));
		this.screen = screen;
		this.edits = edits;
	}

	private static String describe(final List<String> all) {
		String some = String.join("\n", all.subList(0, Math.min(all.size(), MAX_LINES)));
		return all.size() <= MAX_LINES ? some : some + "\nand " + (all.size() - MAX_LINES) + " more";
	}

	/** Narrower than Minecraft's, so that there is room for three. */
	@Override
	protected void addButtons(final LinearLayout buttons) {
		this.yesButton = buttons.addChild(Button.builder(this.yesButtonComponent, button -> this.callback.accept(true)).width(BUTTON_WIDTH).build());
		this.yesButton.active = this.edits.canApply();
		this.noButton = buttons.addChild(Button.builder(this.noButtonComponent, button -> this.callback.accept(false)).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Keep editing"), button -> this.goBack()).width(BUTTON_WIDTH).build());
	}

	private void goBack() {
		this.minecraft.gui.setScreen(this.screen);
	}

	/** Minecraft would take escape for a no, and everything would be lost. */
	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.isEscape()) {
			this.goBack();
			return true;
		}

		return super.keyPressed(event);
	}
}
