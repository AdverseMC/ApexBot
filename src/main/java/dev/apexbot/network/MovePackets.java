package dev.apexbot.network;

import dev.apexbot.config.Shelves;
import dev.apexbot.teach.RecordingCodec;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** What a player with the moves page open and the server send each other. The moves are on the server, and the page only shows them. */
public final class MovePackets {
	/** In bytes. Every bot there is, and every move. */
	private static final int MAX_SIZE = 1 << 23;

	private MovePackets() {
	}

	/** What the page can ask for. */
	public enum Action {
		/** Answered with {@link MoveList}. */
		LIST,
		/** Answered with {@link Preview}. */
		PREVIEW,
		/** Answered with {@link Details}. */
		DETAILS,
		/** Answered with {@link Pupils}, as are the next three. */
		PUPILS,
		/** The detail is the names of bots, each on a line of its own. */
		TEACH,
		FORGET,
		/** The detail starts with a line for the seconds, or 0 if the difficulty decides. Then names as above. */
		FREQUENCY,
		/** A move with a new name. Answered with {@link Recording}, as is the next one. */
		RECORD,
		/** In place of one that may exist. */
		RECORD_AGAIN,
		/** Ends the recording. Answered with {@link Recorded}. The move is empty here, and in the next two. */
		FINISH,
		/** Answered with {@link Answer}, as is everything below. */
		SAVE,
		DISCARD,
		/** The detail is whom, as in {@code /apexbot move use}. */
		USE,
		GIVE,
		/** The detail is the new name. */
		RENAME,
		/** The detail is the id of an item. */
		SET_ICON,
		DELETE
	}

	/** To the server. The move and the detail are empty where they mean nothing. */
	public record Ask(Action action, String move, String detail) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_move"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action,
			ByteBufCodecs.STRING_UTF8, Ask::move,
			ByteBufCodecs.STRING_UTF8, Ask::detail,
			Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * A move as it appears in the list.
	 *
	 * @param icon the id of an item
	 * @param items what bots need for it
	 * @param pupils how many bots know it
	 * @param isOfWorld whether it came with this world. Otherwise it is there for all
	 * @param problem why it cannot be used
	 */
	public record Entry(String name, String icon, float seconds, String items, int pupils, boolean isOfWorld, Optional<String> problem) {
		private static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Entry::name,
			ByteBufCodecs.STRING_UTF8, Entry::icon,
			ByteBufCodecs.FLOAT, Entry::seconds,
			ByteBufCodecs.STRING_UTF8, Entry::items,
			ByteBufCodecs.VAR_INT, Entry::pupils,
			ByteBufCodecs.BOOL, Entry::isOfWorld,
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Entry::problem,
			Entry::new
		);

		/** What people see. Whether it is the one of the world or one's own, they see from where it is. */
		public String title() {
			return this.isOfWorld ? this.name : Shelves.bare(this.name);
		}
	}

	/** One that can fight. @param team empty if it is in none */
	public record Bot(String name, String team) {
		private static final StreamCodec<ByteBuf, Bot> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Bot::name, ByteBufCodecs.STRING_UTF8, Bot::team, Bot::new);
	}

	/** From the server: all moves and all bots, or why the player cannot have them. */
	public record MoveList(Optional<String> problem, List<Entry> moves, List<Bot> bots) implements CustomPacketPayload {
		public static final Type<MoveList> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "move_list"));
		public static final StreamCodec<ByteBuf, MoveList> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), MoveList::problem,
			Entry.CODEC.apply(ByteBufCodecs.list()), MoveList::moves,
			Bot.CODEC.apply(ByteBufCodecs.list()), MoveList::bots,
			MoveList::new
		);

		@Override
		public Type<MoveList> type() {
			return TYPE;
		}
	}

	/**
	 * One that knows a move.
	 *
	 * @param seconds from one time it uses the move to the next, about
	 * @param isAutomatic whether that comes from its difficulty
	 */
	public record Pupil(String name, int seconds, boolean isAutomatic) {
		private static final StreamCodec<ByteBuf, Pupil> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Pupil::name, ByteBufCodecs.VAR_INT, Pupil::seconds, ByteBufCodecs.BOOL, Pupil::isAutomatic, Pupil::new);
	}

	/** From the server: all bots, and those that know a move. */
	public record Pupils(String move, List<Bot> bots, List<Pupil> knowing) implements CustomPacketPayload {
		public static final Type<Pupils> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "move_pupils"));
		public static final StreamCodec<ByteBuf, Pupils> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Pupils::move, Bot.CODEC.apply(ByteBufCodecs.list()), Pupils::bots, Pupil.CODEC.apply(ByteBufCodecs.list()), Pupils::knowing, Pupils::new
		);

		@Override
		public Type<Pupils> type() {
			return TYPE;
		}
	}

	/** From the server: everything that happens in a move, to watch it. */
	public record Preview(String move, dev.apexbot.teach.Recording recording) implements CustomPacketPayload {
		public static final Type<Preview> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "move_preview"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Preview> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Preview::move, new RecordingCodec(), Preview::recording, Preview::new);

		@Override
		public Type<Preview> type() {
			return TYPE;
		}
	}

	/** From the server: what is in a move. @param pupils who knows it, and how well it works for them */
	public record Details(String move, List<String> steps, String items, List<String> pupils) implements CustomPacketPayload {
		public static final Type<Details> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "move_details"));
		public static final StreamCodec<ByteBuf, Details> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Details::move,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Details::steps,
			ByteBufCodecs.STRING_UTF8, Details::items,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Details::pupils,
			Details::new
		);

		@Override
		public Type<Details> type() {
			return TYPE;
		}
	}

	/** From the server whenever the player is recorded, or no longer is, also after a command. @param move empty if not */
	public record Recording(String move) implements CustomPacketPayload {
		public static final Type<Recording> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "recording_move"));
		public static final StreamCodec<ByteBuf, Recording> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Recording::move, Recording::new);

		@Override
		public Type<Recording> type() {
			return TYPE;
		}
	}

	/** From the server: a recording is over, and waits for the player to decide. @param problem why it cannot be saved */
	public record Recorded(String move, float seconds, Optional<String> problem) implements CustomPacketPayload {
		public static final Type<Recorded> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "recorded_move"));
		public static final StreamCodec<ByteBuf, Recorded> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Recorded::move, ByteBufCodecs.FLOAT, Recorded::seconds, ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Recorded::problem, Recorded::new
		);

		@Override
		public Type<Recorded> type() {
			return TYPE;
		}
	}

	/** Whether the player has the mod too, and with it the key that ends a recording. */
	public static boolean hasMenu(final ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, Recording.TYPE);
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(MoveList.TYPE, MoveList.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Pupils.TYPE, Pupils.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Preview.TYPE, Preview.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Details.TYPE, Details.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().register(Recording.TYPE, Recording.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Recorded.TYPE, Recorded.CODEC);
	}
}
