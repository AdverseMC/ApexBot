package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotControls;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Gamerules;
import dev.apexbot.config.Tuning;
import dev.apexbot.practice.PracticeSetup;
import dev.apexbot.team.BotTeams;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** One fighting bot: its settings, its targets, and what it currently senses. What it does with that is up to its {@link Brain}. */
public final class ApexBot {
	/** Finding the nearest of many targets is the one thing that grows with bots times targets, so it gets rarer with more of them. */
	private static final int TARGETS_PER_EXTRA_TICK = 40;
	private static final int CLOSEST_COUNT = 4;
	/** With more targets than this, it is quicker to look at who is nearby than to look for each of them. */
	private static final int MANY_TARGETS = 16;

	private final BotManager manager;
	private final BotBody body;
	private final boolean hasBrain;
	private final Gamerules rules;
	private String difficulty;
	private CombatMode mode;
	private Tuning tuning;
	private Brain brain;
	/** The brains of modes used so far. They keep their cooldowns while another one has its turn. */
	private final Map<CombatMode, Brain> brains = new EnumMap<>(CombatMode.class);
	private final Director director;

	/** Shared with other bots, see {@link TargetLists}. If the bot itself is in there, it does not mean anything. */
	private Set<UUID> targets = Set.of();
	private boolean fighting;
	private @Nullable LivingEntity target;
	private long targetSince;
	private final List<LivingEntity> closest = new ArrayList<>(CLOSEST_COUNT);
	private long lookAroundAt;

	private final Orders orders;
	private @Nullable Drill drill;
	private final TaughtMoves moves;
	private final Navigator navigator;
	private final Doors doors;
	private Input keys = Input.EMPTY;
	private boolean keysPressed;
	private int ledgeDrop;
	private boolean leaping;
	private boolean useHeld;
	private boolean usePressed;
	private boolean attackHeld;
	private boolean attackPressed;

	/**
	 * @param hasBrain see {@link #hasBrain}
	 * @param mode null for {@code auto}
	 */
	ApexBot(final BotManager manager, final BotBody body, final boolean hasBrain, final String difficulty, final @Nullable CombatMode mode, final Gamerules rules, final Map<String, Integer> moves) {
		this.manager = manager;
		this.body = body;
		this.hasBrain = hasBrain;
		this.rules = rules;
		this.difficulty = difficulty;
		this.navigator = new Navigator(manager.pathFinder());
		this.doors = new Doors(this);
		this.director = new Director(this, mode);
		this.mode = this.director.best();
		this.tuning = manager.profiles().get(this.mode.id(), difficulty);
		this.brain = this.brain(this.mode);
		this.orders = new Orders(this);
		this.moves = new TaughtMoves(this, manager.moveBook(), moves);
		body.setItemsVanishOnDeath(true);
	}

	// ---- Settings ----

	public BotBody body() {
		return this.body;
	}

	public String name() {
		return this.body.name();
	}

	public String label() {
		return this.body.label();
	}

	/**
	 * Without one, the bot is a plain fake player: it only carries out its {@link Orders}. It never fights, eats or sorts its items,
	 * and difficulty, combat mode, gamerules and taught moves mean nothing to it.
	 */
	public boolean hasBrain() {
		return this.hasBrain;
	}

	public String difficulty() {
		return this.difficulty;
	}

	/** The one it fights in right now. */
	public CombatMode mode() {
		return this.mode;
	}

	/** The same for people, for example "auto (mace)". */
	public String modeLabel() {
		return this.director.label();
	}

	/** Whether it chooses its mode by its items. */
	public boolean isAuto() {
		return !this.director.isLocked();
	}

	/** Several modes take turns in a fight. */
	boolean isMixing() {
		return this.director.isMixing();
	}

	public Gamerules rules() {
		return this.rules;
	}

	void setDifficulty(final String difficulty) {
		this.difficulty = difficulty;
		this.tuning = this.manager.profiles().get(this.mode.id(), difficulty);
	}

	/** @param mode null for {@code auto} */
	void setMode(final @Nullable CombatMode mode) {
		this.moves.reset();
		this.brain.reset();
		this.brains.clear();
		this.director.lock(mode);
		this.fightAs(this.director.best());
	}

	/** Call when the bot was given other items. It would notice by itself within a second. */
	public void onItemsChanged() {
		this.director.look();
		if (!this.fighting && !this.moves.isRunning() && !this.brain.isBusy() && this.mode != this.director.best()) {
			this.fightAs(this.director.best());
		}
	}

	/** Changes the brain, and nothing about the settings. */
	void fightAs(final CombatMode next) {
		this.brain.reset();
		this.body.controls().releaseAll();
		this.mode = next;
		this.setDifficulty(this.difficulty);
		this.brain = this.brain(next);
	}

	Brain brain() {
		return this.brain;
	}

	Brain brain(final CombatMode which) {
		Brain known = this.brains.get(which);
		if (known == null) {
			known = which.createBrain(this);
			this.brains.put(which, known);
		}

		return known;
	}

	public BotState state() {
		BotState state = this.brain.state();
		BotState order = state == BotState.IDLE ? this.orders.state() : state;
		return order == BotState.IDLE && this.drill != null ? BotState.PRACTISING : order;
	}

	/** What it does when it has nobody to fight. */
	public Orders orders() {
		return this.orders;
	}

	/** From now on, it is there to be practised against. Only for bots without a brain. */
	public void startDrill(final PracticeSetup setup) {
		this.drill = Drill.create(this, setup);
	}

	public void endDrill() {
		this.drill = null;
	}

	/** Null for most bots. */
	public @Nullable Drill drill() {
		return this.drill;
	}

	/** What it was taught with {@code /apexbot move}. */
	public TaughtMoves moves() {
		return this.moves;
	}

	/** Everything about the bot that may explain what it does. */
	public Component describe() {
		ServerPlayer player = this.player();
		Vec3 pos = this.position();
		Input held = this.controls().input();
		String settings = this.hasBrain ? this.modeLabel() + ", " + this.difficulty : "only does what it is told";
		BotReport report = new BotReport("%s: %s, %s".formatted(this.label(), this.state().id(), settings), this.now());
		report.topic("Target").add(this.target == null ? "none" : this.target.getName().getString() + String.format(Locale.ROOT, " at %.1f blocks", Math.sqrt(this.distanceToTargetSqr())))
			.add(this.targetCount() + " on the list")
			.add(this.closest.size() + " watched");
		report.topic("Body")
			.add(String.format(Locale.ROOT, "health %.1f + %.1f", player.getHealth(), player.getAbsorptionAmount()))
			.add(String.format(Locale.ROOT, "at %.2f %.2f %.2f", pos.x, pos.y, pos.z))
			.add(player.onGround() ? "on the ground" : "in the air");
		report.topic("Keys");
		List<String> keys = new ArrayList<>();
		List.of(
			Map.entry("forward", held.forward()), Map.entry("back", held.backward()), Map.entry("left", held.left()), Map.entry("right", held.right()),
			Map.entry("jump", held.jump()), Map.entry("sneak", held.shift()), Map.entry("sprint", held.sprint()), Map.entry("use", this.usePressed)
		).forEach(key -> {
			if (key.getValue()) {
				keys.add(key.getKey());
			}
		});
		report.add(keys.isEmpty() ? "none" : String.join(" ", keys)).addIf(this.controls().busy(), "clicking").add("slot", this.controls().selectedSlot() + 1);
		report.topic("Route").add(this.navigator.describe());
		this.orders.describe(report);
		if (this.drill != null) {
			this.drill.describe(report);
		}

		if (this.hasBrain) {
			this.director.describe(report);
			this.moves.describe(report);
			this.brain.describe(report);
		}

		report.topic("Hotbar");
		for (int slot = 0; slot < Hotbar.MAIN_START; slot++) {
			report.add(BotReport.describe(this.item(slot)));
		}

		report.topic("Offhand").add(BotReport.describe(this.item(Hotbar.OFFHAND)));
		report.topic("Armor");
		for (int slot = Hotbar.HEAD; slot >= Hotbar.FEET; slot--) {
			ItemStack piece = this.item(slot);
			report.add(BotReport.describe(piece) + (piece.isDamageableItem() ? " " + 100 * (piece.getMaxDamage() - piece.getDamageValue()) / piece.getMaxDamage() + "%" : ""));
		}

		return report.text();
	}

	// ---- Targets ----

	public boolean isFighting() {
		return this.fighting;
	}

	public Set<UUID> targets() {
		if (!this.targets.contains(this.body.uuid())) {
			return this.targets;
		}

		Set<UUID> others = new LinkedHashSet<>(this.targets);
		others.remove(this.body.uuid());
		return Collections.unmodifiableSet(others);
	}

	Set<UUID> targetList() {
		return this.targets;
	}

	private int targetCount() {
		return this.targets.size() - (this.targets.contains(this.body.uuid()) ? 1 : 0);
	}

	/** Fights these, and nobody else. */
	public void startFighting(final Collection<UUID> newTargets) {
		if (!this.hasBrain) {
			return;
		}

		this.targets = this.manager.targetLists().of(newTargets);
		this.fighting = this.targetCount() > 0;
		this.lookAroundAt = 0L;
		this.navigator.reset();
	}

	/** Whether that would be a new target. */
	boolean mayHunt(final UUID attacker) {
		return this.hasBrain && !this.targets.contains(attacker) && !attacker.equals(this.body.uuid());
	}

	/**
	 * Also fights this one.
	 *
	 * @param list the targets including the new one
	 */
	void addTarget(final UUID attacker, final Set<UUID> list) {
		this.targets = list;
		this.fighting = true;
		if (this.player().level().getEntity(attacker) instanceof LivingEntity entity && this.canFight(entity)) {
			this.addToClosest(entity);
		}
	}

	/** @param list the targets without this one */
	void removeTarget(final UUID former, final Set<UUID> list) {
		this.targets = list;
		if (this.closest.removeIf(entity -> entity.getUUID().equals(former))) {
			// There is room for somebody else now
			this.lookAroundAt = 0L;
		}
	}
	public void stopFighting() {
		this.moves.reset();
		this.brain.reset();
		this.director.reset();
		this.targets = Set.of();
		this.manager.targetLists().forgetHunted();
		this.fighting = false;
		this.target = null;
		this.closest.clear();
		this.navigator.reset();
		this.keys = Input.EMPTY;
		this.keysPressed = false;
		this.usePressed = false;
		this.attackPressed = false;
		this.body.controls().releaseAll();
	}

	/** The one the bot is fighting right now, or null. Usually the nearest. */
	@Nullable LivingEntity target() {
		return this.target;
	}

	/** The few nearest targets. */
	List<LivingEntity> closestTargets() {
		return this.closest;
	}

	double distanceToTargetSqr() {
		return this.target == null ? Double.MAX_VALUE : this.target.distanceToSqr(this.player());
	}

	boolean targetWithin(final double distance) {
		return this.distanceToTargetSqr() < distance * distance;
	}

	private boolean canFight(final @Nullable Entity entity) {
		return entity instanceof LivingEntity living
			&& living.isAlive()
			&& !living.isRemoved()
			&& !living.isSpectator()
			&& living != this.player()
			&& living.level() == this.player().level()
			&& !BotTeams.areAllies(this.player(), living);
	}

	private void lookAround() {
		if (!this.fighting) {
			return;
		}

		if (this.now() >= this.lookAroundAt || !this.canFight(this.target)) {
			this.lookAroundAt = this.now() + this.manager.settings().lookAroundTicks + this.targetCount() / TARGETS_PER_EXTRA_TICK;
			this.closest.clear();
			Vec3 pos = this.position();
			if (this.targets.size() > MANY_TARGETS) {
				// All targets are players or bots
				this.closest.addAll(this.manager.players(this.player().level()).find(pos.x, pos.y, pos.z, -1.0, CLOSEST_COUNT, player -> this.targets.contains(player.getUUID()) && this.canFight(player)));
			} else {
				for (UUID id : this.targets) {
					Entity entity = this.player().level().getEntity(id);
					if (this.canFight(entity)) {
						this.addToClosest((LivingEntity)entity);
					}
				}
			}
		} else {
			this.closest.removeIf(entity -> !this.canFight(entity));
		}

		LivingEntity nearest = null;
		for (LivingEntity candidate : this.closest) {
			if (nearest == null || candidate.distanceToSqr(this.player()) < nearest.distanceToSqr(this.player())) {
				nearest = candidate;
			}
		}

		if (nearest != this.target && !this.staysWithTarget()) {
			this.target = nearest;
			this.targetSince = this.now();
		}
	}

	/** One after the other: in a crowd, someone else is the nearest every moment, and nobody would ever be finished off. */
	private boolean staysWithTarget() {
		return this.canFight(this.target)
			&& this.targets.contains(this.target.getUUID())
			&& this.now() - this.targetSince < this.tuning.focusTime
			&& this.targetWithin(this.tuning.focusDist);
	}

	/** How many of the nearest targets are that close. Never more than a few, because only those are watched. */
	int targetsWithin(final double distance) {
		int count = 0;
		for (LivingEntity candidate : this.closest) {
			count += candidate.distanceToSqr(this.player()) < distance * distance ? 1 : 0;
		}

		return count;
	}

	private void addToClosest(final LivingEntity entity) {
		double distance = entity.distanceToSqr(this.player());
		int at = this.closest.size();
		while (at > 0 && this.closest.get(at - 1).distanceToSqr(this.player()) > distance) {
			at--;
		}

		if (at < CLOSEST_COUNT) {
			if (this.closest.size() == CLOSEST_COUNT) {
				this.closest.removeLast();
			}

			this.closest.add(at, entity);
		}
	}

	// ---- The tick ----

	void tick() {
		if (!this.player().isAlive() || this.controls().busy()) {
			return;
		}

		if (this.hasBrain) {
			this.moves.tidyUp();
			this.lookAround();
		}

		// Keys are let go unless the brain says otherwise, every tick anew
		this.keys = Input.EMPTY;
		this.useHeld = false;
		this.attackHeld = false;
		this.ledgeDrop = Math.max(this.tuning.maxDrop, this.tuning.ledgeDrop);
		this.leaping = false;
		this.navigator.setOpensDoors(this.rule(Gamerule.DOORS));
		this.navigator.setJumps(true);
		this.controls().setPushable(true);
		if (!this.hasBrain || this.orders.comeFirst()) {
			this.orders.tick();
			if (this.drill != null) {
				this.drill.tick();
			}
		} else if (!this.moves.tick() && !this.director.tick()) {
			this.brain.tick();
		}

		this.orders.endTick();
		this.doors.tick();
		if (!this.controls().busy() && (this.useHeld || this.usePressed)) {
			this.controls().holdUse(this.useHeld);
			this.usePressed = this.useHeld;
		}

		if (this.attackHeld || this.attackPressed) {
			this.controls().holdAttack(this.attackHeld);
			this.attackPressed = this.attackHeld;
		}

		if (this.rule(Gamerule.PATHFINDING)
			&& this.keys != Input.EMPTY
			&& !this.leaping
			&& this.player().onGround()
			&& this.navigator.isAtLedge(this.terrain(), this.position(), this.player().getKnownMovement(), this.ledgeDrop)) {
			this.keys = new Input(
				this.keys.forward(), this.keys.backward(), this.keys.left(), this.keys.right(), this.keys.jump(), true, this.keys.sprint()
			);
		}

		// With nothing to do, leave the keys to whoever else may be holding them
		if (this.keys != Input.EMPTY || this.keysPressed) {
			this.controls().setInput(this.keys);
			this.keysPressed = this.keys != Input.EMPTY;
		}
	}

	// ---- For brains: sensing ----

	ServerPlayer player() {
		return this.body.player();
	}

	BotControls controls() {
		return this.body.controls();
	}

	public Tuning tuning() {
		return this.tuning;
	}

	Terrain terrain() {
		return this.manager.terrain(this.player().level(), this.mode.isExplosive());
	}

	Navigator navigator() {
		return this.navigator;
	}

	/** Whether nobody else is opening this door at the moment. A second click would close it again. */
	boolean mayOpen(final BlockPos door) {
		return this.manager.mayOpen(door);
	}

	RandomSource random() {
		return this.player().getRandom();
	}

	long now() {
		return this.manager.now();
	}

	Vec3 position() {
		return this.player().position();
	}

	double health() {
		return this.player().getHealth();
	}

	/** Getting to safety is more important now than anything that can wait. */
	boolean isBadlyHurt() {
		return this.health() < Math.max(this.tuning.bubbleHp, this.tuning.retreatHp);
	}

	/** For rules that cannot be automatic. They do not apply to bots without a brain, which only have to get where they are sent. */
	boolean rule(final Gamerule rule) {
		if (!this.hasBrain) {
			return rule == Gamerule.PATHFINDING || rule == Gamerule.DOORS || rule == Gamerule.BUILDING;
		}

		return Boolean.TRUE.equals(this.rules.get(rule));
	}

	/** What somebody has chosen about such an item: true if it is junk, false if it has to be kept, and null if that is up to the bot. */
	@Nullable Boolean junkRule(final ItemStack item) {
		return this.manager.junkRule(item);
	}

	CraftingBook craftingBook() {
		return this.manager.craftingBook();
	}

	ItemStack item(final int slot) {
		return this.player().getInventory().getItem(slot);
	}

	boolean has(final int slot, final Predicate<ItemStack> what) {
		return what.test(this.item(slot));
	}

	/** The first slot from hotbar to main inventory with such an item, or -1. */
	int find(final Predicate<ItemStack> what) {
		return this.find(what, 0, Hotbar.MAIN_END);
	}

	int find(final Predicate<ItemStack> what, final int from, final int to) {
		for (int slot = from; slot < to; slot++) {
			if (what.test(this.item(slot))) {
				return slot;
			}
		}

		return -1;
	}

	/** Makes sure the slot holds such an item, by swapping one in if needed. */
	boolean fetch(final int slot, final Predicate<ItemStack> what) {
		if (this.has(slot, what)) {
			return true;
		}

		int from = this.find(what);
		return from >= 0 && this.controls().swapItems(from, slot);
	}

	/** Only while bots are being ticked. */
	@Nullable ServerPlayer nearestPlayer(final double range, final Predicate<ServerPlayer> condition) {
		Vec3 pos = this.position();
		return this.manager.players(this.player().level()).find(pos.x, pos.y, pos.z, range, condition);
	}

	// ---- For brains: acting ----

	void press(final int forward, final int left, final boolean jump, final boolean sprint) {
		this.keys = new Input(forward > 0, forward < 0, left > 0, left < 0, jump, false, sprint);
	}

	void press(final Input keys) {
		this.keys = keys;
	}

	/** What has been pressed so far in this tick. */
	Input keys() {
		return this.keys;
	}

	void pressSneaking(final int forward, final int left) {
		this.keys = new Input(forward > 0, forward < 0, left > 0, left < 0, false, true, false);
	}

	/** Holds the right mouse button for this tick. */
	void holdUse() {
		this.useHeld = true;
	}

	/**
	 * Holds the right mouse button for the item in the main hand. While a shield in the offhand is up, the game ignores the main hand, even if the
	 * button stays down. So let go of that first.
	 *
	 * @return false if the shield is still up
	 */
	boolean holdUseMainHand() {
		if (this.player().isUsingItem() && this.player().getUsedItemHand() == InteractionHand.OFF_HAND) {
			return false;
		}

		this.holdUse();
		return true;
	}

	/** Holds the left mouse button for this tick, to break the block the bot looks at. */
	void holdAttack() {
		this.attackHeld = true;
	}

	void lookAt(final Vec3 point) {
		this.controls().lookAt(point);
	}

	void lookDown() {
		this.controls().look(this.player().getYRot(), 90.0F);
	}

	/** Selects a slot and right-clicks with it. */
	void useSlot(final int slot) {
		this.controls().selectSlot(slot);
		this.controls().use();
	}

	/** Runs away from someone, around obstacles and cliffs. */
	void runFrom(final Entity threat) {
		Vec3 direction = this.wayOut(threat, 2.0);
		// Cornered: stay put
		if (direction != null) {
			this.lookAt(this.player().getEyePosition().add(direction.scale(8.0)));
			this.press(1, 0, this.mustStepUp(direction), true);
		}
	}

	/** For this tick, does not stop at the edge of a drop that deep. */
	void dareDrop(final int blocks) {
		this.ledgeDrop = Math.max(this.ledgeDrop, blocks);
	}

	/** For this tick, does not stop at any edge: the bot is about to jump off it. */
	void leap() {
		this.leaping = true;
	}

	/** The safe direction that leads most directly away from someone, or null if cornered. */
	@Nullable Vec3 wayOut(final Entity threat, final double distance) {
		Vec3 away = this.awayFrom(threat);
		for (int angle : ESCAPE_ANGLES) {
			Vec3 direction = away.yRot(angle * (float)(Math.PI / 180.0));
			if (this.terrain().isSafe(this.position(), direction.x, direction.z, distance, this.tuning.maxDrop)) {
				return direction;
			}
		}

		return null;
	}

	/** Standing in front of a block in that direction. */
	boolean mustStepUp(final Vec3 direction) {
		Vec3 pos = this.position();
		return this.player().onGround() && this.terrain().isSolid(pos.x + direction.x * 0.9, pos.y + 0.3, pos.z + direction.z * 0.9);
	}

	private static final int[] ESCAPE_ANGLES = {0, 45, -45, 90, -90, 135, -135};

	/** The horizontal direction away from someone. */
	Vec3 awayFrom(final Entity threat) {
		Vec3 pos = this.position();
		Vec3 away = new Vec3(pos.x - threat.getX(), 0.0, pos.z - threat.getZ());
		return away.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
	}
}
