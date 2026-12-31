package dev.apexbot.entity;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * A server player that also does the half of player movement that normally runs on the player's own computer.
 *
 * <p>For a real player, the client turns key presses into movement and the server only checks the result. That
 * client half is {@code net.minecraft.client.player.LocalPlayer}, which does not exist on a server. This class is
 * its counterpart: it holds only the input rules (sprinting, sneaking, item slowdown, diagonal scaling, being pushed
 * out of blocks). All actual physics is vanilla's own {@code LivingEntity.aiStep()/travel()} and
 * {@code Entity.move()}, inherited unchanged.
 *
 * <p>When updating Minecraft, diff LocalPlayer against the previous version; anything that changed in
 * {@code aiStep}, {@code applyInput}, {@code modifyInput} or the sprinting checks belongs here.
 *
 * <p>Deliberately left out, because they are client options rather than physics: auto-jump and double-tap sprint.
 */
abstract class ClientSimulatedPlayer extends ServerPlayer {
	private static final float INPUT_FRICTION = 0.98F;
	private static final double SUFFOCATION_CHECK_SCALE = 0.35;
	private static final double MINOR_COLLISION_ANGLE = 0.13962634F;
	private static final Direction[] ESCAPE_DIRECTIONS = {Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH};

	/** What the bot wants to press. Read once per tick, like a client polling the keyboard. */
	private Input heldKeys = Input.EMPTY;
	/** What was pressed during the current tick. */
	private Input keys = Input.EMPTY;
	private Vec2 moveVector = Vec2.ZERO;
	private boolean crouching;

	protected ClientSimulatedPlayer(final MinecraftServer server, final ServerLevel level, final GameProfile profile, final ClientInformation information) {
		super(server, level, profile, information);
	}

	public Input heldKeys() {
		return this.heldKeys;
	}

	public void holdKeys(final Input input) {
		this.heldKeys = input;
	}

	/** LocalPlayer answers this from the eye position alone, which matters when starting to swim. */
	@Override
	public boolean isUnderWater() {
		return this.wasUnderwater;
	}

	/** The usual case first: standing up, with room for it. Then there is also room for everything else that vanilla would check. */
	@Override
	protected void updatePlayerPose() {
		boolean staysUpright = this.getPose() == Pose.STANDING
			&& !this.isShiftKeyDown()
			&& !this.isSleeping()
			&& !this.isSwimming()
			&& !this.isFallFlying()
			&& !this.isAutoSpinAttack()
			&& this.canPlayerFitWithinBlocksAndEntitiesWhen(Pose.STANDING);
		if (!staysUpright) {
			super.updatePlayerPose();
		}
	}

	// ---- LocalPlayer.aiStep ----

	@Override
	public void aiStep() {
		boolean wasJumping = this.keys.jump();
		boolean wasShiftKeyDown = this.keys.shift();
		boolean flying = this.getAbilities().flying;
		this.crouching = !flying
			&& !this.isSwimming()
			&& !this.isPassenger()
			// Vanilla asks about crouching first. In this order, there is only one search for collisions if the bot just stands
			&& (this.isShiftKeyDown() || !this.isSleeping() && !this.canPlayerFitWithinBlocksAndEntitiesWhen(Pose.STANDING))
			&& this.canPlayerFitWithinBlocksAndEntitiesWhen(Pose.CROUCHING);

		this.pollKeys();

		double offset = this.getBbWidth() * SUFFOCATION_CHECK_SCALE;
		if (!this.noPhysics && !this.isPassenger() && this.mightBeInsideBlock(offset)) {
			this.moveTowardsClosestSpace(this.getX() - offset, this.getZ() + offset);
			this.moveTowardsClosestSpace(this.getX() - offset, this.getZ() - offset);
			this.moveTowardsClosestSpace(this.getX() + offset, this.getZ() - offset);
			this.moveTowardsClosestSpace(this.getX() + offset, this.getZ() + offset);
		}

		if (this.keys.sprint() && this.canStartSprinting()) {
			this.setSprinting(true);
		}

		if (this.isSprinting() && (this.isSwimming() ? this.shouldStopSwimSprinting() : this.shouldStopRunSprinting())) {
			this.setSprinting(false);
		}

		if (this.keys.jump() && !wasJumping && !this.onClimbable()) {
			this.tryToStartFallFlying();
		}

		if (this.isInWater() && this.keys.shift() && this.isAffectedByFluids()) {
			this.goDownInWater();
		}

		if (flying) {
			if (this.onGround()) {
				// Has just taken off, because landing ends flying
				this.jumpFromGround();
			}

			int up = (this.keys.jump() ? 1 : 0) - (this.keys.shift() ? 1 : 0);
			this.setDeltaMovement(this.getDeltaMovement().add(0.0, up * this.getAbilities().getFlyingSpeed() * 3.0F, 0.0));
		}

		super.aiStep();
		if (flying && this.onGround() && !this.isSpectator()) {
			this.getAbilities().flying = false;
			this.onUpdateAbilities();
		}
	}

	private void pollKeys() {
		if (this.keys != this.heldKeys) {
			this.keys = this.heldKeys;
			this.moveVector = new Vec2(impulse(this.keys.left(), this.keys.right()), impulse(this.keys.forward(), this.keys.backward())).normalized();
			this.setLastClientInput(this.keys);
		}

		this.setShiftKeyDown(this.keys.shift());
	}

	private static float impulse(final boolean positive, final boolean negative) {
		return positive == negative ? 0.0F : (positive ? 1.0F : -1.0F);
	}

	@Override
	protected void applyInput() {
		Vec2 input = this.modifyInput(this.moveVector);
		this.xxa = input.x;
		this.zza = input.y;
		this.jumping = this.keys.jump();
	}

	private Vec2 modifyInput(final Vec2 input) {
		if (input.lengthSquared() == 0.0F) {
			return input;
		}

		Vec2 result = input.scale(INPUT_FRICTION);
		if (this.isUsingItem() && !this.isPassenger()) {
			result = result.scale(this.useEffects().speedMultiplier());
		}

		if (this.isMovingSlowly()) {
			result = result.scale((float)this.getAttributeValue(Attributes.SNEAKING_SPEED));
		}

		return scaleForSquareMovement(result);
	}

	/** Walking diagonally with two keys held is slightly faster than one key; this is where that comes from. */
	private static Vec2 scaleForSquareMovement(final Vec2 input) {
		float length = input.length();
		if (length <= 0.0F) {
			return input;
		}

		Vec2 direction = input.scale(1.0F / length);
		float x = Math.abs(direction.x);
		float y = Math.abs(direction.y);
		float tan = y > x ? x / y : y / x;
		return direction.scale(Math.min(length * Mth.sqrt(1.0F + Mth.square(tan)), 1.0F));
	}

	// ---- Sprinting rules ----

	private boolean hasForwardImpulse() {
		return this.moveVector.y > 1.0E-5F;
	}

	private boolean isMovingSlowly() {
		return this.crouching || this.isVisuallyCrawling();
	}

	private UseEffects useEffects() {
		return this.useItem.getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
	}

	private boolean canStartSprinting() {
		return !this.isSprinting()
			&& this.hasForwardImpulse()
			&& this.isSprintingPossible(this.getAbilities().flying)
			&& !(this.isUsingItem() && !this.useEffects().canSprint())
			&& (!this.isFallFlying() || this.isUnderWater())
			&& (!this.isMovingSlowly() || this.isUnderWater());
	}

	private boolean isSprintingPossible(final boolean allowedInShallowWater) {
		Entity vehicle = this.getVehicle();
		return !this.isMobilityRestricted()
			&& (vehicle != null ? vehicle.canSprint() && vehicle.isLocalInstanceAuthoritative() : this.hasEnoughFoodToDoExhaustiveManoeuvres())
			&& (allowedInShallowWater || !this.isInShallowWater());
	}

	private boolean shouldStopRunSprinting() {
		return !this.isSprintingPossible(this.getAbilities().flying)
			|| !this.hasForwardImpulse()
			|| this.horizontalCollision && !this.minorHorizontalCollision;
	}

	private boolean shouldStopSwimSprinting() {
		return !this.isSprintingPossible(true)
			|| !this.isInWater()
			|| !this.hasForwardImpulse() && !this.onGround() && !this.keys.shift();
	}

	/** Brushing along a wall at a shallow angle does not cancel a sprint; running into it does. */
	@Override
	protected boolean isHorizontalCollisionMinor(final Vec3 movement) {
		float yaw = this.getYRot() * (float)(Math.PI / 180.0);
		double sin = Mth.sin(yaw);
		double cos = Mth.cos(yaw);
		double wantedX = this.xxa * cos - this.zza * sin;
		double wantedZ = this.zza * cos + this.xxa * sin;
		double wantedLengthSq = Mth.square(wantedX) + Mth.square(wantedZ);
		double movedLengthSq = Mth.square(movement.x) + Mth.square(movement.z);
		if (wantedLengthSq < 1.0E-5F || movedLengthSq < 1.0E-5F) {
			return false;
		}

		double dot = wantedX * movement.x + wantedZ * movement.z;
		return Math.acos(dot / Math.sqrt(wantedLengthSq * movedLengthSq)) < MINOR_COLLISION_ANGLE;
	}

	// ---- Being pushed out of blocks ----

	/** One check for the common case, instead of one for each of the four corners. */
	private boolean mightBeInsideBlock(final double offset) {
		AABB box = this.getBoundingBox();
		AABB columns = new AABB(
			Mth.floor(this.getX() - offset), box.minY, Mth.floor(this.getZ() - offset),
			Mth.floor(this.getX() + offset) + 1.0, box.maxY, Mth.floor(this.getZ() + offset) + 1.0
		);
		AABB inside = columns.deflate(1.0E-7);
		// Nearly always, there is nothing but air, and looking at these few blocks is much quicker than vanilla's search
		for (BlockPos pos : BlockPos.betweenClosed(inside)) {
			if (this.level().getBlockState(pos).isSuffocating(this.level(), pos)) {
				return this.level().collidesWithSuffocatingBlock(this, inside);
			}
		}

		return false;
	}

	private void moveTowardsClosestSpace(final double x, final double z) {
		BlockPos pos = BlockPos.containing(x, this.getY(), z);
		if (!this.suffocatesAt(pos)) {
			return;
		}

		double xd = x - pos.getX();
		double zd = z - pos.getZ();
		Direction closestDirection = null;
		double closest = Double.MAX_VALUE;
		for (Direction direction : ESCAPE_DIRECTIONS) {
			double along = direction.getAxis().choose(xd, 0.0, zd);
			double toEdge = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0 - along : along;
			if (toEdge < closest && !this.suffocatesAt(pos.relative(direction))) {
				closest = toEdge;
				closestDirection = direction;
			}
		}

		if (closestDirection != null) {
			Vec3 old = this.getDeltaMovement();
			if (closestDirection.getAxis() == Direction.Axis.X) {
				this.setDeltaMovement(0.1 * closestDirection.getStepX(), old.y, old.z);
			} else {
				this.setDeltaMovement(old.x, old.y, 0.1 * closestDirection.getStepZ());
			}
		}
	}

	private boolean suffocatesAt(final BlockPos pos) {
		AABB box = this.getBoundingBox();
		AABB column = new AABB(pos.getX(), box.minY, pos.getZ(), pos.getX() + 1.0, box.maxY, pos.getZ() + 1.0).deflate(1.0E-7);
		return this.level().collidesWithSuffocatingBlock(this, column);
	}

	// ---- Vehicles ----

	@Override
	public void rideTick() {
		super.rideTick();
		if (this.getControlledVehicle() instanceof AbstractBoat boat) {
			boat.setInput(this.keys.left(), this.keys.right(), this.keys.forward(), this.keys.backward());
		}
	}
}
