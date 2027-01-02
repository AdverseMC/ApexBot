package dev.apexbot.gui;

import dev.apexbot.practice.PracticeSetting;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A setting that is a number: an icon, a name, what it is now, and a slider. */
final class NumberRow extends DrawnList.Row {
	private static final int MARGIN = 3;

	private final PracticeSetting setting;
	private final ItemStack icon;
	private final IntConsumer changing;
	private final NumberSlider slider = new NumberSlider();
	private int value;

	/** @param changing gets the new value. {@link #show} has to be called after that */
	NumberRow(final PracticeSetting setting, final IntConsumer changing) {
		this.setting = setting;
		this.icon = BigIcon.item(setting.icon(), Optional.empty());
		this.changing = changing;
		this.slider.setTooltip(Tooltip.create(Component.literal(setting.explanation() + "\n\nAt first: " + setting.show(setting.defaultValue()))));
	}

	void show(final int now) {
		this.value = now;
		if (!this.slider.isHeld) {
			this.slider.show(now);
		}
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
		int x = this.getContentX();
		int y = this.getContentY();
		int width = this.getContentRight() - x;
		int sliderWidth = width / 2;
		Style.panel(graphics, x, y, width, BoxRow.HEIGHT);
		Style.entry(graphics, x, y, width - sliderWidth - 2 * MARGIN, this.icon, this.setting.label(), this.setting.show(this.slider.isHeld ? this.slider.number() : this.value), false);
		this.slider.setPosition(x + width - sliderWidth - MARGIN, y + MARGIN);
		this.slider.setWidth(sliderWidth);
		widgets.accept(this.slider);
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return List.of(this.slider);
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return List.of(this.slider);
	}

	/** Only counts once it is let go, because the server saves each change. */
	private final class NumberSlider extends DrawnSlider {
		private boolean isHeld;

		private NumberSlider() {
			super(0, MenuButton.HEIGHT - 1, CommonComponents.EMPTY, 0.0);
		}

		private void show(final int number) {
			PracticeSetting setting = NumberRow.this.setting;
			this.value = (double)(number - setting.min()) / (setting.max() - setting.min());
			this.updateMessage();
		}

		/** The closest step. */
		private int number() {
			PracticeSetting setting = NumberRow.this.setting;
			return setting.clamp(setting.min() + (int)Math.round(this.value * (setting.max() - setting.min()) / setting.step()) * setting.step());
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics) {
			Style.slider(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.value, this.isLit());
		}

		@Override
		public void onClick(final MouseButtonEvent event, final boolean isDouble) {
			this.isHeld = true;
			super.onClick(event, isDouble);
		}

		@Override
		public void onRelease(final MouseButtonEvent event) {
			super.onRelease(event);
			if (this.isHeld) {
				this.isHeld = false;
				NumberRow.this.changing.accept(this.number());
			}
		}

		/** The arrow keys go from step to step, not in pixels. */
		@Override
		public boolean keyPressed(final KeyEvent event) {
			if (this.canChangeValue && (event.isLeft() || event.isRight())) {
				PracticeSetting setting = NumberRow.this.setting;
				NumberRow.this.changing.accept(setting.clamp(this.number() + (event.isRight() ? setting.step() : -setting.step())));
				return true;
			}

			return super.keyPressed(event);
		}

		@Override
		protected void updateMessage() {
			this.setMessage(Component.literal(NumberRow.this.setting.label() + ": " + NumberRow.this.setting.show(this.number())));
		}

		@Override
		protected void applyValue() {
			// See onRelease
		}
	}
}
