package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.config.Gamerule;
import dev.apexbot.network.GamerulePackets.Ask;
import dev.apexbot.network.GamerulePackets.RuleState;
import dev.apexbot.network.GamerulePackets.Rules;
import dev.apexbot.network.Whose;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/** Does what players ask for on the gamerules page. The same as {@code /apexbot gamerule}, for the same people. */
public final class GameruleRequests {
	/** More names than this nobody reads. */
	private static final int MAX_EXCEPTIONS = 8;

	private GameruleRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static Rules answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "change gamerules");
		if (refusal != null) {
			return new Rules(Optional.of(refusal), Whose.Choices.NONE, List.of());
		}

		ApexBots mod = ApexBots.of(player.level().getServer());
		if (MenuRequests.isGone(mod, ask.whose())) {
			return show(mod, GameruleScope.all(mod), Whose.ALL, Optional.of(MenuRequests.goneText(ask.whose())));
		}

		GameruleScope scope = scope(mod, ask.whose());
		String done = carryOut(scope, ask);
		if (done != null) {
			MenuRequests.tellOthers(player, done);
		}

		return show(mod, scope, ask.whose(), Optional.empty());
	}

	private static GameruleScope scope(final ApexBots mod, final Whose whose) {
		return switch (whose.kind()) {
			case ALL -> GameruleScope.all(mod);
			case TEAM -> GameruleScope.of(mod, MenuRequests.team(mod, whose));
			case BOT -> GameruleScope.of(mod, MenuRequests.bot(mod, whose));
		};
	}

	/** @return what to tell people about it, or null if nothing was done */
	private static @Nullable String carryOut(final GameruleScope scope, final Ask ask) {
		Gamerule rule = Gamerule.byId(ask.rule());
		boolean isKnown = rule != null && scope.has(rule);
		return switch (ask.action()) {
			case SET -> isKnown && (ask.value().isPresent() || rule.canBeAutomatic()) ? GameruleCommand.set(scope, rule, ask.value().orElse(null)) : null;
			case RESET -> isKnown ? GameruleCommand.reset(scope, rule) : null;
			case RESET_ALL -> {
				scope.resetAll();
				yield "Reset " + Paint.name("all") + " gamerules" + scope.where();
			}
			case SHOW -> null;
		};
	}

	private static Rules show(final ApexBots mod, final GameruleScope scope, final Whose whose, final Optional<String> problem) {
		List<ApexBot> bots = Difficulties.bots(mod, null);
		return new Rules(
			problem,
			MenuRequests.choices(mod, whose),
			Arrays.stream(Gamerule.values()).filter(scope::has).map(rule -> new RuleState(
				rule.id(), Optional.ofNullable(scope.get(rule)), scope.isSet(rule), scope.isSet(rule) ? "" : scope.origin(rule), exceptions(mod, scope, rule, bots)
			)).toList()
		);
	}

	private static List<String> exceptions(final ApexBots mod, final GameruleScope scope, final Gamerule rule, final List<ApexBot> bots) {
		if (scope.bot() != null) {
			return List.of();
		}

		Stream<String> teams = (scope.team() == null ? mod.teams().all() : List.<PlayerTeam>of()).stream().map(team -> exception("team " + BotTeams.displayName(team), GameruleScope.of(mod, team), rule));
		Stream<String> members = rule.isForTeams() ? Stream.empty()
			: bots.stream().filter(bot -> scope.team() == null || bot.body().player().getTeam() == scope.team()).map(bot -> exception(bot.name(), GameruleScope.of(mod, bot), rule));
		List<String> all = Stream.concat(teams, members).filter(text -> !text.isEmpty()).toList();
		if (all.size() <= MAX_EXCEPTIONS) {
			return all;
		}

		List<String> some = new ArrayList<>(all.subList(0, MAX_EXCEPTIONS));
		some.add((all.size() - MAX_EXCEPTIONS) + " more");
		return some;
	}

	private static String exception(final String who, final GameruleScope scope, final Gamerule rule) {
		Boolean value = scope.get(rule);
		return scope.isSet(rule) ? who + ": " + (value == null ? "auto" : value ? "on" : "off") : "";
	}
}
