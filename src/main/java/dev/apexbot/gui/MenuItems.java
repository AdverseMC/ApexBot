package dev.apexbot.gui;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Items to draw in the menu. */
final class MenuItems {
	private MenuItems() {
	}

	/**
	 * Use this instead of a new ItemStack. Until the first world is opened, Minecraft does not know anything about its items, and would crash.
	 * The settings can be opened before that, so there it gets what it needs to draw them.
	 */
	static ItemStack of(final Item item) {
		if (item.builtInRegistryHolder().areComponentsBound()) {
			return new ItemStack(item);
		}

		DataComponentMap looks = DataComponentMap.builder()
			.set(DataComponents.ITEM_MODEL, BuiltInRegistries.ITEM.getKey(item))
			.set(DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId()))
			.build();
		return new ItemStack(Holder.direct(item, looks), 1);
	}
}
