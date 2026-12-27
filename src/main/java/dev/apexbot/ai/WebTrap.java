package dev.apexbot.ai;

import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.config.Gamerule;
import dev.apexbot.team.BotTeams;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Holds the target in place: puts a cobweb where its feet are, on the ground it stands on or is about to land on. */
final class WebTrap {
	private static final double REACH = 4.4;
	/** The click comes a tick later, and the web has to be there before the target has left. */
	private static final double TICKS_AHEAD = 2.0;
	/** So that the bot does not get caught in it as well. */
	private static final double SAFE_DISTANCE = 0.5;
	/** It cannot stop at once, least of all in the air. */
	private static final double TICKS_TO_STOP = 6.0;
	private static final int PAUSE_AFTER_FAILURE = 5;
	/** Where to click on the ground, as parts of a block. */
	private static final double[] SPOTS = {0.1, 0.3, 0.5, 0.7, 0.9};

	private final ApexBot bot;
	private long nextAt;
	/** Where the last one should be by now. */
	private @Nullable BlockPos clicked;
	private int placed;

	WebTrap(final ApexBot bot) {
		this.bot = bot;
	}

	void reset() {
		this.clicked = null;
	}

	/** @return true if it has placed one just now */
	boolean tick(final LivingEntity target) {
		long now = this.bot.now();
		if (this.clicked != null) {
			boolean worked = this.bot.terrain().isWeb(this.clicked.getX(), this.clicked.getY(), this.clicked.getZ());
			this.placed += worked ? 1 : 0;
			this.nextAt = now + (worked ? this.bot.tuning().webTrapCd : PAUSE_AFTER_FAILURE);
			this.clicked = null;
		}

		if (now < this.nextAt
			|| !this.bot.rule(Gamerule.WEB_TRAP)
			|| !this.bot.targetWithin(REACH)
			|| this.bot.find(BotItems.COBWEB) < 0
			|| Webs.highest(this.bot.terrain(), target) != null) {
			return false;
		}

		for (BlockPos cell : this.cellsUnder(target)) {
			if (this.isGoodPlace(cell) && this.aimAtGround(cell.below())) {
				if (!this.bot.fetch(Hotbar.COBWEB, BotItems.COBWEB)) {
					return false;
				}

				this.bot.controls().selectSlot(Hotbar.COBWEB);
				this.bot.controls().useOn(cell.below(), Direction.UP);
				this.clicked = cell;
				return true;
			}
		}

		this.nextAt = now + PAUSE_AFTER_FAILURE;
		return false;
	}

	/** The cells right above the ground that the target will touch, the one below its middle first. */
	private List<BlockPos> cellsUnder(final LivingEntity target) {
		Vec3 movement = target.getKnownMovement();
		AABB body = target.getBoundingBox().move(movement.x * TICKS_AHEAD, 0.0, movement.z * TICKS_AHEAD).deflate(0.01);
		int feet = Mth.floor(body.minY);
		List<BlockPos> cells = new ArrayList<>(4);
		for (int x = Mth.floor(body.minX); x <= Mth.floor(body.maxX); x++) {
			for (int z = Mth.floor(body.minZ); z <= Mth.floor(body.maxZ); z++) {
				cells.add(new BlockPos(x, feet, z));
			}
		}

		Vec3 middle = body.getBottomCenter();
		cells.sort(Comparator.comparingDouble(cell -> cell.distToCenterSqr(middle)));
		return cells;
	}

	private boolean isGoodPlace(final BlockPos cell) {
		Terrain terrain = this.bot.terrain();
		BlockPos ground = cell.below();
		if (!terrain.state(cell.getX(), cell.getY(), cell.getZ()).isAir()
			|| !terrain.isSolid(ground.getX(), ground.getY(), ground.getZ())
			// A chest, say, would open instead
			|| terrain.state(ground.getX(), ground.getY(), ground.getZ()).getMenuProvider(this.bot.player().level(), ground) != null) {
			return false;
		}

		AABB web = new AABB(cell);
		Vec3 movement = this.bot.player().getKnownMovement().scale(TICKS_TO_STOP);
		return !web.inflate(SAFE_DISTANCE).intersects(this.bot.player().getBoundingBox().expandTowards(movement.x, 0.0, movement.z))
			&& this.bot.player().level().getEntitiesOfClass(LivingEntity.class, web, other -> other != this.bot.player() && BotTeams.areAllies(this.bot.player(), other)).isEmpty();
	}

	/** Turns to a part of the ground that the target does not hide. @return false if there is none */
	private boolean aimAtGround(final BlockPos ground) {
		Vec3 eye = this.bot.player().getEyePosition();
		List<Vec3> points = new ArrayList<>(SPOTS.length * SPOTS.length);
		for (double x : SPOTS) {
			for (double z : SPOTS) {
				points.add(new Vec3(ground.getX() + x, ground.getY() + 1.0, ground.getZ() + z));
			}
		}

		points.sort(Comparator.comparingDouble(eye::distanceToSqr));
		float yaw = this.bot.player().getYRot();
		float pitch = this.bot.player().getXRot();
		for (Vec3 point : points) {
			this.bot.lookAt(point);
			if (this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(ground) && hit.getDirection() == Direction.UP) {
				return true;
			}
		}

		this.bot.controls().look(yaw, pitch);
		return false;
	}

	void describe(final BotReport report) {
		report.topic("Web trap").add(this.placed + " placed").ready("next", this.nextAt);
	}
}
