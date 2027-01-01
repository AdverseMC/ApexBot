package dev.apexbot.teach;

import com.google.gson.JsonParser;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Sends a recording to a player, as it is in its file. Even 30 seconds are only about 50 KB. */
public final class RecordingCodec implements StreamCodec<RegistryFriendlyByteBuf, Recording> {
	/** In letters. Files can be changed by hand. */
	private static final int MAX_LENGTH = 1 << 21;
	private static final StreamCodec<ByteBuf, String> TEXT = ByteBufCodecs.stringUtf8(MAX_LENGTH);

	@Override
	public void encode(final RegistryFriendlyByteBuf out, final Recording recording) {
		TEXT.encode(out, new RecordingFormat(PacketFormat.json(out)).write(recording).toString());
	}

	@Override
	public Recording decode(final RegistryFriendlyByteBuf in) {
		return new RecordingFormat(PacketFormat.json(in)).read(JsonParser.parseString(TEXT.decode(in)).getAsJsonObject());
	}
}