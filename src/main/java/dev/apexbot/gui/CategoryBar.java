package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The categories at the top of the {@link MainScreen}, each with an icon above its name. */
final class CategoryBar {
	/** With the two lines below them. */
	static final int HEIGHT = 36;
	private static final int TAB_HEIGHT = HEIGHT - 2;
	private static final int MIDDLE_WIDTH = 57;
	/** Of a category beside the middle, without its text. In a narrow window, the one in the middle makes room for that. */
	private static final int MIN_PADDING = 8;
	private static final int ICON_TOP = 4;
	private static final int TEXT_TOP = 22;
	private static final int LINE_HEIGHT = 2;

	private final List<Category> categories;
	private final int middle;
	private final Consumer<Page> opening;
	private Category open;
	/** The line under the open one. */
	private final Glide lineLeft = new Glide();
	private final Glide lineWidth = new Glide();

	/**
	 * @param pages from left to right
	 * @param middle the one in the middle, however many there are on each side
	 * @param opening gets the page somebody wants to see. Has to call {@link #show} if they may
	 */
	CategoryBar(final List<Page> pages, final Page middle, final Consumer<Page> opening) {
		this.categories = pages.stream().map(Category::new).toList();
		this.middle = pages.indexOf(middle);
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
		this.lineLeft.go(this.open.getX());
		this.lineWidth.go(this.open.getWidth());
	}

	List<Category> categories() {
		return this.categories;
	}

	/** Both sides are equally wide, so that the middle is in the middle. */
	void arrange(final ScreenRectangle window) {
		int needed = Math.max(neededWidth(this.categories.subList(0, this.middle)), neededWidth(this.categories.subList(this.middle + 1, this.categories.size())));
		int side = Math.max((window.width() - MIDDLE_WIDTH) / 2, Math.min(needed, (window.width() - this.categories.get(this.middle).textWidth() - MIN_PADDING) / 2));
		place(this.categories.subList(0, this.middle), window.left(), window.top(), side);
		place(this.categories.subList(this.middle, this.middle + 1), window.left() + side, window.top(), window.width() - 2 * side);
		place(this.categories.subList(this.middle + 1, this.categories.size()), window.right() - side, window.top(), side);
		this.lineLeft.jump(this.open.getX());
		this.lineWidth.jump(this.open.getWidth());
	}

	private static int neededWidth(final List<Category> some) {
		return some.size() * MIN_PADDING + textWidth(some);
	}

	private static int textWidth(final List<Category> some) {
		return some.stream().mapToInt(Category::textWidth).sum();
	}

	private static void place(final List<Category> some, final int left, final int top, final int width) {
		int free = width - textWidth(some);
		int x = left;
		for (int i = 0; i < some.size(); i++) {
			// What cannot be divided evenly goes to the first ones
			int padding = (free + some.size() - 1 - i) / some.size();
			some.get(i).setWidth(some.get(i).textWidth() + padding);
			some.get(i).setPosition(x, top);
			x += some.get(i).getWidth();
		}
	}

	private void open(final Category category) {
		if (category != this.open) {
			this.opening.accept(category.page);
		}
	}

	/** After the categories themselves. */
	void drawLine(final GuiGraphicsExtractor graphics) {
		Style.mark(graphics, (int)Math.round(this.lineLeft.now()), this.open.getY() + HEIGHT - 3, (int)Math.round(this.lineWidth.now()), LINE_HEIGHT);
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
		private final Page page;
		private final ItemStack icon;

		private Category(final Page page) {
			super(0, TAB_HEIGHT, Component.literal(page.title));
			this.page = page;
			this.icon = MenuItems.of(page.icon);
		}

		private int textWidth() {
			return Minecraft.getInstance().font.width(this.getMessage());
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			CategoryBar.this.open(this);
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.choice(graphics, this.getX(), this.getY(), this.getWidth(), TAB_HEIGHT, CategoryBar.this.open == this, this.isLit(), 0);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			int middle = this.getX() + this.getWidth() / 2;
			graphics.item(this.icon, middle - 8, this.getY() + ICON_TOP);
			graphics.centeredText(Minecraft.getInstance().font, this.getMessage(), middle, this.getY() + TEXT_TOP, CategoryBar.this.open == this ? Style.GOLD : Style.WHITE);
		}
	}
}
