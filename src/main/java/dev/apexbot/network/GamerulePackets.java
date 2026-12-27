package dev.apexbot.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a player with the gamerules page open and the server send each other. The rules are on the server, and the page only shows them. */
public final class GamerulePackets {
	private static final StreamCodec<ByteBuf, List<String>> NAMES = ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list());
	/** Empty means automatic. */
	private static final StreamCodec<ByteBuf, Optional<Boolean>> VALUE = ByteBufCodecs.optional(ByteBufCodecs.BOOL);

	private GamerulePackets() {
	}

	/** What the page can ask for. All of it is answered with {@link Rules}. */
	public enum Action {
		SHOW,
		SET,
		/** Back to what is above, or to the default. */
		RESET,
		RESET_ALL
	}

	/** To the server. The rule and the value mean nothing where they are not needed. */
	public record Ask(Action action, Whose whose, String rule, Optional<Boolean> value) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_gamerules"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.idMapper(id -> Action.values()[id], Action::ordinal), Ask::action,
			Whose.CODEC, Ask::whose,
			ByteBufCodecs.STRING_UTF8, Ask::rule,
			VALUE, Ask::value,
			Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/**
	 * A rule as it is for somebody.
	 *
	 * @param isOwn whether it was set for just them
	 * @param origin if not, where the value comes from, such as "team reds". Empty for the default
	 * @param exceptions who has a value of their own below this, such as "team reds: off"
	 */
	public record RuleState(String rule, Optional<Boolean> value, boolean isOwn, String origin, List<String> exceptions) {
		private static final StreamCodec<ByteBuf, RuleState> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, RuleState::rule,
			VALUE, RuleState::value,
			ByteBufCodecs.BOOL, RuleState::isOwn,
			ByteBufCodecs.STRING_UTF8, RuleState::origin,
			NAMES, RuleState::exceptions,
			RuleState::new
		);
	}

	/**
	 * From the server.
	 *
	 * @param problem what to tell the player. Without any rules, that is why they cannot have them
	 */
	public record Rules(Optional<String> problem, Whose.Choices choices, List<RuleState> rules) implements CustomPacketPayload {
		public static final Type<Rules> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "gamerules"));
		public static final StreamCodec<ByteBuf, Rules> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Rules::problem,
			Whose.Choices.CODEC, Rules::choices,
			RuleState.CODEC.apply(ByteBufCodecs.list()), Rules::rules,
			Rules::new
		);

		@Override
		public Type<Rules> type() {
			return TYPE;
		}
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Rules.TYPE, Rules.CODEC);
	}
}
