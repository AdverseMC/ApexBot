package dev.apexbot.ai;

import dev.apexbot.practice.PracticeSetup;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** What a bot of the Practice page does for whoever practises against it. Such a bot has no {@link Brain}, and still takes orders from {@code /bot}. */
public interface Drill {
	static Drill create(final ApexBot bot, final PracticeSetup setup) {
		return switch (setup.practice()) {
			case STUN_SLAM -> new Stunslammer(bot, setup);
			case COMBOS -> new ComboRunner(bot, setup);
		};
	}

	/** How the bot is set up. Whoever changes it in the menu changes a copy, which counts once the bot is spawned again. */
	PracticeSetup setup();

	/** Called every tick while the bot is alive, after its orders. */
	void tick();

	/** Something has hit the bot, and it is still alive. @param damage without its armor @param blocked whether the shield took all of it */
	void onHit(DamageSource source, float damage, boolean blocked);

	/** A hit is about to kill the bot. @param damage without its armor @return whether it does */
	boolean mayDie(DamageSource source, float damage);

	/** Where it belongs, and comes back to. */
	Vec3 place();

	/** Adds what it is doing to the output of {@code /apexbot debug}. */
	void describe(BotReport report);
}
