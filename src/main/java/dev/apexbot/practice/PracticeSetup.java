package dev.apexbot.practice;

import dev.apexbot.kit.Kit;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** How the bot of one practice is set up: its settings, and what it carries. It is the same whether the bot is in the world or not. */
public final class PracticeSetup {
	private static final int FEET = 36;

	private final Practice practice;
	/** Only those that were changed. */
	private final Map<PracticeSetting, Integer> changed = new EnumMap<>(PracticeSetting.class);
	/** Null for the items it has at first. */
	private @Nullable Kit items;
	private int version;
	private int itemsVersion;

	PracticeSetup(final Practice practice) {
		this.practice = practice;
	}

	public Practice practice() {
		return this.practice;
	}

	public int get(final PracticeSetting setting) {
		return this.changed.getOrDefault(setting, setting.defaultValue());
	}

	public boolean isOn(final PracticeSetting setting) {
		return this.get(setting) != 0;
	}

	Map<PracticeSetting, Integer> changed() {
		return Collections.unmodifiableMap(this.changed);
	}

	/** Anything that is not allowed becomes the closest value that is. */
	void set(final PracticeSetting setting, final int value) {
		int allowed = setting.clamp(value);
		if (allowed == setting.defaultValue()) {
			this.changed.remove(setting);
		} else {
			this.changed.put(setting, allowed);
		}

		this.version++;
	}

	public Kit items() {
		return this.items != null ? this.items : atFirst(this.practice);
	}

	/** Null if nobody has changed them. */
	@Nullable Kit changedItems() {
		return this.items;
	}

	/** @param now null for those it had at first */
	void setItems(final @Nullable Kit now) {
		this.items = now;
		this.itemsVersion++;
	}

	void reset() {
		this.changed.clear();
		this.version++;
		this.setItems(null);
	}

	/** Another one after every change of a setting. */
	public int version() {
		return this.version;
	}

	/** Another one after every change of the items. */
	public int itemsVersion() {
		return this.itemsVersion;
	}

	/** Only what the practice cannot do without, and plain armor. */
	private static Kit atFirst(final Practice practice) {
		NonNullList<ItemStack> items = NonNullList.withSize(Kit.SIZE, ItemStack.EMPTY);
		switch (practice) {
			case STUN_SLAM -> {
				List<Item> armor = List.of(Items.DIAMOND_BOOTS, Items.DIAMOND_LEGGINGS, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_HELMET);
				for (int i = 0; i < armor.size(); i++) {
					items.set(FEET + i, new ItemStack(armor.get(i)));
				}

				items.set(Inventory.SLOT_OFFHAND, new ItemStack(Items.SHIELD));
			}
		}

		return new Kit(items);
	}
}
