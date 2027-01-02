package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.Vec3;

/**
 * Throws away what the bot has picked up and cannot use, one stack at a time, to keep room for what it can. Only in a fight:
 * otherwise, someone may have given it to the bot for {@code /bot use}.
 */
final class Junk {
	private static final List<Predicate<ItemStack>> KEPT = List.of(
		BotItems.SWORD, BotItems.AXE, BotItems.PICKAXE, BotItems.MACE, BotItems.SPEAR, BotItems.SHIELD, BotItems.BOW, BotItems.CROSSBOW, BotItems.ARROW,
		BotItems.APPLE, BotItems.PEARL, BotItems.TOTEM, BotItems.XP_BOTTLE, BotItems.POTION, BotItems.WIND_CHARGE, BotItems.ROCKET, BotItems.GLIDER,
		BotItems.WATER, BotItems.COBWEB, BotItems.CART, BotItems.RAIL, BotItems.FLINT_AND_STEEL, BotItems.LOG, BotItems.PLANKS
	);
	private static final List<Predicate<ItemStack>> KEPT_FOR_CRYSTALS = List.of(BotItems.CRYSTAL, BotItems.OBSIDIAN, BotItems.ANCHOR, BotItems.GLOWSTONE);
	/** Explosions leave more blocks than anyone could build with. */
	private static final int STACKS_OF_BLOCKS = 2;

	private final ApexBot bot;
	private long nextAt;

	Junk(final ApexBot bot) {
		this.bot = bot;
	}

	/** Only when no item is waiting in some slot for something the bot is in the middle of. Takes no time, like all sorting. */
	void tick() {
		if (!this.bot.isFighting() || this.bot.now() < this.nextAt || !this.bot.rule(Gamerule.CLEANUP)) {
			return;
		}

		this.nextAt = this.bot.now() + this.bot.tuning().junkDelay;
		int slot = this.find();
		if (slot >= 0) {
			float yaw = this.bot.player().getYRot();
			float pitch = this.bot.player().getXRot();
			// Where the bot does not pick it up again
			this.bot.lookAt(this.bot.position().add(this.away().scale(5.0)).add(0.0, 2.5, 0.0));
			this.bot.controls().dropStack(slot);
			this.bot.controls().look(yaw, pitch);
		}
	}

	private int find() {
		int blocks = 0;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			ItemStack stack = this.bot.item(slot);
			if (stack.isEmpty()) {
				continue;
			}

			// Whatever somebody has chosen counts, and not what the bot would think
			Boolean isJunk = this.bot.junkRule(stack);
			if (isJunk != null ? !isJunk : this.isUseful(stack)) {
				continue;
			} else if (isJunk != null) {
				return slot;
			}

			if (!BotItems.BUILDING_BLOCK.test(stack) || !this.bot.rule(Gamerule.BUILDING) || ++blocks > STACKS_OF_BLOCKS) {
				return slot;
			}
		}

		return -1;
	}

	private boolean isUseful(final ItemStack stack) {
		if (BotItems.SHULKER_BOX.test(stack)) {
			return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().findAny().isPresent();
		}

		CombatMode mode = this.bot.mode();
		// Then another mode may have its turn later
		boolean auto = this.bot.isAuto();
		return isAny(KEPT, stack)
			|| (auto || mode == CombatMode.CPVP) && isAny(KEPT_FOR_CRYSTALS, stack)
			// Taken off for the elytra
			|| (mode == CombatMode.MACE || auto && this.bot.find(BotItems.MACE) >= 0) && BotItems.CHESTPLATE.test(stack)
			// The bot pours water in these modes, and needs the empty bucket to pick it up again
			|| (auto || mode != CombatMode.SWORD && mode != CombatMode.CPVP) && BotItems.BUCKET.test(stack)
			// It may be a piece of armor that was taken off while the others are repaired
			|| BotItems.hasMending(stack)
			|| this.bot.moves().needs(stack)
			|| this.bot.moves().isMaterial(stack);
	}

	private static boolean isAny(final List<Predicate<ItemStack>> kinds, final ItemStack stack) {
		for (Predicate<ItemStack> kind : kinds) {
			if (kind.test(stack)) {
				return true;
			}
		}

		return false;
	}

	/** Behind the bot, or away from its enemy if it is standing still. */
	private Vec3 away() {
		Vec3 movement = this.bot.player().getKnownMovement().multiply(1.0, 0.0, 1.0);
		if (movement.lengthSqr() > 4.0E-4) {
			return movement.normalize().reverse();
		}

		LivingEntity target = this.bot.target();
		return target != null ? this.bot.awayFrom(target) : Vec3.directionFromRotation(0.0F, this.bot.player().getYRot());
	}
}
