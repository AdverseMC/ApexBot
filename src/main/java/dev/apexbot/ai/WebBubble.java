package dev.apexbot.ai;

import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Covers the bot itself with cobwebs, because they catch hits like any other block. It first stands still in the middle of a block, where two cobwebs are enough.
 * If it is pushed onto an edge, it also fills the other blocks that it touches. It looks at the world to see what is still missing, so a cobweb that ends up elsewhere, or
 * is broken, is replaced.
 */
final class WebBubble {
	/** Slower than this, in blocks per tick, it does not slide on into the next block. */
	private static final double STANDING = 0.04;
	/** It places them where it is by then, if somebody keeps pushing it. */
	private static final int LONGEST_CENTERING = 8;
	/** Without any progress. */
	private static final int LONGEST_PLACING = 10;
	/** For one bubble, with those that somebody breaks. */
	private static final int MAX_WEBS = 8;
	private static final int LONGEST_STAY = 300;

	private final ApexBot bot;
	private final Footwork footwork;
	private boolean active;
	private boolean covered;
	private long startedAt;
	private long workedAt;
	private long nextAt;
	private int clicks;

	WebBubble(final ApexBot bot, final Footwork footwork) {
		this.bot = bot;
		this.footwork = footwork;
	}

	void reset() {
		this.active = false;
	}

	boolean isActive() {
		return this.active;
	}

	/** Its hands are full of cobwebs. */
	boolean isPlacing() {
		return this.active && !this.covered;
	}

	/** Has what it takes for one, now or as soon as it has landed. */
	boolean isPossible() {
		return this.bot.now() >= this.nextAt && this.bot.rule(Gamerule.WEB_BUBBLE) && this.bot.find(stack -> BotItems.COBWEB.test(stack) && stack.getCount() >= 2) >= 0;
	}

	/** @return whether it begins with one */
	boolean start() {
		if (!this.isPossible() || !this.bot.player().onGround()) {
			return false;
		}

		List<BlockPos> missing = this.missing();
		if (missing.isEmpty() || !missing.stream().allMatch(this::canFill)) {
			return false;
		}

		this.active = true;
		this.covered = false;
		this.startedAt = this.bot.now();
		this.workedAt = this.startedAt;
		this.nextAt = this.startedAt + this.bot.tuning().retreatCd;
		this.clicks = 0;
		return true;
	}

	/**
	 * Puts cobwebs where they are missing.
	 *
	 * @return true while it does that. Otherwise the bot is covered, or the bubble has burst
	 */
	boolean tick() {
		long now = this.bot.now();
		List<BlockPos> missing = this.missing();
		this.covered = missing.isEmpty();
		if (now - this.startedAt > LONGEST_STAY) {
			this.active = false;
			return false;
		} else if (this.covered) {
			this.workedAt = now;
			return false;
		}

		Vec3 middle = Vec3.atBottomCenterOf(this.bot.player().blockPosition()).subtract(this.bot.position()).multiply(1.0, 0.0, 1.0);
		boolean stands = this.bot.player().getKnownMovement().horizontalDistance() < STANDING;
		if (this.clicks == 0 && now - this.startedAt < LONGEST_CENTERING && (!stands || missing.size() > 2)) {
			if (missing.size() > 2) {
				this.footwork.sneak(middle);
			}

			this.workedAt = now;
			return true;
		}

		if (this.clicks >= MAX_WEBS || now - this.workedAt > LONGEST_PLACING || !missing.stream().allMatch(this::canFill) || !this.bot.fetch(Hotbar.COBWEB, BotItems.COBWEB)) {
			this.active = false;
			return false;
		}

		for (BlockPos cell : missing) {
			if (Webs.aimAtTop(this.bot, cell.below())) {
				this.bot.controls().selectSlot(Hotbar.COBWEB);
				this.bot.controls().useOn(cell.below(), Direction.UP);
				this.clicks++;
				this.workedAt = now;
				break;
			}
		}

		return true;
	}

	/** Holds still in there, so that it stays covered. */
	void stay(final LivingEntity target) {
		this.bot.lookAt(target.position().add(0.0, 0.9, 0.0));
	}

	/** Every block that the bot is in, and that has no cobweb yet. Its own come last, because they are in the way of the others, and lower ones before higher ones. */
	private List<BlockPos> missing() {
		AABB body = this.bot.player().getBoundingBox().deflate(0.001);
		BlockPos own = this.bot.player().blockPosition();
		int feet = Mth.floor(body.minY + 0.01);
		List<BlockPos> cells = new ArrayList<>(8);
		for (int x = Mth.floor(body.minX); x <= Mth.floor(body.maxX); x++) {
			for (int z = Mth.floor(body.minZ); z <= Mth.floor(body.maxZ); z++) {
				for (int y = feet; y <= feet + 1; y++) {
					if (!this.bot.terrain().isWeb(x, y, z) && !this.bot.terrain().isSolid(x, y, z)) {
						cells.add(new BlockPos(x, y, z));
					}
				}
			}
		}

		cells.sort(Comparator.comparing((BlockPos cell) -> cell.getX() == own.getX() && cell.getZ() == own.getZ()).thenComparingInt(BlockPos::getY));
		return cells;
	}

	private boolean canFill(final BlockPos cell) {
		Terrain terrain = this.bot.terrain();
		BlockPos below = cell.below();
		boolean isUpper = cell.getY() > Mth.floor(this.bot.position().y + 0.01);
		BlockState state = terrain.state(cell.getX(), cell.getY(), cell.getZ());
		return state.canBeReplaced() && state.getFluidState().isEmpty()
			&& (isUpper || terrain.isSolid(below.getX(), below.getY(), below.getZ()) && terrain.state(below.getX(), below.getY(), below.getZ()).getMenuProvider(this.bot.player().level(), below) == null);
	}

	void describe(final BotReport report) {
		report.topic("Web bubble").addIf(this.active, this.covered ? "inside" : "placing").ready("next", this.nextAt);
	}
}