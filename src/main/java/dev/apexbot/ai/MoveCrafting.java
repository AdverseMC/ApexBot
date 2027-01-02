package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jspecify.annotations.Nullable;

/**
 * Crafts what the taught moves of a bot take out of what it carries, over several steps if it has to: logs into planks, and those into pressure plates. It only
 * begins if it can finish. First enough for doing each move once, then some more.
 */
final class MoveCrafting {
	/** Between two steps. */
	private static final int PAUSE = 10;
	/** So many times, the bot can do a move before it has to craft again. */
	private static final int SPARE = 4;

	private final ApexBot bot;
	private long nextAt;

	/** One step. @param grid what goes into each place */
	private record Job(int width, List<ItemStack> grid, int count) {
	}

	/** What is left of the inventory while a plan is made, and the steps so far. */
	private record Draft(Map<Item, Integer> left, List<Job> jobs) {
		private Draft copy() {
			return new Draft(new HashMap<>(this.left), new ArrayList<>(this.jobs));
		}

		private void become(final Draft other) {
			this.left.clear();
			this.left.putAll(other.left);
			this.jobs.clear();
			this.jobs.addAll(other.jobs);
		}
	}

	MoveCrafting(final ApexBot bot) {
		this.bot = bot;
	}

	/** Only when no item is waiting in some slot for something the bot is in the middle of. One step at a time. */
	void tick() {
		if (this.bot.now() < this.nextAt || !this.bot.rule(Gamerule.CRAFTING)) {
			return;
		}

		this.nextAt = this.bot.now() + PAUSE;
		List<MovePlan.Need> needs = this.bot.moves().needs();
		if (!needs.isEmpty() && !this.craftFor(needs, 1)) {
			this.craftFor(needs, SPARE);
		}
	}

	/** @param times how often each move should be possible */
	private boolean craftFor(final List<MovePlan.Need> needs, final int times) {
		for (MovePlan.Need need : needs) {
			// A whole stack at most, unless a single time takes more
			int goal = need.isUsedUp() ? Math.min(need.count() * times, Math.max(need.count(), need.item().getMaxStackSize())) : 1;
			int missing = goal - MoveConditions.count(this.bot, need.item());
			Item item = need.item().getItem();
			// A potion, say, is more than its kind of item
			if (missing <= 0 || Clicks.match(need.item(), new ItemStack(item)) == 0 || Boolean.TRUE.equals(this.bot.junkRule(need.item()))) {
				continue;
			}

			Draft draft = new Draft(this.stock(needs), new ArrayList<>());
			if (this.make(item, missing, draft, new HashSet<>())) {
				Job first = draft.jobs().getFirst();
				if (this.bot.controls().craft(first.width(), first.grid(), first.count())) {
					return true;
				}
			}
		}

		return false;
	}

	/** What may go into a recipe: neither anything special, such as an enchanted sword, nor what the moves need as it is. */
	private Map<Item, Integer> stock(final List<MovePlan.Need> needs) {
		Map<Item, Integer> stock = new HashMap<>();
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			ItemStack stack = this.bot.item(slot);
			if (!stack.isEmpty() && stack.getComponentsPatch().isEmpty()) {
				stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
			}
		}

		needs.forEach(need -> stock.computeIfPresent(need.item().getItem(), (item, count) -> Math.max(0, count - need.count())));
		return stock;
	}

	/** Adds the steps to the draft. @param making what this is for, so that it does not go around in circles @return false if it is not possible. Then the draft stays as it is */
	private boolean make(final Item item, final int count, final Draft draft, final Set<Item> making) {
		if (making.size() >= CraftingBook.MOST_STEPS || !making.add(item)) {
			return false;
		}

		for (CraftingBook.Way way : this.bot.craftingBook().waysTo(item)) {
			int times = Math.ceilDiv(count, way.made());
			Draft attempt = draft.copy();
			List<ItemStack> grid = this.fill(way, times, attempt, making);
			if (grid != null) {
				attempt.jobs().add(new Job(way.width(), grid, times));
				attempt.left().merge(item, times * way.made() - count, Integer::sum);
				draft.become(attempt);
				making.remove(item);
				return true;
			}
		}

		making.remove(item);
		return false;
	}

	private @Nullable List<ItemStack> fill(final CraftingBook.Way way, final int times, final Draft draft, final Set<Item> making) {
		List<ItemStack> grid = new ArrayList<>();
		for (Optional<Ingredient> place : way.grid()) {
			Item item = place.isEmpty() ? null : this.take(place.get(), times, draft, making);
			if (item == null && place.isPresent()) {
				return null;
			}

			grid.add(item == null ? ItemStack.EMPTY : new ItemStack(item));
		}

		return grid;
	}

	/** Rather something it has than something it has to make first. @return what it takes, or null */
	private @Nullable Item take(final Ingredient ingredient, final int count, final Draft draft, final Set<Item> making) {
		// What leaves something behind, such as a bucket of milk, is too much trouble
		List<Item> choices = ingredient.items().map(Holder::value).filter(item -> item.getCraftingRemainder() == null).toList();
		for (Item item : choices) {
			if (draft.left().getOrDefault(item, 0) >= count) {
				draft.left().merge(item, -count, Integer::sum);
				return item;
			}
		}

		for (Item item : choices) {
			int has = draft.left().getOrDefault(item, 0);
			draft.left().put(item, 0);
			if (this.make(item, count - has, draft, making)) {
				return item;
			}

			draft.left().put(item, has);
		}

		return null;
	}
}
