package dev.apexbot.ai;

import dev.apexbot.api.BotBody;
import dev.apexbot.kit.Kit;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetup;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What all bots for practising have in common: their items and health, their place, and telling people what their hits did. */
abstract class BasicDrill implements Drill {
	private static final int HEAL_AFTER = 60;
	private static final int RETURN_AFTER = 40;
	/** So long after a hit, it does not walk against the knockback. */
	private static final int STAGGER_TICKS = 10;
	private static final int REFILL_TICKS = 5;
	static final double SIGHT = 64.0;
	private static final double TOO_FAR = 1.5;
	/** How far it walks to each side of its place. */
	private static final double SWAY = 2.0;
	static final int FULL_FOOD = 20;
	/** The highest level of Resistance. */
	private static final int NO_DAMAGE = 255;

	final ApexBot bot;
	final PracticeSetup setup;
	final Footwork footwork;
	private boolean isSetUp;
	private long hitAt;
	/** What was said about the last hit, for {@code /apexbot debug}. */
	private String lastReport = "";

	/** Null until it stands somewhere, and while it follows orders. */
	private @Nullable Vec3 home;
	private @Nullable ServerLevel homeLevel;
	private float homeYaw;
	private boolean isReturning;
	/** 1 is to the left, -1 to the right. */
	private int side = 1;
	private long turnAt;

	BasicDrill(final ApexBot bot, final PracticeSetup setup) {
		this.bot = bot;
		this.setup = setup;
		this.footwork = new Footwork(bot);
		this.hitAt = bot.now() - HEAL_AFTER;
	}

	/** What it does in each tick, besides healing and keeping its items. */
	abstract void act();

	/** As in {@link #onHit}. */
	abstract void afterHit(DamageSource source, float damage, boolean blocked);

	/** As in {@link #mayDie}, when it really dies. */
	abstract void beforeDeath(DamageSource source, float damage);

	@Override
	public final PracticeSetup setup() {
		return this.setup;
	}

	@Override
	public final Vec3 place() {
		return this.home != null ? this.home : this.bot.position();
	}

	@Override
	public final void tick() {
		if (!this.isSetUp) {
			this.isSetUp = true;
			this.useSetup();
		}

		this.recover();
		this.act();
	}

	// ---- Its setup ----

	private void useSetup() {
		ServerPlayer player = this.bot.player();
		this.setup.items().giveTo(player);
		player.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(this.setup.get(PracticeSetting.EXPLOSION_RESISTANCE) / 100.0);
		player.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(this.setup.get(PracticeSetting.KNOCKBACK_RESISTANCE) / 100.0);
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(this.setup.get(PracticeSetting.HEALTH) * 2.0);
		player.setHealth(player.getMaxHealth());
		if (!this.setup.isOn(PracticeSetting.CANNOT_DIE) && isInvulnerable(player)) {
			// From before the setting was changed, saved with the world
			player.removeEffect(MobEffects.RESISTANCE);
		}
	}

	private static boolean isInvulnerable(final ServerPlayer player) {
		return player.getEffect(MobEffects.RESISTANCE) instanceof MobEffectInstance effect && effect.getAmplifier() == NO_DAMAGE;
	}

	private void recover() {
		ServerPlayer player = this.bot.player();
		if (this.setup.isOn(PracticeSetting.CANNOT_DIE) && !isInvulnerable(player)) {
			// Hits still push it and wear out its armor. Without particles
			player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, NO_DAMAGE, false, false));
		}

		if (this.setup.isOn(PracticeSetting.HEALS) && this.bot.now() - this.hitAt >= HEAL_AFTER && player.getHealth() < player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}

		if (this.setup.isOn(PracticeSetting.KEEPS_ITEMS) && this.bot.now() % REFILL_TICKS == 0) {
			player.getFoodData().setFoodLevel(FULL_FOOD);
			this.refill(player, this.setup.items().items());
		}
	}

	private void refill(final ServerPlayer player, final List<ItemStack> items) {
		for (int slot = 0; slot < Kit.SIZE; slot++) {
			ItemStack meant = items.get(slot);
			ItemStack now = player.getInventory().getItem(slot);
			if (ItemStack.matches(meant, now)) {
				continue;
			}

			if (now.isDamageableItem() && ItemStack.isSameItem(meant, now)) {
				// The same stack, so that a shield stays up
				now.setDamageValue(meant.getDamageValue());
			} else {
				player.getInventory().setItem(slot, meant.copy());
			}
		}
	}

	// ---- Where it stands ----

	/** Remembers its place, and goes back there if it was pushed away. */
	final void stayInPlace() {
		ServerPlayer player = this.bot.player();
		Orders orders = this.bot.orders();
		if (this.isReturning && !orders.isTravelling()) {
			this.isReturning = false;
			this.bot.controls().look(this.homeYaw, 0.0F);
		}

		if (!this.isReturning && orders.state() != BotState.IDLE || this.homeLevel != player.level()) {
			// Somebody has sent it elsewhere. Wherever that ends is its new place
			this.home = null;
			this.homeLevel = player.level();
			return;
		}

		if (this.isReturning || !player.onGround()) {
			return;
		}

		if (this.home == null || !this.setup.isOn(PracticeSetting.RETURNS) && !this.setup.isOn(PracticeSetting.MOVES)) {
			this.home = this.bot.position();
			this.homeYaw = player.getYRot();
			return;
		}

		double far = this.setup.isOn(PracticeSetting.MOVES) ? 2.0 * SWAY : TOO_FAR;
		if (this.bot.now() - this.hitAt >= RETURN_AFTER && this.bot.position().distanceToSqr(this.home) > far * far) {
			if (this.setup.isOn(PracticeSetting.RETURNS)) {
				this.isReturning = true;
				orders.go(this.home, outcome -> {
					if (!outcome.equals(Orders.ARRIVED_TEXT)) {
						// Something is in the way, so it stays here
						this.home = null;
					}
				});
			} else {
				this.home = this.bot.position();
			}
		}
	}

	/** Walks from side to side, and sneaks, if it is set up to. */
	final void move() {
		boolean isMoving = this.setup.isOn(PracticeSetting.MOVES) && this.home != null && this.bot.now() - this.hitAt >= STAGGER_TICKS;
		if (isMoving) {
			Vec3 left = Vec3.directionFromRotation(0.0F, this.bot.player().getYRot() - 90.0F);
			double wayLeft = this.bot.position().subtract(this.home).dot(left);
			if (wayLeft * this.side > SWAY || this.bot.now() >= this.turnAt && Math.abs(wayLeft) < SWAY) {
				this.side = -this.side;
				this.turnAt = this.bot.now() + 10 + this.bot.random().nextInt(25);
			}
		}

		if (isMoving || this.setup.isOn(PracticeSetting.SNEAKS)) {
			this.bot.press(new Input(false, false, isMoving && this.side > 0, isMoving && this.side < 0, false, this.setup.isOn(PracticeSetting.SNEAKS), false));
		}
	}

	/**
	 * Its orders turn it to where it walks. With its shield up, it is so slow that it would show its back for many seconds, so it turns to whoever
	 * is there, and presses the keys that lead the same way from there.
	 */
	final void walkFacingSomeone() {
		Input keys = this.bot.keys();
		Vec3 ahead = Vec3.directionFromRotation(0.0F, this.bot.player().getYRot());
		Vec3 way = ahead.scale((keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0)).add(Footwork.leftOf(ahead).scale((keys.left() ? 1 : 0) - (keys.right() ? 1 : 0)));
		this.lookAtSomeone();
		if (way.lengthSqr() > 1.0E-6) {
			this.footwork.walk(way, keys.jump());
		}
	}

	/** A person, or else another bot that is close. */
	final void lookAtSomeone() {
		ServerPlayer closest = this.bot.nearestPlayer(SIGHT, player -> !(player instanceof BotBody) && isThere(player));
		if (closest == null) {
			closest = this.bot.nearestPlayer(SIGHT, player -> player != this.bot.player() && isThere(player));
		}

		if (closest != null) {
			this.bot.lookAt(closest.getEyePosition());
		}
	}

	static boolean isThere(final ServerPlayer player) {
		return player.isAlive() && !player.isSpectator();
	}

	/** Its place is where it is now. */
	final void settle() {
		if (this.bot.player().onGround()) {
			this.home = this.bot.position();
			this.homeYaw = this.bot.player().getYRot();
		}
	}

	final boolean isReturning() {
		return this.isReturning;
	}

	// ---- Hits ----

	@Override
	public final void onHit(final DamageSource source, final float damage, final boolean blocked) {
		this.hitAt = this.bot.now();
		this.stopReturning();
		this.afterHit(source, damage, blocked);
	}

	@Override
	public final boolean mayDie(final DamageSource source, final float damage) {
		this.hitAt = this.bot.now();
		this.stopReturning();
		if (this.setup.isOn(PracticeSetting.CANNOT_DIE) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			// Somebody has just taken its Resistance away, or it is something that does not care about it
			this.bot.player().setHealth(this.bot.player().getMaxHealth());
			return false;
		}

		this.beforeDeath(source, damage);
		return true;
	}

	/** Somebody is trying something again. It starts anew once they are done. */
	private void stopReturning() {
		if (this.isReturning) {
			this.isReturning = false;
			this.bot.orders().stand();
		}
	}

	/** Above the hotbar. @param who does nothing if that is not a player */
	final void tell(final @Nullable Entity who, final String text, final ChatFormatting color) {
		this.tell(who, Component.literal(text).withStyle(color));
	}

	final void tell(final @Nullable Entity who, final Component text) {
		this.lastReport = text.getString();
		if (this.setup.isOn(PracticeSetting.REPORTS_HITS) && who instanceof ServerPlayer player) {
			player.sendOverlayMessage(text);
		}
	}

	@Override
	public void describe(final BotReport report) {
		report.topic("Practice").add(this.setup.practice().id()).addIf(this.isReturning, "going back").addIf(!this.lastReport.isEmpty(), "last hit: " + this.lastReport);
	}
}
