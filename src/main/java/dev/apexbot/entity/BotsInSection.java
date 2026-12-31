package dev.apexbot.entity;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.Continuation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Minecraft sorts entities into cubes of 16 blocks, and looks at everybody in there to find those who touch each other. That is fine for a few animals, but not
 * for hundreds of bots fighting in one place. So this also remembers in which column of 2 blocks each bot is. The answers are the same, only quicker.
 *
 * <p>Belongs to one such cube, and only exists while there are bots in it. See {@code EntitySectionMixin}.
 */
public final class BotsInSection<T extends EntityAccess> {
	private static final int CELL_SIZE = 2;
	private static final int CELLS = SectionPos.SECTION_SIZE / CELL_SIZE;
	/** Nobody in a cell reaches further out of it. */
	private static final double REACH = 0.5;
	/** For whoever is wider than that, for example with another scale. */
	private static final int TOO_WIDE = -1;
	/** With fewer bots than this, it is just as quick to look at all of them. */
	private static final int CROWD = 6;

	private static final EntityTypeTest<EntityAccess, EntityAccess> ANYONE = new EntityTypeTest<>() {
		@Override
		public EntityAccess tryCast(final EntityAccess entity) {
			return entity;
		}

		@Override
		public Class<? extends EntityAccess> getBaseClass() {
			return EntityAccess.class;
		}
	};

	private final int minX;
	private final int minZ;
	/** Everybody who is in no cell. */
	private final List<T> others = new ArrayList<>();
	@SuppressWarnings("unchecked")
	private final @Nullable List<T>[] cells = new List[CELLS * CELLS];
	private int bots;

	private BotsInSection(final T first) {
		this.minX = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(first.blockPosition().getX()));
		this.minZ = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(first.blockPosition().getZ()));
	}

	/**
	 * Call when somebody has come into the cube.
	 *
	 * @param known what this has returned the last time, or null
	 * @param all who is in there, including the new one
	 */
	public static <T extends EntityAccess> @Nullable BotsInSection<T> add(final @Nullable BotsInSection<T> known, final T entity, final Iterable<T> all) {
		if (known != null) {
			known.add(entity);
			return known;
		}

		if (!(entity instanceof FakeServerPlayer)) {
			return null;
		}

		BotsInSection<T> created = new BotsInSection<>(entity);
		all.forEach(created::add);
		return created;
	}

	/** Call when somebody has left the cube. */
	public static <T extends EntityAccess> @Nullable BotsInSection<T> remove(final @Nullable BotsInSection<T> known, final T entity) {
		if (known != null) {
			known.remove(entity);
		}

		return known == null || known.bots == 0 ? null : known;
	}

	private void add(final T entity) {
		int cell = TOO_WIDE;
		if (entity instanceof FakeServerPlayer bot) {
			this.bots++;
			cell = this.cellOf(bot);
			bot.setCrowd(this, cell);
		}

		this.cell(cell).add(entity);
	}

	private void remove(final T entity) {
		int cell = TOO_WIDE;
		if (entity instanceof FakeServerPlayer bot) {
			this.bots--;
			cell = bot.cell();
			bot.setCrowd(null, TOO_WIDE);
		}

		this.cell(cell).remove(entity);
	}

	@SuppressWarnings("unchecked")
	void moved(final FakeServerPlayer bot) {
		int cell = this.cellOf(bot);
		if (cell != bot.cell()) {
			this.cell(bot.cell()).remove(bot);
			this.cell(cell).add((T)bot);
			bot.setCrowd(this, cell);
		}
	}

	private int cellOf(final FakeServerPlayer bot) {
		return bot.getBbWidth() > 2.0 * REACH ? TOO_WIDE : clamp(cellAt(bot.getX(), this.minX)) * CELLS + clamp(cellAt(bot.getZ(), this.minZ));
	}

	private static int cellAt(final double position, final int min) {
		return Math.floorDiv(Mth.floor(position) - min, CELL_SIZE);
	}

	private static int clamp(final int cell) {
		return Math.clamp(cell, 0, CELLS - 1);
	}

	private List<T> cell(final int cell) {
		if (cell == TOO_WIDE) {
			return this.others;
		}

		if (this.cells[cell] == null) {
			this.cells[cell] = new ArrayList<>(4);
		}

		return this.cells[cell];
	}

	public boolean isCrowded() {
		return this.bots >= CROWD;
	}

	@SuppressWarnings("unchecked")
	public static <T extends EntityAccess> EntityTypeTest<T, T> anyone() {
		return (EntityTypeTest<T, T>)ANYONE;
	}

	/** Everybody of that type who touches the box. The same as in {@code EntitySection}. */
	public <U extends T> Continuation find(final EntityTypeTest<T, U> type, final AABB box, final AbortableIterationConsumer<? super U> found) {
		if (find(this.others, type, box, found)) {
			return Continuation.ABORT;
		}

		int maxX = Math.min(cellAt(box.maxX + REACH, this.minX), CELLS - 1);
		int maxZ = Math.min(cellAt(box.maxZ + REACH, this.minZ), CELLS - 1);
		for (int x = Math.max(cellAt(box.minX - REACH, this.minX), 0); x <= maxX; x++) {
			for (int z = Math.max(cellAt(box.minZ - REACH, this.minZ), 0); z <= maxZ; z++) {
				List<T> cell = this.cells[x * CELLS + z];
				if (cell != null && find(cell, type, box, found)) {
					return Continuation.ABORT;
				}
			}
		}

		return Continuation.CONTINUE;
	}

	/** @return whether to stop */
	private static <T extends EntityAccess, U extends T> boolean find(
		final List<T> entities, final EntityTypeTest<T, U> type, final AABB box, final AbortableIterationConsumer<? super U> found
	) {
		for (int i = 0; i < entities.size(); i++) {
			T entity = entities.get(i);
			if (entity.getBoundingBox().intersects(box)) {
				U wanted = type.tryCast(entity);
				if (wanted != null && found.accept(wanted).shouldAbort()) {
					return true;
				}
			}
		}

		return false;
	}
}