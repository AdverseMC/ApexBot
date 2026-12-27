package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.network.DifficultyPackets.Ask;
import dev.apexbot.network.DifficultyPackets.Chosen;
import dev.apexbot.network.Whose;
import dev.apexbot.network.Whose.Kind;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;

/** Does what players ask for on the difficulties page. The same as {@code /apexbot difficulty}, for the same people. */
public final class DifficultyRequests {
	private DifficultyRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static Chosen answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "change difficulties");
		if (refusal != null) {
			return new Chosen(Optional.of(refusal), false, Whose.Choices.NONE, Optional.empty(), "");
		}

		ApexBots mod = ApexBots.of(player.level().getServer());
		if (MenuRequests.isGone(mod, ask.whose())) {
			return show(mod, Whose.ALL, Optional.of(MenuRequests.goneText(ask.whose())));
		}

		ask.difficulty().filter(mod.manager().profiles().difficulties()::contains).ifPresent(level -> MenuRequests.tellOthers(player, set(mod, ask.whose(), level)));
		return show(mod, ask.whose(), Optional.empty());
	}

	private static String set(final ApexBots mod, final Whose whose, final String level) {
		return switch (whose.kind()) {
			case ALL -> Difficulties.setForAll(mod, level);
			case TEAM -> Difficulties.set(mod, MenuRequests.team(mod, whose), level);
			case BOT -> Difficulties.set(mod, List.of(MenuRequests.bot(mod, whose)), level);
		};
	}

	private static Chosen show(final ApexBots mod, final Whose whose, final Optional<String> problem) {
		PlayerTeam team = MenuRequests.team(mod, whose);
		List<ApexBot> bots = whose.kind() == Kind.BOT ? List.of(MenuRequests.bot(mod, whose)) : Difficulties.bots(mod, team);
		Map<String, Long> counts = Difficulties.count(mod, bots);
		String shared = mod.manager().sharedDifficulty();
		boolean isSame = counts.size() == 1 && (whose.kind() != Kind.ALL || counts.containsKey(shared));
		Optional<String> level = isSame ? Optional.of(counts.keySet().iterator().next())
			: !counts.isEmpty() ? Optional.empty()
			: Optional.ofNullable(team == null ? shared : mod.teams().difficulty(team));
		String mixture = counts.isEmpty() || isSame ? ""
			: counts.entrySet().stream().map(count -> count.getValue() + " " + count.getKey()).collect(Collectors.joining(", ")) + (whose.kind() == Kind.ALL ? ", new bots " + shared : "");
		return new Chosen(problem, true, MenuRequests.choices(mod, whose), level, mixture);
	}
}
