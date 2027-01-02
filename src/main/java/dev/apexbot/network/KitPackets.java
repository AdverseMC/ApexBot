package dev.apexbot.network;

import dev.apexbot.config.Shelves;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** What a player with the kits screen open and the server send each other. The kits are on the server, and the screen only shows them. */
public final class KitPackets {
	/** In bytes. The list, or one kit full of shulker boxes with enchanted items. */
	private static final int MAX_SIZE = 1 << 23;

	private KitPackets() {
	}

	/** What the screen can ask for. */
	public enum Action {
		/** Answered with {@link KitList}. */
		LIST,
		/** Answered with {@link Contents}. The others only with {@link Answer}. */
		PREVIEW,
		/** From what the player carries, as is {@link #OVERWRITE}. */
		CREATE,
		OVERWRITE,
		/** The detail is the new name, as it is for {@link #DUPLICATE}. */
		RENAME,
		DUPLICATE,
		DELETE,
		/** The detail is the id of an item. */
		SET_ICON,
		EQUIP,
		/** The detail is for whom, as in {@code /kit give}. */
		GIVE
	}

	/** To the server. The kit and the detail are empty where they mean nothing. */
	public record Ask(Action action, String kit, String detail) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_kit"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action,
			ByteBufCodecs.STRING_UTF8, Ask::kit,
			ByteBufCodecs.STRING_UTF8, Ask::detail,
			Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * A kit as it appears in the list.
	 *
	 * @param icon the id of an item
	 * @param isOfWorld whether it came with this world. Otherwise it is there for all
	 * @param problem why it cannot be used, if so
	 */
	public record Entry(String name, String icon, boolean isOfWorld, Optional<String> problem) {
		private static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Entry::name,
			ByteBufCodecs.STRING_UTF8, Entry::icon,
			ByteBufCodecs.BOOL, Entry::isOfWorld,
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Entry::problem,
			Entry::new
		);

		/** What people see. Whether it is the one of the world or one's own, they see from where it is. */
		public String title() {
			return this.isOfWorld ? this.name : Shelves.bare(this.name);
		}
	}

	/** From the server: all kits, or why the player cannot have them. */
	public record KitList(Optional<String> problem, List<Entry> kits) implements CustomPacketPayload {
		public static final Type<KitList> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "kit_list"));
		public static final StreamCodec<ByteBuf, KitList> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), KitList::problem, Entry.CODEC.apply(ByteBufCodecs.list()), KitList::kits, KitList::new
		);

		@Override
		public Type<KitList> type() {
			return TYPE;
		}
	}

	/** From the server: what is in a kit, in the order of {@link dev.apexbot.kit.Kit}. */
	public record Contents(String kit, List<ItemStack> items) implements CustomPacketPayload {
		public static final Type<Contents> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "kit_contents"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Contents> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Contents::kit, ItemStack.OPTIONAL_LIST_STREAM_CODEC, Contents::items, Contents::new
		);

		@Override
		public Type<Contents> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(KitList.TYPE, KitList.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Contents.TYPE, Contents.CODEC, MAX_SIZE);
	}
}
