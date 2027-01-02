package dev.apexbot.ai;

import dev.apexbot.api.BotBody;
import dev.apexbot.kit.Kit;
import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetup;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Holds up its shield all the time, for practising to disable it with an axe and to smash it with a mace right after. */
final class Stunslammer implements Drill {
	/** An axe and a mace further apart than this are two attacks, not one. */
	private static final int SLAM_TICKS = 20;
	private static final int HEAL_AFTER = 60;
	private static final int RETURN_AFTER = 40;
	/** So long after a hit, it does not walk against the knockback. */
	private static final int STAGGER_TICKS = 10;
	private static final int REFILL_TICKS = 5;
	private static final double SIGHT = 64.0;
	private static final double TOO_FAR = 1.5;
	/** How far it walks to each side of its place. */
	private static final double SWAY = 2.0;
	private static final int FULL_FOOD = 20;

	private final ApexBot bot;
	private final PracticeSetup setup;
	/** Of the setup that was carried out last. */
	private int version = -1;
	private int itemsVersion = -1;

	private boolean isDisabled;
	private long shieldAgainAt;
	/** Who disabled the shield last, and when. */
	private @Nullable UUID axeBy;
	private long axeAt;
	private long hitAt;

	/** Null until it stands somewhere, and while it follows orders. */
	private @Nullable Vec3 home;
	private @Nullable ServerLevel homeLevel;
	private float homeYaw;
	private boolean isReturning;
	/** 1 is to the left, -1 to the right. */
	private int side = 1;
	private long turnAt;

	Stunslammer(final ApexBot bot, final PracticeSetup setup) {
		this.bot = bot;
		this.setup = setup;
		this.hitAt = bot.now() - HEAL_AFTER;
		this.axeAt = bot.now() - SLAM_TICKS - 1;
	}

	@Override
	public Practice practice() {
		return this.setup.practice();
	}

	@Override
	public Vec3 place() {
		return this.home != null ? this.home : this.bot.position();
	}

	@Override
	public void tick() {
		this.useSetup();
		this.recover();
		this.holdShield();
		this.stayInPlace();
		if (this.bot.orders().state() == BotState.IDLE) {
			this.move();
			if (this.setup.isOn(PracticeSetting.LOOKS_AT_YOU)) {
				this.lookAtSomeone();
			}
		}
	}

	// ---- Its setup ----

	/** Also while somebody is changing it in the menu. */
	private void useSetup() {
		ServerPlayer player = this.bot.player();
		if (this.itemsVersion != this.setup.itemsVersion()) {
			this.itemsVersion = this.setup.itemsVersion();
			this.setup.items().giveTo(player);
		}

		if (this.version != this.setup.version()) {
			this.version = this.setup.version();
			player.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(this.setup.get(PracticeSetting.EXPLOSION_RESISTANCE) / 100.0);
			player.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(this.setup.get(PracticeSetting.KNOCKBACK_RESISTANCE) / 100.0);
			player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(this.setup.get(PracticeSetting.HEALTH) * 2.0);
			player.setHealth(player.getMaxHealth());
		}
	}

	private void recover() {
		ServerPlayer player = this.bot.player();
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

	// ---- The shield ----

	private static boolean isShield(final ItemStack item) {
		return item.has(DataComponents.BLOCKS_ATTACKS);
	}

	/** The one it blocks with. Empty if it has none at hand. */
	private ItemStack shield() {
		ServerPlayer player = this.bot.player();
		return isShield(player.getMainHandItem()) ? player.getMainHandItem() : isShield(player.getOffhandItem()) ? player.getOffhandItem() : ItemStack.EMPTY;
	}

	private void holdShield() {
		if (this.shield().isEmpty()) {
			int slot = this.bot.find(Stunslammer::isShield, 0, Hotbar.MAIN_START);
			if (slot < 0) {
				return;
			}

			this.bot.controls().selectSlot(slot);
		}

		this.noticeDisabled();
		if (this.bot.now() >= this.shieldAgainAt) {
			if (this.isDisabled) {
				// No player could do this, but waiting five seconds for every try would be no practice
				this.bot.player().getCooldowns().removeCooldown(this.bot.player().getCooldowns().getCooldownGroup(this.shield()));
				this.isDisabled = false;
			}

			this.bot.holdUse();
		}
	}

	/** @return whether that has just happened */
	private boolean noticeDisabled() {
		ItemStack shield = this.shield();
		if (this.isDisabled || shield.isEmpty() || !this.bot.player().getCooldowns().isOnCooldown(shield)) {
			return false;
		}

		this.isDisabled = true;
		this.shieldAgainAt = this.bot.now() + this.setup.get(PracticeSetting.SHIELD_DELAY);
		return true;
	}

	// ---- Where it stands ----

	private void stayInPlace() {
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
				});
			} else {
				this.home = this.bot.position();
			}
		}
	}

	private void move() {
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

	/** A person, or else another bot that is close. */
	private void lookAtSomeone() {
		ServerPlayer closest = this.bot.nearestPlayer(SIGHT, player -> !(player instanceof BotBody) && isThere(player));
		if (closest == null) {
			closest = this.bot.nearestPlayer(SIGHT, player -> player != this.bot.player() && isThere(player));
		}

		if (closest != null) {
			this.bot.lookAt(closest.getEyePosition());
		}
	}

	private static boolean isThere(final ServerPlayer player) {
		return player.isAlive() && !player.isSpectator();
	}

	// ---- Hits ----

	@Override
	public void onHit(final DamageSource source, final float damage, final boolean blocked) {
		this.hitAt = this.bot.now();
		if (this.noticeDisabled() && source.getEntity() != null) {
			this.axeBy = source.getEntity().getUUID();
			this.axeAt = this.bot.now();
			this.tell(source, "Shield disabled", ChatFormatting.YELLOW);
		} else if (blocked || damage <= 0.0F) {
			this.tell(source, blocked ? "Blocked by the shield" : "No damage", ChatFormatting.RED);
		} else {
			this.tellDamage(source, damage, "");
		}
	}

	@Override
	public boolean mayDie(final DamageSource source, final float damage) {
		this.hitAt = this.bot.now();
		boolean survives = this.setup.isOn(PracticeSetting.CANNOT_DIE) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
		this.tellDamage(source, damage, ", enough to kill");
		if (survives) {
			this.bot.player().setHealth(1.0F);
		}

		return !survives;
	}

	private void tellDamage(final DamageSource source, final float damage, final String ending) {
		String amount = String.format(Locale.ROOT, "%.1f damage", damage) + ending;
		if (!source.is(DamageTypes.MACE_SMASH)) {
			this.tell(source, amount, ChatFormatting.WHITE);
			return;
		}

		long after = this.bot.now() - this.axeAt;
		if (source.getEntity() != null && source.getEntity().getUUID().equals(this.axeBy) && after <= SLAM_TICKS) {
			this.axeBy = null;
			String when = after == 0 ? "in the same tick as the axe" : after + (after == 1 ? " tick" : " ticks") + " after the axe";
			this.tell(source, "Stun slam! " + amount + ", " + when, ChatFormatting.GREEN);
		} else {
			this.tell(source, "Mace smash, " + amount, ChatFormatting.WHITE);
		}
	}

	private void tell(final DamageSource source, final String text, final ChatFormatting color) {
		if (this.setup.isOn(PracticeSetting.REPORTS_HITS) && source.getEntity() instanceof ServerPlayer attacker) {
			attacker.sendOverlayMessage(Component.literal(text).withStyle(color));
		}
	}

	@Override
	public void describe(final BotReport report) {
		report.topic("Practice").add(this.practice().id()).add(this.isDisabled ? "shield back in " + Math.max(0L, this.shieldAgainAt - this.bot.now()) + "t" : "shield ready").addIf(this.isReturning, "going back");
	}
}
