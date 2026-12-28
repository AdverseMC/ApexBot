package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apexbot.build.Build;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** What a build looks like. */
final class PreviewScreen extends MenuScreen {
	private final BuildView view;
	private final LayerSlider slider;

	PreviewScreen(final MenuScreen lastScreen, final String name, final Build build) {
		super(lastScreen.page, lastScreen, "Build " + name);
		Minecraft minecraft = Minecraft.getInstance();
		this.view = new BuildView(name, build, minecraft.level.getBiome(minecraft.player.blockPosition()).value());
		this.slider = new LayerSlider(this.view, build.size().getY());
	}

	@Override
	void fill() {
		this.layout.addTitleHeader(this.title, this.font);
		this.layout.addToContents(this.view);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		footer.addChild(this.slider);
		footer.addChild(this.backButton(CommonComponents.GUI_BACK));
	}

	@Override
	protected void repositionElements() {
		this.view.setSize(this.width, this.layout.getContentHeight());
		super.repositionElements();
	}

	/** Minecraft only passes this on for the left mouse button. */
	@Override
	public boolean mouseDragged(final MouseButtonEvent event, final double x, final double y) {
		return event.button() == InputConstants.MOUSE_BUTTON_RIGHT && this.getFocused() == this.view ? this.view.mouseDragged(event, x, y) : super.mouseDragged(event, x, y);
	}

	/** How much of the build is shown, from the lowest layer up. */
	private static final class LayerSlider extends AbstractSliderButton {
		private final BuildView view;
		private final int max;

		private LayerSlider(final BuildView view, final int max) {
			super(0, 0, BUTTON_WIDTH, 20, CommonComponents.EMPTY, 1.0);
			this.view = view;
			this.max = max;
			this.active = max > 1;
			this.setTooltip(Tooltip.create(Component.literal("Shows only the lowest layers, to look inside")));
			this.updateMessage();
		}

		private int layers() {
			return 1 + (int)Math.round(this.value * (this.max - 1));
		}

		@Override
		protected void updateMessage() {
			this.setMessage(Component.literal(this.layers() == this.max ? "Layers: all" : "Layers: " + this.layers() + " of " + this.max));
		}

		@Override
		protected void applyValue() {
			this.view.setLayers(this.layers());
		}
	}
}
