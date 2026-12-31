package dev.apexbot.ai;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.scores.Team;

/**
 * Whom the bots are after. In a fight of a thousand against a thousand, a list for each of them would be a million entries, and somebody is hit many times per
 * tick. So bots with the same targets share one list. A list never changes: they get another one instead.
 */
final class TargetLists {
	/** In case a bot takes the place of another in a team. If the size of the team changes, that is noticed at once. */
	private static final int FORGET_TICKS = 100;

	private List<UUID> lastGiven = List.of();
	private Set<UUID> lastList = Set.of();
	/** Those who all bots of a team are after already. */
	private final Map<Team, Hunted> hunted = new HashMap<>();

	private record Hunted(Set<UUID> attackers, int members, long until) {
	}

	/** The same list for everybody who gets the same targets one after the other. */
	Set<UUID> of(final Collection<UUID> targets) {
		this.hunted.clear();
		List<UUID> given = new ArrayList<>(targets);
		if (!given.equals(this.lastGiven)) {
			this.lastGiven = given;
			this.lastList = Collections.unmodifiableSet(new LinkedHashSet<>(given));
		}

		return this.lastList;
	}

	/** Call when a bot is new or no longer has the targets it had. */
	void forgetHunted() {
		this.hunted.clear();
	}

	/** Every bot in the team is after the attacker from now on. */
	void hunt(final Team team, final UUID attacker, final List<ApexBot> bots, final long now) {
		Hunted known = this.hunted.get(team);
		if (known == null || known.until < now || known.members != team.getPlayers().size()) {
			known = new Hunted(new HashSet<>(), team.getPlayers().size(), now + FORGET_TICKS);
			this.hunted.put(team, known);
		}

		if (known.attackers.add(attacker)) {
			this.add(attacker, bots, bot -> bot.player().getTeam() == team);
		}
	}

	void add(final UUID target, final List<ApexBot> bots, final Predicate<ApexBot> condition) {
		Map<Set<UUID>, Set<UUID>> longer = new IdentityHashMap<>();
		// Most have the same one, so look into it only once
		Set<UUID> hasIt = null;
		for (ApexBot bot : bots) {
			if (bot.targetList() == hasIt) {
				continue;
			} else if (bot.targetList().contains(target)) {
				hasIt = bot.targetList();
			} else if (bot.mayHunt(target) && condition.test(bot)) {
				bot.addTarget(target, longer.computeIfAbsent(bot.targetList(), list -> {
					Set<UUID> copy = new LinkedHashSet<>(list);
					copy.add(target);
					return Collections.unmodifiableSet(copy);
				}));
			}
		}
	}

	/** Nobody is after them any more. */
	void remove(final UUID target, final List<ApexBot> bots) {
		this.hunted.values().forEach(known -> known.attackers.remove(target));
		Map<Set<UUID>, Set<UUID>> shorter = new IdentityHashMap<>();
		for (ApexBot bot : bots) {
			Set<UUID> list = bot.targetList();
			// Most have the same one, so look into it only once
			Set<UUID> now = shorter.computeIfAbsent(list, before -> {
				if (!before.contains(target)) {
					return before;
				}

				Set<UUID> copy = new LinkedHashSet<>(before);
				copy.remove(target);
				return Collections.unmodifiableSet(copy);
			});
			if (now != list) {
				bot.removeTarget(target, now);
			}
		}
	}
}