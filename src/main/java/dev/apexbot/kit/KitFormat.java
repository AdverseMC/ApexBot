package dev.apexbot.kit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;

/**
 * Kits as {@code pvpbot.sc} saved them, so its {@code pvpbot_kits.json} works unchanged: a list with one entry per slot,
 * which is {@code []} if the slot is empty, or else {@code ["item", count, "all of its data" or null]}.
 */
final class KitFormat {
	private final DynamicOps<Tag> ops;

	KitFormat(final HolderLookup.Provider registries) {
		this.ops = registries.createSerializationContext(NbtOps.INSTANCE);
	}

	/** @throws IllegalArgumentException saying which slot is wrong, and why */
	Kit read(final JsonElement json) {
		if (!(json instanceof JsonArray slots)) {
			throw new IllegalArgumentException("a kit must be a list of slots");
		}

		NonNullList<ItemStack> items = NonNullList.withSize(Kit.SIZE, ItemStack.EMPTY);
		// Any slots after those are for horses and the like, and always empty for players
		for (int slot = 0; slot < Math.min(slots.size(), Kit.SIZE); slot++) {
			try {
				items.set(slot, this.readItem(slots.get(slot).getAsJsonArray()));
			} catch (CommandSyntaxException | RuntimeException e) {
				throw new IllegalArgumentException("slot " + slot + ": " + e.getMessage(), e);
			}
		}

		return new Kit(items);
	}

	private ItemStack readItem(final JsonArray entry) throws CommandSyntaxException {
		if (entry.isEmpty()) {
			return ItemStack.EMPTY;
		}

		boolean hasData = entry.size() > 2 && !entry.get(2).isJsonNull();
		CompoundTag item = hasData ? TagParser.parseCompoundFully(entry.get(2).getAsString()) : new CompoundTag();
		item.putString("id", entry.get(0).getAsString());
		item.putInt("count", entry.get(1).getAsInt());
		return ItemStack.CODEC.parse(this.ops, item).getOrThrow(IllegalArgumentException::new);
	}

	JsonElement write(final Kit kit) {
		JsonArray slots = new JsonArray();
		for (ItemStack item : kit.items()) {
			JsonArray entry = new JsonArray();
			if (!item.isEmpty()) {
				String id = BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
				entry.add(id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id);
				entry.add(item.getCount());
				if (item.getComponentsPatch().isEmpty()) {
					entry.add(JsonNull.INSTANCE);
				} else {
					entry.add(ItemStack.CODEC.encodeStart(this.ops, item).getOrThrow(IllegalArgumentException::new).toString());
				}
			}

			slots.add(entry);
		}

		return slots;
	}
}
