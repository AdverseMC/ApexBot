package dev.apexbot.gui;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/**
 * A search box that shows all choices below it when it is clicked, and fewer while somebody types. Closed, it shows what is chosen.
 * The page it is on has to add {@link #box}, {@link #arrow} and, after everything it covers, {@link #choices}, and to hand it
 * the clicks and keys first. What is below should not be active while it is open, or it would get the clicks.
 */
final class SearchDropdown {
	private static final int ROW_HEIGHT = 20;
	private static final int MAX_ROWS = 8;
	/** Above and below the choices. */
	private static final int PADDING = 4;
	private static final int ARROW_MARGIN = 6;

	final EditBox box;
	final StringWidget arrow;
	final Choices choices = new Choices();
	private final Font font = Minecraft.getInstance().font;
	private final Screen screen;
	private final String textIfNone;
	private final Consumer<String> choosing;
	private final Consumer<Boolean> opening;
	private List<String> options = List.of();
	private List<String> matching = List.of();
	private String chosen = "";
	/** The one that Enter takes. */
	private int marked;
	private int maxHeight;
	private boolean isOpen;

	/**
	 * @param textIfNone shown if nothing matches what was typed
	 * @param choosing gets what was chosen, which is one of the options
	 * @param opening gets whether it is open now, whenever that has changed
	 */
	SearchDropdown(final Screen screen, final int width, final String name, final String textIfNone, final Consumer<String> choosing, final Consumer<Boolean> opening) {
		this.screen = screen;
		this.textIfNone = textIfNone;
		this.choosing = choosing;
		this.opening = opening;
		this.arrow = new StringWidget(Component.literal("▼"), this.font);
		this.box = new EditBox(this.font, width, 20, Component.literal(name)) {
			@Override
			public void setFocused(final boolean focused) {
				super.setFocused(focused);
				if (focused) {
					SearchDropdown.this.open();
				}
			}
		};
		this.box.setResponder(text -> this.search());
	}

	boolean isOpen() {
		return this.isOpen;
	}

	void setOptions(final List<String> newOptions, final String newChosen) {
		boolean isSame = newOptions.equals(this.options);
		this.options = newOptions;
		this.chosen = newChosen;
		if (!this.isOpen) {
			this.box.setValue(newChosen);
		} else if (!isSame) {
			this.search();
		}
	}

	private void open() {
		if (!this.isOpen) {
			this.isOpen = true;
			this.choices.setShown(true);
			this.box.setValue("");
			this.search();
			this.mark(Math.max(this.matching.indexOf(this.chosen), 0));
			this.opening.accept(true);
		}
	}

	private void close() {
		this.isOpen = false;
		this.choices.setShown(false);
		this.box.setValue(this.chosen);
		this.screen.setFocused(null);
		this.opening.accept(false);
	}

	private void choose(final String option) {
		this.chosen = option;
		this.close();
		this.choosing.accept(option);
	}

	private void search() {
		if (this.isOpen) {
			String typed = this.box.getValue().strip().toLowerCase(Locale.ROOT);
			this.matching = this.options.stream().filter(option -> option.toLowerCase(Locale.ROOT).contains(typed)).toList();
			this.choices.show();
			this.mark(0);
		}
	}

	private void mark(final int index) {
		if (!this.matching.isEmpty()) {
			this.marked = Math.floorMod(index, this.matching.size());
			this.choices.mark();
		}
	}

	/** @param bottom how far down the choices may go */
	void place(final int x, final int y, final int bottom) {
		this.box.setPosition(x, y);
		this.arrow.setPosition(this.box.getRight() - this.arrow.getWidth() - ARROW_MARGIN, y + 6);
		this.maxHeight = bottom - this.box.getBottom() - 1;
		this.choices.fit();
	}

	/** @return whether nobody else should get this click */
	boolean mouseClicked(final double x, final double y) {
		if (!this.isOpen || this.box.isMouseOver(x, y) || this.choices.isMouseOver(x, y)) {
			return false;
		}

		this.close();
		return true;
	}

	/** @return whether nobody else should get this key */
	boolean keyPressed(final KeyEvent event) {
		if (!this.isOpen) {
			// Chosen, but still in the box
			if (this.box.isFocused()) {
				this.open();
			}

			return false;
		} else if (event.isEscape()) {
			this.close();
			return true;
		} else if (event.isUp() || event.isDown()) {
			this.mark(this.marked + (event.isDown() ? 1 : -1));
			return true;
		} else if (event.isConfirmation()) {
			if (!this.matching.isEmpty()) {
				this.choose(this.matching.get(this.marked));
			}

			return true;
		} else if (!this.box.isFocused()) {
			// After scrolling with the mouse
			this.screen.setFocused(this.box);
		}

		return false;
	}

	/** The choices, on a background like that of the box. */
	final class Choices extends DrawnList {
		private Choices() {
			super(Minecraft.getInstance(), 0, 0, 0, ROW_HEIGHT);
			this.visible = false;
		}

		private void setShown(final boolean isShown) {
			this.visible = isShown;
		}

		private void show() {
			this.setFocused(null);
			this.clearEntries();
			if (SearchDropdown.this.matching.isEmpty()) {
				this.addEntry(new TextRow(SearchDropdown.this.font, Component.literal(SearchDropdown.this.textIfNone), Integer.MAX_VALUE, 4));
			}

			SearchDropdown.this.matching.forEach(option -> this.addEntry(new ChoiceRow(option)));
			this.fit();
			this.setScrollAmount(0.0);
		}

		private void fit() {
			int height = Math.min(Math.min(this.children().size(), MAX_ROWS) * ROW_HEIGHT + PADDING, SearchDropdown.this.maxHeight);
			this.updateSizeAndPosition(SearchDropdown.this.box.getWidth() - 2, height, SearchDropdown.this.box.getX() + 1, SearchDropdown.this.box.getBottom());
		}

		/** Looks like a button under the mouse. */
		private void mark() {
			for (int i = 0; i < this.children().size(); i++) {
				if (this.children().get(i) instanceof ChoiceRow row) {
					row.button.setFocused(i == SearchDropdown.this.marked);
				}
			}

			this.scrollToEntry(this.children().get(SearchDropdown.this.marked));
		}

		@Override
		public int getRowWidth() {
			return this.width - 2 * SCROLLBAR_WIDTH - 4;
		}

		@Override
		protected int scrollBarX() {
			return this.getRight() - SCROLLBAR_WIDTH - 1;
		}

		@Override
		protected void extractListBackground(final GuiGraphicsExtractor graphics) {
			// The border is outside, where the choices cannot cover it
			GuiParts.drawBox(graphics, this.getX() - 1, this.getY() - 1, this.width + 2, this.height + 2);
		}

		@Override
		protected void extractListSeparators(final GuiGraphicsExtractor graphics) {
			// The box has a border
		}

		@Override
		void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		}
	}

	private final class ChoiceRow extends DrawnList.Row {
		private final Button button;

		private ChoiceRow(final String option) {
			this.button = Button.builder(Component.literal(option), pressed -> SearchDropdown.this.choose(option)).size(SearchDropdown.this.choices.getRowWidth() - 4, ROW_HEIGHT - 2).build();
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			this.button.setPosition(this.getContentX(), this.getY() + 1);
			widgets.accept(this.button);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(this.button);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(this.button);
		}
	}
}
