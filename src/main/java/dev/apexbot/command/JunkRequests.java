package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.config.JunkRules;
import dev.apexbot.network.JunkPackets.Ask;
import dev.apexbot.network.JunkPackets.Rules;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** Does what operators ask for on the screen about junk. */
public final class JunkRequests {
	/** If there are more, others are only told how many. */
	private static final int TOLD = 5;

	private JunkRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static Rules answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "change what is junk");
		if (refusal != null) {
			return Rules.refusal(refusal);
		}

		JunkRules rules = ApexBots.of(player.level().getServer()).junkRules();
		Map<String, Optional<Boolean>> changes = new HashMap<>();
		ask.changes().forEach((id, value) -> {
			// Something that was chosen for a mod which is gone can still be taken back
			if (isItem(id) || value.isEmpty() && rules.get(id) != null) {
				changes.put(id, value);
			}
		});
		if (!changes.isEmpty()) {
			rules.set(changes);
			MenuRequests.tellOthers(player, "Junk: " + (changes.size() > TOLD ? changes.size() + " items changed"
				: changes.entrySet().stream().map(change -> change.getKey() + " = " + change.getValue().map(isJunk -> isJunk ? "junk" : "keep").orElse("automatic")).sorted().collect(Collectors.joining(", "))));
		}

		return new Rules(Optional.empty(), Map.copyOf(rules.all()));
	}

	private static boolean isItem(final String id) {
		Identifier parsed = Identifier.tryParse(id);
		return parsed != null && parsed.toString().equals(id) && BuiltInRegistries.ITEM.containsKey(parsed);
	}
}
