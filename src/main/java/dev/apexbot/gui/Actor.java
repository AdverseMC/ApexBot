package dev.apexbot.gui;

import com.mojang.authlib.GameProfile;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Somebody in a {@link Replay}: one of Minecraft's own players, but in no world. So Minecraft itself makes them walk, aim and swing,
 * and puts what they hold into their hands, exactly as in a fight.
 */
final class Actor extends RemotePlayer {
	/** Going further than that in one tick, sideways, is a pearl and no step. */
	private static final double LONGEST_STEP = 2.0;
	/** Slower than that does not turn the body. In blocks per tick. */
	private static final double WALKING = 0.05;
	/** Minecraft only draws what has one. Nobody in a world has this. */
	static final int NO_ID = -1;
	private static final int HURT_TICKS = 10;
	private static final int SPIN_TICKS = 20;
	/** See {@code LivingEntity.DATA_LIVING_ENTITY_FLAGS}. */
	private static final int USING = 1;
	private static final int USING_OFFHAND = 2;
	private static final int SPINNING = 4;
	/** See {@code Entity.DATA_SHARED_FLAGS_ID}. */
	private static final int GLIDING = 7;

	private final Supplier<PlayerSkin> skin;
	private final Predicate<PlayerModelPart> parts;
	private final SwingState swings = new SwingState();
	private @Nullable SwingDescription swing;
	/** How much longer. */
	private int usingTicks;

	/** @param parts of the skin that are shown, such as the hat */
	Actor(final ClientLevel level, final GameProfile profile, final Supplier<PlayerSkin> skin, final Predicate<PlayerModelPart> parts) {
		super(level, profile);
		this.setId(NO_ID);
		this.skin = skin;
		this.parts = parts;
	}

	@Override
	public PlayerSkin getSkin() {
		return this.skin.get();
	}

	@Override
	public boolean isModelPartShown(final PlayerModelPart part) {
		return this.parts.test(part);
	}

	/** Before the first tick. */
	void begin(final Vec3 pos, final float yaw, final float pitch) {
		this.setPos(pos);
		this.look(yaw, pitch);
		this.yBodyRot = yaw;
		this.stand();
	}

	/** There is no way from where they were before. */
	private void stand() {
		this.setOldPosAndRot();
		this.yHeadRotO = this.yHeadRot;
		this.yBodyRotO = this.yBodyRot;
	}

	private void look(final float yaw, final float pitch) {
		this.setYRot(yaw);
		this.setXRot(pitch);
		this.yHeadRot = yaw;
	}

	/** One tick. What they do with their hands in it comes first. */
	void step(final Vec3 pos, final float yaw, final float pitch, final boolean isSneaking, final boolean isGliding) {
		this.stand();
		this.avatarState().tick(this.position(), this.getDeltaMovement());
		Vec3 step = pos.subtract(this.position());
		this.setPos(pos);
		this.look(yaw, pitch);
		if (!isGliding && step.horizontalDistance() > LONGEST_STEP) {
			step = Vec3.ZERO;
			this.yBodyRot = yaw;
			this.stand();
		}

		this.setDeltaMovement(step);
		this.setSharedFlag(GLIDING, isGliding);
		this.fallFlyTicks = isGliding ? this.fallFlyTicks + 1 : 0;
		this.setPose(isGliding ? Pose.FALL_FLYING : isSneaking ? Pose.CROUCHING : Pose.STANDING);
		this.swings.tick();
		this.tickHeadTurn(this.wantedBody(step));
		this.calculateEntityAnimation(false);
		this.elytraAnimationState.tick();
		this.hurtTime = Math.max(0, this.hurtTime - 1);
		this.autoSpinAttackTicks = Math.max(0, this.autoSpinAttackTicks - 1);
		this.setLivingEntityFlag(SPINNING, this.autoSpinAttackTicks > 0);
		this.useItemRemaining--;
		if (this.usingTicks > 0 && --this.usingTicks == 0) {
			this.stopUsing();
		}

		this.tickCount++;
	}

	/** Players turn their body to where they go, backwards too, and to where they look when they hit. */
	private float wantedBody(final Vec3 step) {
		if (this.swings.isSwinging()) {
			return this.getYRot();
		}

		if (step.horizontalDistance() < WALKING) {
			return this.yBodyRot;
		}

		float way = (float)Math.toDegrees(Math.atan2(step.z, step.x)) - 90.0F;
		return Math.abs(Mth.wrapDegrees(way - this.getYRot())) > 95.0F ? way + 180.0F : way;
	}

	// ---- Hands ----

	void hold(final InteractionHand hand, final ItemStack item) {
		if (this.usingTicks > 0 && hand == this.getUsedItemHand() && !ItemStack.isSameItem(item, this.useItem)) {
			this.usingTicks = 0;
			this.stopUsing();
		}

		// While they use something, it has to stay the very same one
		if (this.usingTicks == 0 || hand != this.getUsedItemHand()) {
			this.setItemInHand(hand, item);
		}
	}

	void wear(final ItemStack item) {
		this.setItemSlot(EquipmentSlot.CHEST, item);
	}

	/** Eats, aims or blocks with what is in that hand. */
	void use(final InteractionHand hand, final int ticks) {
		this.setLivingEntityFlag(USING, false);
		this.setLivingEntityFlag(USING_OFFHAND, hand == InteractionHand.OFF_HAND);
		this.setLivingEntityFlag(USING, true);
		this.useItem = this.getItemInHand(hand);
		this.useItemRemaining = this.useItem.getUseDuration(this);
		this.usingTicks = ticks;
	}

	private void stopUsing() {
		this.setLivingEntityFlag(USING, false);
		this.useItem = ItemStack.EMPTY;
		this.useItemRemaining = 0;
	}

	void hurt() {
		this.hurtTime = HURT_TICKS;
	}

	/** With Riptide. */
	void spin() {
		this.autoSpinAttackTicks = SPIN_TICKS;
	}

	void swing(final InteractionHand hand, final SwingAnimation kind) {
		if (this.swings.startIfAble(hand, kind, kind.duration())) {
			this.swing = new SwingDescription(hand, kind, kind.duration());
		}
	}

	// Minecraft keeps its own to itself

	@Override
	public @Nullable SwingDescription getCurrentSwing() {
		return this.swings.isSwinging() ? this.swing : null;
	}

	@Override
	public float getSwingAnimation(final float partialTick) {
		return this.swings.getAnimation(partialTick);
	}

	@Override
	public boolean isSwinging() {
		return this.swings.isSwinging();
	}
}
