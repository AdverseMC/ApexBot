package dev.apexbot.entity;

import com.mojang.authlib.GameProfile;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotControls;
import dev.apexbot.crowd.PlayersAndBots;
import dev.apexbot.network.ClientSide;
import dev.apexbot.network.FakeConnection;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.LpVec3;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.OutgoingChatMessage;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.entity.EntityInLevelCallback;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.waypoints.WaypointTransmitter;
import org.jspecify.annotations.Nullable;

/**
 * The bot itself: a real {@code ServerPlayer} as far as the game is concerned, with nobody behind it.
 *
 * <h2>Why there are two velocities</h2>
 * A real player has two. Their client has the one they actually move with. The server keeps its own, which it uses to
 * calculate knockback, and which does not include walking because the server never learns about that. When the server
 * wants to move the player it sends its velocity, and that replaces the client's. So hitting a player who is running at
 * you stops them dead, and their running speed does not soften the hit.
 *
 * <p>A bot has both too. Normally {@code getDeltaMovement()} is the server's, so everything in the game that acts on
 * players works on bots unchanged. Only while the bot does its own moving, in {@link #tickAsClient}, is the client's
 * swapped in. The velocity that is not in use is in {@link #otherVelocity}.
 */
public final class FakeServerPlayer extends ClientSimulatedPlayer implements BotBody, BotControls, ClientSide {
	private static final double SPRINT_HIT_SLOWDOWN = 0.6;
	private static final double SPRINT_SPEED = 1.0 + 0.3F;
	private static final int USE_DELAY = 4;
	/** Vanilla's number for whoever touches somebody during a spin. */
	private static final double SPIN_BOUNCE = -0.2;
	private static final double MOUNT_DISTANCE = 3.0;

	/** The client's velocity, or while {@link #simulating}, the server's. */
	private Vec3 otherVelocity = Vec3.ZERO;
	/** The bot is doing its own moving, so velocity and sprinting are the client's. */
	private boolean simulating;
	/** {@link #tickServerMovement} is running. */
	private boolean simulatingServer;
	private Vec3 lastMove = Vec3.ZERO;
	/** The server has already noticed that a spinning trident touched somebody, the "client" has not. */
	private boolean bouncing;
	/** Kept between {@link #startActingAsClient} and {@link #stopActingAsClient}. */
	private double serverFallDistance;

	private boolean pushable = true;
	private boolean clientSprinting;
	private boolean reportedSprinting;

	/** Velocity changes on their way from the server to the "client", oldest first. */
	private final Deque<VelocityUpdate> incoming = new ArrayDeque<>();
	private @Nullable ClientboundPlayerPositionPacket receivedTeleport;

	/** How many fireworks have pushed the bot on the server since its last tick, and in the two ticks before that. */
	private int fireworks;
	private int fireworksBefore;
	private int fireworksLongBefore;
	private Vec3 lastGlideDirection = Vec3.ZERO;

	private final String name;
	private @Nullable FakeConnection fakeConnection;

	private boolean useHeld;
	private boolean useClicked;
	/** What the click is meant for, or null for whatever is under the crosshair. */
	private @Nullable BlockPos useBlock;
	private @Nullable Direction useSide;
	private boolean attackClicked;
	private boolean swapHandsPressed;
	private boolean attackHeld;
	/** The block being broken, or null. */
	private @Nullable BlockPos digging;
	private float digProgress;
	/** While the button stays down, a client only uses again every few ticks. */
	private int useDelay;
	private boolean itemsVanishOnDeath;
	private boolean isForgottenWhenGone;
	private final TickingEnchantments tickingEnchantments = new TickingEnchantments(this);
	/** Everyone in the same section, and where in there this bot is. */
	private @Nullable BotsInSection<?> crowd;
	private int cell;
	private final LocatorDots locatorDots;

	private record VelocityUpdate(int sentAt, boolean replaces, Vec3 velocity) {
	}

	FakeServerPlayer(final MinecraftServer server, final ServerLevel level, final GameProfile profile, final ClientInformation information, final LocatorDots locatorDots) {
		super(server, level, profile, information);
		this.locatorDots = locatorDots;
		this.name = profile.name();
		// Leaving the End would otherwise wait for a click on the credits screen
		this.seenCredits = true;
		this.inventoryMenu = new InventoryMenu(this.getInventory(), true, this) {
			/** Would look for changes in every slot, every tick, to tell the client about them. */
			@Override
			public void broadcastChanges() {
			}
		};
		this.containerMenu = this.inventoryMenu;
	}

	@Override
	public String name() {
		return this.name;
	}

	@Override
	public Vec3 velocity() {
		return this.simulating ? this.getDeltaMovement() : this.otherVelocity;
	}

	void setFakeConnection(final FakeConnection connection) {
		this.fakeConnection = connection;
	}

	// ---- The tick a real player's client would run ----

	@Override
	public void tickAsClient() {
		if (this.level().getServer().isPaused()) {
			// Singleplayer keeps its connections going while the game is paused, but nothing in the world may move
			return;
		}

		this.handleMouse();
		boolean serverOnGround = this.tickServerMovement();
		this.swapVelocities(true);
		Vec3 start;
		try {
			this.pushFromFireworks();
			this.receivePackets();
			start = this.position();
			this.xo = this.getX();
			this.yo = this.getY();
			this.zo = this.getZ();
			this.doTick();
			if (this.bouncing) {
				this.bouncing = false;
				this.setDeltaMovement(this.getDeltaMovement().scale(SPIN_BOUNCE));
			}

			if (this.isFallFlying()) {
				this.lastGlideDirection = this.getLookAngle();
			}
		} finally {
			this.swapVelocities(false);
		}

		if (this.isRemoved()) {
			// Usually because the death animation has finished. A real player would now be looking at the respawn screen.
			this.despawn(Component.literal(this.getHealth() > 0.0F ? "Removed" : "Died"));
			return;
		}

		this.reportSprinting();
		this.lastMove = this.position().subtract(start);
		this.afterMove(this.lastMove, serverOnGround);
		this.touchOnServer();
	}

	/**
	 * The server moves a player who spins with Riptide on by itself, so it is one tick ahead of the client when they touch somebody. That is why there is time
	 * for a smash with a mace before they land.
	 */
	private void touchOnServer() {
		if (this.isAutoSpinAttack()) {
			AABB box = this.getBoundingBox();
			Vec3 way = collideBoundingBox(this, this.getDeltaMovement(), box, this.level(), List.of());
			this.checkAutoSpinAttack(box, box.move(way));
			this.bouncing = !this.isAutoSpinAttack();
		}
	}

	// ---- Mouse and hotbar, the counterpart of Minecraft.handleKeybinds ----

	private void handleMouse() {
		if (this.useDelay > 0) {
			this.useDelay--;
		}

		if (!this.isAlive()) {
			this.releaseAll();
			return;
		}

		if (this.swapHandsPressed) {
			this.swapHandsPressed = false;
			ItemStack offhand = this.getOffhandItem();
			this.setItemInHand(InteractionHand.OFF_HAND, this.getMainHandItem());
			this.setItemInHand(InteractionHand.MAIN_HAND, offhand);
			this.stopUsingItem();
		}

		if (this.isUsingItem()) {
			// A client ignores clicks while an item is in use. They are kept for the next tick, like a player clicking again.
			if (!this.useHeld) {
				this.letGo();
			}

			return;
		}

		if (this.attackClicked) {
			this.attackClicked = false;
			this.clickAttack();
		}

		if (this.useClicked || this.useHeld && this.useDelay == 0) {
			boolean isMeant = this.useBlock == null || this.crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(this.useBlock) && hit.getDirection() == this.useSide;
			this.useClicked = false;
			this.useBlock = null;
			if (isMeant) {
				this.clickUse();
			}
		}

		if (this.attackHeld || this.digging != null) {
			this.dig();
		}
	}

	/** Right after take-off, they may touch somebody before the server has moved them on. Both sides bounce then. */
	@Override
	protected void doAutoAttackOnTouch(final LivingEntity entity) {
		super.doAutoAttackOnTouch(entity);
		if (this.simulating) {
			this.otherVelocity = this.otherVelocity.scale(SPIN_BOUNCE);
		}
	}

	/** A trident with Riptide pushes players on both sides, and what they really move with is their own client's half. */
	private void letGo() {
		Vec3 before = this.getDeltaMovement();
		this.releaseUsingItem();
		if (this.isAutoSpinAttack()) {
			this.otherVelocity = this.otherVelocity.add(this.getDeltaMovement().subtract(before));
		}
	}

	/** The counterpart of {@code MultiPlayerGameMode.continueDestroyBlock}, which also measures the time itself. */
	private void dig() {
		BlockHitResult hit = this.attackHeld && this.crosshair() instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK ? block : null;
		if (this.digging != null && (hit == null || !hit.getBlockPos().equals(this.digging))) {
			this.sendDigging(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, this.digging, Direction.DOWN);
			this.digging = null;
		}

		if (hit == null) {
			return;
		}

		BlockPos pos = hit.getBlockPos();
		if (this.digging == null) {
			this.sendDigging(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, hit.getDirection());
			this.digging = this.level().getBlockState(pos).isAir() ? null : pos.immutable();
			this.digProgress = 0.0F;
		} else {
			this.digProgress += this.level().getBlockState(pos).getDestroyProgress(this, this.level(), pos);
			if (this.digProgress >= 1.0F) {
				this.sendDigging(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, hit.getDirection());
				this.digging = null;
			}
		}

		this.swing(InteractionHand.MAIN_HAND, this.getMainHandItem().getAttackAnimation(), false);
	}

	private void sendDigging(final ServerboundPlayerActionPacket.Action action, final BlockPos pos, final Direction direction) {
		this.gameMode.handleBlockBreakAction(pos, action, direction, this.level().getMaxY(), 0);
	}

	private void clickAttack() {
		ItemStack held = this.getMainHandItem();
		if (this.cannotAttackWithItem(held, 0)) {
			return;
		}

		PiercingWeapon piercing = held.get(DataComponents.PIERCING_WEAPON);
		if (piercing != null) {
			// Spears hit everyone in a line, and Lunge works even if that is nobody
			piercing.attack(this, EquipmentSlot.MAINHAND);
			return;
		}

		if (this.crosshair() instanceof EntityHitResult hit) {
			if (this.isWithinAttackRange(held, hit.getEntity().getBoundingBox(), 0.0)) {
				this.attack(hit.getEntity());
			}
		} else {
			this.resetAttackStrengthTicker();
		}

		this.swing(InteractionHand.MAIN_HAND, held.getAttackAnimation(), false);
	}

	private void clickUse() {
		this.useDelay = USE_DELAY;
		HitResult lookingAt = this.crosshair();
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = this.getItemInHand(hand);
			SwingAnimation animation = held.getInteractAnimation();
			InteractionResult result = InteractionResult.PASS;
			if (lookingAt instanceof EntityHitResult hit) {
				result = this.interactOn(hit.getEntity(), hand, hit.getLocation().subtract(hit.getEntity().position()));
			} else if (lookingAt instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && this.mayUse(hit.getBlockPos())) {
				result = this.gameMode.useItemOn(this, this.level(), held, hand, hit);
				if (result instanceof InteractionResult.Fail) {
					return;
				}
			}

			if (!(result instanceof InteractionResult.Success) && !held.isEmpty()) {
				result = this.gameMode.useItem(this, this.level(), held, hand);
			}

			if (result instanceof InteractionResult.Success success) {
				if (success.shouldSwing()) {
					this.swingAndResetAttackStrength(hand, animation, false);
				}

				return;
			}
		}
	}

	private boolean mayUse(final BlockPos pos) {
		return this.level().mayInteract(this, pos) && !this.level().getServer().isUnderSpawnProtection(this.level(), pos, this);
	}

	/** By the same rules as {@code LocalPlayer.pick}. */
	@Override
	public HitResult crosshair() {
		double blockRange = this.blockInteractionRange();
		double entityRange = this.entityInteractionRange();
		double range = Math.max(blockRange, entityRange);
		Vec3 from = this.getEyePosition();
		HitResult block = this.pick(range, 1.0F, false);
		double blockDistanceSq = block.getLocation().distanceToSqr(from);
		double reach = block.getType() == HitResult.Type.MISS ? range : Math.sqrt(blockDistanceSq);
		Vec3 ray = this.getViewVector(1.0F).scale(reach);
		EntityHitResult entity = ProjectileUtil.getEntityHitResult(
			this, from, from.add(ray), this.getBoundingBox().expandTowards(ray).inflate(1.0), EntitySelector.CAN_BE_PICKED, reach * reach
		);
		if (entity != null && entity.getLocation().distanceToSqr(from) < blockDistanceSq) {
			return within(entity, from, entityRange);
		}

		return within(block, from, blockRange);
	}

	private static HitResult within(final HitResult hit, final Vec3 from, final double range) {
		Vec3 location = hit.getLocation();
		return location.closerThan(from, range) ? hit : BlockHitResult.miss(location, Direction.UP, BlockPos.containing(location));
	}

	private void swapVelocities(final boolean simulating) {
		Vec3 current = this.getDeltaMovement();
		this.setDeltaMovement(this.otherVelocity);
		this.otherVelocity = current;
		this.simulating = simulating;
	}

	/** For things that happen on a player's own computer, although the bot is not in the middle of its tick. */
	void startActingAsClient() {
		// The server decides about fall damage
		this.serverFallDistance = this.fallDistance;
		this.swapVelocities(true);
	}

	void stopActingAsClient() {
		this.swapVelocities(false);
		this.fallDistance = this.serverFallDistance;
	}

	/** What the server does when a movement packet arrives, minus the validation. */
	private void afterMove(final Vec3 moved, final boolean serverOnGround) {
		if (this.isPassenger()) {
			this.setKnownMovement(Vec3.ZERO);
		} else {
			if (serverOnGround && !this.onGround() && moved.y > 0.0) {
				// The server takes any upward start for a jump, including being knocked into the air
				super.jumpFromGround();
			}

			this.setKnownMovement(moved);
			if (moved.y > 0.0) {
				this.resetFallDistance();
			}

			if (this.onGround() || this.hasLandedInLiquid() || this.onClimbable() || this.isSpectator() || this.isFallFlying() || this.isAutoSpinAttack()) {
				this.tryResetCurrentImpulseContext();
			}

			this.checkMovementStatistics(moved.x, moved.y, moved.z);
		}

		if (this.getLastSectionPos().asLong() != SectionPos.asLong(this.blockPosition())) {
			this.enterSection();
		}
	}

	/** The client's half of a jump. Hunger and statistics are the server's half, in {@link #afterMove}. */
	@Override
	public void jumpFromGround() {
		if (!this.simulating) {
			super.jumpFromGround();
			return;
		}

		float power = this.getJumpPower();
		if (power > 1.0E-5F) {
			Vec3 velocity = this.getDeltaMovement();
			this.setDeltaMovement(velocity.x, Math.max(power, velocity.y), velocity.z);
			if (this.isSprinting()) {
				float yaw = this.getYRot() * (float)(Math.PI / 180.0);
				this.addDeltaMovement(new Vec3(-Mth.sin(yaw) * 0.2, 0.0, Mth.cos(yaw) * 0.2));
			}
		}
	}

	/**
	 * One tick of the server's own idea of the player, which decides how the next hit turns out. For a real player the
	 * server moves them using only its velocity, with no keys pressed, keeps the resulting velocity, and puts them back.
	 * This does the same with the same vanilla code.
	 *
	 * <p>Runs before the bot moves, not after: for a real player the server handles movement, then hits, then this.
	 *
	 * @return whether the server thinks the player is standing on something
	 */
	private boolean tickServerMovement() {
		if (this.isPassenger()) {
			return false;
		}

		Vec3 velocity = this.getDeltaMovement();
		if (velocity.horizontalDistanceSqr() < 9.0E-6) {
			velocity = new Vec3(0.0, velocity.y, 0.0);
		}

		if (this.isAtRest(velocity)) {
			this.setDeltaMovement(velocity);
			return true;
		}

		if (this.isFallFlying()) {
			// Gliding only depends on where the player looks, so both sides agree
			this.setDeltaMovement(this.otherVelocity);
			return false;
		}

		Vec3 position = this.position();
		Vec3 stuckSpeedMultiplier = this.stuckSpeedMultiplier;
		double fallDistance = this.fallDistance;
		boolean onGround = this.onGround();
		boolean horizontalCollision = this.horizontalCollision;
		boolean minorHorizontalCollision = this.minorHorizontalCollision;
		boolean verticalCollision = this.verticalCollision;
		boolean verticalCollisionBelow = this.verticalCollisionBelow;
		boolean jumping = this.jumping;

		this.setDeltaMovement(velocity);
		this.jumping = false;
		this.simulatingServer = true;
		boolean serverOnGround;
		try {
			this.travel(Vec3.ZERO);
			serverOnGround = this.onGround();
		} finally {
			this.simulatingServer = false;
			this.jumping = jumping;
			this.removeLatestMovementRecording();
			this.setPos(position);
			this.setOnGroundWithMovement(onGround, horizontalCollision, this.lastMove);
			this.minorHorizontalCollision = minorHorizontalCollision;
			this.verticalCollision = verticalCollision;
			this.verticalCollisionBelow = verticalCollisionBelow;
			this.fallDistance = fallDistance;
			this.stuckSpeedMultiplier = stuckSpeedMultiplier;
		}

		return serverOnGround;
	}

	/** Shortcut for the usual case: on the ground, not recently hit, so gravity and the floor cancel out. */
	private boolean isAtRest(final Vec3 velocity) {
		return this.onGround()
			&& velocity.x == 0.0
			&& velocity.z == 0.0
			&& velocity.y == -this.getEffectiveGravity() * 0.98F
			&& !this.isInWater()
			&& !this.isInLava()
			&& !this.level().noCollision(this, this.getBoundingBox().move(0.0, velocity.y, 0.0));
	}

	/**
	 * Real players are simulated by their client, so the server skips landing, fall damage and collision flags for
	 * them. Nobody else simulates a bot, so the server has to do it, except while pretending the bot is a real player.
	 */
	@Override
	public boolean isClientAuthoritative() {
		return this.simulatingServer;
	}

	// ---- Sprinting ----

	/*
	 * Like velocity, client and server each have their own idea of this. Landing a sprint-hit ends the sprint on both
	 * sides. If the player keeps holding the key, their client starts again at once, but it only reports changes since
	 * its last tick and sees none. So they run on while the server thinks they walk, and their next hit is a normal one
	 * until they let go for a moment ("W-tapping").
	 */

	@Override
	public boolean isSprinting() {
		return this.simulating ? this.clientSprinting : super.isSprinting();
	}

	@Override
	public void setSprinting(final boolean sprinting) {
		if (this.simulating) {
			this.clientSprinting = sprinting;
		} else {
			super.setSprinting(sprinting);
		}
	}

	/** Whether the bot is actually running, whatever the server thinks. */
	public boolean isRunning() {
		return this.clientSprinting;
	}

	private void reportSprinting() {
		if (this.clientSprinting != this.reportedSprinting) {
			this.reportedSprinting = this.clientSprinting;
			super.setSprinting(this.clientSprinting);
		}
	}

	/** The sprint speed bonus is part of the attribute, which follows the server's idea. */
	@Override
	public float getSpeed() {
		if (this.simulating && this.clientSprinting != super.isSprinting()) {
			double speed = this.getAttributeValue(Attributes.MOVEMENT_SPEED);
			return (float)(this.clientSprinting ? speed * SPRINT_SPEED : speed / SPRINT_SPEED);
		}

		return super.getSpeed();
	}

	// ---- What the server sends to a client that affects its movement ----

	/** The server's velocity replaces the client's. */
	@Override
	public void receiveVelocity(final Vec3 velocity) {
		// Velocities lose a little precision on the way to a real client; go through the same encoding
		ByteBuf buffer = Unpooled.buffer(16);
		LpVec3.write(buffer, velocity);
		this.incoming.add(new VelocityUpdate(this.level().getServer().getTickCount(), true, LpVec3.read(buffer)));
	}

	/**
	 * Explosions add to the velocity on both sides. This is the client's half, from the same packet that real players get.
	 * Overriding {@code pushFromExplosion} instead would miss it whenever another mod changes how explosions push.
	 */
	@Override
	public void receivePush(final Vec3 impulse) {
		this.incoming.add(new VelocityUpdate(this.level().getServer().getTickCount(), false, impulse));
	}

	/**
	 * A firework calls this on whoever glides with it, each time it has pushed them, to know where to draw its sparks.
	 * A real player's client has its own copy of the firework, and that is what pushes them. So remember it for
	 * {@link #pushFromFireworks}.
	 */
	@Override
	public Vec3 getHandHoldingItemAngle(final Item item) {
		if (item == Items.FIREWORK_ROCKET && this.isFallFlying() && !this.simulating) {
			this.fireworks++;
		}

		return super.getHandHoldingItemAngle(item);
	}

	/**
	 * The client's copy of a firework is two ticks behind the real one, and pushes right after the player has moved. Same formula as in {@code FireworkRocketEntity.tick}.
	 */
	private void pushFromFireworks() {
		if (this.isFallFlying()) {
			for (int i = this.fireworksLongBefore; i > 0; i--) {
				this.setDeltaMovement(this.getDeltaMovement().scale(0.5).add(this.lastGlideDirection.scale(0.85)));
			}
		}

		this.fireworksLongBefore = this.fireworksBefore;
		this.fireworksBefore = this.fireworks;
		this.fireworks = 0;
	}

	@Override
	public void receiveTeleport(final ClientboundPlayerPositionPacket packet) {
		this.receivedTeleport = packet;
	}

	private void receivePackets() {
		if (this.receivedTeleport != null) {
			this.acceptTeleport(this.receivedTeleport);
			this.receivedTeleport = null;
		}

		// Only what was sent before this server tick. That is what a player with no lag gets, and it makes it irrelevant
		// in which order bots are ticked when they hit each other.
		int now = this.level().getServer().getTickCount();
		while (!this.incoming.isEmpty() && this.incoming.peek().sentAt != now) {
			VelocityUpdate update = this.incoming.poll();
			this.setDeltaMovement(update.replaces ? update.velocity : this.getDeltaMovement().add(update.velocity));
		}
	}

	private void acceptTeleport(final ClientboundPlayerPositionPacket packet) {
		// The server has already moved the bot. What is left is the client's velocity, and confirming the teleport.
		PositionMoveRotation before = new PositionMoveRotation(this.position(), this.getDeltaMovement(), this.getYRot(), this.getXRot());
		this.setDeltaMovement(PositionMoveRotation.calculateAbsolute(before, packet.change(), packet.relatives()).deltaMovement());
		boolean onGround = this.onGround();
		this.connection.resetPosition();
		this.connection
			.handleAcceptTeleportPacket(
				new ServerboundAcceptTeleportationPacket(packet.id(), this.getX(), this.getY(), this.getZ(), this.getYRot(), this.getXRot())
			);
		this.setOnGround(onGround);
	}

	// ---- Things that happen on both sides, so affect both velocities ----

	@Override
	public boolean isPushable() {
		return this.pushable && super.isPushable();
	}

	@Override
	public void setPushable(final boolean pushable) {
		this.pushable = pushable;
	}

	/** Bumping into other entities. */
	@Override
	public void push(final double x, final double y, final double z) {
		super.push(x, y, z);
		if (this.simulating) {
			this.otherVelocity = this.otherVelocity.add(x, y, z);
		}
	}

	/** Always an action on the server, even if the bot decides on it in the middle of its own tick. */
	@Override
	public void attack(final Entity target) {
		if (!this.simulating) {
			super.attack(target);
			return;
		}

		this.swapVelocities(false);
		try {
			super.attack(target);
		} finally {
			this.swapVelocities(true);
		}
	}

	/** Sprint-hitting and knockback weapons slow the attacker down. */
	@Override
	public void causeExtraKnockback(
		final Entity target, final float amount, final Vec3 oldMovement, final DamageSource source, final float damage, final boolean comesFromEffect
	) {
		super.causeExtraKnockback(target, amount, oldMovement, source, damage, comesFromEffect);
		if (amount > 0.0F) {
			this.clientSprinting = false;
			this.otherVelocity = this.otherVelocity.multiply(SPRINT_HIT_SLOWDOWN, 1.0, SPRINT_HIT_SLOWDOWN);
		}
	}

	// ---- Network work that is pointless without a client ----

	/**
	 * Stops the server from building chunk packets for this bot, and from tracking entities for it.
	 *
	 * <p>Vanilla waits for the client to confirm some batches of chunks before it sends more: here, it waits from the start. Entities
	 * are only tracked in chunks that were sent, so the bot also never "sees" any.
	 */
	void stopChunkSending() {
		this.connection.chunkSender.maxUnacknowledgedBatches = 0;
	}

	/**
	 * What {@code ChunkMap.move} does for a player, minus one thing: whenever a player enters another section, vanilla checks for every entity in the dimension
	 * whether they can see it now. A bot never sees any, and with a thousand of them that is a million checks.
	 */
	private void enterSection() {
		ChunkMap chunkMap = this.level().getChunkSource().chunkMap;
		ChunkMap.TrackedEntity tracked = chunkMap.entityMap.get(this.getId());
		if (tracked == null || this.isSpectator() || chunkMap.playerMap.ignored(this)) {
			// Spectators may or may not load chunks, depending on a gamerule
			this.level().getChunkSource().move(this);
			return;
		}

		SectionPos section = SectionPos.of(this);
		tracked.updatePlayers(PlayersAndBots.real(this.level().players()));
		tracked.lastSectionPos = section;
		chunkMap.distanceManager.removePlayer(this.getLastSectionPos(), this);
		chunkMap.distanceManager.addPlayer(section, this);
		this.setLastSectionPos(section);
	}

	// ---- Being found by others, see BotsInSection ----

	@Nullable BotsInSection<?> crowd() {
		return this.crowd;
	}

	/** @param cell where in there, or negative */
	void setCrowd(final @Nullable BotsInSection<?> crowd, final int cell) {
		this.crowd = crowd;
		this.cell = cell;
	}

	int cell() {
		return this.cell;
	}

	@Override
	public void setLevelCallback(final EntityInLevelCallback callback) {
		super.setLevelCallback(callback == EntityInLevelCallback.NULL ? callback : new EntityInLevelCallback() {
			@Override
			public void onMove() {
				callback.onMove();
				FakeServerPlayer.this.updateCrowd();
			}

			@Override
			public void onRemove(final RemovalReason reason) {
				callback.onRemove(reason);
			}
		});
	}

	@Override
	public void refreshDimensions() {
		super.refreshDimensions();
		this.updateCrowd();
	}

	private void updateCrowd() {
		if (this.crowd != null) {
			this.crowd.moved(this);
		}
	}

	/**
	 * Bots show up on real players' locator bars, unless there are too many, but have none themselves. With it, every step of every bot
	 * would update a marker for every other bot, which at 200 bots is half of all the work.
	 */
	@Override
	public boolean isReceivingWaypoints() {
		return false;
	}

	/** Empty also removes the dot that a player may still see. */
	@Override
	public Optional<WaypointTransmitter.Connection> makeWaypointConnectionWith(final ServerPlayer player) {
		return this.locatorDots.areHidden() ? Optional.empty() : super.makeWaypointConnectionWith(player);
	}

	@Override
	public void sendSystemMessage(final Component message, final boolean overlay) {
	}

	/** Also avoids being kicked for never acknowledging signed chat messages. */
	@Override
	public void sendChatMessage(final OutgoingChatMessage message, final boolean filtered, final ChatType.Bound chatType) {
	}

	// ---- BotControls ----

	@Override
	public Input input() {
		return this.heldKeys();
	}

	@Override
	public void setInput(final Input input) {
		this.holdKeys(input);
	}

	@Override
	public void look(final float yaw, final float pitch) {
		this.setYRot(Mth.wrapDegrees(yaw));
		this.setXRot(Math.clamp(pitch, -90.0F, 90.0F));
		this.setYHeadRot(this.getYRot());
	}

	@Override
	public void lookAt(final Vec3 target) {
		this.lookAt(EntityAnchorArgument.Anchor.EYES, target);
	}

	@Override
	public void attack() {
		this.useHeld = false;
		this.attackClicked = true;
	}

	@Override
	public void use() {
		this.useHeld = false;
		this.useClicked = true;
		this.useBlock = null;
	}

	@Override
	public void useOn(final BlockPos block, final Direction side) {
		this.use();
		this.useBlock = block.immutable();
		this.useSide = side;
	}

	@Override
	public void holdUse(final boolean held) {
		this.useHeld = held;
	}

	@Override
	public void holdAttack(final boolean held) {
		this.attackHeld = held;
	}

	@Override
	public boolean fly(final boolean flying) {
		if (flying && !this.getAbilities().mayfly) {
			return false;
		}

		if (flying != this.getAbilities().flying) {
			this.getAbilities().flying = flying;
			this.onUpdateAbilities();
		}

		return true;
	}

	@Override
	public boolean takeFromCreative(final ItemStack item) {
		if (this.hasInfiniteMaterials()) {
			this.getInventory().setItem(this.selectedSlot(), item.copy());
			return true;
		}

		return false;
	}

	@Override
	public void dropStack(final int slot) {
		if (this.containerMenu == this.inventoryMenu) {
			int menuSlot = slot < Inventory.getSelectionSize() ? InventoryMenu.USE_ROW_SLOT_START + slot : slot;
			this.inventoryMenu.clicked(menuSlot, 1, ContainerInput.THROW, this);
		}
	}

	@Override
	public void dropHeldItem(final boolean all) {
		this.drop(all);
	}

	@Override
	public boolean mount() {
		List<Entity> near = this.level().getEntities(this, this.getBoundingBox().inflate(MOUNT_DISTANCE, 1.0, MOUNT_DISTANCE), FakeServerPlayer::isRideable);
		return near.stream().sorted(Comparator.comparingDouble(this::distanceToSqr)).anyMatch(this::startRiding);
	}

	private static boolean isRideable(final Entity entity) {
		return entity instanceof AbstractBoat
			|| entity instanceof AbstractMinecart minecart && minecart.isRideable()
			|| entity instanceof AbstractHorse
			|| entity instanceof Mob mob && mob.isSaddled();
	}

	@Override
	public void dismount() {
		this.stopRiding();
	}

	@Override
	public List<ItemStack> openContainer() {
		return this.containerMenu == this.inventoryMenu
			? List.of()
			: this.containerMenu.slots.stream().filter(slot -> slot.container != this.getInventory()).map(Slot::getItem).toList();
	}

	@Override
	public void takeItem(final int slot) {
		// The slots of a chest or box come before those of the player
		if (slot < this.openContainer().size()) {
			this.containerMenu.clicked(slot, 0, ContainerInput.QUICK_MOVE, this);
		}
	}

	@Override
	public void swapHands() {
		this.swapHandsPressed = true;
	}

	@Override
	public boolean busy() {
		return this.attackClicked || this.useClicked || this.swapHandsPressed;
	}

	@Override
	public int selectedSlot() {
		return this.getInventory().getSelectedSlot();
	}

	@Override
	public void selectSlot(final int slot) {
		if (slot != this.selectedSlot()) {
			if (this.isUsingItem() && this.getUsedItemHand() == InteractionHand.MAIN_HAND) {
				this.stopUsingItem();
			}

			this.getInventory().setSelectedSlot(slot);
		}
	}

	@Override
	public boolean swapItems(final int first, final int second) {
		Inventory inventory = this.getInventory();
		ItemStack one = inventory.getItem(first);
		ItemStack two = inventory.getItem(second);
		if (!this.fits(two, first) || !this.fits(one, second)) {
			return false;
		}

		inventory.setItem(first, two);
		inventory.setItem(second, one);
		return true;
	}

	@Override
	public ItemStack craftingResult(final int width, final List<ItemStack> grid) {
		CraftingInput input = CraftingInput.of(width, grid.size() / width, grid);
		return this.level().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, this.level())
			.filter(recipe -> recipe.value().getRemainingItems(input).stream().allMatch(ItemStack::isEmpty))
			.map(recipe -> recipe.value().assemble(input))
			.orElse(ItemStack.EMPTY);
	}

	@Override
	public boolean craft(final int width, final List<ItemStack> grid, final int count) {
		ItemStack result = count < 1 ? ItemStack.EMPTY : this.craftingResult(width, grid);
		if (result.isEmpty()) {
			return false;
		}

		Inventory inventory = this.getInventory();
		List<ItemStack> after = new ArrayList<>();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			after.add(inventory.getItem(slot).copy());
		}

		for (ItemStack item : grid) {
			if (!item.isEmpty() && !takeOut(after, item, count)) {
				return false;
			}
		}

		if (!putIn(after, result, count * result.getCount())) {
			return false;
		}

		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (!ItemStack.matches(after.get(slot), inventory.getItem(slot))) {
				inventory.setItem(slot, after.get(slot));
			}
		}

		return true;
	}

	private static boolean takeOut(final List<ItemStack> slots, final ItemStack item, final int count) {
		int missing = count;
		for (ItemStack stack : slots) {
			if (missing > 0 && ItemStack.isSameItemSameComponents(stack, item)) {
				int taken = Math.min(missing, stack.getCount());
				stack.shrink(taken);
				missing -= taken;
			}
		}

		return missing == 0;
	}

	/** On stacks of the same first, then into empty slots, and into the hotbar last. */
	private static boolean putIn(final List<ItemStack> slots, final ItemStack item, final int count) {
		int missing = count;
		for (ItemStack stack : slots) {
			if (missing > 0 && ItemStack.isSameItemSameComponents(stack, item)) {
				int added = Math.min(missing, stack.getMaxStackSize() - stack.getCount());
				stack.grow(added);
				missing -= added;
			}
		}

		for (int i = 0; i < slots.size() && missing > 0; i++) {
			int slot = (i + Inventory.getSelectionSize()) % slots.size();
			if (slots.get(slot).isEmpty()) {
				int added = Math.min(missing, item.getMaxStackSize());
				slots.set(slot, item.copyWithCount(added));
				missing -= added;
			}
		}

		return missing == 0;
	}

	private boolean fits(final ItemStack stack, final int slot) {
		EquipmentSlot worn = Inventory.EQUIPMENT_SLOT_MAPPING.get(slot);
		return stack.isEmpty() || worn == null || worn == EquipmentSlot.OFFHAND || this.isEquippableInSlot(stack, worn);
	}

	@Override
	public void releaseAll() {
		this.setInput(Input.EMPTY);
		this.useHeld = false;
		this.attackHeld = false;
		this.useClicked = false;
		this.attackClicked = false;
		this.swapHandsPressed = false;
	}

	// ---- BotBody ----

	public TickingEnchantments tickingEnchantments() {
		return this.tickingEnchantments;
	}

	@Override
	public void forgetWhenGone() {
		this.isForgottenWhenGone = true;
	}

	/** Whether to save it when it leaves. */
	public boolean isForgottenWhenGone() {
		return this.isForgottenWhenGone;
	}

	@Override
	public void setItemsVanishOnDeath(final boolean vanish) {
		this.itemsVanishOnDeath = vanish;
	}

	@Override
	public void die(final DamageSource source) {
		if (this.itemsVanishOnDeath) {
			this.getInventory().getNonEquipmentItems().replaceAll(stack -> ItemStack.EMPTY);
		}

		super.die(source);
	}

	@Override
	public FakeServerPlayer player() {
		return this;
	}

	@Override
	public BotControls controls() {
		return this;
	}

	@Override
	public boolean isSpawned() {
		return !this.hasDisconnected();
	}

	@Override
	public void despawn(final Component reason) {
		if (this.isSpawned()) {
			// Same route as /kick, so every cleanup vanilla and other mods do for a leaving player happens here too
			this.connection.disconnect(reason);
			// Vanilla leaves this to the next tick, but callers expect the bot to be gone and its name free
			if (this.fakeConnection != null) {
				this.fakeConnection.handleDisconnection();
			}
		}
	}
}
