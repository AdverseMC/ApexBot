package dev.apexbot.network;

import dev.apexbot.config.Shelves;
import dev.apexbot.build.Build;
import dev.apexbot.build.Outlines;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a player with the builds page open and the server send each other. The builds are on the server, and the page only shows them. */
public final class BuildPackets {
	/** In bytes. Every build there is. */
	private static final int MAX_SIZE = 1 << 23;

	private BuildPackets() {
	}

	/** What the page can ask for. */
	public enum Action {
		/** Answered with {@link BuildList}. */
		LIST,
		/** Answered with {@link Materials}. */
		MATERIALS,
		/** Answered with {@link Sites}, as are the next two, so that one can go on looking. */
		SITES,
		/** The detail is the number of a site and how many more bots, such as "3 20". */
		HELP,
		/** The detail is the number of a site. Its builders leave. */
		STOP,
		/** Builds at the outline. The build is empty here, and in the next one. Answered with {@link Placing}. */
		PLACE,
		/** Back to the menu. Answered with {@link Placed}. */
		PLACE_LATER,
		/** What to select with. Answered with {@link Tool}, as is the next one. */
		TOOL,
		/** The detail is the id of an item. */
		SET_TOOL,
		/** Under a new name. Answered with {@link Answer}, as is everything below. */
		SAVE,
		/** In place of one that exists. */
		SAVE_AGAIN,
		/** The detail is the new name. */
		RENAME,
		/** The detail is the id of an item. Empty to have the build itself as its icon. */
		SET_ICON,
		DELETE,
		/** Every block of it. Answered with {@link Preview}. */
		PREVIEW,
		/** For its icon. Answered with {@link Small}, or with {@link BuildList} if that has changed. */
		SMALL,
		/** The detail is the number of a site and how many bots leave, such as "3 20". Answered with {@link Sites}. New ones go to the end, so that older versions understand the others. */
		FEWER
	}

	/** To the server. The build and the detail are empty where they mean nothing. */
	public record Ask(Action action, String build, String detail) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_build"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action,
			ByteBufCodecs.STRING_UTF8, Ask::build,
			ByteBufCodecs.STRING_UTF8, Ask::detail,
			Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * To the server: have something built.
	 *
	 * @param isShown only show how much room it takes, wherever the player looks. Answered with {@link Placing}, otherwise with {@link Answer}
	 * @param center means nothing if it is only shown
	 * @param quarterTurns clockwise, from 0 to 3
	 */
	public record Start(String build, boolean isShown, BlockPos center, int quarterTurns, boolean isCreative, int bots) implements CustomPacketPayload {
		public static final Type<Start> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "start_build"));
		public static final StreamCodec<ByteBuf, Start> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Start::build,
			ByteBufCodecs.BOOL, Start::isShown,
			BlockPos.STREAM_CODEC, Start::center,
			ByteBufCodecs.VAR_INT, Start::quarterTurns,
			ByteBufCodecs.BOOL, Start::isCreative,
			ByteBufCodecs.VAR_INT, Start::bots,
			Start::new
		);

		@Override
		public Type<Start> type() {
			return TYPE;
		}
	}

	/** How far builders are. @param done how many of all blocks are there */
	public record Progress(int done, int all, int bots) {
		private static final StreamCodec<ByteBuf, Progress> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Progress::done, ByteBufCodecs.VAR_INT, Progress::all, ByteBufCodecs.VAR_INT, Progress::bots, Progress::new
		);

		public int left() {
			return this.all - this.done;
		}

		/** 100 only when everything is done. */
		public int percent() {
			return (int)(100L * this.done / Math.max(this.all, 1));
		}
	}

	/**
	 * A build as it appears in the list.
	 *
	 * @param icon the id of an item
	 * @param isIconChosen by somebody. Otherwise it only stands in until there is a small build
	 * @param small the number of the {@link Small} one. 0 as long as the server has none
	 * @param size in words. Empty as long as the server has not read the build
	 * @param progress of everywhere it is being built, together. Empty if it is not
	 * @param isOfWorld whether it came with this world. Otherwise it is there for all
	 * @param problem why it cannot be used
	 */
	public record Entry(String name, String icon, boolean isIconChosen, int small, String size, int blocks, Optional<Progress> progress, boolean isOfWorld, Optional<String> problem) {
		private static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Entry::name,
			ByteBufCodecs.STRING_UTF8, Entry::icon,
			ByteBufCodecs.BOOL, Entry::isIconChosen,
			ByteBufCodecs.VAR_INT, Entry::small,
			ByteBufCodecs.STRING_UTF8, Entry::size,
			ByteBufCodecs.VAR_INT, Entry::blocks,
			ByteBufCodecs.optional(Progress.CODEC), Entry::progress,
			ByteBufCodecs.BOOL, Entry::isOfWorld,
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Entry::problem,
			Entry::new
		);

		/** What people see. Whether it is the one of the world or one's own, they see from where it is. */
		public String title() {
			return this.isOfWorld ? this.name : Shelves.bare(this.name);
		}
	}

	/**
	 * From the server: all builds, or why the player cannot have them.
	 *
	 * @param selected how much the player has selected, in words. Empty if nothing
	 * @param tool what to select with, in words
	 */
	public record BuildList(Optional<String> problem, List<Entry> builds, String selected, String tool) implements CustomPacketPayload {
		public static final Type<BuildList> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "build_list"));
		public static final StreamCodec<ByteBuf, BuildList> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), BuildList::problem,
			Entry.CODEC.apply(ByteBufCodecs.list()), BuildList::builds,
			ByteBufCodecs.STRING_UTF8, BuildList::selected,
			ByteBufCodecs.STRING_UTF8, BuildList::tool,
			BuildList::new
		);

		@Override
		public Type<BuildList> type() {
			return TYPE;
		}
	}

	/** From the server: the id of the item to select with, or why the player cannot choose it. */
	public record Tool(Optional<String> problem, String item) implements CustomPacketPayload {
		public static final Type<Tool> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "build_tool"));
		public static final StreamCodec<ByteBuf, Tool> CODEC = StreamCodec.composite(ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Tool::problem, ByteBufCodecs.STRING_UTF8, Tool::item, Tool::new);

		@Override
		public Type<Tool> type() {
			return TYPE;
		}
	}

	/** From the server: what a build takes. @param warning empty if it is not too big */
	public record Materials(String build, List<String> items, String warning) implements CustomPacketPayload {
		public static final Type<Materials> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "build_materials"));
		public static final StreamCodec<ByteBuf, Materials> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Materials::build, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Materials::items, ByteBufCodecs.STRING_UTF8, Materials::warning, Materials::new
		);

		@Override
		public Type<Materials> type() {
			return TYPE;
		}
	}

	/** From the server: what a build looks like. */
	public record Preview(String name, Build build) implements CustomPacketPayload {
		public static final Type<Preview> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "build_preview"));
		public static final StreamCodec<ByteBuf, Preview> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Preview::name, new BuildCodec(), Preview::build, Preview::new);

		@Override
		public Type<Preview> type() {
			return TYPE;
		}
	}

	/** From the server: a build as an icon. @param number another one after every change of the build */
	public record Small(int number, Build build) implements CustomPacketPayload {
		public static final Type<Small> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "small_build"));
		public static final StreamCodec<ByteBuf, Small> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Small::number, new BuildCodec(), Small::build, Small::new);

		@Override
		public Type<Small> type() {
			return TYPE;
		}
	}

	/** One place where a build is being built. @param isClearingUp whether they take away what they have climbed on */
	public record Site(int id, String place, Progress progress, boolean isClearingUp) {
		private static final StreamCodec<ByteBuf, Site> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Site::id, ByteBufCodecs.STRING_UTF8, Site::place, Progress.CODEC, Site::progress, ByteBufCodecs.BOOL, Site::isClearingUp, Site::new
		);
	}

	/** From the server: everywhere a build is being built. */
	public record Sites(String build, List<Site> sites) implements CustomPacketPayload {
		public static final Type<Sites> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "build_sites"));
		public static final StreamCodec<ByteBuf, Sites> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Sites::build, Site.CODEC.apply(ByteBufCodecs.list()), Sites::sites, Sites::new
		);

		@Override
		public Type<Sites> type() {
			return TYPE;
		}
	}

	/** From the server whenever the player starts or stops looking for a place. @param build empty if they stop */
	public record Placing(String build) implements CustomPacketPayload {
		public static final Type<Placing> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "placing_build"));
		public static final StreamCodec<ByteBuf, Placing> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Placing::build, Placing::new);

		@Override
		public Type<Placing> type() {
			return TYPE;
		}
	}

	/** From the server: where the player looked before going back to the menu. */
	public record Placed(String build, BlockPos center) implements CustomPacketPayload {
		public static final Type<Placed> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "placed_build"));
		public static final StreamCodec<ByteBuf, Placed> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Placed::build, BlockPos.STREAM_CODEC, Placed::center, Placed::new);

		@Override
		public Type<Placed> type() {
			return TYPE;
		}
	}

	/** From the server: every box of blocks to draw in the world from now on. Empty if there is none any more. */
	public record Boxes(List<Outlines.Box> boxes) implements CustomPacketPayload {
		public static final Type<Boxes> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "boxes"));
		private static final StreamCodec<ByteBuf, Outlines.Box> BOX = StreamCodec.composite(
			ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Outlines.Box::first,
			ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Outlines.Box::second,
			ByteBufCodecs.BOOL, Outlines.Box::isSelection,
			Outlines.Box::new
		);
		public static final StreamCodec<ByteBuf, Boxes> CODEC = StreamCodec.composite(BOX.apply(ByteBufCodecs.list()), Boxes::boxes, Boxes::new);

		@Override
		public Type<Boxes> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Start.TYPE, Start.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(BuildList.TYPE, BuildList.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Materials.TYPE, Materials.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Preview.TYPE, Preview.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Small.TYPE, Small.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Sites.TYPE, Sites.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().register(Placing.TYPE, Placing.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Placed.TYPE, Placed.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Tool.TYPE, Tool.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Boxes.TYPE, Boxes.CODEC);
	}
}
