package dev.apexbot.network;

import dev.apexbot.config.ConfigEditor.Key;
import dev.apexbot.config.ConfigEditor.Place;
import io.netty.buffer.ByteBuf;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a server and an operator who has the mod too send each other, to edit the server's settings on a screen. */
public final class ConfigPackets {
	/** In bytes. Far more than all settings need. */
	private static final int MAX_SIZE = 1 << 20;
	private static final int MAX_VALUES = 10000;
	private static final StreamCodec<ByteBuf, Place> PLACE = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Place::mode, ByteBufCodecs.STRING_UTF8, Place::difficulty, Place::new);
	private static final StreamCodec<ByteBuf, Key> KEY = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Key::setting, PLACE, Key::place, Key::new);

	private ConfigPackets() {
	}

	/**
	 * From the server: show the screen.
	 *
	 * @param fingerprint see {@link dev.apexbot.config.Config#fingerprint()}
	 * @param problem why the file cannot be read, if so
	 * @param revision to send back when saving
	 * @param values everything the file sets
	 */
	public record Open(int fingerprint, Optional<String> problem, int revision, Map<Key, String> values) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "open_config"));
		public static final StreamCodec<ByteBuf, Open> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, Open::fingerprint,
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Open::problem,
			ByteBufCodecs.INT, Open::revision,
			ByteBufCodecs.map(LinkedHashMap::new, KEY, ByteBufCodecs.STRING_UTF8, MAX_VALUES), Open::values,
			Open::new
		);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** To the server: change this. Empty values go back to the default. */
	public record Save(int revision, Map<Key, Optional<String>> changes) implements CustomPacketPayload {
		public static final Type<Save> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "save_config"));
		public static final StreamCodec<ByteBuf, Save> CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, Save::revision,
			ByteBufCodecs.map(LinkedHashMap::new, KEY, ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), MAX_VALUES), Save::changes,
			Save::new
		);

		@Override
		public Type<Save> type() {
			return TYPE;
		}
	}

	/** From the server, after {@link Save}: why nothing was saved, or empty if it was. */
	public record Answer(Optional<String> problem) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "config_answer"));
		public static final StreamCodec<ByteBuf, Answer> CODEC = ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8).map(Answer::new, Answer::problem);

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(Open.TYPE, Open.CODEC, MAX_SIZE);
		PayloadTypeRegistry.serverboundPlay().registerLarge(Save.TYPE, Save.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().register(Answer.TYPE, Answer.CODEC);
	}
}
