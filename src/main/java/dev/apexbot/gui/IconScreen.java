package dev.apexbot.gui;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Chooses an icon for a kit, a move or a build, or the tool to select with, out of every item in the game. */
final class IconScreen extends LayoutScreen {
	private static final int HEADER_HEIGHT = 52;
	private static final int MAX_COLUMNS = 16;

	private final Consumer<String> choosing;
	private final List<ItemButton> items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).map(ItemButton::new).toList();
	private final WidgetGrid grid = new WidgetGrid(ItemButton.SIZE, ItemButton.SIZE, MAX_COLUMNS);
	private @Nullable EditBox search;

	/** @param choosing gets the id of the item */
	IconScreen(final LayoutScreen lastScreen, final String title, final Consumer<String> choosing) {
		super(lastScreen, title);
		this.choosing = choosing;
	}

	@Override
	void fill() {
		this.layout.setHeaderHeight(HEADER_HEIGHT);
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(6));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		this.search = header.addChild(new EditBox(this.font, BUTTON_WIDTH, 20, Component.literal("Search")));
		this.search.setHint(Component.literal("Search...").withStyle(EditBox.SEARCH_HINT_STYLE));
		this.search.setResponder(this::showItems);
		this.layout.addToContents(this.grid);
		this.layout.addToFooter(this.backButton(CommonComponents.GUI_BACK));
		this.showItems("");
	}

	private void showItems(final String typed) {
		String text = typed.toLowerCase(Locale.ROOT).trim();
		this.grid.show(this.items.stream().filter(item -> item.searchText.contains(text)).toList(), Component.literal("No item is called that"));
		this.grid.setScrollAmount(0.0);
	}

	@Override
	protected void setInitialFocus() {
		if (this.search != null) {
			this.setInitialFocus(this.search);
		}
	}

	@Override
	protected void repositionElements() {
		this.grid.place(this.width, this.layout.getContentHeight(), HEADER_HEIGHT);
		super.repositionElements();
	}

	private final class ItemButton extends DrawnButton {
		private static final int SIZE = 20;

		private final ItemStack item;
		private final String id;
		private final String searchText;

		private ItemButton(final Item item) {
			super(SIZE, SIZE, new ItemStack(item).getHoverName());
			this.item = new ItemStack(item);
			this.id = BuiltInRegistries.ITEM.getKey(item).toString();
			// In the player's language, and as in commands
			this.searchText = this.getMessage().getString().toLowerCase(Locale.ROOT) + " " + this.id;
			this.setTooltip(Tooltip.create(this.getMessage()));
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			IconScreen.this.choosing.accept(this.id);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.item(this.item, this.getX() + 2, this.getY() + 2);
		}
	}
}
