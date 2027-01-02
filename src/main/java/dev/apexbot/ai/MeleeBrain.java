package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import net.minecraft.world.entity.LivingEntity;

/**
 * Sword and diamond_smp, and what {@link MaceBrain} does on the ground. Each tick the first behaviour with something to do gets the bot, in order of urgency:
 * getting unstuck, repairing, staying alive, preparing, and only then fighting.
 */
class MeleeBrain implements Brain {
	private final ApexBot bot;
	/** Whether the bot gets itself out of cobwebs. */
	private final boolean escapesWebs;
	/** Whether it also gets its targets out, to hit them. */
	private final boolean breaksWebs;

	private final Sorter sorter;
	private final MoveCrafting crafting;
	private final Planks planks;
	private final Junk junk;
	private final Climb climb;
	private final Parkour parkour;
	private final WaterPickup waterPickup;
	private final WebEscape webEscape;
	private final Pearls pearls;
	private final WebDrop webDrop;
	private final Eating eating;
	private final TotemSwap totem;
	private final Mending mending;
	private final Buffs buffs;
	private final Brace brace;
	private final WebBreak webBreak;
	private final WebTrap webTrap;
	private final Retreat retreat;
	private final Melee melee;

	/** @param refillsBuckets whether it looks for water when its last bucket is empty */
	MeleeBrain(final ApexBot bot, final boolean escapesWebs, final boolean breaksWebs, final boolean refillsBuckets, final Sorter sorter) {
		this.bot = bot;
		this.escapesWebs = escapesWebs;
		this.breaksWebs = breaksWebs;
		this.sorter = sorter;
		this.crafting = new MoveCrafting(bot);
		this.planks = new Planks(bot);
		this.junk = new Junk(bot);
		Footwork footwork = new Footwork(bot);
		this.climb = new Climb(bot, footwork);
		this.parkour = new Parkour(bot, footwork);
		this.waterPickup = new WaterPickup(bot, footwork, refillsBuckets);
		this.webEscape = new WebEscape(bot, footwork, this.waterPickup);
		this.pearls = new Pearls(bot);
		this.webEscape.setPearls(this.pearls);
		this.webDrop = new WebDrop(bot, this.pearls);
		this.eating = new Eating(bot);
		this.totem = new TotemSwap(bot);
		this.mending = new Mending(bot, this.pearls, this.webDrop, this.eating, this.totem);
		this.buffs = new Buffs(bot);
		this.brace = new Brace(bot);
		this.webBreak = new WebBreak(bot, this.webEscape, this.waterPickup);
		this.webTrap = new WebTrap(bot);
		this.retreat = new Retreat(bot, this.pearls, this.eating, new WebBubble(bot, footwork), this.webEscape, this.webDrop);
		this.melee = new Melee(bot, this.totem, this.webBreak);
	}

	// ---- For modes that add something of their own ----

	/** Goes on with an attack that needs the bot's full attention. @return true while that is so */
	protected boolean continueSpecialAttack() {
		return false;
	}

	/** Called whenever the bot is free to attack. @return false to fight normally */
	protected boolean startSpecialAttack(final LivingEntity target) {
		return false;
	}

	/** Called before the bot blocks, drinks, eats or runs away. @return true if this is better than all of that */
	protected boolean startUrgentAttack(final LivingEntity target) {
		return false;
	}

	/** Items must stay where they are during one. */
	protected boolean isInSpecialAttack() {
		return false;
	}

	protected final Buffs buffs() {
		return this.buffs;
	}

	protected final Pearls pearls() {
		return this.pearls;
	}

	protected final boolean isEating() {
		return this.eating.isActive();
	}

	// ---- The tick ----

	@Override
	public void tick() {
		this.act();
		this.climb.endTick();
		this.parkour.endTick();
	}

	private void act() {
		this.pearls.watchFlight();
		if (!this.isUsingSlots()) {
			this.sorter.tick();
			// Before the logs are gone
			this.crafting.tick();
			this.planks.tick();
			this.junk.tick();
		}

		// Nothing is so urgent that it is worth falling down for
		if (this.parkour.isCommitted() && this.parkour.tick() || this.doSomethingUrgent()) {
			this.melee.interrupt();
			return;
		}

		LivingEntity target = this.bot.target();
		if (target != null) {
			if (!this.totem.isActive() && this.startSpecialAttack(target)) {
				this.melee.reset();
				return;
			}

			if (!this.totem.isActive() && this.bot.rule(Gamerule.PATHFINDING) && (this.parkour.tick() || this.climb.tick(target.position(), this.bot.tuning().reach))) {
				this.melee.interrupt();
				return;
			}

			this.melee.tick(target);
		} else if (this.bot.isFighting()) {
			// Everyone is dead or gone
			this.bot.stopFighting();
		} else {
			this.idle();
			this.bot.orders().travel();
		}
	}

	/** Items must stay where they are. */
	private boolean isUsingSlots() {
		return this.isInSpecialAttack() || this.eating.isActive() || this.totem.isActive() || this.mending.isActive() || this.webEscape.isActive() || this.webDrop.isActive() || this.webBreak.isActive()
			|| this.climb.isActive() || this.retreat.isPlacing();
	}

	@Override
	public boolean isBusy() {
		return this.isUsingSlots() || this.retreat.isActive() || this.parkour.isCommitted() || this.pearls.isInFlight();
	}

	@Override
	public int finished() {
		return this.melee.hits();
	}

	private boolean doSomethingUrgent() {
		if (this.totem.watch()) {
			this.buffs.renewAll();
		}

		// Shield and potions at once, even before getting out of a cobweb
		if (this.totem.hasJustPopped() && !this.isInSpecialAttack() && (this.totem.tick(false) || this.buffs.tick(0.0))) {
			this.eating.stop();
			return true;
		}

		this.retreat.keepWebs();
		if (this.escapesWebs && this.webEscape.tick()) {
			this.eating.stop();
			return true;
		}

		if (this.continueSpecialAttack()) {
			return true;
		}

		boolean retreating = this.retreat.isActive();
		if (!this.eating.isActive() && !retreating && (this.webDrop.tick() || !this.isUsingSlots() && this.waterPickup.tick() || this.mending.tick())) {
			return true;
		}

		boolean recovering = this.totem.isActive();
		LivingEntity target = this.bot.target();
		if (target != null && !recovering && !retreating && this.startUrgentAttack(target)) {
			this.eating.stop();
			return true;
		}

		// With a totem first, because landing with a pearl hurts
		if (this.totem.tick(this.eating.isActive())) {
			this.eating.stop();
			return true;
		}

		if (target != null && this.retreat.throwPearl(target)) {
			return true;
		}

		if (!this.eating.isActive() && !retreating && this.brace.tick()) {
			return true;
		}

		if (target != null && this.retreat.tick(target)) {
			return true;
		}

		if (this.bot.isFighting() && !recovering && !this.eating.isActive() && this.buffs.tick()) {
			return true;
		}

		if (this.eating.tick()) {
			return true;
		}

		if (target == null) {
			return false;
		}

		if (!recovering && this.pearls.chase(target, this.melee.aimPoint(target))) {
			return true;
		}

		if (this.breaksWebs && this.webBreak.tick(target)) {
			return true;
		}

		return !recovering && this.melee.canSpareItsHands(target) && this.webTrap.tick(target);
	}

	private void idle() {
		boolean recovering = this.totem.isActive();
		this.bot.controls().selectSlot(recovering ? Hotbar.TOTEM : Hotbar.SWORD);
		if (recovering) {
			this.bot.holdUse();
		}
	}

	@Override
	public BotState state() {
		if (this.webEscape.isActive()) {
			return BotState.REJECTING;
		} else if (this.mending.isActive()) {
			return BotState.MENDING;
		} else if (this.eating.isActive()) {
			return BotState.EATING;
		} else if (this.totem.isActive()) {
			return BotState.RECOVERING;
		} else if (this.climb.isActive()) {
			return BotState.CLIMBING;
		}

		return this.bot.isFighting() ? BotState.FIGHTING : BotState.IDLE;
	}

	@Override
	public void onTargetGone(final LivingEntity target) {
		this.pearls.expect(target);
	}

	@Override
	public void reset() {
		this.climb.reset();
		this.parkour.reset();
		this.mending.reset();
		this.webEscape.reset();
		this.webDrop.reset();
		this.waterPickup.reset();
		this.webBreak.reset();
		this.webTrap.reset();
		this.pearls.reset();
		this.retreat.reset();
		this.eating.stop();
		this.melee.reset();
	}

	@Override
	public void describe(final BotReport report) {
		this.melee.describe(report);
		this.climb.describe(report);
		this.parkour.describe(report);
		this.eating.describe(report);
		this.totem.describe(report);
		this.pearls.describe(report);
		this.retreat.describe(report);
		this.webEscape.describe(report);
		this.webDrop.describe(report);
		this.webBreak.describe(report);
		this.webTrap.describe(report);
		this.waterPickup.describe(report);
		this.buffs.describe(report);
		this.brace.describe(report);
		this.mending.describe(report);
	}
}
