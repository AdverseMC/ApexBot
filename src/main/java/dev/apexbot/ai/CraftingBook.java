package dev.apexbot.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.jspecify.annotations.Nullable;

/** What can be crafted out of what, looked up by what comes out. Shared by all bots, and made from the recipes of the game and its datapacks. */
final class CraftingBook {
	/** So many recipes may follow each other, such as logs, planks, sticks and a sword. */
	static final int MOST_STEPS = 4;
	private static final int TABLE_WIDTH = 3;

	/**
	 * One recipe.
	 *
	 * @param made how many come out at once
	 * @param grid what goes into each place, row by row
	 */
	record Way(int made, int width, List<Optional<Ingredient>> grid) {
	}

	private final MinecraftServer server;
	/** Null until somebody needs it. */
	private @Nullable Map<Item, List<Way>> ways;
	private final Map<Item, Set<Item>> materials = new HashMap<>();

	CraftingBook(final MinecraftServer server) {
		this.server = server;
	}

	/** Call when datapacks were reloaded. */
	void forget() {
		this.ways = null;
		this.materials.clear();
	}

	/** All recipes for an item. Those that depend on more than the kinds of items, such as dyeing armor, are left out. */
	List<Way> waysTo(final Item item) {
		if (this.ways == null) {
			this.ways = new HashMap<>();
			this.server.getRecipeManager().getRecipes().forEach(this::add);
		}

		return this.ways.getOrDefault(item, List.of());
	}

	private void add(final RecipeHolder<?> recipe) {
		if (recipe.value() instanceof ShapedRecipe shaped) {
			this.add(shaped.assemble(CraftingInput.EMPTY), shaped.getWidth(), shaped.getIngredients());
		} else if (recipe.value() instanceof ShapelessRecipe shapeless) {
			List<Optional<Ingredient>> grid = new ArrayList<>();
			shapeless.placementInfo().ingredients().forEach(ingredient -> grid.add(Optional.of(ingredient)));
			int width = Math.min(grid.size(), TABLE_WIDTH);
			while (width > 0 && grid.size() % width != 0) {
				grid.add(Optional.empty());
			}

			this.add(shapeless.assemble(CraftingInput.EMPTY), width, grid);
		}
	}

	private void add(final ItemStack result, final int width, final List<Optional<Ingredient>> grid) {
		if (!result.isEmpty() && !grid.isEmpty()) {
			this.ways.computeIfAbsent(result.getItem(), key -> new ArrayList<>()).add(new Way(result.getCount(), width, List.copyOf(grid)));
		}
	}

	/** Everything that an item can be made from, also over several steps. */
	Set<Item> materialsOf(final Item item) {
		Set<Item> known = this.materials.get(item);
		if (known == null) {
			known = new HashSet<>();
			Set<Item> last = Set.of(item);
			for (int step = 0; step < MOST_STEPS; step++) {
				Set<Item> next = new HashSet<>();
				for (Item made : last) {
					this.waysTo(made).forEach(way -> way.grid().forEach(place -> place.ifPresent(ingredient -> ingredient.items().map(Holder::value).forEach(next::add))));
				}

				next.removeAll(known);
				known.addAll(next);
				last = next;
			}

			this.materials.put(item, known);
		}

		return known;
	}
}
