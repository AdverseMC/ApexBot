package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Combat mode {@code auto}: fights in whichever mode the bot has the items for. With items for several, it takes turns: each
 * turn ends when the mode's {@link Brain} has finished a few attacks, and what comes next depends on the situation, on what goes
 * well after the last one, on how long ago each was used, and on chance.
 *
 * <p>It only ever changes the brain in between attacks, never knows how an attack works, and leaves the bot alone if somebody has
 * chosen a mode for it.
 */
final class Director {
	/** Ticks between looks at the items. */
	private static final int CHECK_TICKS = 20;
	/** Something needed may only be on its way back, such as a bucket. So the bot gives up on a mode only after this many ticks without. */
	private static final int PATIENCE = 60;
	/** Even if nothing worked out, it is time for something else. */
	private static final int TURN_TICKS = 160;
	/** After a hit, the game ignores all damage that is not greater for this long. A new attack right away would be wasted. */
	private static final int IMMUNITY_TICKS = 10;
	/** A minecart explodes only when the shot arrives. */
	private static final int SHOT_TICKS = 10;
	/** Others may be hitting the same target all the time, so waiting for that has to end. */
	private static final int LONGEST_WAIT = 25;
	/** Room for a jump with a wind charge. */
	private static final int OPEN_SKY = 10;
	private static final double NEAR = 3.0;
	private static final double FAR = 4.0;

	private final ApexBot bot;
	private final Arsenal arsenal;
	private final Footwork footwork;
	private final Blasts blasts;
	private @Nullable CombatMode locked;

	/** The special modes there are items for. */
	private List<CombatMode> special = List.of();
	private CombatMode melee = CombatMode.DEFAULT;
	private long checkAt;
	private long lackingSince = -1L;

	/** When the turn began, or -1 before the first one of a fight. */
	private long turnSince = -1L;
	private int turnEndsAt;
	private int finishedBefore;
	private long finishedAt;
	private long handsFreeAt;
	private final Map<CombatMode, Long> usedAt = new EnumMap<>(CombatMode.class);

	Director(final ApexBot bot, final @Nullable CombatMode locked) {
		this.bot = bot;
		this.arsenal = new Arsenal(bot);
		this.footwork = new Footwork(bot);
		this.blasts = new Blasts(bot);
		this.locked = locked;
		this.look();
	}

	/** @param mode the only one to use from now on, or null for {@code auto} */
	void lock(final @Nullable CombatMode mode) {
		this.locked = mode;
		this.look();
		this.reset();
	}

	boolean isLocked() {
		return this.locked != null;
	}

	/** Several modes take turns, so none should go on forever. */
	boolean isMixing() {
		return this.locked == null && this.special.size() > 1;
	}

	/** The mode to be in without a fight, or with nothing to choose from. */
	CombatMode best() {
		return this.locked != null ? this.locked : this.special.isEmpty() ? this.melee : this.special.getFirst();
	}

	/** The fight is over. */
	void reset() {
		this.turnSince = -1L;
		this.handsFreeAt = 0L;
		this.lackingSince = -1L;
	}

	void look() {
		this.checkAt = this.bot.now() + CHECK_TICKS;
		if (this.locked == null) {
			this.special = this.arsenal.special();
			this.melee = this.arsenal.melee();
		}
	}

	private boolean isAvailable(final CombatMode mode) {
		return this.special.contains(mode) || mode == this.melee || mode == CombatMode.SWORD;
	}

	// ---- The tick ----

	/** @return true while the bot is rearranging its hotbar, and can do nothing else but walk */
	boolean tick() {
		if (this.locked != null) {
			return false;
		}

		long now = this.bot.now();
		if (now >= this.checkAt) {
			this.look();
		}

		LivingEntity target = this.bot.target();
		if (now < this.handsFreeAt && target != null) {
			if (now - this.turnSince < LONGEST_WAIT) {
				// Something from the turn before may have hit only now
				this.handsFreeAt = Math.max(this.handsFreeAt, now + immunity(target));
			}

			this.keepMoving(target);
			return true;
		}

		int finished = this.bot.brain().finished();
		if (finished != this.finishedBefore) {
			this.finishedBefore = finished;
			this.finishedAt = now;
		}

		this.lackingSince = this.isAvailable(this.bot.mode()) ? -1L : this.lackingSince < 0L ? now : this.lackingSince;
		if (this.bot.brain().isBusy()) {
			return false;
		}

		if (!this.bot.isFighting()) {
			this.change(this.best());
			return false;
		}

		if (target == null || !this.bot.player().onGround()) {
			return false;
		}

		boolean first = this.turnSince < 0L;
		if (this.isMixing()) {
			if (!first && this.lackingSince < 0L && finished < this.turnEndsAt && now - this.turnSince <= TURN_TICKS) {
				return false;
			}

			this.startTurn(this.choose(target), target, first);
		} else if (this.bot.mode() != this.best() && (first || this.lackingSince < 0L || now - this.lackingSince >= PATIENCE)) {
			this.startTurn(this.best(), target, first);
		} else {
			this.turnSince = first ? now : this.turnSince;
		}

		return now < this.handsFreeAt;
	}

	/** For how many more ticks the last hit on them counts, whoever it came from. */
	private static int immunity(final LivingEntity target) {
		return target.hurtTime;
	}

	private void startTurn(final CombatMode next, final LivingEntity target, final boolean first) {
		long now = this.bot.now();
		this.usedAt.put(this.bot.mode(), now);
		int settling = IMMUNITY_TICKS + (this.bot.mode() == CombatMode.TNT_MINECART ? SHOT_TICKS : 0);
		if (this.change(next) && !first) {
			this.handsFreeAt = Math.max(now + Math.max(this.bot.tuning().modeDelay, immunity(target)), this.finishedAt + settling);
		}

		this.turnSince = now;
		this.turnEndsAt = this.bot.brain().finished() + this.attacks(next);
	}

	private boolean change(final CombatMode next) {
		if (next == this.bot.mode()) {
			return false;
		}

		this.bot.fightAs(next);
		this.finishedBefore = this.bot.brain().finished();
		this.lackingSince = -1L;
		return true;
	}

	/** Without a hand free: stays close, faces the target, and keeps strafing. */
	private void keepMoving(final LivingEntity target) {
		Vec3 towards = this.bot.awayFrom(target).reverse();
		double distance = Math.sqrt(this.bot.distanceToTargetSqr());
		Navigator.Route route = this.bot.rule(Gamerule.PATHFINDING) ? this.footwork.findRoute(target) : Navigator.Route.DIRECT;
		int wanted = route == Navigator.Route.HOLD ? 0 : distance > FAR ? 1 : distance < NEAR ? -1 : 0;
		Footwork.Step step = this.footwork.choose(route, towards, wanted, true);
		this.bot.lookAt(target.position().add(0.0, 0.9, 0.0));
		Vec3 way = route == Navigator.Route.FOLLOW
			? this.bot.navigator().waypoint().subtract(this.bot.position())
			: towards.scale(step.forward()).add(Footwork.leftOf(towards).scale(step.left()));
		this.footwork.walk(way, this.footwork.mustJump(route, towards, step.forward()));
	}

	// ---- What comes next ----

	/** How many attacks a turn lasts. */
	private int attacks(final CombatMode mode) {
		return switch (mode) {
			case MACE -> 1;
			case TNT_MINECART -> 1 + this.bot.random().nextInt(2);
			case CPVP -> 1 + this.bot.random().nextInt(3);
			case SWORD, DIAMOND_SMP -> 2 + this.bot.random().nextInt(3);
		};
	}

	/** At random, but what suits the situation is more likely. */
	private CombatMode choose(final LivingEntity target) {
		List<CombatMode> options = new ArrayList<>(this.special);
		options.add(this.melee);
		double[] weights = options.stream().mapToDouble(mode -> this.weight(mode, target)).toArray();
		double sum = 0.0;
		for (double weight : weights) {
			sum += weight;
		}

		double pick = this.bot.random().nextDouble() * sum;
		for (int i = 0; i < weights.length; i++) {
			pick -= weights[i];
			if (pick < 0.0) {
				return options.get(i);
			}
		}

		return this.melee;
	}

	private double weight(final CombatMode mode, final LivingEntity target) {
		long unused = this.bot.now() - this.usedAt.getOrDefault(mode, 0L);
		double variety = mode == this.bot.mode() ? 0.25 : 1.0 + Math.min(unused / 300.0, 2.0);
		return this.fit(mode, target) * followUp(this.bot.mode(), mode) * variety;
	}

	/** How well a mode suits the situation. */
	private double fit(final CombatMode mode, final LivingEntity target) {
		double distance = Math.sqrt(this.bot.distanceToTargetSqr());
		return switch (mode) {
			case MACE -> !this.bot.brain(mode).isReady() || !this.isSkyOpen() ? 0.1 : distance > 6.0 ? 1.6 : 1.0;
			case CPVP, TNT_MINECART -> !this.canBlowUp(target) ? 0.1 : distance < 7.0 ? 1.3 : 0.8;
			case SWORD, DIAMOND_SMP -> distance < 4.5 ? 0.9 : 0.3;
		};
	}

	/** What goes well after what. A target that was knocked back stands where a minecart fits, and one that has just used up its totem is weak. */
	private static double followUp(final CombatMode last, final CombatMode next) {
		boolean good = switch (last) {
			case SWORD, DIAMOND_SMP -> next == CombatMode.TNT_MINECART;
			case MACE -> next == CombatMode.CPVP;
			case CPVP -> next == CombatMode.MACE;
			case TNT_MINECART -> next == CombatMode.SWORD || next == CombatMode.DIAMOND_SMP;
		};
		return good ? 1.6 : 1.0;
	}

	private boolean isSkyOpen() {
		Vec3 pos = this.bot.position();
		return this.bot.terrain().isClear(pos.add(0.0, 2.0, 0.0), pos.add(0.0, OPEN_SKY, 0.0), 2 * OPEN_SKY);
	}

	/** By the rules of {@link Blasts}: not without a totem when hurt, and not next to a teammate. */
	private boolean canBlowUp(final LivingEntity target) {
		boolean safe = this.bot.health() >= Blasts.MIN_HEALTH || this.bot.find(BotItems.TOTEM, 0, Hotbar.OFFHAND + 1) >= 0;
		return safe && Blasts.sparesAllies(target.position(), this.blasts.alliesNear(target.position()));
	}

	// ---- For people ----

	String label() {
		return this.locked != null ? this.locked.id() : "auto (" + this.bot.mode().id() + ")";
	}

	void describe(final BotReport report) {
		if (this.locked == null) {
			report.topic("Auto").add("can use", this.special.isEmpty() ? this.melee.id() : this.special.stream().map(CombatMode::id).collect(Collectors.joining(", ")) + ", " + this.melee.id());
			report.addIf(this.isMixing(), "taking turns").until("rearranging items", this.handsFreeAt);
			if (this.isMixing() && this.turnSince >= 0L) {
				report.add("attacks left in this turn", Math.max(0, this.turnEndsAt - this.bot.brain().finished()));
			}
		}
	}
}
