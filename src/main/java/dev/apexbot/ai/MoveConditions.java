package dev.apexbot.ai;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StrawBedBlock;
import org.jspecify.annotations.Nullable;

/** Whether a taught move can work here and now: the bot has enough of everything, and the weather and the dimension are right, if anything in the move depends on them. */
final class MoveConditions {
	private MoveConditions() {
	}

	/** What is missing, or null if nothing is. */
	static @Nullable String problem(final ApexBot bot, final MovePlan plan, final LivingEntity target) {
		String problem = itemProblem(bot, plan);
		return problem != null ? problem : placeProblem(bot, plan, target);
	}

	/** How many it has that will do, also worn or in the offhand. */
	static int count(final ApexBot bot, final ItemStack wanted) {
		int count = 0;
		for (int slot = 0; slot <= Hotbar.OFFHAND; slot++) {
			ItemStack stack = bot.item(slot);
			count += Clicks.match(wanted, stack) > 0 ? stack.getCount() : 0;
		}

		return count;
	}

	private static boolean has(final ApexBot bot, final Predicate<ItemStack> kind) {
		return bot.find(kind, 0, Hotbar.OFFHAND + 1) >= 0;
	}

	private static @Nullable String itemProblem(final ApexBot bot, final MovePlan plan) {
		// In creative mode, nothing is used up
		boolean isEndless = bot.player().hasInfiniteMaterials();
		for (MovePlan.Need need : plan.needs) {
			String name = need.item().getHoverName().getString();
			int count = count(bot, need.item());
			if (count == 0 || count < need.count() && !isEndless) {
				return count == 0 ? "no " + name : "only " + count + " of " + need.count() + " " + name;
			} else if (bot.player().getCooldowns().isOnCooldown(need.item())) {
				return name + " cannot be used again yet";
			}
		}

		if (plan.flies && !has(bot, BotItems.GLIDER)) {
			return "nothing to glide with";
		}

		// A crossbow can also have something in it already, or shoot rockets
		boolean canShoot = isEndless || has(bot, BotItems.ARROW) || !plan.usesBow && has(bot, BotItems.LOADED_CROSSBOW.or(BotItems.ROCKET));
		return plan.shoots && !canShoot ? "no arrows" : null;
	}

	private static @Nullable String placeProblem(final ApexBot bot, final MovePlan plan, final LivingEntity target) {
		Level level = bot.player().level();
		BlockPos at = target.blockPosition();
		EnvironmentAttributeReader place = level.environmentAttributes();
		for (MovePlan.Step step : plan.steps) {
			if (step.launches() && !(bot.player().isInWaterOrRain() && has(bot, BotItems.RIPTIDE))) {
				return "no rain or water for Riptide";
			} else if (step.callsLightning() && !(level.isThundering() && level.canSeeSky(at))) {
				return "no thunderstorm above the target for Channeling";
			} else if (step.shootsFire() && (bot.player().isInWaterOrRain() || level.isRainingAt(at))) {
				return "rain or water would put out the burning arrow";
			} else if (step.pours() && place.getValue(EnvironmentAttributes.WATER_EVAPORATES, at)) {
				return "water evaporates here";
			} else if (step.kind() == MovePlan.Kind.CLICK && !explodes(step, place, at)) {
				return step.block().getName().getString() + " does not explode here";
			}
		}

		return null;
	}

	/** Beds only blow up where nobody can sleep, and anchors only where nobody can respawn with them. Everything else has no say in this. */
	private static boolean explodes(final MovePlan.Step step, final EnvironmentAttributeReader place, final BlockPos at) {
		if (step.block() instanceof BedBlock) {
			return isDestroyed(place.getValue(EnvironmentAttributes.BED_RULE, at));
		} else if (step.block() instanceof StrawBedBlock) {
			return isDestroyed(place.getValue(EnvironmentAttributes.STRAW_BED_RULE, at));
		}

		return step.block() != Blocks.RESPAWN_ANCHOR || !place.getValue(EnvironmentAttributes.RESPAWN_ANCHOR_WORKS, at);
	}

	private static boolean isDestroyed(final BedRule rule) {
		return rule.destroyOnUse();
	}
}
