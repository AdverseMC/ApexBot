package dev.apexbot.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;

/** A small screen with things to change, which only count once they are applied. */
abstract class EditScreen extends LayoutScreen implements Edits {
	private final Button applyButton = Edits.applyButton(this);

	EditScreen(final Screen lastScreen, final String title) {
		super(lastScreen, title);
	}

	/** The title at the top, and at the bottom the buttons to apply the changes and to go back. */
	@Override
	void addFrame() {
		this.layout.addTitleHeader(this.title, this.font);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		footer.addChild(this.applyButton);
		footer.addChild(this.backButton(CommonComponents.GUI_BACK));
	}

	/** Call this after every change. */
	void changed() {
		Edits.update(this.applyButton, this);
	}

	@Override
	public void onClose() {
		Edits.leave(this, this, super::onClose);
	}
}
