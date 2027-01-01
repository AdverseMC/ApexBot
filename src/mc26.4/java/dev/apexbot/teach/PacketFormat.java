package dev.apexbot.teach;

import com.google.gson.JsonElement;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** JSON inside packets, for Minecraft 26.4 and later. */
final class PacketFormat {
	private PacketFormat() {
	}

	/** Knows the enchantments and everything else that is different on each server. */
	static DynamicOps<JsonElement> json(final RegistryFriendlyByteBuf packet) {
		return packet.registries().createSerializationContext(JsonOps.INSTANCE);
	}
}
