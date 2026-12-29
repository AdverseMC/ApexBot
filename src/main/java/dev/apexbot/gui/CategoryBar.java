package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** The categories at the top of the {@link MainScreen}, with Minecraft's pictures of tabs. The one in the middle is bigger. */
final class CategoryBar {
	static final int HEIGHT = 24;
	private static final int SMALL_HEIGHT = 20;
	private static final int MAX_PADDING = 14;
	/** The pictures of closed tabs are empty at the top. */
	private static final int CLOSED_TOP = 4;
	private static final int MIDDLE_PADDING = 24;
	private static final int WHITE = -1;

	private final List<Category> categories;
	private final int middle;
	private final Consumer<Page> opening;
	private Category open;
	/** The line under the open one. */
	private final Glide lineLeft = new Glide();
	private final Glide lineWidth = new Glide();

	/**
	 * @param pages from left to right, with as many on the left of the middle as on the right
	 * @param opening gets the page somebody wants to see. Has to call {@link #show} if they may
	 */
	CategoryBar(final List<Page> pages, final Consumer<Page> opening) {
		this.categories = pages.stream().map(Category::new).toList();
		this.middle = pages.size() / 2;
		this.opening = opening;
		this.open = this.categories.get(this.middle);
	}

	void startWith(final Page page) {
		this.open = this.of(page);
	}

	private Category of(final Page page) {
		return this.categories.stream().filter(category -> category.page == page).findFirst().orElseThrow();
	}

	void show(final Page page) {
		this.open = this.of(page);
		this.lineLeft.go(this.open.lineLeft());
		this.lineWidth.go(this.open.textWidth());
	}

	List<Category> categories() {
		return this.categories;
	}

	/** Both sides are equally wide, so that the middle is in the middle. */
	void arrange(final int width) {
		Category big = this.categories.get(this.middle);
		List<Category> left = this.categories.subList(0, this.middle);
		List<Category> right = this.categories.subList(this.middle + 1, this.categories.size());
		big.setWidth(big.textWidth() + MIDDLE_PADDING);
		big.setPosition((width - big.getWidth()) / 2, 0);
		int side = Math.min(big.getX(), Math.max(textWidth(left), textWidth(right)) + this.middle * MAX_PADDING);
		place(left, big.getX() - side, side);
		place(right, big.getRight(), side);
		this.lineLeft.jump(this.open.lineLeft());
		this.lineWidth.jump(this.open.textWidth());
	}

	private static int textWidth(final List<Category> some) {
		return some.stream().mapToInt(Category::textWidth).sum();
	}

	private static void place(final List<Category> some, final int left, final int width) {
		int free = width - textWidth(some);
		int x = left;
		for (int i = 0; i < some.size(); i++) {
			// What cannot be divided evenly goes to the first ones
			int padding = (free + some.size() - 1 - i) / some.size();
			some.get(i).setWidth(some.get(i).textWidth() + padding);
			some.get(i).setPosition(x, HEIGHT - SMALL_HEIGHT);
			x += some.get(i).getWidth();
		}
	}

	private void open(final Category category) {
		if (category != this.open) {
			this.opening.accept(category.page);
		}
	}

	/** After the categories themselves. */
	void drawLines(final GuiGraphicsExtractor graphics, final int width) {
		int left = this.categories.getFirst().getX();
		int right = this.categories.getLast().getRight();
		GuiParts.drawHeaderLine(graphics, 0, HEIGHT - 2, left);
		GuiParts.drawHeaderLine(graphics, right, HEIGHT - 2, width - right);
		int lineX = (int)Math.round(this.lineLeft.now());
		graphics.fill(lineX, HEIGHT - 2, lineX + (int)Math.round(this.lineWidth.now()), HEIGHT - 1, WHITE);
	}

	/** As with Minecraft's own tabs: Ctrl and Tab for the next one, with Shift for the one before, and Ctrl and a number for that one. */
	boolean keyPressed(final KeyEvent event) {
		if (!event.hasControlDownWithQuirk()) {
			return false;
		}

		int last = this.categories.size() - 1;
		OptionalInt number = InputConstants.getKey(event).getNumericKeyValue();
		if (number.isPresent()) {
			this.open(this.categories.get(Math.clamp(Math.floorMod(number.getAsInt() - 1, 10), 0, last)));
			return true;
		} else if (event.isCycleFocus()) {
			this.open(this.categories.get(Math.floorMod(this.categories.indexOf(this.open) + (event.hasShiftDown() ? -1 : 1), last + 1)));
			return true;
		}

		return false;
	}

	final class Category extends DrawnButton {
		private static final Identifier CLOSED = Identifier.withDefaultNamespace("widget/tab");
		private static final Identifier CLOSED_LIT = Identifier.withDefaultNamespace("widget/tab_highlighted");
		private static final Identifier OPEN = Identifier.withDefaultNamespace("widget/tab_selected");
		private static final Identifier OPEN_LIT = Identifier.withDefaultNamespace("widget/tab_selected_highlighted");

		private final Page page;

		private Category(final Page page) {
			super(0, SMALL_HEIGHT, Component.literal(page.title));
			this.page = page;
		}

		private boolean isBig() {
			return CategoryBar.this.categories.indexOf(this) == CategoryBar.this.middle;
		}

		/** One step of the GUI scale bigger, because anything in between would look uneven. */
		private float scale() {
			int scale = Minecraft.getInstance().getWindow().getGuiScale();
			return this.isBig() ? (scale + 1.0F) / scale : 1.0F;
		}

		private int textWidth() {
			return Math.round(Minecraft.getInstance().font.width(this.getMessage()) * this.scale());
		}

		private int lineLeft() {
			return this.getX() + (this.getWidth() - this.textWidth()) / 2;
		}

		@Override
		public int getHeight() {
			return this.isBig() ? HEIGHT : SMALL_HEIGHT;
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			CategoryBar.this.open(this);
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			boolean isOpen = CategoryBar.this.open == this;
			Identifier picture = this.isLit() ? isOpen ? OPEN_LIT : CLOSED_LIT : isOpen ? OPEN : CLOSED;
			GuiParts.drawPicture(graphics, picture, this.getX(), this.getY(), this.getWidth(), this.getHeight());
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.pose().pushMatrix();
			int top = this.getY() + (CategoryBar.this.open == this ? 0 : CLOSED_TOP);
			graphics.pose().translate(this.getX() + this.getWidth() / 2.0F, (top + this.getBottom()) / 2.0F);
			graphics.pose().scale(this.scale(), this.scale());
			graphics.centeredText(Minecraft.getInstance().font, this.getMessage(), 0, -4, WHITE);
			graphics.pose().popMatrix();
		}
	}
}
