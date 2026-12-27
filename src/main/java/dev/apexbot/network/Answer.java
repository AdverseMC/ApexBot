package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** From the server to a player with the menu open: whether it did what was asked, and what to tell the player. */
public record Answer(boolean worked, String text) implements CustomPacketPayload {
	public static final Type<Answer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "menu_answer"));
	public static final StreamCodec<ByteBuf, Answer> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Answer::worked, ByteBufCodecs.STRING_UTF8, Answer::text, Answer::new);

	@Override
	public Type<Answer> type() {
		return TYPE;
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
	}
}
