package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.scores.TeamColor;

/** What a player with the teams page open and the server send each other. The teams are on the server, and the page only shows them. */
public final class TeamPackets {
	/** In bytes. Every player there is, and every team. */
	private static final int MAX_SIZE = 1 << 23;

	private TeamPackets() {
	}

	/** What the page can ask for. */
	public enum Action {
		/** Answered with {@link TeamList}. */
		LIST,
		/** Answered with {@link Members}, as are the next two. */
		MEMBERS,
		/** The detail is the names, each on a line of its own. */
		ADD,
		REMOVE,
		/** Answered with {@link Answer}, as is everything below. */
		CREATE,
		/** The detail is the new name. */
		RENAME,
		/** The detail is a color as in {@code /apexbot team color}. */
		SET_COLOR,
		DELETE,
		/** The detail is whom, as in {@code /apexbot team start}. */
		ATTACK,
		STOP,
		/** The detail is how many. */
		SPAWN,
		/** The detail is the kit. */
		GIVE_KIT,
		/** The detail is how many bots leave the game. */
		REMOVE_BOTS
	}

	/** To the server. The team and the detail are empty where they mean nothing. */
	public record Ask(Action action, String team, String detail) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_team"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action,
			ByteBufCodecs.STRING_UTF8, Ask::team,
			ByteBufCodecs.STRING_UTF8, Ask::detail,
			Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * A team as it appears in the list.
	 *
	 * @param alive how many of the members are alive and here
	 * @param kills since its last fight began, as are the deaths
	 * @param targets whom it is attacking, or empty
	 */
	public record Entry(String name, Optional<TeamColor> color, int alive, int members, int kills, int deaths, String difficulty, String targets) {
		private static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Entry::name,
			ByteBufCodecs.optional(TeamColor.STREAM_CODEC), Entry::color,
			ByteBufCodecs.VAR_INT, Entry::alive,
			ByteBufCodecs.VAR_INT, Entry::members,
			ByteBufCodecs.VAR_INT, Entry::kills,
			ByteBufCodecs.VAR_INT, Entry::deaths,
			ByteBufCodecs.STRING_UTF8, Entry::difficulty,
			ByteBufCodecs.STRING_UTF8, Entry::targets,
			Entry::new
		);
	}

	/** From the server: all teams, or why the player cannot have them. */
	public record TeamList(Optional<String> problem, List<Entry> teams) implements CustomPacketPayload {
		public static final Type<TeamList> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "team_list"));
		public static final StreamCodec<ByteBuf, TeamList> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), TeamList::problem, Entry.CODEC.apply(ByteBufCodecs.list()), TeamList::teams, TeamList::new
		);

		@Override
		public Type<TeamList> type() {
			return TYPE;
		}
	}

	/** Somebody who is in a team, or could be. @param team the one they are in, or empty */
	public record Member(String name, String team, boolean isHere) {
		private static final StreamCodec<ByteBuf, Member> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Member::name, ByteBufCodecs.STRING_UTF8, Member::team, ByteBufCodecs.BOOL, Member::isHere, Member::new
		);
	}

	/** From the server: everyone who is here, and the members of one team who are not. */
	public record Members(String team, List<Member> everyone) implements CustomPacketPayload {
		public static final Type<Members> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "team_members"));
		public static final StreamCodec<ByteBuf, Members> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Members::team, Member.CODEC.apply(ByteBufCodecs.list()), Members::everyone, Members::new);

		@Override
		public Type<Members> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(TeamList.TYPE, TeamList.CODEC, MAX_SIZE);
		PayloadTypeRegistry.clientboundPlay().registerLarge(Members.TYPE, Members.CODEC, MAX_SIZE);
	}
}
