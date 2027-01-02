package dev.apexbot.ai;

import dev.apexbot.teach.Recording;
import dev.apexbot.teach.Recordings;
import java.util.ArrayList;
import java.util.function.Predicate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.TreeMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** All recorded moves, made ready for fights. Shared by all bots, which only know the names of theirs. */
public final class MoveBook {
	/** Ticks between looks whether a file has changed. */
	private static final int CHECK_TICKS = 100;

	private final Recordings recordings;
	private final Map<String, Entry> entries = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	private static final class Entry {
		private long checkAt = Long.MIN_VALUE;
		private @Nullable Recording recording;
		private @Nullable MovePlan plan;
		private @Nullable String problem;
	}

	MoveBook(final Recordings recordings) {
		this.recordings = recordings;
	}

	private Entry entry(final String name, final long now) {
		Entry entry = this.entries.computeIfAbsent(name, key -> new Entry());
		if (now >= entry.checkAt) {
			entry.checkAt = now + CHECK_TICKS;
			Recording recording = this.recordings.get(name);
			if (recording != entry.recording || recording == null) {
				entry.recording = recording;
				entry.plan = null;
				entry.problem = recording == null ? this.recordings.problem(name) : null;
				if (recording != null) {
					try {
						entry.plan = MovePlan.of(name, recording);
					} catch (IllegalArgumentException e) {
						entry.problem = e.getMessage();
					}
				}
			}
		}

		return entry;
	}

	@Nullable MovePlan get(final String name, final long now) {
		return this.entry(name, now).plan;
	}

	/** Why a move is no use in a fight, or null if it is fine. Looks at the file again. */
	public @Nullable String problem(final String name) {
		this.entries.computeIfAbsent(name, key -> new Entry()).checkAt = Long.MIN_VALUE;
		Entry entry = this.entry(name, 0L);
		return entry.plan != null ? null : entry.problem != null ? entry.problem : "there is no such move";
	}

	/** What a bot needs for a move that is fine. */
	public List<ItemStack> items(final String name) {
		MovePlan plan = this.entry(name, 0L).plan;
		return plan == null ? List.of() : List.copyOf(plan.items);
	}

	/** The id of the item that a move is about. */
	public String mainItem(final String name) {
		MovePlan plan = this.entry(name, 0L).plan;
		ItemStack item = plan == null ? ItemStack.EMPTY : plan.mainItem();
		return BuiltInRegistries.ITEM.getKey(item.isEmpty() ? Items.WOODEN_SWORD : item.getItem()).toString();
	}

	/** What a bot would have to be given for a move that is fine. As in a fight, something similar it has will do. */
	public List<ItemStack> lacking(final String name, final ApexBot bot) {
		MovePlan plan = this.entry(name, 0L).plan;
		if (plan == null) {
			return List.of();
		}

		List<ItemStack> result = new ArrayList<>();
		for (MovePlan.Need need : plan.needs) {
			int has = MoveConditions.count(bot, need.item());
			int stackSize = need.item().getMaxStackSize();
			// If it has none, it gets some to spare
			int missing = has == 0 ? Math.max(need.count(), stackSize) : need.count() - has;
			for (; missing > 0; missing -= stackSize) {
				ItemStack fresh = need.item().copyWithCount(Math.min(missing, stackSize));
				fresh.setDamageValue(0);
				result.add(fresh);
			}
		}

		if (plan.items.stream().anyMatch(BotItems.BOW.or(BotItems.CROSSBOW)) && !has(bot, BotItems.ARROW) && result.stream().noneMatch(BotItems.ARROW)) {
			result.add(new ItemStack(Items.ARROW, Items.ARROW.getDefaultMaxStackSize()));
		}

		// Whoever recorded it may have worn them from the beginning
		if (plan.flies && !has(bot, BotItems.GLIDER) && result.stream().noneMatch(BotItems.GLIDER)) {
			result.add(new ItemStack(Items.ELYTRA));
		}

		return result;
	}

	private static boolean has(final ApexBot bot, final Predicate<ItemStack> kind) {
		return IntStream.rangeClosed(0, Hotbar.OFFHAND).mapToObj(bot::item).anyMatch(kind);
	}

	/** Every step in a few words, such as "hit from the air". */
	public List<String> describe(final String name) {
		MovePlan plan = this.entry(name, 0L).plan;
		return plan == null ? List.of() : plan.steps.stream().map(MoveBook::describe).toList();
	}

	private static String swap(final MovePlan.Step step) {
		ItemStack from = step.swap() == null ? ItemStack.EMPTY : step.swap().from();
		return from.has(DataComponents.WEAPON) ? ", swapped from " + from.getHoverName().getString() : "";
	}

	private static String describe(final MovePlan.Step step) {
		String item = step.item().isEmpty() ? "" : step.item().getHoverName().getString();
		String where = step.aroundFoe() ? " near the opponent" : "";
		return switch (step.kind()) {
			case HIT -> "hit with " + (item.isEmpty() ? "a bare hand" : item) + (step.falling() ? " while falling" : "") + swap(step);
			case STAB -> "stab with " + item + swap(step);
			case HIT_OTHER -> "hit " + step.act().victim().type().replace("minecraft:", "");
			case USE -> step.launches() ? "launch with " + item : (step.act().ticks() > 1 ? "hold " : "use ") + item;
			case WEAR -> "put on " + item;
			case CHARGE -> "charge with " + item;
			case CART -> "shoot a TNT minecart" + where;
			case PLACE -> "place " + step.block().getName().getString() + where;
			case CLICK -> (item.isEmpty() ? "click" : "use " + item) + " on " + step.block().getName().getString() + where;
			case CLICK_ENTITY -> "use " + item + " on " + step.act().victim().type().replace("minecraft:", "");
			case DIG -> "break " + step.block().getName().getString() + where;
		};
	}
}
