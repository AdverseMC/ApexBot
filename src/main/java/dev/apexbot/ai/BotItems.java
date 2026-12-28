package dev.apexbot.ai;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** Recognises the items a bot knows how to use. */
final class BotItems {
	static final Predicate<ItemStack> SWORD = stack -> stack.is(ItemTags.SWORDS);
	static final Predicate<ItemStack> AXE = stack -> stack.is(ItemTags.AXES);
	static final Predicate<ItemStack> APPLE = stack -> stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
	static final Predicate<ItemStack> POTION = stack -> stack.is(Items.SPLASH_POTION);
	static final Predicate<ItemStack> PEARL = stack -> stack.is(Items.ENDER_PEARL);
	static final Predicate<ItemStack> TOTEM = stack -> stack.is(Items.TOTEM_OF_UNDYING);
	static final Predicate<ItemStack> SHIELD = stack -> stack.is(Items.SHIELD);
	static final Predicate<ItemStack> COBWEB = stack -> stack.is(Items.COBWEB);
	static final Predicate<ItemStack> WATER = stack -> stack.is(Items.WATER_BUCKET);
	static final Predicate<ItemStack> BUCKET = stack -> stack.is(Items.BUCKET);
	static final Predicate<ItemStack> XP_BOTTLE = stack -> stack.is(Items.EXPERIENCE_BOTTLE);

	static final Predicate<ItemStack> MACE = stack -> stack.is(Items.MACE);
	/** Armor helps less against it. */
	static final Predicate<ItemStack> BREACHING = stack -> EnchantmentHelper.has(stack, EnchantmentEffectComponents.ARMOR_EFFECTIVENESS);
	static final Predicate<ItemStack> WIND_CHARGE = stack -> stack.is(Items.WIND_CHARGE);
	static final Predicate<ItemStack> ROCKET = stack -> stack.is(Items.FIREWORK_ROCKET);
	static final Predicate<ItemStack> CHESTPLATE = stack -> stack.is(ItemTags.CHEST_ARMOR);
	/** Anything to glide with that is not worn out. */
	static final Predicate<ItemStack> ELYTRA = stack -> stack.has(DataComponents.GLIDER) && !stack.nextDamageWillBreak();

	static final Predicate<ItemStack> CRYSTAL = stack -> stack.is(Items.END_CRYSTAL);
	static final Predicate<ItemStack> OBSIDIAN = stack -> stack.is(Items.OBSIDIAN);
	static final Predicate<ItemStack> ANCHOR = stack -> stack.is(Items.RESPAWN_ANCHOR);
	static final Predicate<ItemStack> GLOWSTONE = stack -> stack.is(Items.GLOWSTONE);
	static final Predicate<ItemStack> CROSSBOW = stack -> stack.is(Items.CROSSBOW);
	static final Predicate<ItemStack> TIPPED_ARROW = stack -> stack.is(Items.TIPPED_ARROW);

	static final Predicate<ItemStack> RAIL = stack -> stack.is(Items.RAIL);
	static final Predicate<ItemStack> CART = stack -> stack.is(Items.TNT_MINECART);
	static final Predicate<ItemStack> FLINT_AND_STEEL = stack -> stack.is(Items.FLINT_AND_STEEL);
	/** A bow that sets its arrows on fire. Flame is the only enchantment that does something to a new arrow. */
	static final Predicate<ItemStack> FLAME_BOW = stack -> stack.is(Items.BOW) && EnchantmentHelper.has(stack, EnchantmentEffectComponents.PROJECTILE_SPAWNED);
	static final Predicate<ItemStack> LOADED_CROSSBOW = stack -> CROSSBOW.test(stack) && CrossbowItem.isCharged(stack);
	static final Predicate<ItemStack> ARROW = stack -> stack.is(ItemTags.ARROWS);
	static final Predicate<ItemStack> LOG = stack -> stack.is(ItemTags.LOGS);
	static final Predicate<ItemStack> BOW = stack -> stack.is(Items.BOW);
	static final Predicate<ItemStack> SPEAR = stack -> stack.is(ItemTags.SPEARS);
	/** A spear that throws whoever stabs with it forward. */
	static final Predicate<ItemStack> LUNGE_SPEAR = stack -> SPEAR.test(stack) && EnchantmentHelper.has(stack, EnchantmentEffectComponents.POST_PIERCING_ATTACK);
	/** A trident that throws whoever uses it in rain or water through the air. */
	static final Predicate<ItemStack> RIPTIDE = stack -> EnchantmentHelper.has(stack, EnchantmentEffectComponents.TRIDENT_SPIN_ATTACK_STRENGTH);
	static final Predicate<ItemStack> GLIDER = stack -> stack.has(DataComponents.GLIDER);
	static final Predicate<ItemStack> PLANKS = stack -> stack.is(ItemTags.PLANKS);
	/** To hide behind from a TNT minecart. Planks take a little more of the blast than logs. */
	static final Predicate<ItemStack> COVER = LOG.or(PLANKS);
	/** Cheap full blocks to walk on. Which ones is data, like the hazards. */
	static final Predicate<ItemStack> BUILDING_BLOCK = isIn(TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("apexbot", "building_blocks")));
	static final Predicate<ItemStack> PICKAXE = stack -> stack.is(ItemTags.PICKAXES);
	static final Predicate<ItemStack> SHULKER_BOX = stack -> stack.is(ItemTags.SHULKER_BOXES);

	/** Within each of these, one can stand in for the other. */
	static final List<Predicate<ItemStack>> TOOLS = List.of(
		SWORD, AXE, PICKAXE, SPEAR, CHESTPLATE, APPLE, ARROW, LOG, PLANKS, stack -> stack.is(ItemTags.SHOVELS), stack -> stack.is(ItemTags.HOES)
	);

	private BotItems() {
	}

	private static Predicate<ItemStack> isIn(final TagKey<Item> tag) {
		return stack -> stack.is(tag);
	}

	static boolean hasMending(final ItemStack stack) {
		return stack.isDamageableItem() && EnchantmentHelper.has(stack, EnchantmentEffectComponents.REPAIR_WITH_XP);
	}

	static boolean holdsShield(final LivingEntity entity) {
		return SHIELD.test(entity.getMainHandItem()) || SHIELD.test(entity.getOffhandItem());
	}

	/** Which of two items of the same kind is better. Better materials last longer, in every version so far. */
	static double quality(final ItemStack stack) {
		if (POTION.test(stack)) {
			return Buffs.effectOf(stack) != null ? 1.0 : 0.0;
		}

		return stack.has(DataComponents.MAX_DAMAGE) ? stack.getMaxDamage() + (EnchantmentHelper.hasAnyEnchantments(stack) ? 0.5 : 0.0) : 0.0;
	}
}
