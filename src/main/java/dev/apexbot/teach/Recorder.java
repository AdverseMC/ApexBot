package dev.apexbot.teach;

import dev.apexbot.teach.Act.Change;
import dev.apexbot.teach.Act.Spot;
import dev.apexbot.teach.Act.Victim;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Watches one person and writes down what they do. Works from what the server knows, so they need no mod. */
public final class Recorder {
	private static final int MESSAGE_TICKS = 20;

	/** An {@link Act} that may not be over yet. */
	private static final class Draft {
		private final int tick;
		private Act.Kind kind;
		private InteractionHand hand;
		private ItemStack item;
		private @Nullable Spot spot;
		private @Nullable Victim victim;
		private @Nullable Change change;
		private int ticks;
		private float yaw;
		private float pitch;
		private float charge = 1.0F;
		/** What was in the clicked cell and next to it, until the end of the tick shows what changed. */
		private @Nullable BlockState clickedBefore;
		private @Nullable BlockState besideBefore;
		private boolean dropped;

		Draft(final int tick, final Act.Kind kind, final InteractionHand hand, final ItemStack item) {
			this.tick = tick;
			this.kind = kind;
			this.hand = hand;
			this.item = item.copyWithCount(1);
			if (item.isEmpty()) {
				this.item = ItemStack.EMPTY;
			}
		}

		Act finished() {
			return new Act(this.tick, this.kind, this.hand, this.item, this.yaw, this.pitch, this.spot, this.victim, this.change, this.ticks, this.charge);
		}
	}

	private final ServerPlayer person;
	private final String name;
	private final LivingEntity foe;
	private final Component hint;
	private final ServerLevel level;
	private final BlockPos start;
	private final List<Frame> frames = new ArrayList<>();
	private final List<Draft> drafts = new ArrayList<>();
	/** The drafts before this one are from earlier ticks. */
	private int firstOfTick;
	private ItemStack held = ItemStack.EMPTY;
	private float charge;
	private @Nullable Draft using;
	private @Nullable Draft digging;

	Recorder(final ServerPlayer person, final String name, final LivingEntity foe, final Component hint) {
		this.person = person;
		this.name = name;
		this.foe = foe;
		this.hint = hint;
		this.level = person.level();
		this.start = person.blockPosition();
	}

	public ServerPlayer person() {
		return this.person;
	}

	public String name() {
		return this.name;
	}

	public LivingEntity foe() {
		return this.foe;
	}

	int ticks() {
		return this.frames.size();
	}

	/** Whether they are still in the world they started in. */
	boolean canGoOn() {
		return this.person.isAlive() && !this.person.isRemoved() && this.person.level() == this.level;
	}

	// ---- What happens during a tick ----

	private Draft add(final Act.Kind kind, final InteractionHand hand) {
		ItemStack item = this.person.getItemInHand(hand);
		if (hand == InteractionHand.MAIN_HAND) {
			this.noticeHeld(item);
		}

		Draft draft = new Draft(this.frames.size(), kind, hand, item);
		draft.yaw = this.person.getYRot();
		draft.pitch = this.person.getXRot();
		this.drafts.add(draft);
		return draft;
	}

	private void noticeHeld(final ItemStack item) {
		if (!ItemStack.isSameItem(item, this.held)) {
			this.held = item.copyWithCount(1);
			this.drafts.add(new Draft(this.frames.size(), Act.Kind.HOLD, InteractionHand.MAIN_HAND, item));
		}
	}

	/** One click tries the block first, then the item, and all of that with the other hand if nothing came of it. */
	private @Nullable Draft sameClick(final InteractionHand hand, final boolean onBlock) {
		if (this.drafts.size() <= this.firstOfTick) {
			return null;
		}

		Draft last = this.drafts.getLast();
		boolean sameHand = !onBlock && last.kind == Act.Kind.CLICK && last.hand == hand;
		boolean otherHand = (last.kind == Act.Kind.CLICK || last.kind == Act.Kind.USE) && last.hand == InteractionHand.MAIN_HAND && hand == InteractionHand.OFF_HAND;
		return sameHand || otherHand ? last : null;
	}

	public void useBlock(final InteractionHand hand, final BlockHitResult hit) {
		Draft last = this.sameClick(hand, true);
		if (last != null) {
			this.passOn(last, Act.Kind.CLICK, hand);
			return;
		}

		this.look(this.add(Act.Kind.CLICK, hand), hit);
	}

	public void useItem(final InteractionHand hand) {
		Draft last = this.sameClick(hand, false);
		if (last != null) {
			this.passOn(last, Act.Kind.USE, hand);
			return;
		}

		Draft draft = this.add(Act.Kind.USE, hand);
		HitResult hit = this.person.pick(this.person.blockInteractionRange(), 1.0F, draft.item.is(Items.BUCKET));
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			this.look(draft, block);
		}
	}

	private void passOn(final Draft click, final Act.Kind kind, final InteractionHand hand) {
		ItemStack item = this.person.getItemInHand(hand);
		if (!item.isEmpty()) {
			click.kind = kind;
			click.yaw = this.person.getYRot();
			click.pitch = this.person.getXRot();
			click.hand = hand;
			click.item = item.copyWithCount(1);
		}
	}

	private void look(final Draft draft, final BlockHitResult hit) {
		BlockPos block = hit.getBlockPos().immutable();
		draft.clickedBefore = this.level.getBlockState(block);
		draft.besideBefore = this.level.getBlockState(block.relative(hit.getDirection()));
		draft.spot = new Spot(block.subtract(this.start), hit.getDirection(), this.relative(hit.getLocation()), draft.clickedBefore);
	}

	public void useEntity(final InteractionHand hand, final Entity entity) {
		Draft last = this.sameClick(hand, true);
		if (last == null) {
			this.add(Act.Kind.CLICK, hand).victim = this.victim(entity);
		}
	}

	public void attack(final Entity entity) {
		Draft draft = this.add(Act.Kind.ATTACK, InteractionHand.MAIN_HAND);
		draft.victim = this.victim(entity);
		draft.charge = this.person.getAttackStrengthScale(0.5F);
	}

	private Victim victim(final Entity entity) {
		return new Victim(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(), this.relative(entity.position()), entity == this.foe);
	}

	public void startDigging(final BlockPos pos, final Direction face) {
		this.digging = this.add(Act.Kind.DIG, InteractionHand.MAIN_HAND);
		// Only counts once the block is gone
		this.digging.dropped = true;
		Vec3 point = this.person.pick(this.person.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(pos) ? hit.getLocation() : Vec3.atCenterOf(pos);
		this.digging.spot = new Spot(pos.subtract(this.start), face, this.relative(point), this.level.getBlockState(pos));
	}

	public void broke(final BlockPos pos) {
		if (this.digging != null && this.digging.spot != null && this.digging.spot.block().equals(pos.subtract(this.start))) {
			this.digging.dropped = false;
			this.digging.ticks = this.frames.size() - this.digging.tick;
			this.digging = null;
		}
	}

	private Vec3 relative(final Vec3 position) {
		return position.subtract(this.start.getX(), this.start.getY(), this.start.getZ());
	}

	// ---- The end of a tick ----

	void tick() {
		ItemStack item = this.person.getMainHandItem();
		this.noticeHeld(item);
		// Taking something else in the hand starts the cooldown again too
		boolean sameItem = this.drafts.subList(this.firstOfTick, this.drafts.size()).stream().noneMatch(draft -> draft.kind == Act.Kind.HOLD);
		this.noticeStab(item, sameItem);
		for (int i = this.firstOfTick; i < this.drafts.size(); i++) {
			this.noticeChange(this.drafts.get(i));
		}

		if (this.person.isUsingItem()) {
			for (int i = this.firstOfTick; i < this.drafts.size(); i++) {
				this.using = this.drafts.get(i).kind == Act.Kind.USE ? this.drafts.get(i) : this.using;
			}

			if (this.using != null) {
				this.using.ticks = this.frames.size() + 1 - this.using.tick;
			}
		} else {
			this.using = null;
		}

		Input keys = this.person.getLastClientInput();
		this.frames.add(
			new Frame(
				this.relative(this.person.position()), this.person.getYRot(), this.person.getXRot(),
				new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), keys.shift(), keys.sprint() || this.person.isSprinting()),
				this.person.onGround(), this.person.getAbilities().flying, this.person.isFallFlying(), this.relative(this.foe.position())
			)
		);
		this.firstOfTick = this.drafts.size();
		if (this.frames.size() % MESSAGE_TICKS == 1) {
			this.person.sendOverlayMessage(Component.literal("Recording move " + this.name + ": " + this.frames.size() / 20 + " s").append(this.hint));
		}
	}

	/** There is no event for spears, but stabbing starts the cooldown again. */
	private void noticeStab(final ItemStack item, final boolean sameItem) {
		float before = this.charge;
		this.charge = this.person.getAttackStrengthScale(0.0F);
		boolean attacked = this.drafts.subList(this.firstOfTick, this.drafts.size()).stream().anyMatch(draft -> draft.kind == Act.Kind.ATTACK);
		if (sameItem && !attacked && this.charge < before && item.has(DataComponents.PIERCING_WEAPON)) {
			this.add(Act.Kind.ATTACK, InteractionHand.MAIN_HAND).charge = before;
		}
	}

	private void noticeChange(final Draft draft) {
		boolean clicks = draft.kind == Act.Kind.CLICK || draft.kind == Act.Kind.USE;
		// There was no room for a block, or nothing in the hand, or a chest was opened. Unless something changed, that is not worth a click
		boolean idle = draft.item.isEmpty() || draft.item.getItem() instanceof BlockItem && !draft.item.has(DataComponents.CONSUMABLE) || this.person.containerMenu != this.person.inventoryMenu;
		draft.dropped |= clicks && draft.victim == null && idle;
		if (draft.spot == null || draft.clickedBefore == null || draft.besideBefore == null) {
			return;
		}

		BlockPos block = draft.spot.block();
		BlockPos beside = block.relative(draft.spot.face());
		BlockState clicked = this.level.getBlockState(block.offset(this.start));
		BlockState besideNow = this.level.getBlockState(beside.offset(this.start));
		if (clicked != draft.clickedBefore) {
			draft.change = new Change(block, draft.clickedBefore, clicked);
		} else if (besideNow != draft.besideBefore) {
			draft.change = new Change(beside, draft.besideBefore, besideNow);
		}

		draft.dropped &= draft.change == null;
	}

	Recording finish() {
		List<Act> acts = this.drafts.stream().filter(draft -> !draft.dropped).map(Draft::finished).toList();
		return new Recording(List.copyOf(this.frames), acts).trimmed();
	}
}
