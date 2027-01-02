package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a player with the World screen open and the server send each other. */
public final class WorldPackets {
	private WorldPackets() {
	}

	/** What the screen can ask for. */
	public enum Action {
		/** Answered with {@link State}. The others with {@link Answer}. */
		LIST,
		EXPORT,
		IMPORT,
		DELETE
	}

	/** To the server. @param what the same words as in {@code /apexbot world}, with spaces between them */
	public record Ask(Action action, String what) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_world"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action, ByteBufCodecs.STRING_UTF8, Ask::what, Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** How much there is of one kind. @param id of the {@link dev.apexbot.world.Kind} */
	public record Part(String id, int inWorld, long bytesInWorld, int own, long ownBytes) {
		private static final StreamCodec<ByteBuf, Part> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Part::id,
			ByteBufCodecs.VAR_INT, Part::inWorld,
			ByteBufCodecs.VAR_LONG, Part::bytesInWorld,
			ByteBufCodecs.VAR_INT, Part::own,
			ByteBufCodecs.VAR_LONG, Part::ownBytes,
			Part::new
		);
	}

	/** From the server: what this world has of its own, or why the player cannot change it. */
	public record State(Optional<String> problem, List<Part> parts, int bots, int teams) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "world_state"));
		public static final StreamCodec<ByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), State::problem,
			Part.CODEC.apply(ByteBufCodecs.list()), State::parts,
			ByteBufCodecs.VAR_INT, State::bots,
			ByteBufCodecs.VAR_INT, State::teams,
			State::new
		);

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
	}
}
