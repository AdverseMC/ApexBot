package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.config.ApprenticeRule;
import dev.apexbot.network.ApprenticePackets.Ask;
import dev.apexbot.network.ApprenticePackets.Rules;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;

/** Does what operators ask for on the screen about the Apprentice. */
public final class ApprenticeRequests {
	private ApprenticeRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static Rules answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "change the Apprentice");
		if (refusal != null) {
			return Rules.refusal(refusal);
		}

		ApexBots mod = ApexBots.of(player.level().getServer());
		Map<ApprenticeRule, Boolean> changes = new EnumMap<>(ApprenticeRule.class);
		ask.changes().forEach((id, value) -> {
			ApprenticeRule rule = ApprenticeRule.byId(id);
			if (rule != null) {
				changes.put(rule, value);
			}
		});
		if (!changes.isEmpty()) {
			mod.apprentice().set(changes);
			changes.forEach((rule, value) -> MenuRequests.tellOthers(player, "Apprentice: " + rule.id() + " = " + value));
		}

		return Rules.of(mod.apprentice());
	}
}
