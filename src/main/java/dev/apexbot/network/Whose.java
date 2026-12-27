package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Whom a page of the menu is about: all bots, a team or a single bot. A team and a bot can have the same name, so that alone is not enough. */
public record Whose(Kind kind, String name) {
	public static final Whose ALL = new Whose(Kind.ALL, "");
	static final StreamCodec<ByteBuf, Whose> CODEC = StreamCodec.composite(
		ByteBufCodecs.idMapper(id -> Kind.values()[id], Kind::ordinal), Whose::kind, ByteBufCodecs.STRING_UTF8, Whose::name, Whose::new
	);
	private static final StreamCodec<ByteBuf, List<String>> NAMES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());

	public enum Kind {
		ALL,
		TEAM,
		BOT
	}

	/** Who is chosen, and who else there is. */
	public record Choices(Whose chosen, List<String> teams, List<String> bots) {
		/** For somebody who may not know more. */
		public static final Choices NONE = new Choices(ALL, List.of(), List.of());
		static final StreamCodec<ByteBuf, Choices> CODEC = StreamCodec.composite(Whose.CODEC, Choices::chosen, NAMES, Choices::teams, NAMES, Choices::bots, Choices::new);
	}
}
