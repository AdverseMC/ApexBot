package dev.apexbot.entity;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantedItemInUse;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jspecify.annotations.Nullable;

/** The enchantments of somebody's equipment that do something every tick, such as soul speed. Does the same as {@code EnchantmentHelper.tickEffects}. */
public final class TickingEnchantments {
	private final LivingEntity owner;
	/** What was in each slot the last time. Such a list never changes: the item gets another one instead. */
	private final @Nullable ItemEnchantments[] known = new ItemEnchantments[EquipmentSlot.VALUES.size()];
	private final List<List<Active>> active = new ArrayList<>();

	private record Active(Enchantment enchantment, int level) {
	}

	TickingEnchantments(final LivingEntity owner) {
		this.owner = owner;
		EquipmentSlot.VALUES.forEach(slot -> this.active.add(List.of()));
	}

	public void tick(final ServerLevel level) {
		for (int i = 0; i < this.known.length; i++) {
			EquipmentSlot slot = EquipmentSlot.VALUES.get(i);
			ItemStack stack = this.owner.getItemBySlot(slot);
			ItemEnchantments enchantments = stack.isEmpty() ? null : stack.get(DataComponents.ENCHANTMENTS);
			if (enchantments != this.known[i]) {
				this.known[i] = enchantments;
				this.active.set(i, enchantments == null ? List.of() : activeIn(enchantments, slot));
			}

			for (Active one : this.active.get(i)) {
				one.enchantment.tick(level, one.level, new EnchantedItemInUse(stack, slot, this.owner), this.owner);
			}
		}
	}

	private static List<Active> activeIn(final ItemEnchantments enchantments, final EquipmentSlot slot) {
		List<Active> found = new ArrayList<>();
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
			Enchantment enchantment = entry.getKey().value();
			if (enchantment.matchingSlot(slot) && !enchantment.getEffects(EnchantmentEffectComponents.TICK).isEmpty()) {
				found.add(new Active(enchantment, entry.getIntValue()));
			}
		}

		return found;
	}
}