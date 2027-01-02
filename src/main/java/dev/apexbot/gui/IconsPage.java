package dev.apexbot.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Boxes with icons, and at the right everything about the selected one. @param <T> what the server tells about one of them */
abstract class IconsPage<T> extends BoxesPage {
	private static final int PANEL_WIDTH = 120;
	/** On both sides of the buttons in the panel. */
	static final int MARGIN = 6;
	private static final int BUTTON_WIDTH = PANEL_WIDTH - 2 * MARGIN;
	/** From one button to the next. */
	private static final int BUTTON_STEP = MenuButton.HEIGHT + 1;
	private static final int NAME_LEFT = 36;

	private final WidgetGrid grid = new WidgetGrid(IconBox.WIDTH, IconBox.HEIGHT, true);
	private final Panel panel = new Panel();
	/** Below each other, some of them two in a row. */
	private final List<List<MenuButton>> buttons = new ArrayList<>();
	private List<T> entries = List.of();
	private ScreenRectangle area = ScreenRectangle.empty();
	private boolean isKnown;
	private String selected = "";

	IconsPage(final MainScreen screen, final String title, final Item icon, final String createText, final String createTooltip, final int createWidth) {
		super(screen, title, icon, createText, createTooltip, createWidth);
		this.layout.addChild(this.grid);
		this.layout.addChild(this.panel);
	}

	/** Without a button to create another. */
	IconsPage(final MainScreen screen, final String title, final Item icon) {
		super(screen, title, icon);
		this.layout.addChild(this.grid);
		this.layout.addChild(this.panel);
	}

	/** By which the server knows it. */
	abstract String name(T entry);

	/** What people see. */
	abstract String title(T entry);

	/** What one of them is called, such as "kit". */
	abstract String kind();

	abstract ItemStack icon(T entry);

	/** Whether it came with this world. Otherwise it is there for all. */
	boolean isOfWorld(final T entry) {
		return false;
	}

	/** Why it cannot be used. */
	abstract Optional<String> problem(T entry);

	abstract IconBox box(T entry, BooleanSupplier isSelected, Runnable selecting);

	/** Below the name. Empty for nothing. */
	abstract String subtitle(T entry);

	/** Everything between the name and the buttons. @param bottom how far down there is room */
	abstract void drawDetails(GuiGraphicsExtractor graphics, T entry, int x, int y, int bottom, int mouseX, int mouseY);

	final int detailsWidth() {
		return BUTTON_WIDTH;
	}

	/** Another one was selected, or the server has told about all of them again. */
	void selectedAgain() {
	}

	/** Adds buttons next to each other at the bottom of the panel. */
	final void addButtons(final MenuButton... row) {
		for (MenuButton button : row) {
			button.setWidth((BUTTON_WIDTH - (row.length - 1) * 2) / row.length);
			this.layout.addChild(button);
		}

		this.buttons.add(List.of(row));
		this.updateButtons();
	}

	/** Whether a button can be used for what is broken too. */
	boolean canUse(final MenuButton button, final T entry) {
		return this.problem(entry).isEmpty();
	}

	private void updateButtons() {
		T entry = this.selected();
		this.buttons.forEach(row -> row.forEach(button -> {
			GuiParts.setVisible(button, entry != null);
			button.active = entry != null && this.canUse(button, entry);
		}));
	}

	/** Null if there are none. */
	final @Nullable T selected() {
		return this.entries.stream().filter(entry -> this.name(entry).equals(this.selected)).findFirst().orElse(null);
	}

	private void select(final String name) {
		if (!name.equals(this.selected)) {
			this.selected = name;
			this.selectedAgain();
			this.updateButtons();
		}
	}

	/**
	 * @param problem why there are none to show
	 * @param textIfEmpty shown if there are none, but no problem either
	 */
	final void showAll(final Optional<String> problem, final List<T> now, final String textIfEmpty) {
		boolean isSame = this.isKnown && !now.isEmpty() && now.equals(this.entries);
		boolean isOtherLayout = now.isEmpty() != this.entries.isEmpty();
		this.isKnown = problem.isEmpty();
		this.entries = now;
		this.setCanCreate(this.isKnown);
		if (this.selected() == null) {
			this.selected = now.isEmpty() ? "" : this.name(now.getFirst());
		}

		if (isOtherLayout) {
			this.doLayout(this.area);
		}

		// New boxes would lose what is selected with the keyboard
		if (!isSame) {
			this.grid.show(this.kind(), this.boxes(now, true), this.boxes(now, false), emptyText(problem, textIfEmpty));
		}

		this.selectedAgain();
		this.updateButtons();
	}

	private List<IconBox> boxes(final List<T> all, final boolean isOfWorld) {
		return all.stream().filter(entry -> this.isOfWorld(entry) == isOfWorld)
			.map(entry -> this.box(entry, () -> this.name(entry).equals(this.selected), () -> this.select(this.name(entry))))
			.toList();
	}

	/** Those the server has told of. */
	final List<T> entries() {
		return this.entries;
	}

	/** Whether the server has told. */
	final boolean isKnown() {
		return this.isKnown;
	}

	@Override
	void doLayout(final ScreenRectangle newArea) {
		this.area = newArea;
		// Without any, there is nothing to say about the selected one
		int width = this.area.width() - (this.entries.isEmpty() ? 0 : PANEL_WIDTH + GAP);
		this.placeTop(this.area.left(), this.area.top(), width);
		this.grid.place(new ScreenRectangle(this.area.left(), this.area.top() + TOP_HEIGHT, width, this.area.height() - TOP_HEIGHT));
		this.panel.setPosition(this.area.right() - PANEL_WIDTH, this.area.top());
		this.panel.setSize(PANEL_WIDTH, this.area.height());
		int y = this.buttonsTop();
		for (List<MenuButton> row : this.buttons) {
			int x = this.panel.getX() + MARGIN;
			for (MenuButton button : row) {
				button.setPosition(x, y);
				x = button.getRight() + 2;
			}

			y += BUTTON_STEP;
		}
	}

	private int buttonsTop() {
		return this.panel.getBottom() - MARGIN + 1 - this.buttons.size() * BUTTON_STEP;
	}

	private final class Panel extends DrawnWidget {
		private Panel() {
			super(PANEL_WIDTH, 0, CommonComponents.EMPTY);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			T entry = IconsPage.this.selected();
			if (entry == null) {
				return;
			}

			Style.panel(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight());
			Font font = Minecraft.getInstance().font;
			String subtitle = IconsPage.this.subtitle(entry);
			BigIcon.draw(graphics, IconsPage.this.icon(entry), this.getX() + MARGIN + 1, this.getY() + 5);
			graphics.text(font, Box.shorten(IconsPage.this.title(entry), PANEL_WIDTH - NAME_LEFT - 4), this.getX() + NAME_LEFT, this.getY() + (subtitle.isEmpty() ? 14 : 8), Style.GOLD);
			graphics.text(font, subtitle, this.getX() + NAME_LEFT, this.getY() + 19, Style.LILAC);
			int top = this.getY() + 34;
			int bottom = IconsPage.this.buttonsTop() - 3;
			IconsPage.this.problem(entry).ifPresentOrElse(
				problem -> Style.text(graphics, Component.literal("Cannot be used: " + problem), this.getX() + MARGIN, top, BUTTON_WIDTH, (bottom - top) / Style.LINE_HEIGHT, 0xFFFF5555),
				() -> IconsPage.this.drawDetails(graphics, entry, this.getX() + MARGIN, top, bottom, mouseX, mouseY)
			);
		}
	}
}
