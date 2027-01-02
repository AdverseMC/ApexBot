package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.api.BotBody;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetup;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Runs at people without ever hitting them, for practising to hit it again and again before it gets close. */
final class ComboRunner extends BasicDrill {
	/** Any closer, and it would run past them. */
	private static final double CLOSE_ENOUGH = 1.2;
	private static final double STRAFE_DISTANCE = 5.0;
	/** A second hit sooner than this does not push it, even if it does a bit more damage. */
	private static final int HURT_TICKS = 10;

	/** The hits of one attacker. */
	private static final class Combo {
		/** 0 if none is going on. */
		private int hits;
		private int longest;
		private long lastAt;
	}

	private final Map<UUID, Combo> combos = new HashMap<>();
	/** 1 is to the left, -1 to the right. */
	private int strafe = 1;
	private long strafeUntil;
	private long jumpAt;

	ComboRunner(final ApexBot bot, final PracticeSetup setup) {
		super(bot, setup);
	}

	@Override
	void act() {
		// Nobody can run with an empty stomach
		this.bot.player().getFoodData().setFoodLevel(FULL_FOOD);
		this.combos.forEach((attacker, combo) -> {
			if (combo.hits > 0 && this.isOver(combo)) {
				this.end(attacker, combo);
			}
		});
		this.stayInPlace();
		if (this.bot.orders().state() != BotState.IDLE) {
			return;
		}

		ServerPlayer opponent = this.opponent();
		if (opponent != null) {
			this.bot.lookAt(opponent.getEyePosition());
		}

		if (opponent != null && this.setup.isOn(PracticeSetting.RUNS_AT_YOU) && opponent.distanceTo(this.bot.player()) <= this.setup.get(PracticeSetting.FOLLOW_DISTANCE)) {
			this.settle();
			this.runAt(opponent);
		} else {
			this.move();
		}

		this.jumpNowAndThen();
	}

	/** The closest person. Bots only count once they have hit it, or else two of its kind would run at each other. */
	private @Nullable ServerPlayer opponent() {
		ServerPlayer person = this.bot.nearestPlayer(SIGHT, player -> !(player instanceof BotBody) && isThere(player));
		return person != null || this.combos.isEmpty() ? person : this.bot.nearestPlayer(SIGHT, player -> this.combos.containsKey(player.getUUID()) && isThere(player));
	}

	private void runAt(final ServerPlayer opponent) {
		Navigator.Route route = this.footwork.findRoute(opponent.position(), CLOSE_ENOUGH, this.bot.tuning().maxDrop);
		if (route == Navigator.Route.HOLD) {
			return;
		}

		Vec3 to = route == Navigator.Route.FOLLOW ? this.bot.navigator().waypoint() : opponent.position();
		Vec3 way = to.subtract(this.bot.position()).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0E-4) {
			return;
		}

		if (route == Navigator.Route.FOLLOW) {
			// Around something, where it has to look ahead
			this.bot.lookAt(new Vec3(to.x, this.bot.player().getEyeY(), to.z));
		}

		Vec3 towards = way.normalize();
		boolean isNear = route == Navigator.Route.DIRECT && way.length() <= STRAFE_DISTANCE;
		int forward = route == Navigator.Route.DIRECT && way.length() <= CLOSE_ENOUGH ? 0 : 1;
		Footwork.Step step = this.footwork.keepSafe(route, towards, forward, isNear && this.setup.isOn(PracticeSetting.MOVES) ? this.strafe() : 0);
		if (step.left() != 0) {
			this.strafe = step.left();
		}

		this.bot.press(step.forward(), step.left(), this.footwork.mustJump(route, towards, step.forward()), step.forward() > 0);
	}

	private int strafe() {
		if (this.bot.now() >= this.strafeUntil) {
			this.strafe = -this.strafe;
			this.strafeUntil = this.bot.now() + 10 + this.bot.random().nextInt(25);
		}

		return this.strafe;
	}

	private void jumpNowAndThen() {
		if (this.setup.isOn(PracticeSetting.JUMPS) && this.bot.now() >= this.jumpAt && this.bot.player().onGround()) {
			this.jumpAt = this.bot.now() + 15 + this.bot.random().nextInt(40);
			Input keys = this.bot.keys();
			this.bot.press(new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), true, keys.shift(), keys.sprint()));
		}
	}

	// ---- Combos ----

	private boolean isOver(final Combo combo) {
		return this.bot.now() - combo.lastAt > this.setup.get(PracticeSetting.COMBO_TIME);
	}

	@Override
	void afterHit(final DamageSource source, final float damage, final boolean blocked) {
		if (!blocked) {
			this.count(source);
		}
	}

	@Override
	void beforeDeath(final DamageSource source, final float damage) {
		this.count(source);
		this.combos.forEach((attacker, combo) -> {
			if (combo.hits > 0) {
				this.end(attacker, combo);
			}
		});
	}

	/** Only hits with a weapon or a fist, nothing that flies or burns. */
	private void count(final DamageSource source) {
		if (!source.isDirect() || !(source.getEntity() instanceof ServerPlayer attacker)) {
			return;
		}

		Combo combo = this.combos.computeIfAbsent(attacker.getUUID(), id -> new Combo());
		if (combo.hits > 0 && this.bot.now() - combo.lastAt < HURT_TICKS) {
			return;
		}

		combo.hits = combo.hits > 0 && this.isOver(combo) ? 1 : combo.hits + 1;
		combo.lastAt = this.bot.now();
		this.tell(attacker, "Combo: " + hits(combo.hits), combo.hits > 1 ? ChatFormatting.GREEN : ChatFormatting.WHITE);
	}

	private void end(final UUID attacker, final Combo combo) {
		int hits = combo.hits;
		boolean isRecord = hits > combo.longest;
		combo.longest = Math.max(combo.longest, hits);
		combo.hits = 0;
		// A single hit is no combo
		if (hits > 1) {
			this.tell(
				this.bot.player().level().getEntity(attacker), "Combo over: " + hits(hits) + (isRecord ? ", your longest so far" : ", your longest was " + combo.longest), isRecord ? ChatFormatting.GOLD : ChatFormatting.YELLOW
			);
		}
	}

	private static String hits(final int number) {
		return number + (number == 1 ? " hit" : " hits");
	}
}
