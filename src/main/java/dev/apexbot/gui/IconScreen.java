package dev.apexbot.gui;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Chooses an icon for a kit, a move or a build, or the tool to select with, out of every item in the game. */
final class IconScreen extends LayoutScreen {
	private final Consumer<String> choosing;
	private final List<ItemButton> items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).map(ItemButton::new).toList();
	private final WidgetGrid grid = new WidgetGrid(Style.SLOT_SIZE, Style.SLOT_SIZE, false);
	private @Nullable EditBox search;

	/** @param choosing gets the id of the item */
	IconScreen(final LayoutScreen lastScreen, final String title, final Consumer<String> choosing) {
		super(lastScreen, title);
		this.choosing = choosing;
	}

	@Override
	void fill() {
		this.search = this.addBox("Search", "Search...", this::showItems);
		this.contents.addChild(this.grid);
		this.fillWith(this.grid::place);
		this.footer.addChild(this.backButton("Back"));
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

	private final class ItemButton extends DrawnButton {
		private final ItemStack item;
		private final String id;
		private final String searchText;

		private ItemButton(final Item item) {
			super(Style.SLOT_SIZE, Style.SLOT_SIZE, MenuItems.of(item).getHoverName());
			this.item = MenuItems.of(item);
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
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.slot(graphics, this.getX(), this.getY(), this.isLit());
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.item(this.item, this.getX() + 1, this.getY() + 1);
		}
	}
}
