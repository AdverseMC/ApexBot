package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * What the modes that fight with explosions have in common: always a totem in the offhand, and while in danger a second one
 * in the main hand; getting around between craters, and out of them; and the sword in between.
 */
abstract class ExplosiveBrain implements Brain {
	private static final double STRAFE_DISTANCE = 5.0;
	/** Closer than this, a pearl goes over the edge of a crater instead of to the target. */
	private static final double HOP_DISTANCE = 3.5;
	/** Ticks without a way to the target, as between the walls of a crater, before the bot throws a pearl to get out. */
	private static final int TRAPPED_TICKS = 40;
	private static final int DESPERATE_TICKS = 100;
	private static final int MARGIN = 4;
	private static final int WANDER_TICKS = 60;
	private static final int WANDER_TRIES = 6;
	private static final int TURN_TICKS = 20;
	private static final double HOP = 8.0;
	private static final int CLEAR_THROW = 5;

	protected final ApexBot bot;
	protected final Pearls pearls;
	protected final Eating eating;
	protected final Footwork footwork;
	private final Sorter sorter;
	private final MoveCrafting crafting;
	private final Planks planks;
	private final Junk junk;
	private final Climb climb;
	private final Parkour parkour;
	private final Brace brace;
	private final AttributeSwap swap;

	/** When the offhand was found empty, or -1. */
	private long offhandEmptySince = -1L;
	/** Since when there has been a way to go. */
	private long freeAt;
	private long foughtAt;
	private boolean trapped;
	/** If no pearl helps, the way out may be a painful drop, or has to be blown open. */
	private long desperateUntil;
	/** While trapped, the bot takes turns between walking about and looking for a route. */
	private long wanderUntil;
	private long turnAt;
	private Vec3 wanderWay = Vec3.ZERO;
	private long nextHitAt;
	private long noAxeUntil;

	protected ExplosiveBrain(final ApexBot bot, final Sorter.Layout layout) {
		this.bot = bot;
		this.sorter = new Sorter(bot, layout);
		this.crafting = new MoveCrafting(bot);
		this.planks = new Planks(bot);
		this.junk = new Junk(bot);
		this.pearls = new Pearls(bot);
		this.eating = new Eating(bot);
		this.brace = new Brace(bot);
		this.swap = new AttributeSwap(bot);
		this.swap.decide();
		this.footwork = new Footwork(bot);
		this.climb = new Climb(bot, this.footwork);
		this.parkour = new Parkour(bot, this.footwork);
	}

	// ---- What each mode does its own way ----

	/** Something that goes on even without a target. @return true while that is so */
	protected boolean continueChore() {
		return false;
	}

	/** Goes on with an attack that must not be interrupted. @return true while that is so */
	protected boolean continueAttack(final LivingEntity target) {
		return false;
	}

	/** Before anything else when free to fight, for example potions and pearls. @return true if that took the tick */
	protected abstract boolean prepare(LivingEntity target, Vec3 chest, double distance);

	/**
	 * Uses explosives if there is a chance.
	 *
	 * @param clearing there is no way to the target, so whatever is in between has to go
	 * @return true if the bot did something with its hands
	 */
	protected abstract boolean blowUp(LivingEntity target, double distance, boolean clearing);

	/** For a while the bot has blown up nothing, near the target or not. */
	protected abstract boolean isIdle();

	/** Whether {@link #continueChore} is at it. */
	protected boolean isChoreActive() {
		return false;
	}

	/** Something other than fighting is in the bot's hands, so items must stay where they are. */
	protected abstract boolean areHandsBusy();

	/** Lets go of that. */
	protected abstract void freeHands();

	/** Further away than this from the target, the bot gets closer. */
	protected abstract double tooFar();

	/** Closer than this, it backs away. */
	protected abstract double tooClose();

	/** Throws a pearl to get away. @return false if there is nowhere to go */
	protected boolean retreat(final LivingEntity target) {
		this.pearls.retreatFrom(target, this.bot.tuning().retreatDist);
		return true;
	}

	/** Eats whenever it can, not just with the usual chance. */
	protected boolean mustEat() {
		return false;
	}

	/** Changing or using items restarts the attack cooldown. */
	protected final void restartSwing() {
		this.nextHitAt = this.bot.now() + this.bot.tuning().swordCd;
	}

	// ---- The tick ----

	@Override
	public final void tick() {
		this.act();
		this.climb.endTick();
		this.parkour.endTick();
	}

	private void act() {
		this.pearls.watchFlight();
		this.keepTotem();
		// Nothing is so urgent that it is worth falling down for
		if (this.parkour.isCommitted() && this.parkour.tick() || this.continueChore()) {
			return;
		}

		boolean busy = this.eating.isActive() || this.areHandsBusy() || this.climb.isActive();
		boolean holdTotem = this.isInDanger() && (busy || this.bot.fetch(Hotbar.TOTEM, BotItems.TOTEM));
		this.sorter.preferTotem(holdTotem);
		if (!busy) {
			this.sorter.tick();
			if (!this.isChoreActive()) {
				// Restocking needs the room
				this.crafting.tick();
				this.planks.tick();
			}

			this.junk.tick();
		}

		LivingEntity target = this.bot.target();
		if (target == null) {
			this.stopUsing();
			if (this.bot.isFighting()) {
				// Everyone is dead or gone
				this.bot.stopFighting();
			} else {
				this.bot.controls().selectSlot(Hotbar.SWORD);
				this.bot.orders().travel();
			}

			return;
		}

		if (this.continueAttack(target)) {
			this.restartSwing();
			return;
		}

		if (this.brace.tick()) {
			this.stopUsing();
			return;
		}

		if (this.pearls.wantsRetreat() && this.retreat(target)) {
			this.stopUsing();
			return;
		}

		Vec3 chest = target.position().add(0.0, 0.9, 0.0);
		double distance = this.bot.player().getEyePosition().distanceTo(chest);
		this.bot.lookAt(chest);
		// All ways out take health: a pearl, a drop, or an explosion
		if (this.eating.tick(this.trapped ? Math.max(this.bot.tuning().eatHp, Blasts.MIN_HEALTH) : this.bot.tuning().eatHp, this.mustEat())) {
			this.freeHands();
			return;
		}

		if (!this.prepare(target, chest, distance)) {
			this.fight(target, distance, holdTotem);
		}
	}

	/** Not into the wall of the crater it stands in. */
	protected final boolean canThrowTowards(final Vec3 point) {
		Vec3 eye = this.bot.player().getEyePosition();
		return this.bot.terrain().isClear(eye, eye.add(point.subtract(eye).normalize().scale(CLEAR_THROW)), 2 * CLEAR_THROW);
	}

	private void stopUsing() {
		this.eating.stop();
		this.freeHands();
	}

	// ---- Fighting ----

	private void fight(final LivingEntity target, final double distance, final boolean holdTotem) {
		if (this.bot.now() - this.foughtAt > TRAPPED_TICKS) {
			// Nobody can be trapped in a fight that has only just begun
			this.freeAt = this.bot.now();
		}

		this.foughtAt = this.bot.now();
		// Explosions come first, but if there have been none for a while, the bot may as well get closer
		if ((this.climb.isActive() || this.isIdle() && !this.areHandsBusy() && !holdTotem) && this.climb.tick(target.position(), this.bot.tuning().reach)) {
			if (this.climb.isHelping()) {
				this.freeAt = this.bot.now();
				this.trapped = false;
			}

			this.restartSwing();
			return;
		}

		if (!this.climb.isActive() && !this.areHandsBusy() && this.bot.rule(Gamerule.PATHFINDING) && this.parkour.tick()) {
			this.freeAt = this.bot.now();
			this.trapped = false;
			return;
		}

		Vec3 towards = this.bot.awayFrom(target).reverse();
		boolean wandering = this.bot.now() < this.wanderUntil;
		Navigator.Route route = wandering ? Navigator.Route.HOLD : this.bot.rule(Gamerule.PATHFINDING) ? this.findRoute(target) : Navigator.Route.DIRECT;
		int wanted = route == Navigator.Route.HOLD ? 0 : distance > this.tooFar() ? 1 : distance < this.tooClose() ? -1 : 0;
		Footwork.Step step = this.footwork.choose(route, towards, wanted, distance <= STRAFE_DISTANCE);
		Vec3 way = route == Navigator.Route.FOLLOW
			? this.bot.navigator().waypoint().subtract(this.bot.position())
			: towards.scale(step.forward()).add(Footwork.leftOf(towards).scale(step.left()));
		boolean jump = this.footwork.mustJump(route, towards, step.forward());
		if (wandering) {
			way = this.wander(target);
			jump = this.bot.mustStepUp(way);
		}

		boolean cornered = false;
		if (wanted < 0 && route == Navigator.Route.DIRECT && (step.forward() == 0 || this.bot.mustStepUp(towards.reverse()))) {
			// Too close to blow anything up, and no plain way back: often in a crater, where the way out is a step up
			Vec3 out = this.bot.wayOut(target, 1.2);
			cornered = out == null;
			if (out != null) {
				way = out;
				jump = this.bot.mustStepUp(out);
			}
		}

		if (!cornered && route != Navigator.Route.HOLD || !this.isIdle()) {
			this.freeAt = this.bot.now();
		}

		this.trapped = this.bot.now() - this.freeAt > TRAPPED_TICKS;
		if (this.trapped) {
			if (this.breakOut(target, distance, towards)) {
				this.freeHands();
				return;
			}

			if (!this.pearls.isWaiting()) {
				this.desperateUntil = this.bot.now() + DESPERATE_TICKS;
				if (this.bot.now() >= this.wanderUntil + WANDER_TICKS) {
					this.wanderUntil = this.bot.now() + WANDER_TICKS;
				}
			}
		}

		if (this.blowUp(target, distance, route == Navigator.Route.HOLD && this.isDesperate())) {
			this.restartSwing();
		} else {
			// The search for something to blow up turns the head
			Vec3 waypoint = this.bot.navigator().waypoint();
			this.bot.lookAt(route == Navigator.Route.FOLLOW
				? new Vec3(waypoint.x, this.bot.player().getEyeY(), waypoint.z)
				: target.position().add(0.0, 0.9, 0.0));
			if (this.areHandsBusy()) {
				this.restartSwing();
			} else {
				this.hit(target, route != Navigator.Route.FOLLOW && distance <= this.bot.tuning().reach, holdTotem);
			}
		}

		this.footwork.walk(way, jump);
	}

	private boolean isDesperate() {
		return this.bot.now() < this.desperateUntil;
	}

	private Navigator.Route findRoute(final LivingEntity target) {
		Tuning tuning = this.bot.tuning();
		// On the edge of a crater, the target can be close and still not be in reach of anything
		return this.footwork.findRoute(target.position(), this.isIdle() ? 0.0 : tuning.reach, this.drop(target));
	}

	/** How far the bot may fall right now. */
	private int drop(final LivingEntity target) {
		int drop = this.bot.tuning().maxDrop;
		if (this.isDesperate()) {
			// A fall costs three less than its height, so at least four half hearts are left
			drop = Math.max(drop, (int)this.bot.health() - 1);
			int below = (int)(this.bot.position().y - target.getY());
			if (below > drop && this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM)) {
				// The totem is for the fall
				drop = below + MARGIN;
			}

			this.bot.dareDrop(drop);
		}

		return drop;
	}

	/** Anywhere, because from somewhere else there may be a way: for a pearl, a drop, or an explosion. */
	private Vec3 wander(final LivingEntity target) {
		int drop = this.drop(target);
		Vec3 pos = this.bot.position();
		for (int tries = 0; tries < WANDER_TRIES; tries++) {
			if (this.bot.now() < this.turnAt && this.bot.terrain().isSafe(pos, this.wanderWay.x, this.wanderWay.z, 1.2, drop)) {
				return this.wanderWay;
			}

			this.wanderWay = Vec3.directionFromRotation(0.0F, this.bot.random().nextFloat() * 360.0F);
			this.turnAt = this.bot.now() + TURN_TICKS;
		}

		return Vec3.ZERO;
	}

	/** With a pearl: to the target if nothing is in between, for example down a deep hole, or else up and over the edge. */
	private boolean breakOut(final LivingEntity target, final double distance, final Vec3 towards) {
		if (distance <= HOP_DISTANCE) {
			return this.pearls.throwOver(towards.reverse(), HOP);
		}

		Vec3 chest = target.position().add(0.0, 0.9, 0.0);
		if (this.bot.health() >= this.bot.tuning().pearlMinHp && this.pearls.canThrow() && this.canThrowTowards(chest)) {
			this.pearls.throwAfter(target, chest);
			return true;
		}

		return this.pearls.throwOver(towards, Math.max(distance, HOP));
	}

	private void hit(final LivingEntity target, final boolean inReach, final boolean holdTotem) {
		Tuning tuning = this.bot.tuning();
		long now = this.bot.now();
		if (holdTotem) {
			this.bot.controls().selectSlot(Hotbar.TOTEM);
			this.restartSwing();
			return;
		}

		boolean axe = inReach
			&& this.bot.rule(Gamerule.AXE_SWAP)
			&& now >= this.noAxeUntil
			&& target.isUsingItem()
			&& BotItems.SHIELD.test(target.getUseItem())
			&& this.bot.has(Hotbar.AXE, BotItems.AXE);
		if (inReach && now >= this.nextHitAt && this.bot.controls().selectedSlot() == Hotbar.SWORD) {
			int breaker = axe ? this.swap.againstShield(target) : -1;
			int swapTo = breaker >= 0 ? breaker : this.swap.forDamage(target);
			if (swapTo >= 0) {
				this.swap.hit(swapTo);
				this.swap.decide();
				this.nextHitAt = now + tuning.swordCd;
				this.noAxeUntil = breaker >= 0 ? now + tuning.axeLockout : this.noAxeUntil;
				return;
			}
		}

		// With a swap, the axe comes out only for the hit itself
		axe &= !this.swap.isWanted();
		int weapon = axe ? Hotbar.AXE : Hotbar.SWORD;
		if (this.bot.controls().selectedSlot() != weapon) {
			this.bot.controls().selectSlot(weapon);
			// Changing weapons restarts the attack cooldown, but an axe breaks a shield without it
			this.nextHitAt = now + (axe ? tuning.axeSwapDelay : tuning.swordCd);
		} else if (inReach && now >= this.nextHitAt) {
			this.bot.controls().attack();
			this.swap.decide();
			this.nextHitAt = now + tuning.swordCd;
			if (axe) {
				this.noAxeUntil = now + tuning.axeLockout;
			}
		}
	}

	// ---- Totems ----

	private boolean isInDanger() {
		return this.bot.rule(Gamerule.TOTEM) && (this.bot.health() <= this.bot.tuning().totemHp || !this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM));
	}

	/** After a totem is used up, the next one follows once the bot has had time to react. */
	private void keepTotem() {
		if (this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM) || !this.bot.rule(Gamerule.TOTEM)) {
			this.offhandEmptySince = -1L;
			return;
		}

		if (this.offhandEmptySince < 0L) {
			this.offhandEmptySince = this.bot.now();
		}

		if (this.bot.now() - this.offhandEmptySince >= this.bot.tuning().cpTotemDelay) {
			// Rather not the one that may be in the main hand
			int from = this.bot.find(BotItems.TOTEM, Hotbar.MAIN_START, Hotbar.MAIN_END);
			if (from >= 0) {
				this.bot.controls().swapItems(from, Hotbar.OFFHAND);
			} else {
				this.bot.fetch(Hotbar.OFFHAND, BotItems.TOTEM);
			}
		}
	}

	// ---- Everything else ----

	@Override
	public final boolean isBusy() {
		return this.eating.isActive() || this.areHandsBusy() || this.isChoreActive() || this.climb.isActive() || this.parkour.isCommitted() || this.pearls.isInFlight();
	}

	@Override
	public BotState state() {
		return this.eating.isActive() ? BotState.EATING : this.climb.isActive() ? BotState.CLIMBING : this.bot.isFighting() ? BotState.FIGHTING : BotState.IDLE;
	}

	@Override
	public void reset() {
		this.climb.reset();
		this.parkour.reset();
		this.stopUsing();
		this.pearls.reset();
		this.trapped = false;
	}

	@Override
	public void describe(final BotReport report) {
		report.topic("Melee").ready("hit", this.nextHitAt).ready("axe", this.noAxeUntil);
		this.footwork.describe(report);
		this.climb.describe(report);
		this.parkour.describe(report);
		this.eating.describe(report);
		this.pearls.describe(report);
		this.brace.describe(report);
	}
}
