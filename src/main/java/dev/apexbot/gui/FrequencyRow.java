package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** How often one bot, or several at once, use a move: a slider, and a button to leave it to the difficulty. */
final class FrequencyRow extends DrawnList.Row {
	static final int HEIGHT = 24;
	private static final int PADDING = 6;
	private static final int AUTO_WIDTH = 34;
	private static final int TEXT_WIDTH = 72;
	/** In seconds, from rarely to often. */
	private static final int[] STEPS = {120, 90, 60, 45, 30, 25, 20, 15, 12, 10, 8, 7, 6, 5, 4, 3, 2};

	private final FrequencySlider slider = new FrequencySlider();
	private final ChoiceButton autoButton;
	/** Gets the seconds, or 0 to leave it to the difficulty. */
	private final IntConsumer changing;
	private Entry entry;

	/**
	 * What a row is about.
	 *
	 * @param bots their names
	 * @param seconds null if it is not the same for all of them
	 * @param isAutomatic whether it is for all of them
	 */
	record Entry(String name, List<String> bots, @Nullable Integer seconds, boolean isAutomatic) {
	}

	FrequencyRow(final String move, final Entry entry, final IntConsumer changing) {
		this.changing = changing;
		this.autoButton = new ChoiceButton("Auto", AUTO_WIDTH, "As often as the difficulty says", () -> changing.accept(0));
		this.slider.setTooltip(Tooltip.create(Component.literal(
			"How often " + entry.name + (entry.bots.size() > 1 ? " use " : " uses ") + move + " in a fight, if it fits right then. Further right is more often"
		)));
		this.show(entry);
	}

	/** Takes over what has changed about the same bots. */
	void show(final Entry now) {
		this.entry = now;
		this.autoButton.setChosen(now.isAutomatic);
		if (!this.slider.isHeld) {
			this.slider.show(now.seconds);
		}
	}

	private String text() {
		if (this.slider.isHeld) {
			return "Every " + this.slider.seconds() + " s";
		}

		return this.entry.seconds == null ? "Different" : (this.entry.isAutomatic ? "About " : "Every ") + this.entry.seconds + " s";
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
		Font font = Minecraft.getInstance().font;
		int x = this.getContentX();
		int y = this.getContentY();
		int width = this.getContentRight() - x;
		Style.panel(graphics, x, y, width, HEIGHT);
		int nameWidth = (width - AUTO_WIDTH - TEXT_WIDTH - 3 * PADDING) * 2 / 5;
		graphics.text(font, Box.shorten(this.entry.name, nameWidth - PADDING), x + PADDING, y + 8, this.entry.bots.size() > 1 ? Style.GOLD : Style.WHITE);
		this.autoButton.setPosition(x + width - AUTO_WIDTH - 3, y + 3);
		int textLeft = this.autoButton.getX() - TEXT_WIDTH;
		graphics.text(font, this.text(), textLeft + PADDING, y + 8, this.entry.isAutomatic && !this.slider.isHeld ? Style.LILAC : Style.WHITE);
		this.slider.setPosition(x + PADDING + nameWidth, y + 3);
		this.slider.setWidth(textLeft - this.slider.getX());
		widgets.accept(this.slider);
		widgets.accept(this.autoButton);
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return List.of(this.slider, this.autoButton);
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return List.of(this.slider, this.autoButton);
	}

	/** Only counts once it is let go, because the server tells the others about each change. */
	private final class FrequencySlider extends DrawnSlider {
		private boolean isHeld;

		private FrequencySlider() {
			super(0, MenuButton.HEIGHT, CommonComponents.EMPTY, 0.5);
		}

		private void show(final @Nullable Integer seconds) {
			this.value = seconds == null ? 0.5 : (double)closest(seconds) / (STEPS.length - 1);
			this.setMessage(Component.literal(seconds == null ? "Different" : "Every " + seconds + " seconds"));
		}

		private static int closest(final int seconds) {
			int best = 0;
			for (int i = 1; i < STEPS.length; i++) {
				if (Math.abs(STEPS[i] - seconds) < Math.abs(STEPS[best] - seconds)) {
					best = i;
				}
			}

			return best;
		}

		private int step() {
			return (int)Math.round(this.value * (STEPS.length - 1));
		}

		private int seconds() {
			return STEPS[this.step()];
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
				FrequencyRow.this.changing.accept(this.seconds());
			}
		}

		/** The arrow keys go from step to step, not in pixels. */
		@Override
		public boolean keyPressed(final KeyEvent event) {
			if (this.canChangeValue && (event.isLeft() || event.isRight())) {
				FrequencyRow.this.changing.accept(STEPS[Math.clamp(this.step() + (event.isRight() ? 1 : -1), 0, STEPS.length - 1)]);
				return true;
			}

			return super.keyPressed(event);
		}

		@Override
		protected void updateMessage() {
			this.setMessage(Component.literal("Every " + this.seconds() + " seconds"));
		}

		@Override
		protected void applyValue() {
			// See onRelease
		}
	}
}
