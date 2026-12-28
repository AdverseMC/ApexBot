package dev.apexbot.gui;

import java.util.List;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import org.jspecify.annotations.Nullable;

/** What eating an item does. */
record Meal(int food, float saturation, List<MobEffectInstance> effects, boolean canAlwaysEat) {
	/** As in {@link FoodData}. */
	private static final int MAX_FOOD = 20;
	private static final int HEALS_FROM = 18;
	static final float MAX_EXHAUSTION = 4.0F;
	private static final float COST_OF_HEALING = 6.0F;
	/** With less, it would take forever, and nobody would see a difference. */
	private static final float NOTHING = 0.01F;

	static final Meal NONE = new Meal(0, 0.0F, List.of(), false);

	/** Null if it is no food. */
	static @Nullable Meal of(final ItemStack item) {
		FoodProperties food = item.get(DataComponents.FOOD);
		if (food == null) {
			return null;
		}

		Consumable consumable = item.get(DataComponents.CONSUMABLE);
		List<MobEffectInstance> effects = (consumable == null ? Stream.empty() : consumable.onConsumeEffects().stream())
			.filter(ApplyStatusEffectsConsumeEffect.class::isInstance)
			.flatMap(effect -> ((ApplyStatusEffectsConsumeEffect)effect).effects().stream())
			.toList();
		return new Meal(food.nutrition(), food.saturation(), effects, food.canAlwaysEat());
	}

	boolean isBad() {
		return this.effects.stream().anyMatch(effect -> effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
	}

	int foodAfter(final Player player) {
		return Math.min(player.getFoodData().getFoodLevel() + this.food, MAX_FOOD);
	}

	/** Never more than there is food. */
	float saturationAfter(final Player player) {
		return Math.min(player.getFoodData().getSaturationLevel() + this.saturation, this.foodAfter(player));
	}

	/** How much health the player gets until the food is used up again, if nothing else happens. Follows what {@link FoodData} does in each tick. */
	float healing(final Player player, final float exhaustionNow, final boolean isHealing) {
		float missing = player.getMaxHealth() - player.getHealth();
		float healed = 0.0F;
		for (MobEffectInstance effect : this.effects) {
			if (effect.is(MobEffects.REGENERATION)) {
				healed += effect.getDuration() / Math.max(50 >> effect.getAmplifier(), 1);
			}
		}

		int level = this.foodAfter(player);
		float saturation = this.saturationAfter(player);
		float exhaustion = exhaustionNow;
		while (isHealing && level >= HEALS_FROM && healed < missing) {
			if (exhaustion > MAX_EXHAUSTION) {
				exhaustion -= MAX_EXHAUSTION;
				if (saturation > 0.0F) {
					saturation = Math.max(saturation - 1.0F, 0.0F);
				} else {
					level--;
				}
			} else if (level >= MAX_FOOD && saturation > NOTHING) {
				float cost = Math.min(saturation, COST_OF_HEALING);
				healed += cost / COST_OF_HEALING;
				exhaustion += cost;
			} else {
				healed++;
				exhaustion += COST_OF_HEALING;
			}
		}

		return Math.min(healed, missing);
	}
}
