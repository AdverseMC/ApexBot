package dev.apexbot.spawn;

import com.google.gson.JsonObject;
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
import dev.apexbot.practice.PracticeSetup;
import dev.apexbot.practice.PracticeSetups;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The bots of the Practice page, as many as somebody wants. Each is set up in its own way, and they are saved with the world like other bots.
 *
 * <p>Changing a setup changes nothing about a bot that is in the world, until it is {@link #respawn spawned again}.
 */
public final class PracticeBots {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final Component REMOVED = Component.literal("Practice is over");
	/** Of each practice. Names cannot be longer than 16 letters, so there is no room for a third digit. */
	private static final int MAX_BOTS = 99;

	private final BotBodies bodies;
	private final BotManager manager;
	private final PracticeSetups setups;
	/** How each bot will be once it is spawned again, by its name. */
	private final Map<String, PracticeSetup> wanted = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	/** They have died, and come back in the next tick. */
	private final List<Return> returns = new ArrayList<>();

	private record Return(String name, PracticeSetup setup, ServerLevel level, Vec3 place, float yaw) {
	}

	/**
	 * Something that can be set up.
	 *
	 * @param setup not to be changed directly, see {@link #change}
	 * @param bot null for all bots that are still to be spawned
	 */
	public record Target(PracticeSetup setup, @Nullable ApexBot bot) {
		public Practice practice() {
			return this.setup.practice();
		}

		/** What {@link PracticeBots#find} finds it by. */
		public String id() {
			return this.bot == null ? this.practice().id() : this.bot.name();
		}

		/** For people. */
		public String label() {
			return this.bot == null ? "New " + this.practice().botName() + "s" : this.bot.name();
		}

		/** Whether something was changed that the bot does not have yet. */
		public boolean isWaiting() {
			return this.bot != null && this.bot.drill() != null && !this.bot.drill().setup().isSameAs(this.setup);
		}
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
				this.start(bot, this.manager.practiceSetupOf(bot) instanceof JsonObject saved ? this.setups.read(practice, saved) : this.setups.of(practice).copy());
			}
		});
	}

	private void start(final ApexBot bot, final PracticeSetup setup) {
		this.wanted.put(bot.name(), setup);
		this.manager.setPractice(bot, setup.practice(), this.setups.write(setup));
		bot.startDrill(setup.copy());
	}

	private @Nullable Drill drill(final LivingEntity entity) {
		return entity instanceof BotBody body ? this.manager.of(body).drill() : null;
	}

	/** By their names. */
	public List<ApexBot> all() {
		return this.wanted.keySet().stream().map(this.manager::get).filter(bot -> bot != null && bot.drill() != null).toList();
	}

	public List<ApexBot> all(final Practice practice) {
		return this.all().stream().filter(bot -> bot.drill().setup().practice() == practice).toList();
	}

	/** @param id the name of one of the bots, or the id of a practice for those still to be spawned. Null if there is neither */
	public @Nullable Target find(final String id) {
		Practice practice = Practice.byId(id);
		if (practice != null) {
			return new Target(this.setups.of(practice), null);
		}

		ApexBot bot = this.wanted.containsKey(id) ? this.manager.get(id) : null;
		return bot == null || bot.drill() == null ? null : new Target(this.wanted.get(id), bot);
	}

	/** Null for everybody who is not one of the bots. */
	public @Nullable Target find(final LivingEntity entity) {
		return this.drill(entity) == null ? null : this.find(((BotBody)entity).name());
	}

	/** Changes a setup, and saves it. @return false if it could not be saved */
	public boolean change(final Target target, final Consumer<PracticeSetup> change) {
		change.accept(target.setup);
		if (target.bot == null) {
			return this.setups.save();
		}

		this.manager.setPractice(target.bot, target.practice(), this.setups.write(target.setup));
		return true;
	}

	/** Another one, set up like all new ones. @throws BotSpawnException if there are too many */
	public ApexBot spawn(final Practice practice, final ServerLevel level, final Vec3 place, final float yaw) throws BotSpawnException {
		return this.spawn(this.freeName(practice, level), this.setups.of(practice).copy(), level, place, yaw);
	}

	private String freeName(final Practice practice, final ServerLevel level) throws BotSpawnException {
		for (int number = 1; number <= MAX_BOTS; number++) {
			String name = practice.botName() + (number == 1 ? "" : number);
			if (level.getServer().getPlayerList().getPlayerByName(name) == null && this.bodies.get(name) == null && this.returns.stream().noneMatch(one -> one.name.equals(name))) {
				return name;
			}
		}

		throw new BotSpawnException("There cannot be more than " + MAX_BOTS + " of them");
	}

	private ApexBot spawn(final String name, final PracticeSetup setup, final ServerLevel level, final Vec3 place, final float yaw) throws BotSpawnException {
		// Without looking for a skin: an account of that name would belong to somebody who has nothing to do with this
		BotBody body = this.bodies.spawn(BotSpawnRequest.of(name, level, place, yaw, 0.0F));
		ApexBot bot = this.manager.spawned(body, false);
		this.start(bot, setup);
		return bot;
	}

	/** Takes a bot out of the world and puts a new one where it was, with everything that was changed about it. */
	public ApexBot respawn(final ApexBot bot) throws BotSpawnException {
		PracticeSetup setup = this.wanted.get(bot.name());
		ServerPlayer player = bot.body().player();
		ServerLevel level = player.level();
		Vec3 place = player.position();
		float yaw = player.getYRot();
		this.remove(bot);
		return this.spawn(bot.name(), setup, level, place, yaw);
	}

	public void remove(final ApexBot bot) {
		// It may be dying right now, and must not come back then
		bot.endDrill();
		bot.body().despawn(REMOVED);
	}

	/** @return how many there were */
	public int removeAll(final Practice practice) {
		List<Return> coming = this.returns.stream().filter(one -> one.setup.practice() == practice).toList();
		List<ApexBot> bots = this.all(practice);
		this.returns.removeAll(coming);
		bots.forEach(this::remove);
		return coming.size() + bots.size();
	}

	public void removeAll() {
		for (Practice practice : Practice.values()) {
			this.removeAll(practice);
		}
	}

	/** Somebody has given a player or bot other items. If it is one of these bots, it keeps them from now on. */
	public void onItemsGiven(final ServerPlayer player, final Kit items) {
		Target target = this.find(player);
		if (target != null) {
			target.bot.drill().setup().setItems(items);
			this.change(target, setup -> setup.setItems(items));
		}
	}

	/** Call this while it is still known what the bot was for. */
	public void onPlayerLeft(final ServerPlayer player) {
		if (!(player instanceof BotBody body)) {
			return;
		}

		PracticeSetup setup = this.wanted.remove(body.name());
		Drill drill = this.drill(player);
		if (setup != null && drill != null && player.isDeadOrDying() && drill.setup().isOn(PracticeSetting.COMES_BACK)) {
			this.returns.add(new Return(body.name(), setup, player.level(), drill.place(), player.getYRot()));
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
				this.spawn(one.name, one.setup, one.level, one.place, one.yaw);
			} catch (BotSpawnException e) {
				LOGGER.warn("{} could not come back: {}", one.name, e.getMessage());
			}
		}
	}
}
