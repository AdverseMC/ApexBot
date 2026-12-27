package dev.apexbot.ai;

import dev.apexbot.ai.nav.Terrain;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fills an empty bucket. Goes back for water the bot has poured, if scooping it up right away did not work. With no other water left, it also looks for
 * any water nearby, whoever that belongs to.
 */
final class WaterPickup {
	private static final double SCOOP_DISTANCE = 3.5;
	private static final int SEARCH_TICKS = 20;
	/** How far away the bot looks for water, to the sides and up or down. */
	private static final int RADIUS = 16;
	private static final int HEIGHT = 4;
	/** Longest time on the way to one source. */
	private static final int TIME_LIMIT = 200;
	/** Without getting anywhere for so long, the bot gives up on a source and all others right beside it. */
	private static final int STUCK_TICKS = 20;
	private static final double BESIDE = 4.0;
	private static final int FORGET_TICKS = 600;

	private final ApexBot bot;
	private final Footwork footwork;
	private final boolean searches;
	private @Nullable BlockPos source;
	private int ticksLeft;
	private int ticksStuck;
	private Vec3 lastSpot = Vec3.ZERO;
	private long searchAt;
	private final List<BlockPos> unreachable = new ArrayList<>();
	private long forgetAt;

	/** @param searches whether it takes other water than its own, too */
	WaterPickup(final ApexBot bot, final Footwork footwork, final boolean searches) {
		this.bot = bot;
		this.footwork = footwork;
		this.searches = searches;
	}

	void reset() {
		this.source = null;
	}

	void start(final BlockPos source) {
		if (this.bot.find(BotItems.BUCKET) >= 0) {
			this.source = source;
			this.ticksLeft = TIME_LIMIT;
			this.ticksStuck = 0;
		}
	}

	/** @return true while on the way */
	boolean tick() {
		// Staying alive comes first. The water can wait
		if (this.bot.isBadlyHurt() || this.bot.health() <= this.bot.tuning().totemHp) {
			return false;
		}

		if (this.source != null && (!this.bot.terrain().isWaterSource(this.source) || this.bot.find(BotItems.BUCKET) < 0 || !this.source.closerToCenterThan(this.bot.position(), 2.0 * RADIUS))) {
			this.source = null;
		}

		if (this.source == null) {
			this.search();
		}

		if (this.source == null) {
			return false;
		}

		if (--this.ticksLeft < 0 || this.isStuck()) {
			this.unreachable.add(this.source);
			this.forgetAt = this.bot.now() + FORGET_TICKS;
			this.source = null;
			return false;
		}

		Vec3 centre = Vec3.atCenterOf(this.source);
		Vec3 eye = this.bot.player().getEyePosition();
		if (eye.distanceTo(centre) <= SCOOP_DISTANCE && this.bot.terrain().isClear(eye, centre, 4)) {
			this.bot.lookAt(centre);
			if (this.bot.now() % 4L == 0L && (this.bot.has(Hotbar.WATER, BotItems.BUCKET) || this.bot.fetch(Hotbar.WATER, BotItems.BUCKET))) {
				this.bot.useSlot(Hotbar.WATER);
			}
		} else {
			this.footwork.walkTo(Vec3.atBottomCenterOf(this.source), true);
		}

		return true;
	}

	private boolean isStuck() {
		if (this.bot.position().distanceToSqr(this.lastSpot) > 1.0) {
			this.lastSpot = this.bot.position();
			this.ticksStuck = 0;
		}

		return ++this.ticksStuck > STUCK_TICKS;
	}

	private void search() {
		if (!this.searches || this.bot.now() < this.searchAt || this.bot.find(BotItems.BUCKET) < 0 || this.bot.find(BotItems.WATER) >= 0) {
			return;
		}

		this.searchAt = this.bot.now() + SEARCH_TICKS;
		if (this.bot.now() >= this.forgetAt) {
			this.unreachable.clear();
		}

		BlockPos nearest = this.nearestSource();
		if (nearest != null) {
			this.start(nearest);
		}
	}

	/** Looks around in growing squares, so that this costs little if there is water close by. */
	private @Nullable BlockPos nearestSource() {
		BlockPos feet = this.bot.player().blockPosition();
		for (int distance = 0; distance <= RADIUS; distance++) {
			List<BlockPos> found = new ArrayList<>();
			for (int x = -distance; x <= distance; x++) {
				// Only the edge of the square
				int step = Mth.abs(x) == distance ? 1 : 2 * distance;
				for (int z = -distance; z <= distance; z += step) {
					for (int y = -HEIGHT; y <= HEIGHT; y++) {
						BlockPos pos = feet.offset(x, y, z);
						if (this.isWorthTrying(pos)) {
							found.add(pos);
						}
					}
				}
			}

			if (!found.isEmpty()) {
				return Webs.nearest(found, this.bot.position());
			}
		}

		return null;
	}

	private boolean isWorthTrying(final BlockPos pos) {
		Terrain terrain = this.bot.terrain();
		return terrain.isWaterSource(pos) && !terrain.isSolid(pos.getX(), pos.getY() + 1, pos.getZ()) && this.unreachable.stream().noneMatch(other -> other.closerThan(pos, BESIDE));
	}

	void describe(final BotReport report) {
		if (this.source != null) {
			report.topic("Water").add("filling its bucket at", this.source.toShortString()).add("ticks left", this.ticksLeft);
		}
	}
}