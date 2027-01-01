package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A box to type in, with suggestions below it that look and work like those for commands. Closed, it shows what is chosen.
 * The page it is on has to add {@link #frame}, {@link #box} and, after everything it covers, {@link #suggestions}, and to hand it
 * the clicks and keys first. What is below should not be active while it is open, or it would get the clicks.
 */
final class SuggestBox {
	private static final int HEIGHT = 18;
	private static final int TEXT_LEFT = 7;
	private static final int TEXT_TOP = 5;
	private static final int TEXT_HEIGHT = 9;
	private static final int MAX_LENGTH = 64;
	/** Of the part with the arrow. */
	private static final int ARROW_WIDTH = 14;
	/** These are as in the chat. */
	private static final int ROW_HEIGHT = 12;
	private static final int MAX_ROWS = 10;
	/** There can be hundreds of names, and the list would cover what is below. The arrow keys and the mouse wheel lead to the others. */
	private static final int MAX_NAMES = 1;
	private static final int BACKGROUND = 0xD0000000;
	private static final int MARKED = 0xFFFFFF00;
	private static final int NOT_MARKED = 0xFFAAAAAA;
	private static final int WRONG = 0xFFFF5555;

	/**
	 * @param rest what is not typed yet of it
	 * @param whole what the box says with it
	 * @param isStart whether something has to follow
	 */
	record Suggestion(String text, String rest, String whole, boolean isStart) {
	}

	/** What the box is on. */
	final Frame frame = new Frame();
	final EditBox box;
	final Suggestions suggestions = new Suggestions();
	private final Font font = Minecraft.getInstance().font;
	private final Screen screen;
	private final Function<String, List<Suggestion>> suggesting;
	private final Function<String, String> checking;
	private final Consumer<String> choosing;
	private final Consumer<Boolean> opening;
	private List<Suggestion> matching = List.of();
	private String chosen = "";
	/** Why what was typed cannot be chosen, or nothing. */
	private String problem = "";
	/** The suggestion that Tab and Enter take. */
	private int marked;
	/** The first one that is shown, if there are too many. */
	private int first;
	private boolean isOpen;

	/**
	 * @param suggesting gets what was typed, and says what fits to it
	 * @param checking gets what was typed, and says why it cannot be chosen, or nothing if it can
	 * @param choosing gets what was typed if it can be chosen. It has to call {@link #setChosen}
	 * @param opening gets whether it is open now, whenever that has changed
	 */
	SuggestBox(
		final Screen screen, final int width, final String name, final Function<String, List<Suggestion>> suggesting, final Function<String, String> checking, final Consumer<String> choosing,
		final Consumer<Boolean> opening
	) {
		this.screen = screen;
		this.suggesting = suggesting;
		this.checking = checking;
		this.choosing = choosing;
		this.opening = opening;
		this.box = new EditBox(this.font, width, TEXT_HEIGHT, Component.literal(name)) {
			@Override
			public void setFocused(final boolean focused) {
				super.setFocused(focused);
				if (focused) {
					SuggestBox.this.open();
				}
			}
		};
		this.box.setBordered(false);
		this.box.setMaxLength(MAX_LENGTH);
		this.box.setTextColor(Style.WHITE);
		this.box.setResponder(text -> this.typed());
	}

	/** Shows the beginning if not all of it fits. */
	private void showChosen() {
		this.box.setValue(this.chosen);
		this.box.moveCursorToStart(false);
	}

	/** What it shows while it is closed. Call this too when there is something else to suggest. */
	void setChosen(final String newChosen) {
		this.chosen = newChosen;
		if (!this.isOpen) {
			this.showChosen();
		} else if (this.problem.isEmpty()) {
			String before = this.matching.isEmpty() ? "" : this.matching.get(this.marked).whole;
			this.matching = this.suggesting.apply(this.box.getValue());
			this.mark(Math.max(this.matching.stream().map(Suggestion::whole).toList().indexOf(before), 0));
		}
	}

	private void open() {
		if (!this.isOpen) {
			this.isOpen = true;
			this.box.setValue("");
			this.typed();
			this.opening.accept(true);
		}
	}

	private void close() {
		this.isOpen = false;
		this.typed();
		this.showChosen();
		this.screen.setFocused(null);
		this.opening.accept(false);
	}

	/** Shows what fits to the text now. */
	private void typed() {
		this.matching = this.isOpen ? this.suggesting.apply(this.box.getValue()) : List.of();
		this.first = 0;
		this.setProblem("");
		// Somebody whose whole name was typed comes before those with a longer one
		this.mark(Math.max(this.matching.stream().map(Suggestion::rest).toList().indexOf(""), 0));
	}

	private void setProblem(final String newProblem) {
		this.problem = newProblem;
		this.box.setTextColor(newProblem.isEmpty() ? Style.WHITE : WRONG);
		this.suggestions.fit();
	}

	private void mark(final int index) {
		if (this.matching.isEmpty()) {
			this.marked = 0;
			this.box.setSuggestion(null);
		} else {
			this.marked = Math.floorMod(index, this.matching.size());
			this.scrollTo(Math.clamp(this.first, this.marked - this.maxRows() + 1, this.marked));
			// In gray behind the cursor
			this.box.setSuggestion(this.matching.get(this.marked).rest);
		}

		this.suggestions.fit();
	}

	private void scrollTo(final int row) {
		this.first = Math.clamp(row, 0, Math.max(this.matching.size() - this.maxRows(), 0));
	}

	private int maxRows() {
		return this.matching.stream().anyMatch(Suggestion::isStart) ? MAX_ROWS : MAX_NAMES;
	}

	private void take(final Suggestion suggestion) {
		if (suggestion.isStart) {
			this.box.setValue(suggestion.whole);
		} else {
			this.choose(suggestion.whole);
		}
	}

	private void choose(final String text) {
		this.close();
		this.choosing.accept(text);
	}

	private void confirm() {
		if (!this.matching.isEmpty()) {
			this.take(this.matching.get(this.marked));
			return;
		}

		String text = this.box.getValue();
		String found = this.checking.apply(text);
		if (found.isEmpty()) {
			this.choose(text);
		} else {
			this.setProblem(found);
		}
	}

	void place(final int x, final int y, final int width) {
		this.frame.setPosition(x, y);
		this.frame.setWidth(width);
		this.box.setPosition(x + TEXT_LEFT, y + TEXT_TOP);
		this.box.setWidth(width - TEXT_LEFT - ARROW_WIDTH);
		this.suggestions.fit();
		if (!this.isOpen) {
			this.showChosen();
		}
	}

	/** A click elsewhere takes what was typed, if that is somebody. @return whether nobody else should get this click */
	boolean mouseClicked(final double x, final double y) {
		if (!this.isOpen || this.box.isMouseOver(x, y) || this.suggestions.isMouseOver(x, y)) {
			return false;
		}

		String text = this.box.getValue();
		if (this.checking.apply(text).isEmpty()) {
			this.choose(text);
		} else {
			this.close();
		}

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
		} else if (event.key() == InputConstants.KEY_TAB) {
			if (!this.matching.isEmpty()) {
				this.take(this.matching.get(this.marked));
			}

			return true;
		} else if (event.isConfirmation()) {
			this.confirm();
			return true;
		}

		return false;
	}

	/** Around the box, with the arrow. A click anywhere on it opens the suggestions. */
	final class Frame extends DrawnButton {
		private Frame() {
			super(0, HEIGHT, CommonComponents.EMPTY);
		}

		/** The box has its own clicks. */
		@Override
		public boolean isMouseOver(final double x, final double y) {
			return super.isMouseOver(x, y) && !SuggestBox.this.box.isMouseOver(x, y);
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			SuggestBox.this.screen.setFocused(SuggestBox.this.box);
		}

		@Override
		public boolean shouldTakeFocusAfterInteraction() {
			return false;
		}

		/** With the keyboard, one gets to the box itself. */
		@Override
		public @Nullable ComponentPath nextFocusPath(final FocusNavigationEvent event) {
			return null;
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.panel(graphics, this.getX(), this.getY(), this.getWidth(), HEIGHT, this.isHovered(), SuggestBox.this.isOpen);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			Style.arrow(graphics, this.getRight() - ARROW_WIDTH, this.getY() + 7);
		}
	}

	/** Below the box, or there is why something cannot be chosen. */
	final class Suggestions extends DrawnWidget {
		private int lastMouseX;
		private int lastMouseY;

		private Suggestions() {
			super(0, 0, CommonComponents.EMPTY);
			this.visible = false;
		}

		/** What it says now, each in a row of its own. */
		private List<String> rows() {
			return SuggestBox.this.problem.isEmpty() ? SuggestBox.this.matching.stream().skip(SuggestBox.this.first).limit(SuggestBox.this.maxRows()).map(Suggestion::text).toList() : List.of(SuggestBox.this.problem);
		}

		/** How much was typed before the word that is suggested, which the suggestions are below. */
		private int wordStart() {
			if (!SuggestBox.this.problem.isEmpty() || SuggestBox.this.matching.isEmpty()) {
				return 0;
			}

			Suggestion suggestion = SuggestBox.this.matching.getFirst();
			return Math.max(SuggestBox.this.box.getValue().length() - suggestion.text.length() + suggestion.rest.length(), 0);
		}

		private void fit() {
			List<String> rows = this.rows();
			this.visible = !rows.isEmpty();
			this.active = this.visible && SuggestBox.this.problem.isEmpty();
			this.setWidth(rows.stream().mapToInt(SuggestBox.this.font::width).max().orElse(0) + 1);
			this.setHeight(rows.size() * ROW_HEIGHT);
			this.setMessage(Component.literal(String.join(", ", rows)));
			int left = SuggestBox.this.font.width(SuggestBox.this.box.getValue().substring(0, this.wordStart()));
			this.setPosition(SuggestBox.this.frame.getX() + TEXT_LEFT - 1 + left, SuggestBox.this.frame.getY() + HEIGHT + 1);
		}

		private int rowAt(final double y) {
			return Math.clamp(SuggestBox.this.first + (int)(y - this.getY()) / ROW_HEIGHT, 0, Math.max(SuggestBox.this.matching.size() - 1, 0));
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			// Only when it moves, so that a mouse that lies there does not disturb the arrow keys
			if ((mouseX != this.lastMouseX || mouseY != this.lastMouseY) && this.isMouseOver(mouseX, mouseY)) {
				SuggestBox.this.mark(this.rowAt(mouseY));
			}

			this.lastMouseX = mouseX;
			this.lastMouseY = mouseY;
			List<String> rows = this.rows();
			graphics.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), BACKGROUND);
			for (int i = 0; i < rows.size(); i++) {
				int color = !SuggestBox.this.problem.isEmpty() ? WRONG : SuggestBox.this.first + i == SuggestBox.this.marked ? MARKED : NOT_MARKED;
				graphics.text(SuggestBox.this.font, rows.get(i), this.getX() + 1, this.getY() + 2 + i * ROW_HEIGHT, color);
			}

			if (SuggestBox.this.first > 0) {
				this.drawDots(graphics, this.getY() - 1);
			}

			if (SuggestBox.this.problem.isEmpty() && SuggestBox.this.first + rows.size() < SuggestBox.this.matching.size()) {
				this.drawDots(graphics, this.getBottom());
			}
		}

		/** There are more in this direction. */
		private void drawDots(final GuiGraphicsExtractor graphics, final int y) {
			graphics.fill(this.getX(), y, this.getRight(), y + 1, BACKGROUND);
			for (int x = this.getX(); x < this.getRight(); x += 2) {
				graphics.fill(x, y, x + 1, y + 1, Style.WHITE);
			}
		}

		@Override
		public boolean mouseScrolled(final double x, final double y, final double sideways, final double amount) {
			SuggestBox.this.scrollTo(SuggestBox.this.first - (int)Math.signum(amount));
			SuggestBox.this.mark(this.rowAt(y));
			return true;
		}

		@Override
		public void onClick(final MouseButtonEvent event, final boolean isDoubleClick) {
			SuggestBox.this.take(SuggestBox.this.matching.get(this.rowAt(event.y())));
		}

		/** The box keeps it, to go on typing. */
		@Override
		public boolean shouldTakeFocusAfterInteraction() {
			return false;
		}

		@Override
		public @Nullable ComponentPath nextFocusPath(final FocusNavigationEvent event) {
			return null;
		}
	}
}
