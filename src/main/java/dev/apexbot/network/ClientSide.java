package dev.apexbot.network;

import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.phys.Vec3;

/** What a real player's client would do with the connection. This is all a {@link FakeConnection} knows about the bot behind it. */
public interface ClientSide {
	/** The entity id of the player. */
	int getId();

	/** Called once per tick, at the moment the packets of real players are handled. */
	void tickAsClient();

	/** The server says how fast the player moves now, usually because of knockback. */
	void receiveVelocity(Vec3 velocity);

	/** An explosion pushes the player: this is added to their velocity. */
	void receivePush(Vec3 impulse);

	void receiveTeleport(ClientboundPlayerPositionPacket packet);
}
