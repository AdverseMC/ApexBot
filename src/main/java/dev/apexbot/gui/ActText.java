package dev.apexbot.gui;

import dev.apexbot.teach.Act;
import dev.apexbot.teach.Frame;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Says what somebody did in a move, for its preview. */
final class ActText {
	static final int ICON_SIZE = 14;
	private static final float ITEM_SCALE = 10.0F / 16.0F;

	private ActText() {
	}

	/** Such as "Hits with Mace while falling". */
	static String describe(final Act act, final List<Frame> frames) {
		String item = act.item().isEmpty() ? "a bare hand" : act.item().getHoverName().getString();
		String block = act.spot() == null ? "nothing" : act.spot().state().getBlock().getName().getString();
		return switch (act.kind()) {
			case HOLD -> "Takes " + item;
			case ATTACK -> act.victim() == null ? "Stabs with " + item : act.victim().foe() ? "Hits with " + item + (isFalling(act, frames) ? " while falling" : "") : "Hits " + victim(act);
			case DIG -> "Breaks " + block;
			case USE -> use(act, item);
			case CLICK -> {
				if (act.victim() != null) {
					yield "Uses " + item + " on " + victim(act);
				}

				if (act.change() != null && act.change().isOtherBlock() && !act.item().isEmpty()) {
					yield "Places " + act.change().after().getBlock().getName().getString();
				}

				yield act.item().isEmpty() ? "Clicks on " + block : "Uses " + item + " on " + block;
			}
		};
	}

	private static String use(final Act act, final String item) {
		if (act.item().is(Items.BOW) || Flight.isLoaded(act.item())) {
			return "Shoots with " + item;
		} else if (act.item().is(Items.CROSSBOW)) {
			return "Loads " + item;
		} else if (Flight.isThrown(act.item(), act.ticks())) {
			return (Replay.isRiptide(act.item()) ? "Launches with " : "Throws ") + item;
		}

		ItemUseAnimation way = act.item().getUseAnimation();
		return (way == ItemUseAnimation.EAT ? "Eats " : way == ItemUseAnimation.DRINK ? "Drinks " : act.item().has(DataComponents.EQUIPPABLE) && act.ticks() == 0 ? "Puts on " : way == ItemUseAnimation.BLOCK ? "Blocks with " : "Uses ") + item;
	}

	private static String victim(final Act act) {
		EntityType<?> type = type(act);
		return type == null ? act.victim().type() : type.getDescription().getString();
	}

	private static @Nullable EntityType<?> type(final Act act) {
		Identifier id = Identifier.tryParse(act.victim().type());
		return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
	}

	private static boolean isFalling(final Act act, final List<Frame> frames) {
		int tick = act.tick();
		return tick > 1 && !frames.get(tick - 1).onGround() && frames.get(tick - 1).pos().y < frames.get(tick - 2).pos().y;
	}

	/** What stands for it: the item, or what a bare hand touched. */
	static ItemStack icon(final Act act) {
		if (!act.item().isEmpty()) {
			return act.item();
		}

		ItemStack block = act.spot() == null ? ItemStack.EMPTY : new ItemStack(act.spot().state().getBlock());
		return block.isEmpty() ? new ItemStack(Items.PLAYER_HEAD) : block;
	}

	/** In a small frame. @param isGolden whether it is the one right now */
	static void drawIcon(final GuiGraphicsExtractor graphics, final Act act, final int x, final int y, final boolean isGolden) {
		Style.panel(graphics, x, y, ICON_SIZE, ICON_SIZE, false, isGolden);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + 2.0F, y + 2.0F);
		graphics.pose().scale(ITEM_SCALE, ITEM_SCALE);
		graphics.item(icon(act), 0, 0);
		graphics.pose().popMatrix();
	}
}
