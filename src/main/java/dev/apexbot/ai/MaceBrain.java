package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Mace mode: attacks from the air whenever it can, and fights on the ground like the other melee modes in between. */
final class MaceBrain extends MeleeBrain {
	private static final int CROWD = 3;
	private static final double CROWD_DISTANCE = 8.0;

	private final ApexBot bot;
	private final MaceAttack attack;
	private long nextTotemAt;

	MaceBrain(final ApexBot bot) {
		super(bot, true, false, false, new Sorter(bot, Sorter.Layout.MACE));
		this.bot = bot;
		this.attack = new MaceAttack(bot, this.buffs(), this.pearls());
	}

	@Override
	protected boolean continueSpecialAttack() {
		this.keepTotem();
		return this.attack.tick();
	}

	@Override
	protected boolean startSpecialAttack(final LivingEntity target) {
		return this.attack.start(target);
	}

	/** Among many enemies, the air is the safest place, and there is never a good moment to eat. */
	@Override
	protected boolean startUrgentAttack(final LivingEntity target) {
		if (this.attack.startEscape()) {
			return true;
		}

		return !this.isEating()
			&& this.bot.health() >= this.bot.tuning().retreatHp + 2.0
			&& this.bot.targetsWithin(CROWD_DISTANCE) >= CROWD
			&& (this.buffs().tick() || this.attack.start(target));
	}

	@Override
	protected boolean isInSpecialAttack() {
		return this.attack.isActive();
	}

	@Override
	public int finished() {
		return this.attack.finished();
	}

	@Override
	public boolean isReady() {
		return this.attack.isReady();
	}

	/** The totem stays in the offhand all the time. After one is used up, the next one takes its place. */
	private void keepTotem() {
		if (this.bot.now() < this.nextTotemAt || !this.bot.has(Hotbar.OFFHAND, ItemStack::isEmpty) || !this.bot.rule(Gamerule.TOTEM)) {
			return;
		}

		this.nextTotemAt = this.bot.now() + this.bot.tuning().refillInterval;
		this.bot.fetch(Hotbar.OFFHAND, BotItems.TOTEM);
	}

	@Override
	public void describe(final BotReport report) {
		this.attack.describe(report);
		super.describe(report);
	}
}