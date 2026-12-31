package dev.apexbot.build;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/** Finds things by place, without looking at those that are far away. */
final class Nearby<T> {
	/** Things are kept together by cubes, this many bits wide. */
	private static final int BITS = 3;

	private final Long2ObjectOpenHashMap<List<T>> cubes = new Long2ObjectOpenHashMap<>();

	private static long cubeOf(final BlockPos pos) {
		return BlockPos.asLong(pos.getX() >> BITS, pos.getY() >> BITS, pos.getZ() >> BITS);
	}

	/**
	 * Call this for every change.
	 *
	 * @param from where it was, or null if it is new
	 * @param to where it is now, or null if it is gone
	 */
	void move(final T thing, final @Nullable BlockPos from, final @Nullable BlockPos to) {
		if (from != null && to != null && cubeOf(from) == cubeOf(to)) {
			return;
		}

		if (from != null) {
			List<T> cube = this.cubes.get(cubeOf(from));
			if (cube != null && cube.remove(thing) && cube.isEmpty()) {
				this.cubes.remove(cubeOf(from));
			}
		}

		if (to != null) {
			this.cubes.computeIfAbsent(cubeOf(to), key -> new ArrayList<>()).add(thing);
		}
	}

	/** Whether the condition is true for anything that is at most so far away in each direction. It is also asked about some that are a little further away. */
	boolean isAny(final BlockPos center, final int reach, final Predicate<T> condition) {
		for (int x = center.getX() - reach >> BITS; x <= center.getX() + reach >> BITS; x++) {
			for (int y = center.getY() - reach >> BITS; y <= center.getY() + reach >> BITS; y++) {
				for (int z = center.getZ() - reach >> BITS; z <= center.getZ() + reach >> BITS; z++) {
					List<T> cube = this.cubes.get(BlockPos.asLong(x, y, z));
					if (cube != null) {
						for (T thing : cube) {
							if (condition.test(thing)) {
								return true;
							}
						}
					}
				}
			}
		}

		return false;
	}
}