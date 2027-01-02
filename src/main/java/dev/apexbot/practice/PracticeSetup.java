package dev.apexbot.practice;

import com.google.gson.JsonElement;
import dev.apexbot.kit.Kit;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/** How one bot for practising is set up, or those that are still to be spawned: its settings, and what it carries. */
public final class PracticeSetup {
	private static final int FEET = 36;
	private static final Map<ResourceKey<Enchantment>, Integer> LASTING = Map.of(Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1);

	private final Practice practice;
	/** What it carries until somebody changes that. */
	private final Kit firstItems;
	/** Only those that were changed. */
	private final Map<PracticeSetting, Integer> changed = new EnumMap<>(PracticeSetting.class);
	/** Null for the items it has at first. */
	private @Nullable Kit items;
	/** Saved items that cannot be read, such as those of another mod. They stay in the file until somebody chooses others. */
	private @Nullable JsonElement unreadable;

	PracticeSetup(final Practice practice, final Kit firstItems) {
		this.practice = practice;
		this.firstItems = firstItems;
	}

	/** One that can be changed without changing this one. */
	public PracticeSetup copy() {
		PracticeSetup copy = new PracticeSetup(this.practice, this.firstItems);
		copy.changed.putAll(this.changed);
		copy.items = this.items;
		copy.unreadable = this.unreadable;
		return copy;
	}

	/** Whether a bot would be the same with either of them. */
	public boolean isSameAs(final PracticeSetup other) {
		List<ItemStack> mine = this.items().items();
		List<ItemStack> theirs = other.items().items();
		return this.practice == other.practice && this.changed.equals(other.changed) && IntStream.range(0, Kit.SIZE).allMatch(slot -> ItemStack.matches(mine.get(slot), theirs.get(slot)));
	}

	public Practice practice() {
		return this.practice;
	}

	public int get(final PracticeSetting setting) {
		return this.changed.getOrDefault(setting, setting.defaultValue());
	}

	/** What this practice does not have is off. */
	public boolean isOn(final PracticeSetting setting) {
		return this.practice.settings().contains(setting) && this.get(setting) != 0;
	}

	Map<PracticeSetting, Integer> changed() {
		return Collections.unmodifiableMap(this.changed);
	}

	/** Anything that is not allowed becomes the closest value that is. */
	public void set(final PracticeSetting setting, final int value) {
		int allowed = setting.clamp(value);
		if (allowed == setting.defaultValue()) {
			this.changed.remove(setting);
		} else {
			this.changed.put(setting, allowed);
		}
	}

	public Kit items() {
		return this.items != null ? this.items : this.firstItems;
	}

	/** Null if nobody has changed them. */
	@Nullable Kit changedItems() {
		return this.items;
	}

	/** @param now null for those it had at first */
	public void setItems(final @Nullable Kit now) {
		this.items = now;
		this.unreadable = null;
	}

	@Nullable JsonElement unreadable() {
		return this.unreadable;
	}

	void setUnreadable(final JsonElement saved) {
		this.unreadable = saved;
	}

	/** Everything as it was at first. */
	public void reset() {
		this.changed.clear();
		this.setItems(null);
	}

	/** What the practice cannot do without, and the best armor there is, without Thorns: that would hurt whoever practises. */
	static Kit firstItems(final Practice practice, final HolderLookup.Provider registries) {
		NonNullList<ItemStack> items = NonNullList.withSize(Kit.SIZE, ItemStack.EMPTY);
		switch (practice) {
			case STUN_SLAM -> {
				dress(items, registries, Items.NETHERITE_BOOTS, Items.NETHERITE_LEGGINGS, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_HELMET);
				items.set(Inventory.SLOT_OFFHAND, enchanted(registries, Items.SHIELD, LASTING));
			}
			// Netherite would take away nearly half of the knockback, and without that there are no combos
			case COMBOS -> dress(items, registries, Items.DIAMOND_BOOTS, Items.DIAMOND_LEGGINGS, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_HELMET);
		}

		return new Kit(items);
	}

	private static void dress(final NonNullList<ItemStack> items, final HolderLookup.Provider registries, final Item boots, final Item leggings, final Item chestplate, final Item helmet) {
		items.set(FEET, armor(registries, boots, Map.of(Enchantments.FEATHER_FALLING, 4, Enchantments.DEPTH_STRIDER, 3, Enchantments.SOUL_SPEED, 3)));
		items.set(FEET + 1, armor(registries, leggings, Map.of(Enchantments.SWIFT_SNEAK, 3)));
		items.set(FEET + 2, armor(registries, chestplate, Map.of()));
		items.set(FEET + 3, armor(registries, helmet, Map.of(Enchantments.RESPIRATION, 3, Enchantments.AQUA_AFFINITY, 1)));
	}

	private static ItemStack armor(final HolderLookup.Provider registries, final Item piece, final Map<ResourceKey<Enchantment>, Integer> more) {
		ItemStack item = enchanted(registries, piece, LASTING);
		enchant(registries, item, Map.of(Enchantments.PROTECTION, 4));
		enchant(registries, item, more);
		return item;
	}

	private static ItemStack enchanted(final HolderLookup.Provider registries, final Item what, final Map<ResourceKey<Enchantment>, Integer> enchantments) {
		ItemStack item = new ItemStack(what);
		enchant(registries, item, enchantments);
		return item;
	}

	private static void enchant(final HolderLookup.Provider registries, final ItemStack item, final Map<ResourceKey<Enchantment>, Integer> enchantments) {
		enchantments.forEach((enchantment, level) -> item.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchantment), level));
	}
}
