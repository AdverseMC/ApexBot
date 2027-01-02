package dev.apexbot.spawn;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.BotManager;
import dev.apexbot.ai.Drill;
import dev.apexbot.api.BotBodies;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.kit.Kit;
import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetups;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The bots of the Practice page: one for each {@link Practice}, as long as somebody wants it. They are saved with the world like other bots. */
public final class PracticeBots {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final Component REMOVED = Component.literal("Practice is over");

	private final BotBodies bodies;
	private final BotManager manager;
	private final PracticeSetups setups;
	/** They have died, and come back in the next tick. */
	private final List<Return> returns = new ArrayList<>();

	private record Return(Practice practice, ServerLevel level, Vec3 place, float yaw) {
	}

	public PracticeBots(final BotBodies bodies, final BotManager manager, final PracticeSetups setups) {
		this.bodies = bodies;
		this.manager = manager;
		this.setups = setups;
	}

	/** Call this once the bots of the world are back. */
	public void takeOver() {
		this.manager.all().forEach(bot -> {
			Practice practice = this.manager.practiceOf(bot);
			if (practice != null) {
				bot.startDrill(this.setups.of(practice));
			}
		});
	}

	/** Null for everybody else. */
	public @Nullable Practice of(final LivingEntity entity) {
		Drill drill = this.drill(entity);
		return drill == null ? null : drill.practice();
	}

	private @Nullable Drill drill(final LivingEntity entity) {
		return entity instanceof BotBody body ? this.manager.of(body).drill() : null;
	}

	/** Null if it is not in the world. */
	public @Nullable ApexBot get(final Practice practice) {
		ApexBot bot = this.manager.get(practice.botName());
		return bot != null && bot.drill() != null && bot.drill().practice() == practice ? bot : null;
	}

	/** Takes the place of the one before. @throws BotSpawnException if somebody else has its name */
	public ApexBot spawn(final Practice practice, final ServerLevel level, final Vec3 place, final float yaw) throws BotSpawnException {
		this.remove(practice);
		// Without looking for a skin: an account of that name would belong to somebody who has nothing to do with this
		BotBody body = this.bodies.spawn(BotSpawnRequest.of(practice.botName(), level, place, yaw, 0.0F));
		ApexBot bot = this.manager.spawned(body, false);
		this.manager.setPractice(bot, practice);
		bot.startDrill(this.setups.of(practice));
		return bot;
	}

	/** @return false if it was not there */
	public boolean remove(final Practice practice) {
		boolean wasComing = this.returns.removeIf(one -> one.practice == practice);
		ApexBot bot = this.get(practice);
		if (bot == null) {
			return wasComing;
		}

		// It may be dying right now, and must not come back then
		bot.endDrill();
		bot.body().despawn(REMOVED);
		return true;
	}

	/** Somebody has given a player or bot other items. If it is one of these bots, it keeps them from now on. */
	public void onItemsGiven(final ServerPlayer player, final Kit items) {
		Practice practice = this.of(player);
		if (practice != null) {
			this.setups.setItems(practice, items);
		}
	}

	/** Call this while it is still known what the bot was for. */
	public void onPlayerLeft(final ServerPlayer player) {
		Drill drill = this.drill(player);
		if (drill != null && player.isDeadOrDying() && this.setups.of(drill.practice()).isOn(PracticeSetting.COMES_BACK)) {
			this.returns.add(new Return(drill.practice(), player.level(), drill.place(), player.getYRot()));
		}
	}

	public void onDamage(final LivingEntity victim, final DamageSource source, final float damage, final boolean blocked) {
		if (this.drill(victim) instanceof Drill drill) {
			drill.onHit(source, damage, blocked);
		}
	}

	/** @return whether the hit may kill them */
	public boolean mayDie(final LivingEntity victim, final DamageSource source, final float damage) {
		return !(this.drill(victim) instanceof Drill drill) || drill.mayDie(source, damage);
	}

	public void tick() {
		if (this.returns.isEmpty()) {
			return;
		}

		List<Return> now = List.copyOf(this.returns);
		this.returns.clear();
		for (Return one : now) {
			try {
				this.spawn(one.practice, one.level, one.place, one.yaw);
			} catch (BotSpawnException e) {
				LOGGER.warn("{} could not come back: {}", one.practice.botName(), e.getMessage());
			}
		}
	}
}
