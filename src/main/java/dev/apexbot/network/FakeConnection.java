package dev.apexbot.network;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A connection to nobody. There is no socket and no Netty channel; packets are dropped as soon as they are sent.
 *
 * <p>It sits in the server's normal connection list, which gives three things without any mixin: bots are ticked in
 * the same part of the server tick as real players, {@code /kick} and duplicate logins work on them, and an exception
 * in one bot kicks that bot instead of crashing the server.
 *
 * <p>Three packets are not dropped, because a real client changes its movement when it receives them: velocity updates
 * (knockback), pushes from explosions, and teleports.
 */
public final class FakeConnection extends Connection {
	private final ClientSide client;
	private @Nullable PacketListener listener;
	private @Nullable DisconnectionDetails disconnectReason;
	private boolean open = true;
	private boolean disconnectHandled;

	public FakeConnection(final ClientSide client) {
		super(PacketFlow.SERVERBOUND);
		this.client = client;
	}

	@Override
	public void tick() {
		this.client.tickAsClient();
	}

	@Override
	public void send(final Packet<?> packet, final @Nullable ChannelFutureListener sendListener, final boolean flush) {
		if (packet instanceof ClientboundSetEntityMotionPacket motion) {
			if (motion.id() == this.client.getId()) {
				this.client.receiveVelocity(motion.movement());
			}
		} else if (packet instanceof ClientboundPlayerPositionPacket position) {
			this.client.receiveTeleport(position);
		} else if (packet instanceof ClientboundDisconnectPacket disconnect) {
			this.disconnect(new DisconnectionDetails(disconnect.reason()));
		} else {
			Vec3 push = ExplosionPush.read(packet, this.client.getId());
			if (push != null) {
				this.client.receivePush(push);
			}
		}
	}

	// ---- Connection state ----

	@Override
	public boolean isConnected() {
		return this.open;
	}

	@Override
	public boolean isConnecting() {
		return false;
	}

	@Override
	public void disconnect(final Component reason) {
		this.disconnect(new DisconnectionDetails(reason));
	}

	@Override
	public void disconnect(final DisconnectionDetails details) {
		if (this.open) {
			this.open = false;
			this.disconnectReason = details;
		}
	}

	@Override
	public void handleDisconnection() {
		if (!this.open && !this.disconnectHandled) {
			this.disconnectHandled = true;
			if (this.listener != null) {
				this.listener.onDisconnect(this.getDisconnectionDetails());
			}
		}
	}

	@Override
	public DisconnectionDetails getDisconnectionDetails() {
		return this.disconnectReason != null ? this.disconnectReason : new DisconnectionDetails(Component.translatable("multiplayer.disconnect.generic"));
	}

	// ---- Things that would touch the missing channel ----

	@Override
	public <T extends PacketListener> void setupInboundProtocol(final ProtocolInfo<T> protocol, final T packetListener) {
		this.listener = packetListener;
	}

	@Override
	public void setupOutboundProtocol(final ProtocolInfo<?> protocol) {
	}

	@Override
	public @Nullable PacketListener getPacketListener() {
		return this.listener;
	}

	@Override
	public void flushChannel() {
	}

	@Override
	public void setReadOnly() {
	}
}
