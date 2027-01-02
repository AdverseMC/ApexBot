package dev.apexbot.api;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The "keyboard and mouse" of a bot. AI code acts only through this, so it can never do something a real player's
 * client could not: no teleporting, no setting velocity, no hitting something it isn't looking at.
 *
 * <p>Clicks are carried out at the start of the bot's next tick, in the direction it is looking by then.
 */
public interface BotControls {
	/** The keys currently held. */
	Input input();

	/** Holds exactly these keys until changed. Takes effect on the bot's next tick. */
	void setInput(Input input);

	/** Turns to an absolute rotation, in degrees. */
	void look(float yaw, float pitch);

	/** Turns the eyes towards a point in the world. */
	void lookAt(Vec3 target);

	/** What is under the crosshair right now: an entity or a block in reach, or a miss. */
	HitResult crosshair();

	/** One left click: hits whatever is under the crosshair, or the air. Lets go of the use button. */
	void attack();

	/** One right click: uses the held item, or what is under the crosshair. Lets go of the use button first. */
	void use();

	/** The same, but only if this side of this block is still under the crosshair by then. Somebody may have built something in front of it. */
	void useOn(BlockPos block, Direction side);

	/** Holds or releases the right mouse button, for eating and blocking. */
	void holdUse(boolean held);

	/** Holds or releases the left mouse button, which breaks the block under the crosshair as fast as a player would. */
	void holdAttack(boolean held);

	/** Presses the key that swaps the main hand and the offhand. */
	void swapHands();

	/** A click has not been carried out yet. Looking elsewhere or changing slots now would spoil it. */
	boolean busy();

	/** The selected hotbar slot, 0 to 8. */
	int selectedSlot();

	void selectSlot(int slot);

	/**
	 * Swaps two inventory slots, as a player does in the inventory screen. 0-8 hotbar, 9-35 main inventory, 36-39 armor
	 * from the feet up, 40 offhand.
	 *
	 * @return false, with nothing changed, if one of the items cannot be worn where it would end up
	 */
	boolean swapItems(int first, int second);

	/**
	 * What comes out of the crafting grid. Empty if nothing, or if something would be left in there, such as an empty bucket.
	 *
	 * @param grid one item for each place, row by row. Some can be empty
	 */
	ItemStack craftingResult(int width, List<ItemStack> grid);

	/**
	 * Crafts something several times, with items from the hotbar and the main inventory. This is the one thing that is easier for bots than for players:
	 * they need no crafting table for recipes that are larger than the grid in the inventory.
	 *
	 * @param grid as in {@link #craftingResult}
	 * @return false, with nothing changed, if there is no recipe, not enough of something or no room for all of it
	 */
	boolean craft(int width, List<ItemStack> grid, int count);

	/** Starts or stops flying, as a player does by pressing jump twice. @return false if the bot is not allowed to, as in survival mode */
	boolean fly(boolean flying);

	/** Whether others can push the bot around by walking into it. They can at first. */
	void setPushable(boolean pushable);

	/** Puts a copy into the selected slot, as a player does in the inventory of creative mode. @return false in other modes */
	boolean takeFromCreative(ItemStack item);

	/** Throws a stack from the hotbar or main inventory where the bot is looking, as a player does with ctrl and Q. */
	void dropStack(int slot);

	/** Throws one of the held item, or all of them, as a player does with Q. */
	void dropHeldItem(boolean all);

	/** Gets on the nearest boat, minecart or animal to ride within a few blocks. @return false if there is none with room */
	boolean mount();

	void dismount();

	/** What is in the chest or box that the bot has open, by slot. Empty if none is open. */
	List<ItemStack> openContainer();

	/** Shift-clicks a slot of it, to take what is in there. */
	void takeItem(int slot);

	/** Presses escape. */
	void closeContainer();

	/** Releases every key and mouse button, and forgets clicks that were not carried out yet. */
	void releaseAll();
}