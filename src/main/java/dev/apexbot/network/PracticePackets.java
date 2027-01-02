package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** What a player with the Practice page open and the server send each other. */
public final class PracticePackets {
	/** In bytes, as for kits. */
	private static final int MAX_SIZE = 1 << 23;

	private PracticePackets() {
	}

	/** What the page can ask for. */
	public enum Action {
		/** Answered with {@link PracticeList}, as is {@link #SET}. */
		LIST,
		/** The detail is the id of a setting, a "=" and its new value. */
		SET,
		/** Where the player looks. Answered with {@link Answer}, as are the others. */
		SPAWN,
		/** One bot, or all of a practice. */
		REMOVE,
		/** Spawns a bot again where it is, with everything that was changed about it. */
		APPLY,
		/** The detail is the name of a kit, which the bot then has. */
		USE_KIT,
		RESET,
		/** Opens the items of the bot, like a chest. Only answered if that is not possible. */
		EDIT_ITEMS
	}

	/** To the server. @param target the name of a bot, or the id of a practice for those still to be spawned @param detail empty where it means nothing */
	public record Ask(Action action, String target, String detail) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_practice"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action,
			ByteBufCodecs.STRING_UTF8, Ask::target,
			ByteBufCodecs.STRING_UTF8, Ask::detail,
			Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * How one bot is set up, or those of a practice that are still to be spawned.
	 *
	 * @param id the name of the bot, or else the id of the practice
	 * @param isWaiting whether something was changed that the bot does not have yet
	 * @param values of all settings, by their ids
	 * @param items in the order of {@link dev.apexbot.kit.Kit}
	 */
	public record State(String id, String practice, boolean isBot, boolean isWaiting, Map<String, Integer> values, List<ItemStack> items) {
		private static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, State::id,
			ByteBufCodecs.STRING_UTF8, State::practice,
			ByteBufCodecs.BOOL, State::isBot,
			ByteBufCodecs.BOOL, State::isWaiting,
			ByteBufCodecs.<ByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), State::values,
			ItemStack.OPTIONAL_LIST_STREAM_CODEC, State::items,
			State::new
		);
	}

	/** From the server: everything that can be practised with its bots, or why the player cannot. */
	public record PracticeList(Optional<String> problem, List<State> states) implements CustomPacketPayload {
		public static final Type<PracticeList> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "practice_list"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PracticeList> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), PracticeList::problem, State.CODEC.apply(ByteBufCodecs.list()), PracticeList::states, PracticeList::new
		);

		@Override
		public Type<PracticeList> type() {
			return TYPE;
		}
	}

	/** From the server: the player has closed the items of a bot, and goes on with its settings. @param id of its state */
	public record Edit(String id, PracticeList list) implements CustomPacketPayload {
		public static final Type<Edit> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "edit_practice"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Edit::id, PracticeList.CODEC, Edit::list, Edit::new);

		@Override
		public Type<Edit> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(PracticeList.TYPE, PracticeList.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Edit.TYPE, Edit.CODEC, MAX_SIZE);
	}
}
