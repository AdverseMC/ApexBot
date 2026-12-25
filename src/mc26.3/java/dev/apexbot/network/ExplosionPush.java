package dev.apexbot.network;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** How the server tells a client that an explosion pushes its player. It differs between Minecraft versions. */
final class ExplosionPush {
	private ExplosionPush() {
	}

	/** @return the push for the player with that entity id, or null if the packet is about something else */
	static @Nullable Vec3 read(final Packet<?> packet, final int playerId) {
		return packet instanceof ClientboundExplodePacket explosion ? explosion.playerKnockback().orElse(null) : null;
	}
}
