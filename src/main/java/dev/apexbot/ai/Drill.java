package dev.apexbot.ai;

import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetup;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;

/** What a bot of the Practice page does for whoever practises against it. Such a bot has no {@link Brain}, and still takes orders from {@code /bot}. */
public interface Drill {
	static Drill create(final ApexBot bot, final PracticeSetup setup) {
		return switch (setup.practice()) {
			case STUN_SLAM -> new Stunslammer(bot, setup);
		};
	}

	Practice practice();

	/** Called every tick while the bot is alive, after its orders. */
	void tick();

	/** Something has hit the bot, and it is still alive. @param blocked whether the shield took all of it */
	void onHit(DamageSource source, float damage, boolean blocked);

	/** A hit is about to kill the bot. @return whether it does */
	boolean mayDie(DamageSource source, float damage);

	/** Where it belongs, and comes back to. */
	Vec3 place();

	/** Adds what it is doing to the output of {@code /apexbot debug}. */
	void describe(BotReport report);
}
