package dev.apexbot.ai;

import dev.apexbot.teach.Act;
import dev.apexbot.teach.Frame;
import dev.apexbot.teach.Recording;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A recorded move, seen from the opponent: not where somebody stood, but how far away, and not where they looked, but how far beside the opponent.
 * That is what lets {@link MoveRun} do it with somebody else in another place.
 */
final class MovePlan {
	/** Looking this close to the opponent means aiming at them. */
	private static final float AIMED = 25.0F;
	/** Closer than this, the direction to the opponent changes too fast to mean anything. */
	static final double TOO_CLOSE = 0.8;
	/** Up to this far from the opponent, a block was put there because of them. */
	private static final double AROUND_FOE = 3.5;
	/** From the shot to the minecart. More, and the arrow has long landed. */
	private static final int CART_TICKS = 30;
	/** What a move is about, if it has any of them. */
	private static final Set<Kind> MAIN_KINDS = Set.of(Kind.HIT, Kind.STAB, Kind.CHARGE, Kind.CART);
	/** Within this many degrees, they look towards the opponent rather than away. */
	private static final float TURNED = 60.0F;
	/** A wind charge that throws them up comes no earlier than this before the jump. */
	private static final int TAKE_OFF_TICKS = 10;
	private static final double MAX_FLIGHT_START = 30.0;
	/** A trident that is let go sooner does nothing. */
	static final int TRIDENT_TICKS = 10;
	/** So long after that, they hit whomever they touch. */
	private static final int SPIN_TICKS = 20;
	private static final int AFTER_SPIN_TICKS = 4;
	/** Throws that follow each other this closely are one trick, such as a pearl and the wind charge that catches it. Only the right gap makes them meet. */
	static final int TRICK_TICKS = 10;
	/** A leap in the recording that is this much longer than the one before is a teleport, in blocks. */
	private static final double TELEPORT = 1.5;
	/** No pearl flies for longer. */
	private static final int LONGEST_FLIGHT = 200;
	/** So much further away than in the recording is fine. The bot comes closer before the first step. */
	private static final double APPROACH = 3.0;

	/**
	 * One tick.
	 *
	 * @param yaw to the right of the opponent, in degrees
	 * @param pitch from the middle of the opponent if {@code aimed}, otherwise from the horizon
	 * @param view where they looked, as yaw and pitch
	 * @param offset where they were, measured from the opponent
	 * @param motion how they moved in that tick, as forward, up and left. Whatever they throw next gets it too
	 */
	record Beat(Input keys, float yaw, float pitch, boolean aimed, double distance, boolean onGround, boolean gliding, Vec2 view, Vec3 offset, Vec3 motion) {
	}

	/**
	 * They took another weapon in hand in the very tick of a hit. The game then still counts the damage and the charge of the first one, but the enchantments and
	 * everything else of the second one. Players call that an attribute swap.
	 *
	 * @param from what they held until then
	 * @param since when they took that in hand
	 */
	record Swap(ItemStack from, int since) {
	}

	/**
	 * A pearl took them somewhere else.
	 *
	 * @param beat the first one in the new place
	 * @param step the throw
	 * @param rise how much higher that was than where they threw it
	 */
	record Teleport(int beat, int step, double rise) {
	}

	enum Kind {
		/** Hits the opponent. */
		HIT,
		/** Clicks the left button without hitting anyone, for the lunge of a spear. */
		STAB,
		/** Hits something else, such as a crystal. */
		HIT_OTHER,
		/** Uses an item in the direction it was aimed. */
		USE,
		/** Puts on an elytra or a piece of armor. */
		WEAR,
		/** Holds a spear in front of them while flying past the opponent. */
		CHARGE,
		/** Shoots a burning arrow, and puts a TNT minecart in front of it while it is in the air. */
		CART,
		/** Puts a block or a liquid somewhere. */
		PLACE,
		/** Clicks on a kind of block. */
		CLICK,
		/** Clicks on an entity. */
		CLICK_ENTITY,
		DIG
	}

	/**
	 * @param offset of the block or entity, as forward, up and left, see {@link #offset}
	 * @param aroundFoe whether that is measured from the opponent, rather than from the bot
	 * @param underFoe it went into the very block that the opponent stood in
	 * @param falling for a critical hit or a smash
	 * @param fall how deep they had fallen by then
	 * @param holdFrom when they took the item in hand
	 * @param aim where they looked when they clicked
	 * @param until the beat to go on with afterwards. For {@link Kind#CHARGE}, that is when they were closest to the opponent
	 * @param swap set if the item came into the hand in the very tick of the hit
	 */
	record Step(int tick, Kind kind, Act act, Vec3 offset, boolean aroundFoe, boolean underFoe, boolean falling, double fall, int holdFrom, Beat aim, int until, @Nullable Swap swap) {
		ItemStack item() {
			return this.act.item();
		}

		InteractionHand hand() {
			return this.act.hand();
		}

		/** The kind of block to click on or to put down. */
		Block block() {
			return this.kind == Kind.PLACE ? this.act.change().after().getBlock() : this.act.spot().state().getBlock();
		}

		/** A trident with Riptide, which throws them through the air. */
		boolean launches() {
			return this.kind == Kind.USE && BotItems.RIPTIDE.test(this.item());
		}

		/** A trident with Channeling that is thrown, and not just used to hit. */
		boolean callsLightning() {
			return this.kind == Kind.USE && this.item().is(Items.TRIDENT) && !this.launches() && this.item().getEnchantments().keySet().stream().anyMatch(enchantment -> enchantment.is(Enchantments.CHANNELING));
		}

		/** A burning arrow. Without the fire, it would not even set off a TNT minecart. */
		boolean shootsFire() {
			return this.kind == Kind.CART || this.kind == Kind.USE && BotItems.FLAME_BOW.test(this.item());
		}

		boolean pours() {
			return this.kind == Kind.PLACE && BotItems.WATER.test(this.item());
		}

		/** Something that flies off at once, so its way depends on how the bot moves right then. */
		boolean isThrow() {
			return this.kind == Kind.USE && this.act.ticks() <= 1;
		}

		/** Makes no sense from the ground. */
		boolean isOnlyInAir() {
			return this.falling || this.launches() && !this.aim.onGround();
		}

		/** The hit that comes right after this one, while they are still falling as deep. */
		private Step before(final Step next) {
			return new Step(this.tick, next.kind, next.act, next.offset, next.aroundFoe, next.underFoe, this.falling, this.fall, this.holdFrom, next.aim, next.until, null);
		}

		private Step heldFrom(final int beat) {
			return new Step(this.tick, this.kind, this.act, this.offset, this.aroundFoe, this.underFoe, this.falling, this.fall, beat, this.aim, this.until, null);
		}

		/** Works only close to the opponent. */
		boolean isAtFoe() {
			return this.kind == Kind.HIT || this.aroundFoe && this.kind != Kind.CART;
		}

		private Step as(final Kind other, final Step last, final int goOn) {
			return new Step(this.tick, other, last.act, last.offset, last.aroundFoe, last.underFoe, this.falling, this.fall, this.holdFrom, this.aim, goOn, null);
		}
	}

	/**
	 * Something it takes.
	 *
	 * @param count how many of them are used up in one go, or 1 for a tool
	 */
	record Need(ItemStack item, int count, boolean isUsedUp) {
	}

	final String name;
	final List<Beat> beats = new ArrayList<>();
	final List<Step> steps = new ArrayList<>();
	final List<Teleport> teleports = new ArrayList<>();
	/** Everything it takes, one of each. */
	final List<ItemStack> items = new ArrayList<>();
	/** The same, and how many of each. */
	final List<Need> needs = new ArrayList<>();
	/** With a bow or a crossbow, so it takes arrows. */
	final boolean shoots;
	final boolean usesBow;
	/** How far up it goes. */
	final double rise;
	/** The longest time between two moments on the ground. */
	final int ticksInAir;
	/** The bot can join in at any beat before this one: until then, they only came closer. */
	final int firstStep;
	/** The furthest they were from the opponent. */
	final double furthest;
	/** It is done with an elytra, by {@link Flight}. */
	final boolean flies;

	private MovePlan(final String name, final Recording recording) {
		this.name = name;
		List<Frame> frames = recording.frames();
		Vec3 foe = frames.stream().map(Frame::foe).filter(pos -> pos != null).findFirst().orElse(Vec3.ZERO);
		double[] top = new double[frames.size()];
		Vec3[] foes = new Vec3[frames.size()];
		float reference = frames.getFirst().yaw();
		float[] references = new float[frames.size()];
		boolean[] gliding = gliding(recording);
		double highest = 0.0;
		for (int i = 0; i < frames.size(); i++) {
			Frame frame = frames.get(i);
			foe = frame.foe() == null ? foe : frame.foe();
			foes[i] = foe;
			Vec3 way = foe.subtract(frame.pos());
			reference = way.horizontalDistance() < TOO_CLOSE ? reference : yawTo(way);
			references[i] = reference;
			this.beats.add(beat(frame, frame.yaw(), frame.pitch(), foe, reference, gliding[i], motion(frames, i)));
			top[i] = frame.onGround() || i == 0 ? frame.pos().y : Math.max(top[i - 1], frame.pos().y);
			highest = Math.max(highest, frame.pos().y - frames.getFirst().pos().y);
		}

		this.rise = highest;
		int longest = 0;
		int inAir = 0;
		for (Beat beat : this.beats) {
			inAir = beat.onGround() ? 0 : inAir + 1;
			longest = Math.max(longest, inAir);
		}

		this.ticksInAir = longest;
		int holdFrom = 0;
		ItemStack held = null;
		Swap before = null;
		for (Act act : recording.acts()) {
			if (act.kind() == Act.Kind.HOLD) {
				// Of several items in the same tick, only the one from before counts
				before = held != null && act.tick() > holdFrom ? new Swap(held, holdFrom) : before;
				held = act.item();
				holdFrom = act.tick();
			} else if (!isIdle(act)) {
				// Clicks come before moving, so this is where they were
				int at = Math.clamp(act.tick() - 1L, 0, frames.size() - 1);
				Step step = step(act, frames.get(at), at > 0 ? frames.get(at - 1) : frames.get(at), foes[at], references[at], top[at], holdFrom, beat(frames.get(at), act.yaw(), act.pitch(), foes[at], references[at], gliding[at], motion(frames, at)), act.kind() == Act.Kind.ATTACK && act.tick() == holdFrom ? before : null);
				if (step != null) {
					this.steps.add(step);
				}
			}
		}

		for (Step step : this.steps) {
			if (!step.item().isEmpty() && step.kind() != Kind.DIG && this.items.stream().noneMatch(known -> ItemStack.isSameItemSameComponents(known, step.item()))) {
				this.items.add(step.item());
			}

			// Without the first weapon, the swap would be worth nothing. Anything else they happened to hold does not matter
			if (step.swap() != null && step.swap().from().has(DataComponents.WEAPON) && this.items.stream().noneMatch(known -> ItemStack.isSameItem(known, step.swap().from()))) {
				this.items.add(step.swap().from());
			}
		}

		this.items.forEach(item -> {
			int count = this.countUsed(item);
			this.needs.add(new Need(item, Math.max(count, 1), count > 0));
		});
		this.usesBow = this.items.stream().anyMatch(BotItems.BOW);
		this.shoots = this.usesBow || this.items.stream().anyMatch(BotItems.CROSSBOW);
		this.mergeSpins();
		this.mergeCarts();
		this.findTeleports(frames);
		this.steps.replaceAll(step -> step.kind() == Kind.CHARGE ? step.as(Kind.CHARGE, step, this.closest(step)) : step);
		this.flies = this.steps.stream().anyMatch(step -> step.kind() == Kind.CHARGE) || this.beats.stream().anyMatch(Beat::gliding);
		this.furthest = this.beats.stream().mapToDouble(Beat::distance).max().orElse(0.0);
		this.firstStep = this.steps.isEmpty() ? 0 : Math.min(this.steps.getFirst().tick(), this.beats.size() - 1);
	}

	/** How many of an item are gone afterwards. Rather too few than too many, because a bot without enough does not even begin. */
	private int countUsed(final ItemStack item) {
		int count = 0;
		int last = Integer.MIN_VALUE / 2;
		UseCooldown cooldown = item.get(DataComponents.USE_COOLDOWN);
		for (Step step : this.steps) {
			// Clicks during the cooldown did nothing
			if (ItemStack.isSameItemSameComponents(item, step.item()) && isUsedUp(step) && (cooldown == null || step.tick() - last >= cooldown.ticks())) {
				last = step.tick();
				count++;
			}
		}

		return count;
	}

	private static boolean isUsedUp(final Step step) {
		ItemStack item = step.item();
		if (item.isDamageableItem() || item.getItem() instanceof BucketItem) {
			return false;
		}

		return switch (step.kind()) {
			case PLACE -> true;
			case CLICK -> BotItems.CRYSTAL.test(item) || BotItems.CART.test(item) || BotItems.GLOWSTONE.test(item);
			case USE -> {
				Consumable eaten = item.get(DataComponents.CONSUMABLE);
				boolean isGone = item.getMaxStackSize() > 1 || item.has(DataComponents.POTION_CONTENTS);
				yield isGone && !(item.getItem() instanceof BlockItem) && (eaten == null || step.act().ticks() >= eaten.consumeTicks());
			}
			default -> false;
		};
	}

	/** @throws IllegalArgumentException saying why it is no use in a fight */
	static MovePlan of(final String name, final Recording recording) {
		if (recording.frames().stream().noneMatch(frame -> frame.foe() != null)) {
			throw new IllegalArgumentException("it was not recorded with an opponent");
		}

		MovePlan plan = new MovePlan(name, recording);
		if (plan.steps.isEmpty()) {
			throw new IllegalArgumentException("nothing was hit, used or placed in it");
		}

		return plan;
	}

	/** Clicks that did nothing: a totem has no use, or a trident was let go too soon. */
	private static boolean isIdle(final Act act) {
		return act.kind() == Act.Kind.USE && (act.item().is(Items.TRIDENT) && act.ticks() < TRIDENT_TICKS || BotItems.TOTEM.test(act.item()));
	}

	/** How they moved during a tick, on the map. */
	private static Vec3 motion(final List<Frame> frames, final int tick) {
		return tick == 0 ? Vec3.ZERO : frames.get(tick).pos().subtract(frames.get(tick - 1).pos());
	}

	/** After a throw, a single leap out of nowhere. Whoever is launched instead keeps most of the speed in the next tick. */
	private void findTeleports(final List<Frame> frames) {
		for (int i = 0; i < this.steps.size(); i++) {
			Step pearl = this.steps.get(i);
			if (pearl.kind() != Kind.USE || !BotItems.PEARL.test(pearl.item())) {
				continue;
			}

			int from = Math.max(pearl.tick(), this.teleports.isEmpty() ? 0 : this.teleports.getLast().beat()) + 1;
			for (int tick = from; tick < frames.size() && tick <= pearl.tick() + LONGEST_FLIGHT; tick++) {
				Vec3 leap = motion(frames, tick);
				boolean goesOn = tick + 1 < frames.size() && motion(frames, tick + 1).length() > leap.length() / 2.0;
				if (leap.distanceTo(motion(frames, tick - 1)) > TELEPORT && !goesOn) {
					int thrown = Math.clamp(pearl.tick() - 1L, 0, frames.size() - 1);
					this.teleports.add(new Teleport(tick, i, frames.get(tick).pos().y - frames.get(thrown).pos().y));
					break;
				}
			}
		}
	}

	/** When they were gliding. Older recordings do not say, but it begins with a jump in the air. */
	private static boolean[] gliding(final Recording recording) {
		List<Frame> frames = recording.frames();
		boolean[] result = new boolean[frames.size()];
		boolean known = frames.stream().anyMatch(Frame::gliding);
		List<Act> changes = recording.acts().stream().filter(act -> act.kind() == Act.Kind.USE && isWorn(act.item())).toList();
		// Without a change, the fireworks tell
		boolean wings = changes.isEmpty()
			? recording.acts().stream().anyMatch(act -> act.kind() == Act.Kind.USE && BotItems.ROCKET.test(act.item()))
			: !BotItems.GLIDER.test(changes.getFirst().item());
		int change = 0;
		for (int i = 0; i < result.length; i++) {
			Frame frame = frames.get(i);
			for (; change < changes.size() && changes.get(change).tick() <= i; change++) {
				wings = BotItems.GLIDER.test(changes.get(change).item());
			}

			boolean landed = i > 0 && frame.onGround() && frames.get(i - 1).onGround();
			boolean starts = i > 0 && frame.keys().jump() && !frames.get(i - 1).keys().jump() && !frames.get(i - 1).onGround();
			result[i] = known ? frame.gliding() : wings && !landed && (starts || i > 0 && result[i - 1]);
		}

		return result;
	}

	private static boolean isWorn(final ItemStack item) {
		return item.has(DataComponents.EQUIPPABLE) && item.get(DataComponents.EQUIPPABLE).slot().isArmor();
	}

	/** An arrow, a rail and a minecart only work if they come at exactly the right moments, so they become one step. */
	private void mergeCarts() {
		for (int i = 0; i < this.steps.size(); i++) {
			Step shot = this.steps.get(i);
			if (shot.kind() != Kind.USE || !BotItems.FLAME_BOW.test(shot.item())) {
				continue;
			}

			for (int j = i + 1; j < this.steps.size() && this.steps.get(j).tick() - shot.tick() <= CART_TICKS; j++) {
				Step cart = this.steps.get(j);
				if (cart.kind() == Kind.CLICK && BotItems.CART.test(cart.item())) {
					this.steps.set(i, shot.as(Kind.CART, cart, cart.tick()));
					this.steps.remove(j);
					this.steps.subList(i + 1, j).removeIf(step -> step.kind() == Kind.PLACE && step.block() instanceof BaseRailBlock);
					break;
				}
			}
		}
	}

	/**
	 * Whoever flies into somebody with Riptide hits them without a click. So only what comes right after that counts, such as a smash with a mace. It is due
	 * in the same moment, because the bot is on the ground a tick later.
	 */
	private void mergeSpins() {
		Step launch = null;
		for (int i = 0; i < this.steps.size(); i++) {
			Step step = this.steps.get(i);
			if (step.launches()) {
				launch = step;
			} else if (launch != null && step.kind() == Kind.HIT && BotItems.RIPTIDE.test(step.item()) && step.tick() <= launch.tick() + launch.act().ticks() + SPIN_TICKS) {
				Step next = i + 1 < this.steps.size() ? this.steps.get(i + 1) : null;
				if (next != null && next.kind() == Kind.HIT && next.tick() - step.tick() <= AFTER_SPIN_TICKS) {
					this.steps.set(i + 1, step.before(next).heldFrom(launch.tick() + launch.act().ticks() + 1));
				}

				this.steps.remove(i--);
			}
		}
	}

	private int closest(final Step charge) {
		int best = Math.min(charge.tick(), this.beats.size() - 1);
		for (int i = best; i < this.beats.size() && i <= charge.tick() + charge.act().ticks() + 3; i++) {
			best = this.beats.get(i).offset().lengthSqr() < this.beats.get(best).offset().lengthSqr() ? i : best;
		}

		return best;
	}

	private static Beat beat(final Frame frame, final float yaw, final float pitch, final Vec3 foe, final float reference, final boolean gliding, final Vec3 motion) {
		float beside = Mth.wrapDegrees(yaw - reference);
		float direct = pitchTo(frame.pos(), foe);
		boolean aimed = Math.abs(beside) < AIMED && Math.abs(pitch - direct) < AIMED;
		return new Beat(frame.keys(), beside, aimed ? pitch - direct : pitch, aimed, foe.subtract(frame.pos()).horizontalDistance(), frame.onGround(), gliding, new Vec2(yaw, pitch), frame.pos().subtract(foe), offset(motion, reference));
	}

	private static @Nullable Step step(final Act act, final Frame frame, final Frame before, final Vec3 foe, final float reference, final double top, final int holdFrom, final Beat aim, final @Nullable Swap swap) {
		Kind kind = switch (act.kind()) {
			case ATTACK -> act.victim() == null ? Kind.STAB : act.victim().foe() ? Kind.HIT : Kind.HIT_OTHER;
			case DIG -> Kind.DIG;
			case CLICK -> act.victim() != null ? Kind.CLICK_ENTITY : isPlaced(act) ? Kind.PLACE : Kind.CLICK;
			case USE -> isPlaced(act) ? Kind.PLACE : isWorn(act.item()) ? Kind.WEAR : act.ticks() > 1 && act.item().has(DataComponents.KINETIC_WEAPON) ? Kind.CHARGE : Kind.USE;
			case HOLD -> null;
		};
		if (kind == null || kind == Kind.CLICK_ENTITY && act.victim().foe()) {
			return null;
		}

		Vec3 place = switch (kind) {
			case HIT_OTHER, CLICK_ENTITY -> act.victim().at();
			case PLACE -> Vec3.atCenterOf(act.change().cell());
			case CLICK, DIG -> Vec3.atCenterOf(act.spot().block());
			default -> frame.pos();
		};
		boolean hasPlace = kind == Kind.PLACE || kind == Kind.CLICK || kind == Kind.DIG || kind == Kind.HIT_OTHER || kind == Kind.CLICK_ENTITY;
		boolean aroundFoe = hasPlace && place.distanceTo(foe) < AROUND_FOE && place.distanceTo(foe) <= place.distanceTo(frame.pos()) + 1.0;
		boolean underFoe = kind == Kind.PLACE && act.change().cell().equals(BlockPos.containing(foe));
		boolean falling = !frame.onGround() && frame.pos().y < before.pos().y;
		return new Step(act.tick(), kind, act, offset(place.subtract(aroundFoe ? foe : frame.pos()), reference), aroundFoe, underFoe, falling, top - frame.pos().y, holdFrom, aim, act.tick(), swap);
	}

	/** Whether what is there now came from the item. An anchor that blows up leaves fire, but nobody put that there. */
	private static boolean isPlaced(final Act act) {
		if (act.change() == null || !act.change().isOtherBlock()) {
			return false;
		}

		BlockState after = act.change().after();
		return act.item().getItem() instanceof BlockItem && after.getBlock().asItem() == act.item().getItem()
			|| act.item().getItem() instanceof BucketItem && !after.isAir()
			|| after.is(BlockTags.FIRE) && (BotItems.FLINT_AND_STEEL.test(act.item()) || act.item().is(Items.FIRE_CHARGE));
	}

	// ---- Directions ----

	static float yawTo(final Vec3 way) {
		return (float)(Mth.atan2(way.z, way.x) * 180.0 / Math.PI) - 90.0F;
	}

	/** From somebody's eyes to the middle of somebody else's body. Down is positive. */
	static float pitchTo(final Vec3 from, final Vec3 foe) {
		Vec3 way = foe.add(0.0, 0.9, 0.0).subtract(from.add(0.0, 1.62, 0.0));
		return (float)(-Mth.atan2(way.y, way.horizontalDistance()) * 180.0 / Math.PI);
	}

	/** Turns a distance on the map into forward, up and left, as seen by somebody who looks at the opponent. */
	private static Vec3 offset(final Vec3 way, final float yaw) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
		return new Vec3(way.dot(forward), way.y, way.dot(Footwork.leftOf(forward)));
	}

	/** And back. */
	static Vec3 way(final Vec3 offset, final float yaw) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
		return forward.scale(offset.x).add(0.0, offset.y, 0.0).add(Footwork.leftOf(forward).scale(offset.z));
	}

	// ---- Joining in ----

	/**
	 * The beat to begin with at that distance, or -1 if the move does not fit. Whoever recorded it may have started further away. The bot leaves
	 * out that part of the approach.
	 */
	int entry(final double distance) {
		if (this.flies) {
			// They fly away first, so it hardly matters where they begin
			return distance > MAX_FLIGHT_START ? -1 : Math.max(0, this.firstStep - 1);
		}

		double nearest = this.beats.get(this.firstStep).distance();
		if (distance < nearest * 0.6 - 0.8) {
			return -1;
		}

		int entry = -1;
		for (int i = 0; i <= this.firstStep; i++) {
			Beat beat = this.beats.get(i);
			if (beat.onGround() && (entry < 0 || Math.abs(beat.distance() - distance) < Math.abs(this.beats.get(entry).distance() - distance) - 0.05)) {
				entry = i;
			}
		}

		return entry >= 0 && distance <= this.beats.get(entry).distance() * 1.3 + APPROACH ? entry : -1;
	}

	// ---- Finding the way back in after a mistake ----

	/** The first step after a beat. */
	int stepAfter(final int beat) {
		int step = 0;
		while (step < this.steps.size() && this.steps.get(step).tick() <= beat) {
			step++;
		}

		return step;
	}

	/** The first charge with a spear that ends after this beat, or -1. */
	int nextCharge(final int beat) {
		for (int i = 0; i < this.steps.size(); i++) {
			if (this.steps.get(i).kind() == Kind.CHARGE && this.steps.get(i).until() > beat) {
				return i;
			}
		}

		return -1;
	}

	/** When they turned around, to fly at the opponent. */
	int turnBefore(final Step charge) {
		int beat = Math.min(charge.tick(), this.beats.size() - 1);
		while (beat > 0 && Math.abs(this.beats.get(beat - 1).yaw()) < TURNED) {
			beat--;
		}

		return beat;
	}

	/** Where the flight that a step belongs to begins: on the ground, or right after the charge before. */
	int flightBefore(final int step) {
		for (int i = step - 1; i >= 0; i--) {
			if (this.steps.get(i).kind() == Kind.CHARGE) {
				return this.steps.get(i).until();
			}
		}

		return Math.max(0, this.firstStep - 1);
	}

	/** The first teleport whose pearl is thrown in this step or later, as an index. */
	int teleportAfter(final int step) {
		int index = 0;
		while (index < this.teleports.size() && this.teleports.get(index).step() < step) {
			index++;
		}

		return index;
	}

	/** The beat before a pearl was thrown. */
	int throwOf(final Teleport teleport) {
		return Math.max(0, this.steps.get(teleport.step()).tick() - 1);
	}

	/** Whether this step is part of the same trick as the throw before it, so that it must neither come early nor late. */
	boolean isLinked(final int step) {
		return step > 0 && this.steps.get(step).isThrow() && this.steps.get(step - 1).isThrow() && this.steps.get(step).tick() - this.steps.get(step - 1).tick() <= TRICK_TICKS;
	}

	/** Where they took off for something they did in the air, with whatever threw them up. */
	int takeOffBefore(final Step step) {
		for (Teleport teleport : this.teleports.reversed()) {
			int end = Math.min(step.tick(), this.beats.size());
			if (teleport.beat() < end && this.beats.subList(teleport.beat() + 1, end).stream().noneMatch(Beat::onGround)) {
				// It was a pearl that took them up
				return this.throwOf(teleport);
			}
		}

		for (int beat = Math.clamp(step.tick() - 1L, 0, this.beats.size() - 1); beat > 0; beat--) {
			if (!this.beats.get(beat).onGround()) {
				continue;
			}

			int from = beat;
			for (Step other : this.steps) {
				if (other.kind() == Kind.USE && other.tick() <= beat && other.tick() + other.act().ticks() > beat - TAKE_OFF_TICKS) {
					from = Math.min(from, other.tick() - 1);
				}
			}

			if (this.isTakeOff(from)) {
				return Math.max(0, from);
			}
		}

		return 0;
	}

	/** Whether something they did from there on threw them up. Bouncing off the opponent does not count, because the bot has missed them. */
	private boolean isTakeOff(final int beat) {
		int step = this.stepAfter(beat);
		if (step >= this.steps.size() || !this.steps.get(step).isOnlyInAir()) {
			return true;
		}

		return this.beats.subList(Math.max(0, beat), Math.min(this.beats.size(), this.steps.get(step).tick())).stream().anyMatch(other -> other.keys().jump());
	}

	/** The step before this one that put down the block it needs, or -1. */
	int placedBefore(final int step) {
		for (int i = step - 1; i >= 0 && this.steps.get(step).kind() == Kind.CLICK; i--) {
			if (this.steps.get(i).kind() == Kind.PLACE && this.steps.get(i).block() == this.steps.get(step).block()) {
				return i;
			}
		}

		return -1;
	}

	/** The step before this one that put down the block this one was placed on, or -1. */
	int baseOf(final int step) {
		Act act = this.steps.get(step).act();
		for (int i = step - 1; i >= 0 && this.steps.get(step).kind() == Kind.PLACE && act.spot() != null; i--) {
			BlockPos cell = this.steps.get(i).kind() == Kind.PLACE ? this.steps.get(i).act().change().cell() : null;
			if (act.spot().block().equals(cell) && !act.change().cell().equals(cell)) {
				return i;
			}
		}

		return -1;
	}

	/** Whether a later step makes no sense without this one. */
	boolean isNeeded(final int step) {
		for (int i = step + 1; i < this.steps.size(); i++) {
			if (this.placedBefore(i) == step || this.baseOf(i) == step || this.steps.get(step).launches() && this.steps.get(i).falling()) {
				return true;
			}
		}

		return false;
	}

	/** The item of the last hit. If there is none, the first item used. */
	ItemStack mainItem() {
		Stream<Step> hits = this.steps.stream().filter(step -> !step.item().isEmpty() && MAIN_KINDS.contains(step.kind()));
		return hits.reduce((earlier, later) -> later).or(() -> this.steps.stream().filter(step -> !step.item().isEmpty()).findFirst()).map(Step::item).orElse(ItemStack.EMPTY);
	}

	boolean hits() {
		return this.steps.stream().anyMatch(step -> step.kind() == Kind.HIT || step.kind() == Kind.HIT_OTHER || step.kind() == Kind.CHARGE || step.kind() == Kind.CART);
	}
}
