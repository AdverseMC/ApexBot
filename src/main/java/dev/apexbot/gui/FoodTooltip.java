package dev.apexbot.gui;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Two lines below the name of a food: how much it fills the hunger bar, and how much saturation it gives. One icon is two points, as on the bar. */
final class FoodTooltip {
	private static final int MAX_ICONS = 10;

	private FoodTooltip() {
	}

	static void add(final ItemStack item, final List<Component> lines) {
		Meal meal = Extra.SATURATION.isOn() ? Meal.of(item) : null;
		if (meal == null || meal.food() <= 0) {
			return;
		}

		String kind = meal.isBad() ? "_hunger" : "";
		int foodIcons = Mth.ceil(meal.food() / 2.0F);
		MutableComponent food = Component.empty();
		// The one that is not full comes first, because the bar fills up from the right
		for (int i = Math.min(foodIcons, MAX_ICONS) - 1; i >= 0; i--) {
			food.append(icon(Identifier.withDefaultNamespace("hud/food_" + (i * 2 + 1 == meal.food() ? "half" : "full") + kind)));
		}

		int saturationIcons = Mth.ceil(meal.saturation() / 2.0F);
		MutableComponent saturation = Component.empty();
		for (int i = Math.min(saturationIcons, MAX_ICONS) - 1; i >= 0; i--) {
			saturation.append(icon(Identifier.fromNamespaceAndPath("apexbot", "tooltip/saturation_" + FoodOverlay.quarters(meal.saturation() / 2.0F - i))));
		}

		lines.add(withCount(food, foodIcons));
		if (saturationIcons > 0) {
			lines.add(withCount(saturation, saturationIcons));
		}
	}

	private static Component icon(final Identifier picture) {
		// Otherwise it would get the color of the text around it
		return Component.object(new AtlasSprite(AtlasIds.GUI, picture)).withStyle(ChatFormatting.WHITE);
	}

	/** If there are more than fit. */
	private static Component withCount(final MutableComponent icons, final int count) {
		return count > MAX_ICONS ? icons.append(Component.literal(" x" + count).withStyle(ChatFormatting.GRAY)) : icons;
	}
}
