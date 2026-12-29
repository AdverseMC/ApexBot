package dev.apexbot.network;

import dev.apexbot.config.ApprenticeRule;
import dev.apexbot.config.ApprenticeRules;
import dev.apexbot.network.GamerulePackets.RuleState;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What a player who changes the Apprentice and the server send each other. */
public final class ApprenticePackets {
	private static final int MAX_CHANGES = 64;

	private ApprenticePackets() {
	}

	/** To the server, which answers with {@link Rules}. @param changes new values by the names of the rules, or none to only look */
	public record Ask(Map<String, Boolean> changes) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "ask_apprentice"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(
			ByteBufCodecs.<ByteBuf, String, Boolean, Map<String, Boolean>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.BOOL, MAX_CHANGES), Ask::changes, Ask::new
		);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** From the server. @param problem why the player cannot have the rules */
	public record Rules(Optional<String> problem, List<RuleState> rules) implements CustomPacketPayload {
		public static final Type<Rules> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "apprentice"));
		public static final StreamCodec<ByteBuf, Rules> CODEC = StreamCodec.composite(
			ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8), Rules::problem, RuleState.CODEC.apply(ByteBufCodecs.list()), Rules::rules, Rules::new
		);

		public static Rules refusal(final String problem) {
			return new Rules(Optional.of(problem), List.of());
		}

		public static Rules of(final ApprenticeRules rules) {
			return new Rules(Optional.empty(), Arrays.stream(ApprenticeRule.values()).map(rule -> new RuleState(
				rule.id(), Optional.of(rules.isOn(rule)), rules.isOn(rule) != rule.defaultValue(), Optional.of(rule.defaultValue()), "", List.of()
			)).toList());
		}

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
