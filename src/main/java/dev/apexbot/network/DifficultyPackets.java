package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a player with the difficulties page open and the server send each other. */
public final class DifficultyPackets {
	private static final StreamCodec<ByteBuf, Optional<String>> TEXT = ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8);

	private DifficultyPackets() {
	}

	/** To the server, which answers with {@link Chosen}. Without a difficulty, nothing changes. */
	public record Ask(Whose whose, Optional<String> difficulty) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_difficulty"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(Whose.CODEC, Ask::whose, TEXT, Ask::difficulty, Ask::new);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * From the server.
	 *
	 * @param problem what to tell the player
	 * @param isAllowed whether they can choose anything
	 * @param difficulty empty if it is not the same for all of them, or none was chosen yet
	 * @param mixture if it is not the same, how many have which, such as "3 easy, 2 hard". Otherwise empty
	 */
	public record Chosen(Optional<String> problem, boolean isAllowed, Whose.Choices choices, Optional<String> difficulty, String mixture) implements CustomPacketPayload {
		public static final Type<Chosen> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "difficulty"));
		public static final StreamCodec<ByteBuf, Chosen> CODEC = StreamCodec.composite(
			TEXT, Chosen::problem,
			ByteBufCodecs.BOOL, Chosen::isAllowed,
			Whose.Choices.CODEC, Chosen::choices,
			TEXT, Chosen::difficulty,
			ByteBufCodecs.STRING_UTF8, Chosen::mixture,
			Chosen::new
		);

		@Override
		public Type<Chosen> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Chosen.TYPE, Chosen.CODEC);
	}
}
