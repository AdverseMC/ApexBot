package dev.apexbot.gui;

import dev.apexbot.config.Shelves;
import dev.apexbot.build.Build;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** What a build looks like. */
final class PreviewScreen extends LayoutScreen {
	private final BuildView view;
	private final LayerSlider slider;

	PreviewScreen(final Screen lastScreen, final String name, final Build build) {
		super(lastScreen, "Build " + Shelves.bare(name));
		Minecraft minecraft = Minecraft.getInstance();
		this.view = new BuildView(name, build, minecraft.level.getBiome(minecraft.player.blockPosition()).value());
		this.slider = new LayerSlider(this.view, build.size().getY());
	}

	@Override
	void fill() {
		this.contents.addChild(this.view);
		this.fillWith(area -> {
			this.view.setSize(area.width(), area.height());
			this.view.setPosition(area.left(), area.top());
		});
		this.footer.addChild(this.slider.text);
		this.footer.addChild(this.slider);
		this.footer.addChild(this.backButton("Back"));
	}

	/** How much of the build is shown, from the lowest layer up. */
	private static final class LayerSlider extends DrawnSlider {
		private static final int WIDTH = 106;

		/** Beside it, and not a part of it: a click there should not move the slider. */
		private final LayerText text = new LayerText();
		private final BuildView view;
		private final int max;

		private LayerSlider(final BuildView view, final int max) {
			super(WIDTH, MenuButton.HEIGHT, CommonComponents.EMPTY, 1.0);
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
		void draw(final GuiGraphicsExtractor graphics) {
			Style.slider(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.value, this.isLit());
		}

		@Override
		protected void updateMessage() {
			this.setMessage(Component.literal(this.layers() == this.max ? "Layers: all" : "Layers: " + this.layers() + " of " + this.max));
			this.text.setMessage(this.getMessage());
		}

		@Override
		protected void applyValue() {
			this.view.setLayers(this.layers());
		}
	}

	/** How many layers are shown. */
	private static final class LayerText extends DrawnWidget {
		private static final int WIDTH = 78;

		private LayerText() {
			super(WIDTH, MenuButton.HEIGHT, CommonComponents.EMPTY);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.text(Minecraft.getInstance().font, this.getMessage(), this.getX(), this.getY() + 5, Style.WHITE);
		}
	}
}
