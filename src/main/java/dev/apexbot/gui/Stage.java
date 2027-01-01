package dev.apexbot.gui;

import dev.apexbot.build.Build;
import dev.apexbot.teach.Act;
import dev.apexbot.teach.Act.Change;
import dev.apexbot.teach.Act.Spot;
import dev.apexbot.teach.Act.Victim;
import dev.apexbot.teach.Frame;
import dev.apexbot.teach.Recording;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Everything around the two people in a {@link Replay}: the ground, blocks, and what flies or stands there. A recording only knows
 * the blocks that somebody clicked on, so the rest is a flat floor, with a tile wherever they stood higher up.
 */
final class Stage {
	static final double EYES = 1.62;
	private static final double SNEAKING_EYES = 1.27;
	/** Further in one tick, sideways, is a pearl. */
	private static final double LONGEST_STEP = 2.0;
	/** Flat blocks have gaps and rounding in them. */
	private static final double ALMOST = 0.01;
	private static final double SAME_PLACE = 1.5;
	private static final int FOREVER = Integer.MAX_VALUE;
	private static final int BURST = 0xFFD2EBFF;
	private static final int EXPLOSION = 0xFFFFA050;
	private static final int LANDING = 0xFFB9B1CB;

	/** Something that happens in one moment. @param size in blocks */
	record Hit(int tick, Vec3 pos, double size, int color) {
	}

	/** Something that stands there, such as an end crystal. */
	record Prop(Entity thing, Vec3 pos, int from, int until) {
	}

	/** The blocks from this tick on. */
	private record Blocks(int from, CompletableFuture<BuildModel> model) {
	}

	private record BlockChange(int tick, BlockPos pos, BlockState state) {
	}

	/** How high the floor is. */
	final double floor;
	/** Around everybody, at any time. */
	final AABB bounds;
	final List<Flight> flights = new ArrayList<>();
	final List<Hit> hits = new ArrayList<>();
	final List<Prop> props = new ArrayList<>();
	/** Where block 0 0 0 of each model is. */
	private BlockPos corner = BlockPos.ZERO;
	private final List<Blocks> blocks = new ArrayList<>();
	/** How high somebody stood above or below the floor, for each column of blocks. */
	private final Map<BlockPos, TreeSet<Double>> steps = new HashMap<>();
	private final List<Frame> frames;
	private final ClientLevel level;

	// ---- Only while it is made ----

	private final Map<BlockPos, BlockState> firstBlocks = new LinkedHashMap<>();
	private final Map<BlockPos, BlockState> lastBlocks = new HashMap<>();
	private final List<BlockChange> changes = new ArrayList<>();
	private int lastPearl = -1;

	Stage(final Recording recording, final ClientLevel level, final Biome biome) {
		this.frames = recording.frames();
		this.level = level;
		this.floor = this.findGround();
		for (Act act : recording.acts()) {
			this.add(act);
		}

		this.makeBlocks(biome);
		this.bounds = this.findBounds();
	}

	// ---- Ground ----

	/** Where they stand most of the time. */
	private double findGround() {
		Map<Double, Integer> heights = new TreeMap<>();
		for (int i = 0; i < this.frames.size(); i++) {
			Frame frame = this.frames.get(i);
			if (frame.onGround()) {
				this.stand(frame.pos(), heights);
			}

			// Nothing says whether the opponent was on the ground, but in the air nobody stays at the same height
			Vec3 foe = frame.foe();
			if (foe != null && i > 0 && this.frames.get(i - 1).foe() instanceof Vec3 before && Math.abs(before.y - foe.y) < 1.0E-4) {
				this.stand(foe, heights);
			}
		}

		return heights.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElseGet(() -> this.frames.stream().mapToDouble(frame -> frame.pos().y).min().orElse(0.0));
	}

	private void stand(final Vec3 pos, final Map<Double, Integer> heights) {
		double height = Math.round(pos.y * 1000.0) / 1000.0;
		heights.merge(height, 1, Integer::sum);
		this.steps.computeIfAbsent(column(pos.x, pos.z), key -> new TreeSet<>()).add(height);
	}

	private static BlockPos column(final double x, final double z) {
		return new BlockPos(Mth.floor(x), 0, Mth.floor(z));
	}

	/** Where there is something to stand on in this column, above or below the floor. Without what is on a block. */
	List<Double> steps(final BlockPos column) {
		TreeSet<Double> heights = this.steps.get(column);
		return heights == null ? List.of() : heights.stream().filter(height -> Math.abs(height - this.floor) > ALMOST && !this.lastBlocks.containsKey(column.atY(Mth.ceil(height) - 1))).toList();
	}

	List<Frame> frames() {
		return this.frames;
	}

	/** For a shadow. */
	double groundBelow(final Vec3 pos) {
		TreeSet<Double> heights = this.steps.get(column(pos.x, pos.z));
		Double height = heights == null ? null : heights.floor(pos.y + ALMOST);
		return height == null || height < this.floor && pos.y > this.floor - ALMOST ? this.floor : height;
	}

	private AABB findBounds() {
		AABB box = AABB.ofSize(this.frames.getFirst().pos(), 0.0, 0.0, 0.0);
		for (Frame frame : this.frames) {
			box = box.minmax(new AABB(frame.pos(), frame.pos().add(0.0, 1.9, 0.0)));
			if (frame.foe() != null) {
				box = box.minmax(new AABB(frame.foe(), frame.foe().add(0.0, 1.9, 0.0)));
			}
		}

		return box;
	}

	// ---- What they did ----

	private Frame frame(final int tick) {
		return this.frames.get(Math.clamp(tick, 0, this.frames.size() - 1));
	}

	private void add(final Act act) {
		if (act.spot() instanceof Spot spot) {
			this.notice(spot.block(), spot.state(), act.tick());
		}

		if (act.change() instanceof Change change) {
			this.notice(change.cell(), change.before(), act.tick());
			this.notice(change.cell(), change.after(), act.tick() + (act.kind() == Act.Kind.DIG ? act.ticks() : 0));
		}

		if (act.victim() instanceof Victim victim) {
			this.touch(victim, act.tick(), act.kind() == Act.Kind.ATTACK);
		} else if (act.kind() == Act.Kind.USE && Flight.isThrown(act.item(), act.ticks())) {
			this.launch(act);
		} else if ((act.kind() == Act.Kind.CLICK || act.kind() == Act.Kind.USE) && act.spot() != null && act.change() == null) {
			this.put(act, act.spot());
		}
	}

	private void touch(final Victim victim, final int tick, final boolean isHit) {
		if (isHit) {
			this.hits.add(new Hit(tick, victim.at().add(0.0, victim.foe() ? 1.1 : 0.6, 0.0), 0.7, Style.GOLD));
		}

		if (victim.foe()) {
			return;
		}

		Prop known = this.props.stream().filter(prop -> prop.until == FOREVER && id(prop.thing).equals(victim.type()) && prop.pos.closerThan(victim.at(), SAME_PLACE)).findFirst().orElse(null);
		Entity thing = known != null ? known.thing : this.make(Identifier.tryParse(victim.type()));
		if (thing == null) {
			return;
		}

		// Crystals, minecarts and boats break at once
		boolean isGone = isHit && !(thing instanceof LivingEntity);
		this.props.remove(known);
		this.props.add(new Prop(thing, victim.at(), known == null ? 0 : known.from, isGone ? tick : FOREVER));
		if (isGone && thing instanceof EndCrystal) {
			this.hits.add(new Hit(tick, victim.at().add(0.0, 1.0, 0.0), 3.0, EXPLOSION));
		}
	}

	private static String id(final Entity thing) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(thing.getType()).toString();
	}

	private @Nullable Entity make(final @Nullable Identifier type) {
		EntityType<?> found = type == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElse(null);
		Entity thing = found == null ? null : found.create(this.level, EntitySpawnReason.LOAD);
		if (thing != null) {
			thing.setId(Actor.NO_ID);
		}

		if (thing instanceof EndCrystal crystal) {
			// Only those of the dragon have one
			crystal.setShowBottom(false);
		}

		return thing;
	}

	/** Items such as end crystals, minecarts and boats are called the same as what they become. */
	private void put(final Act act, final Spot spot) {
		Entity thing = this.make(BuiltInRegistries.ITEM.getKey(act.item().getItem()));
		if (thing == null) {
			return;
		}

		Vec3 pos = act.item().is(Items.END_CRYSTAL) ? Vec3.atBottomCenterOf(spot.block().above()) : spot.state().getBlock() instanceof BaseRailBlock ? Vec3.atBottomCenterOf(spot.block()) : spot.point();
		// The one before has to be gone
		this.props.replaceAll(prop -> prop.until == FOREVER && prop.pos.closerThan(pos, ALMOST) ? new Prop(prop.thing, prop.pos, prop.from, act.tick()) : prop);
		this.props.add(new Prop(thing, pos, act.tick(), FOREVER));
	}

	private void launch(final Act act) {
		boolean isPulled = act.ticks() > 0 && !Flight.isLoaded(act.item());
		int start = act.tick() + (isPulled ? act.ticks() : 0);
		if (start >= this.frames.size() || Replay.isRiptide(act.item())) {
			return;
		}

		Frame now = this.frame(start);
		Vec3 before = this.frame(start - 1).pos();
		Vec3 step = now.pos().subtract(before);
		Vec3 eyes = before.add(0.0, now.keys().shift() ? SNEAKING_EYES : EYES, 0.0);
		boolean isPearl = act.item().is(Items.ENDER_PEARL);
		int arrival = isPearl ? this.nextPearl(start) : -1;
		Flight.Obstacle obstacle = arrival < 0 ? this::isInTheWay : (from, to, tick) -> tick >= arrival;
		Flight flight = Flight.of(
			this.level, act.item(), act.ticks(), start, eyes, isPulled ? now.yaw() : act.yaw(), isPulled ? now.pitch() : act.pitch(), isStep(step) ? step : Vec3.ZERO, obstacle
		);
		if (flight == null) {
			return;
		}

		Flight shown = arrival < 0 ? flight : flight.landingAt(this.frame(arrival).pos());
		this.flights.add(shown);
		if (shown.way().size() <= Flight.LONGEST) {
			Vec3 end = shown.way().getLast();
			boolean isBurst = act.item().is(Items.WIND_CHARGE);
			this.hits.add(new Hit(shown.end(), new Vec3(end.x, Math.max(end.y, this.floor + 0.1), end.z), isBurst ? 1.6 : 0.5, isBurst ? BURST : LANDING));
		}
	}

	private static boolean isStep(final Vec3 step) {
		return step.horizontalDistance() <= LONGEST_STEP;
	}

	/** When the pearl thrown at that time arrives, or -1 if it does not. The ground was seldom as flat as here, so that is better than working it out. */
	private int nextPearl(final int start) {
		for (int i = Math.max(start, this.lastPearl) + 1; i < Math.min(this.frames.size(), start + Flight.LONGEST); i++) {
			if (!this.frames.get(i).gliding() && !isStep(this.frames.get(i).pos().subtract(this.frames.get(i - 1).pos()))) {
				this.lastPearl = i;
				return i;
			}
		}

		return -1;
	}

	private boolean isInTheWay(final Vec3 from, final Vec3 to, final int tick) {
		Vec3 foe = this.frame(tick).foe();
		if (to.y <= this.floor || foe != null && new AABB(foe.x - 0.6, foe.y - 0.3, foe.z - 0.6, foe.x + 0.6, foe.y + 2.1, foe.z + 0.6).clip(from, to).isPresent()) {
			return true;
		}

		for (int i = 1; i <= 4; i++) {
			BlockPos pos = BlockPos.containing(from.lerp(to, i / 4.0));
			BlockState block = this.lastBlocks.get(pos);
			if (block != null && !block.getCollisionShape(EmptyBlockGetter.INSTANCE, pos).isEmpty()) {
				return true;
			}
		}

		return false;
	}

	// ---- Blocks ----

	/** Somebody saw this block at that time. Those in the floor are left out. */
	private void notice(final BlockPos pos, final BlockState state, final int tick) {
		if (pos.getY() + 1 <= this.floor + ALMOST) {
			return;
		}

		BlockState known = this.lastBlocks.put(pos, state);
		if (known == null) {
			this.firstBlocks.put(pos, state);
		} else if (known != state) {
			this.changes.add(new BlockChange(tick, pos, state));
		}
	}

	private void makeBlocks(final Biome biome) {
		if (this.firstBlocks.isEmpty()) {
			return;
		}

		BlockPos low = this.firstBlocks.keySet().stream().reduce(BlockPos::min).orElseThrow();
		BlockPos high = this.firstBlocks.keySet().stream().reduce(BlockPos::max).orElseThrow();
		this.corner = low;
		Map<BlockPos, BlockState> now = new LinkedHashMap<>(this.firstBlocks);
		Set<Integer> times = new TreeSet<>(Set.of(0));
		this.changes.forEach(change -> times.add(change.tick));
		for (int time : times) {
			this.changes.stream().filter(change -> change.tick == time).forEach(change -> now.put(change.pos, change.state));
			Map<BlockPos, BlockState> visible = new LinkedHashMap<>();
			now.forEach((pos, state) -> {
				if (!state.isAir()) {
					visible.put(pos.subtract(low), state);
				}
			});
			Build build = new Build(new Vec3i(high.getX() - low.getX() + 1, high.getY() - low.getY() + 1, high.getZ() - low.getZ() + 1), visible).complete();
			this.blocks.add(new Blocks(time, BuildModel.make(build, build.size().getY(), biome)));
		}
	}

	BlockPos corner() {
		return this.corner;
	}

	/** Null if there are none, or as long as they are not ready. */
	@Nullable BuildModel blocksAt(final double time) {
		BuildModel result = null;
		for (Blocks now : this.blocks) {
			if (now.from <= time && now.model.isDone() && !now.model.isCompletedExceptionally()) {
				result = now.model.join();
			}
		}

		return result;
	}
}
