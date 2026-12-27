package dev.apexbot.ai;

import net.minecraft.world.entity.LivingEntity;

/** Decides what one bot does. There is one implementation per style of fighting. */
public interface Brain {
	/** Called every tick while the bot is alive and not in the middle of a click. */
	void tick();

	BotState state();

	/** In the middle of something, so that this is no moment for another brain to take over. */
	boolean isBusy();

	/** How many attacks it has finished since the bot was spawned, whether they hit or not. {@link Director} counts turns by it. */
	int finished();

	/** The target got away while the bot was busy with a taught move, so the brain could not see it. */
	default void onTargetGone(final LivingEntity target) {
	}

	/** Whether its special attack could start soon. */
	default boolean isReady() {
		return true;
	}

	/** Adds what is going on in here to the output of {@code /apexbot debug}. */
	void describe(BotReport report);

	/** The bot stops fighting: drop whatever was being done. */
	void reset();
}
