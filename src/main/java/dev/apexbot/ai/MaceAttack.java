package dev.apexbot.ai;

import dev.apexbot.config.Tuning;
import java.util.Locale;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Drops onto the target with the mace. The height comes from an elytra and fireworks, or up close from a wind charge.
 * With a wind charge and a spear that has Lunge, targets a bit further away are in reach too: up, forward, down.
 * A mace with Wind Burst throws the bot up again after each hit, for another one.
 */
final class MaceAttack {
	private enum Phase {
		/** The wind charge is on its way to the ground, now the jump. */
		WIND_JUMP,
		/** Jumping, then jumping again in the air, which opens the elytra. */
		TAKE_OFF,
		/** Up, with fireworks. */
		CLIMB,
		/** Gliding down at the target, or if there is none left, gently to the ground. */
		DIVE,
		/** Falling onto the target, mace in hand. */
		FALL,
		/** Badly hurt: a wind charge was thrown at the bot's own feet, now the jump. */
		ESCAPE_JUMP,
		/** On the way up, then a pearl away from everyone. */
		ESCAPE,
		/** Opening the elytra in the air: thrown up by the mace and flying back to the target, or with nobody left to land on. */
		REOPEN
	}

	/** Free space needed above the bot for a jump with a wind charge. */
	private static final int JUMP_HEIGHT = 10;
	private static final double WIND_CHARGE_DISTANCE = 7.0;
	private static final double FLY_DISTANCE = 60.0;
	private static final int ROCKET_INTERVAL = 20;
	/** Vanilla's {@code MaceItem.SMASH_ATTACK_FALL_THRESHOLD}. After a shorter fall it is an ordinary hit. */
	private static final double SMASH_FALL = 1.5;
	/** Up to here, falling is quicker than gliding and hurts little. */
	private static final int SAFE_HEIGHT = 6;
	/** Right below the bot, the dive has to be at least that deep to be worth it. */
	private static final double STEEP_DIVE = 7.0;
	/** Rising no faster than this, in blocks per tick. */
	private static final double DIVE_SPEED = 0.25;
	/** Ticks from the jump to the pearl: high enough to throw it over everyone's head. */
	private static final int ESCAPE_THROW = 4;
	private static final double AIR_DRAG = 0.91;
	private static final int BUFF_PATIENCE = 120;
	/** Keeps the aim clear of the edge of the hitbox and of the reach. */
	private static final double MARGIN = 0.05;
	/** With a spear that has Lunge, a jump with a wind charge gets the bot to targets this far away. Closer ones it reaches without. */
	private static final double LUNGE_MIN = 4.0;
	private static final double LUNGE_MAX = 13.0;
	/** Blocks per tick for each level, as in the enchantment. */
	private static final double LUNGE_POWER = 0.458;
	/** Players need more than six points of food for it. */
	private static final int LUNGE_FOOD = 7;
	/** Ticks after the jump. A stab works only once the item in hand is fully charged, and a wind charge is after five. */
	private static final int LUNGE_DELAY = 6;
	/** While taking turns with other modes, the bot lands beside its target after this many hits, instead of bouncing on. */
	private static final int HITS_PER_TURN = 2;
	private static final double LANDING_DISTANCE = 3.0;

	private final ApexBot bot;
	private final Buffs buffs;
	private final Pearls pearls;

	/** Null on the ground. */
	private @Nullable Phase phase;
	private long phaseSince;
	private long nextAt;
	private long nextWindChargeAt;
	private long nextFlightAt;
	/** Since when the next attack has been waiting for potions, or -1. */
	private long waitingSince = -1L;
	private long rocketAt;
	private long smashAt = -1000L;
	private boolean fallBroken;
	/** The last hit threw the bot up, and it may fly back down. */
	private boolean mayFlyAgain;
	private boolean flyingAgain;
	/** The axe has hit the shield and the mace follows. */
	private boolean stunned;
	private long nextStunAt;

	/** On the way up, and going to stab with the spear. */
	private boolean lunging;
	private int hits;
	private int finished;

	/** The pearl for getting away has been thrown. */
	private boolean escaped;

	MaceAttack(final ApexBot bot, final Buffs buffs, final Pearls pearls) {
		this.bot = bot;
		this.buffs = buffs;
		this.pearls = pearls;
	}

	boolean isActive() {
		return this.phase != null || this.bot.player().isFallFlying();
	}

	/** How many times the bot has come down again. */
	int finished() {
		return this.finished;
	}

	boolean isReady() {
		return this.bot.now() >= this.nextAt && (this.bot.now() >= this.nextWindChargeAt || this.bot.now() >= this.nextFlightAt);
	}

	// ---- On the ground ----

	/** @return true if the bot has taken off */
	boolean start(final LivingEntity target) {
		if (!this.bot.player().onGround() || this.isWaitingForPotions() || this.bot.now() < this.nextAt) {
			return false;
		}

		Tuning tuning = this.bot.tuning();
		boolean windChargeReady = this.bot.now() >= this.nextWindChargeAt;
		boolean flightReady = this.bot.now() >= this.nextFlightAt;
		if (!windChargeReady && !flightReady || !this.bot.fetch(Hotbar.MACE, BotItems.MACE)) {
			return false;
		}

		Vec3 to = target.position();
		// Not onto someone over a cliff
		if (this.bot.terrain().isDeadly(to.x, Mth.floor(to.y + 0.5), to.z, tuning.maxDrop)) {
			return false;
		}

		Vec3 way = to.subtract(this.bot.position());
		this.lunging = false;
		double distance = way.horizontalDistance();
		boolean windCharge = windChargeReady
			&& (distance <= WIND_CHARGE_DISTANCE || this.canLunge(distance))
			&& way.y < 3.0
			&& this.bot.find(BotItems.WIND_CHARGE) >= 0
			&& this.isClearAbove(JUMP_HEIGHT);
		boolean lunge = windCharge && this.canLunge(distance) && this.bot.random().nextDouble() < tuning.maceLungeChance;
		boolean fly = flightReady
			&& !(windCharge && (distance <= tuning.maceKiteDist || lunge))
			&& distance < FLY_DISTANCE
			&& this.bot.find(BotItems.ROCKET) >= 0
			&& this.isClearAbove(tuning.maceClimb + 3);
		if (fly && this.putOnElytra()) {
			this.nextFlightAt = this.bot.now() + tuning.elytraBoostCd;
			this.pressJump();
			this.go(Phase.TAKE_OFF);
		} else if (windCharge && this.bot.fetch(Hotbar.WIND_CHARGE, BotItems.WIND_CHARGE)) {
			this.nextWindChargeAt = this.bot.now() + tuning.windChargeCd;
			// Face the target first, so that forward leads there
			this.bot.lookAt(to);
			this.bot.lookDown();
			this.bot.useSlot(Hotbar.WIND_CHARGE);
			this.lunging = (lunge || distance > WIND_CHARGE_DISTANCE) && this.bot.fetch(Hotbar.SPEAR, BotItems.LUNGE_SPEAR);
			// No keys: the closer the bot is to the blast, the higher it goes
			this.go(Phase.WIND_JUMP);
		} else {
			return false;
		}

		this.fallBroken = false;
		this.mayFlyAgain = false;
		this.flyingAgain = false;
		this.stunned = false;
		this.hits = 0;
		return true;
	}

	private boolean canLunge(final double distance) {
		return distance >= LUNGE_MIN && distance <= LUNGE_MAX && this.bot.player().getFoodData().getFoodLevel() >= LUNGE_FOOD && this.bot.find(BotItems.LUNGE_SPEAR) >= 0;
	}

	/** Badly hurt with enemies around. @return true if the bot is getting away with a wind charge and a pearl */
	boolean startEscape() {
		if (this.isActive()
			|| !this.bot.player().onGround()
			|| !this.pearls.wantsRetreat()
			|| !this.isClearAbove(JUMP_HEIGHT)
			|| !this.bot.fetch(Hotbar.WIND_CHARGE, BotItems.WIND_CHARGE)
			|| this.bot.player().getCooldowns().isOnCooldown(this.bot.item(Hotbar.WIND_CHARGE))) {
			return false;
		}

		this.bot.lookDown();
		this.bot.useSlot(Hotbar.WIND_CHARGE);
		this.escaped = false;
		this.go(Phase.ESCAPE_JUMP);
		return true;
	}

	/** Every potion there is goes first, but if that does not work out, the attack does not wait forever. */
	private boolean isWaitingForPotions() {
		if (!this.buffs.isAnyNeeded()) {
			this.waitingSince = -1L;
			return false;
		}

		if (this.waitingSince < 0L) {
			this.waitingSince = this.bot.now();
		}

		return this.bot.now() - this.waitingSince <= BUFF_PATIENCE;
	}

	private boolean isClearAbove(final int height) {
		Vec3 pos = this.bot.position();
		for (int y = 2; y < height; y++) {
			if (this.bot.terrain().isSolid(pos.x, pos.y + y, pos.z)) {
				return false;
			}
		}

		return true;
	}

	// ---- In the air ----

	/** @return true while the bot is in the air for an attack */
	boolean tick() {
		if (!this.isActive()) {
			return false;
		}

		if (this.phase == null) {
			// Already in the air when the bot was loaded
			this.go(Phase.DIVE);
		}

		LivingEntity target = this.bot.target();
		boolean landed = this.bot.player().onGround() || this.bot.terrain().isLiquid(this.bot.position().add(0.0, 0.1, 0.0));
		switch (this.phase) {
			case WIND_JUMP -> this.windJump();
			case TAKE_OFF -> this.takeOff(landed);
			case CLIMB -> this.climb(target);
			case DIVE -> this.dive(target, landed);
			case REOPEN -> this.reopen(target, landed);
			case FALL -> this.fall(target, landed);
			case ESCAPE_JUMP -> {
				this.pressJump();
				this.go(Phase.ESCAPE);
			}
			case ESCAPE -> this.escape(landed);
		}

		return true;
	}

	private void go(final Phase next) {
		this.phase = next;
		this.phaseSince = this.bot.now();
	}

	private long age() {
		return this.bot.now() - this.phaseSince;
	}

	private void end() {
		this.takeOffElytra();
		this.phase = null;
		this.lunging = false;
		this.finished++;
		this.nextAt = this.bot.now() + this.bot.tuning().smashCd;
	}

	/**
	 * One tick after the throw. Then the bot has just left the ground when the wind charge bursts: 11 blocks high. Jumping
	 * in the same tick as throwing, it is already a block above the blast, which only makes 6 to 8.
	 */
	private void windJump() {
		this.pressJump();
		this.go(Phase.FALL);
	}

	private void escape(final boolean landed) {
		if (this.escaped) {
			// The pearl takes the bot out of the air. If that takes too long, it has to manage without
			if (!this.pearls.isInFlight() || landed && this.age() > ESCAPE_THROW + 4) {
				this.end();
			}
		} else if (this.age() >= ESCAPE_THROW) {
			this.escaped = this.pearls.canThrow() && this.pearls.retreatInTheAir(this.middleOfEnemies());
			if (!this.escaped) {
				this.fallBroken = false;
				this.go(Phase.FALL);
			}
		}
	}

	private Vec3 middleOfEnemies() {
		Vec3 sum = Vec3.ZERO;
		for (LivingEntity enemy : this.bot.closestTargets()) {
			sum = sum.add(enemy.position());
		}

		int count = this.bot.closestTargets().size();
		return count == 0 ? this.bot.position() : sum.scale(1.0 / count);
	}

	private void takeOff(final boolean landed) {
		if (this.bot.player().isFallFlying()) {
			this.lookUp(this.bot.position().add(0.0, 0.0, 0.5));
			this.fireRocket();
			this.go(Phase.CLIMB);
		} else if (this.age() > 20 || this.age() > 8 && landed) {
			this.end();
		} else if (!landed && this.age() >= 3 && this.age() % 2 == 1) {
			this.pressJump();
		}
	}

	private void climb(final @Nullable LivingEntity target) {
		Vec3 pos = this.bot.position();
		if (!this.bot.player().isFallFlying() && this.age() > 2) {
			this.startFalling();
		} else if (target == null
			|| this.age() > 60
			|| this.bot.terrain().isSolid(pos.x, pos.y + 3.0, pos.z)
			|| pos.y - target.getY() >= this.bot.tuning().maceClimb) {
			this.go(Phase.DIVE);
		} else {
			this.lookUp(target.position());
			if (this.bot.now() - this.rocketAt >= ROCKET_INTERVAL) {
				this.fireRocket();
			}
		}
	}

	private void dive(final @Nullable LivingEntity target, final boolean landed) {
		if (landed) {
			this.end();
			return;
		}

		if (!this.bot.player().isFallFlying()) {
			this.startFalling();
			return;
		}

		if (target == null) {
			this.bot.controls().look(this.bot.player().getYRot(), 25.0F);
			return;
		}

		Tuning tuning = this.bot.tuning();
		this.bot.lookAt(target.position().add(0.0, 1.0, 0.0));
		double distance = this.bot.position().distanceTo(target.position());
		double height = this.bot.position().y - target.getY();
		boolean closeEnough = this.flyingAgain
			? distance <= tuning.maceRekiteSwap || height < 2.5
			: distance <= tuning.maceSwapDist || height < 5.0;
		if (closeEnough) {
			this.startFalling();
		} else if (this.flyingAgain && this.bot.now() - this.rocketAt >= tuning.maceRekiteRocketCd) {
			this.fireRocket();
		}
	}

	private void reopen(final @Nullable LivingEntity target, final boolean landed) {
		if (landed) {
			this.end();
		} else if (this.bot.player().isFallFlying()) {
			this.go(Phase.DIVE);
		} else if (this.age() > 14) {
			this.flyingAgain = false;
			this.startFalling();
		} else {
			if (target != null) {
				this.bot.lookAt(target.position().add(0.0, 1.0, 0.0));
			}

			if (this.age() >= 2 && this.age() % 2 == 0) {
				this.pressJump();
			}
		}
	}

	private void startFalling() {
		// Gliding, the mace is an ordinary weapon
		this.takeOffElytra();
		this.bot.controls().selectSlot(Hotbar.MACE);
		this.go(Phase.FALL);
	}

	private void fall(final @Nullable LivingEntity target, final boolean landed) {
		if (landed && this.age() > 4 || this.age() > 120) {
			this.end();
			return;
		}

		Vec3 velocity = this.bot.player().getKnownMovement();
		if (target == null) {
			// Nobody left to land on
			if (velocity.y < -0.1 && this.isFarUp() && this.putOnElytra()) {
				this.pressJump();
				this.go(Phase.REOPEN);
			} else {
				this.breakFall();
			}

			return;
		}

		if (this.bot.health() < this.bot.tuning().retreatHp && this.isFarUp() && this.pearls.canRetreat() && this.pearls.retreatInTheAir(this.middleOfEnemies())) {
			// Not back down there
			this.escaped = true;
			this.go(Phase.ESCAPE);
			return;
		}

		if (this.bot.isMixing() && this.hits >= HITS_PER_TURN) {
			this.landBeside(target, velocity);
			return;
		}

		if (this.lunging && this.lunge(target, velocity)) {
			return;
		}

		if (this.shouldFlyAgain(target, velocity) && this.putOnElytra()) {
			this.mayFlyAgain = false;
			this.flyingAgain = true;
			this.pressJump();
			this.go(Phase.REOPEN);
			return;
		}

		this.bot.lookAt(target.position().add(0.0, 0.9, 0.0));
		boolean onCourse = this.steer(target, target.position(), velocity);
		if (this.stunned) {
			if (this.bot.now() >= this.nextStunAt) {
				this.stunned = false;
				this.nextStunAt = this.bot.now() + this.bot.tuning().stunSlamLockout;
				// It may have landed right after the axe. Then the mace would only tickle, and Wind Burst does nothing
				if (this.bot.player().fallDistance > SMASH_FALL) {
					this.aimAt(target);
					this.smash();
				}
			}

			return;
		}

		this.bot.controls().selectSlot(Hotbar.MACE);
		if (velocity.y < 0.0 && this.bot.player().fallDistance > SMASH_FALL && !this.bot.player().isFallFlying() && this.aimAt(target)) {
			if (this.shouldStun(target)) {
				this.bot.controls().selectSlot(Hotbar.AXE);
				this.bot.controls().attack();
				this.stunned = true;
				this.nextStunAt = this.bot.now() + Math.max(1, this.bot.tuning().stunSlamDelay);
			} else {
				this.smash();
			}
		} else if (!onCourse) {
			this.breakFall();
		}
	}

	/** Enough for now: comes down next to the target, ready for the next mode. */
	private void landBeside(final LivingEntity target, final Vec3 velocity) {
		this.bot.lookAt(target.position().add(0.0, 0.9, 0.0));
		this.steer(target, target.position().add(this.bot.awayFrom(target).scale(LANDING_DISTANCE)), velocity);
		this.breakFall();
	}

	/**
	 * As soon as a stab with the spear is possible, it carries the bot right to the target. The mace does the rest.
	 *
	 * @return true while waiting, and when it stabs
	 */
	private boolean lunge(final LivingEntity target, final Vec3 velocity) {
		int ticks = this.ticksToFall(target, velocity);
		Vec3 miss = this.miss(target, target.position(), velocity, ticks);
		double gap = miss.horizontalDistance();
		if (gap < 1.0 || this.bot.player().isInWater() || !this.bot.has(Hotbar.SPEAR, BotItems.LUNGE_SPEAR)) {
			this.lunging = false;
			return false;
		}

		// The enchantment pushes only sideways: the lower the bot looks, the weaker the push
		double level = Math.min(1.0, gap / (this.lungePower() * drift(ticks)));
		Vec3 eye = this.bot.player().getEyePosition();
		this.bot.lookAt(eye.add(miss.x / gap * level, -Math.sqrt(1.0 - level * level), miss.z / gap * level));
		if (this.age() >= LUNGE_DELAY) {
			this.lunging = false;
			this.bot.controls().selectSlot(Hotbar.SPEAR);
			this.bot.controls().attack();
		}

		return true;
	}
	private double lungePower() {
		var lunge = this.bot.player().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LUNGE);
		return LUNGE_POWER * EnchantmentHelper.getItemEnchantmentLevel(lunge, this.bot.item(Hotbar.SPEAR));
	}

	private boolean isFarUp() {
		Vec3 pos = this.bot.position();
		for (int depth = 1; depth <= SAFE_HEIGHT; depth++) {
			if (this.bot.terrain().isSolid(pos.x, pos.y - depth, pos.z)) {
				return false;
			}
		}

		return true;
	}

	/** With a firework, that is faster than falling, even straight down. The elytra opens just as the bot stops rising. */
	private boolean shouldFlyAgain(final LivingEntity target, final Vec3 velocity) {
		Vec3 way = target.position().subtract(this.bot.position());
		return this.mayFlyAgain
			&& velocity.y < DIVE_SPEED
			&& this.bot.now() - this.smashAt >= 6L
			&& way.y <= -5.0
			&& (way.horizontalDistance() > 2.5 || way.y <= -STEEP_DIVE)
			&& this.bot.find(BotItems.ROCKET) >= 0;
	}

	private void smash() {
		this.bot.controls().selectSlot(Hotbar.MACE);
		this.bot.controls().attack();
		this.smashAt = this.bot.now();
		this.hits++;
		this.phaseSince = this.bot.now();
		this.fallBroken = false;
		this.mayFlyAgain = this.bot.tuning().maceRekite;
		this.flyingAgain = false;
	}

	/** An axe disables a raised shield. The mace, one tick later, then does its full damage. */
	private boolean shouldStun(final LivingEntity target) {
		return this.bot.now() >= this.nextStunAt
			&& target.isUsingItem()
			&& BotItems.SHIELD.test(target.getUseItem())
			&& this.bot.has(Hotbar.AXE, BotItems.AXE)
			&& this.bot.random().nextDouble() < this.bot.tuning().stunSlamChance;
	}

	/** Looks at the nearest part of the target. @return whether it is within reach */
	private boolean aimAt(final LivingEntity target) {
		AABB box = target.getBoundingBox().deflate(MARGIN);
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 nearest = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY), Math.clamp(eye.z, box.minZ, box.maxZ));
		if (eye.distanceTo(nearest) > Math.min(this.bot.tuning().reach, this.bot.player().entityInteractionRange())) {
			return false;
		}

		this.bot.lookAt(nearest);
		return true;
	}

	/** How long until the bot is down where it can hit the target. */
	private int ticksToFall(final LivingEntity target, final Vec3 velocity) {
		double gap = this.bot.position().y - target.getY() - target.getBbHeight() - 1.0;
		double fallSpeed = velocity.y;
		int ticks = 0;
		while (gap > 0.0 && ticks < 60) {
			fallSpeed = (fallSpeed - 0.08) * 0.98;
			gap += fallSpeed;
			ticks++;
		}

		return ticks;
	}

	/** How many times its present speed the bot still flies in so many ticks. */
	private static double drift(final int ticks) {
		return AIR_DRAG * (1.0 - Math.pow(AIR_DRAG, ticks)) / (1.0 - AIR_DRAG);
	}

	/** By how much the bot will miss a spot near the target if it does nothing. */
	private Vec3 miss(final LivingEntity target, final Vec3 spot, final Vec3 velocity, final int ticks) {
		return spot
			.add(target.getKnownMovement().scale(Math.min(ticks, 10)))
			.subtract(this.bot.position())
			.subtract(velocity.scale(drift(ticks)));
	}

	/**
	 * Holds whichever keys bring the bot to a spot on or near the target.
	 *
	 * @return whether it is going to hit
	 */
	private boolean steer(final LivingEntity target, final Vec3 spot, final Vec3 velocity) {
		Vec3 miss = this.miss(target, spot, velocity, this.ticksToFall(target, velocity));
		float yaw = this.bot.player().getYRot() * (float)(Math.PI / 180.0);
		double sin = Mth.sin(yaw);
		double cos = Mth.cos(yaw);
		int forward = direction(miss.z * cos - miss.x * sin);
		this.bot.press(forward, direction(miss.x * cos + miss.z * sin), false, forward > 0);
		return this.bot.position().y > target.getY() + 1.0 && miss.horizontalDistance() < 2.5;
	}

	private static int direction(final double distance) {
		return distance > 0.3 ? 1 : distance < -0.3 ? -1 : 0;
	}

	/** Going to miss: a wind charge at the ground softens the landing. */
	private void breakFall() {
		double fallSpeed = -this.bot.player().getKnownMovement().y;
		if (this.fallBroken || fallSpeed < 0.6 || this.bot.player().fallDistance <= 5.0 || this.bot.player().isFallFlying()) {
			return;
		}

		Vec3 pos = this.bot.position();
		int depth = Math.max(4, Mth.ceil(fallSpeed * 2.5));
		for (int i = 1; i <= depth; i++) {
			if (this.bot.terrain().isSolid(pos.x, pos.y - i, pos.z)) {
				if (this.bot.fetch(Hotbar.WIND_CHARGE, BotItems.WIND_CHARGE)) {
					this.fallBroken = true;
					this.bot.lookDown();
					this.bot.useSlot(Hotbar.WIND_CHARGE);
				}

				return;
			}
		}
	}

	// ---- Keys and items ----

	private void pressJump() {
		this.bot.press(0, 0, true, false);
	}

	private void lookUp(final Vec3 towards) {
		this.bot.lookAt(new Vec3(towards.x, this.bot.position().y + 30.0, towards.z));
	}

	private void fireRocket() {
		if (this.bot.fetch(Hotbar.ROCKET, BotItems.ROCKET)) {
			this.bot.useSlot(Hotbar.ROCKET);
			this.rocketAt = this.bot.now();
		}
	}

	private boolean putOnElytra() {
		return this.bot.fetch(Hotbar.CHEST, BotItems.ELYTRA);
	}

	private void takeOffElytra() {
		if (this.bot.has(Hotbar.CHEST, BotItems.ELYTRA) && !this.bot.fetch(Hotbar.CHEST, BotItems.CHESTPLATE)) {
			this.bot.fetch(Hotbar.CHEST, ItemStack::isEmpty);
		}
	}

	void describe(final BotReport report) {
		report.topic("Mace");
		if (this.phase != null) {
			report.add(this.phase.name().toLowerCase(Locale.ROOT).replace('_', ' ')).since("for", this.phaseSince);
			report.add(String.format(Locale.ROOT, "fallen %.1f", this.bot.player().fallDistance)).addIf(this.stunned, "shield disabled").addIf(this.lunging, "going to lunge");
		} else {
			report.ready("attack", this.nextAt).ready("wind charge", this.nextWindChargeAt).ready("elytra", this.nextFlightAt)
				.addIf(this.waitingSince >= 0L, "waiting for potions");
		}
	}
}