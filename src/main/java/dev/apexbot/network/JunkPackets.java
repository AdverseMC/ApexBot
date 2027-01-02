package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a player who decides which items are junk and the server send each other. */
public final class JunkPackets {
	/** Somebody may want to change every item there is. */
	private static final int MAX_CHANGES = 20_000;
	private static final int MAX_SIZE = 2_000_000;

	private JunkPackets() {
	}

	/** To the server, which answers with {@link Rules}. @param changes by the ids of the items: true for junk, false to keep it, and nothing to let the bots decide. Empty to only look */
	public record Ask(Map<String, Optional<Boolean>> changes) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_junk"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.<ByteBuf, String, Optional<Boolean>, Map<String, Optional<Boolean>>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.optional(ByteBufCodecs.BOOL), MAX_CHANGES), Ask::changes, Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** From the server. @param problem why the player cannot change anything @param items what was chosen, as in {@link Ask} */
	public record Rules(Optional<String> problem, Map<String, Boolean> items) implements CustomPacketPayload {
		public static final Type<Rules> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "junk"));
		public static final StreamCodec<ByteBuf, Rules> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Rules::problem,
			ByteBufCodecs.<ByteBuf, String, Boolean, Map<String, Boolean>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.BOOL), Rules::items, Rules::new
		);

		public static Rules refusal(final String problem) {
			return new Rules(Optional.of(problem), Map.of());
		}

		@Override
		public Type<Rules> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().registerLarge(Ask.TYPE, Ask.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Rules.TYPE, Rules.CODEC, MAX_SIZE);
	}
}
