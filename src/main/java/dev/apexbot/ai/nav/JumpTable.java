package dev.apexbot.ai.nav;

import dev.apexbot.ai.nav.JumpBody.Abilities;
import dev.apexbot.ai.nav.JumpPlanner.Move;
import dev.apexbot.ai.nav.JumpPlanner.Shape;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Every jump a player without effects can make from one block to another, and which blocks around have to be empty for it. Nothing
 * here is typed in by hand: when the game starts, {@link JumpPlanner} tries out all jumps up to {@link #FARTHEST} blocks.
 */
public final class JumpTable {
	/**
	 * @param cells the blocks the player flies through, as x, y, z, x, y, z..., seen from the one it starts at
	 * @param cost how much longer it takes than walking the same way
	 */
	public record Jump(Shape shape, int[] cells, float cost) {
	}

	private static final int FARTHEST = 6;
	private static final int HIGHEST = 1;
	private static final int DEEPEST = 3;
	/** Where in the block the bot may start its run: from as far back as it can stand to a bit before the front. */
	private static final double FIRST_START = -0.6;
	private static final double LAST_START = 0.2;
	private static final double START_STEP = 0.05;
	/** Jumps that work from fewer of those places than this are possible, but too hard to rely on. */
	private static final double ENOUGH_STARTS = 0.35;
	private static final float COST = 2.0F;
	private static final float NEO_COST = 4.0F;

	/** One list for each column that can be reached, highest landing first, and jumps around a wall last. */
	public static final Jump[][] JUMPS = findAll();

	private JumpTable() {
	}

	/** Java sets up a class when it is first used. Calling this at the start of the server keeps that from holding up a fight. */
	public static void prepare() {
	}

	/** The jump between two cells for which there is room, or null. */
	public static @Nullable Jump find(final Terrain terrain, final long from, final long to) {
		int x = BlockPos.getX(from);
		int y = BlockPos.getY(from);
		int z = BlockPos.getZ(from);
		for (Jump[] column : JUMPS) {
			for (Jump jump : column) {
				Shape shape = jump.shape;
				if (BlockPos.asLong(x + shape.dx(), y + shape.dy(), z + shape.dz()) == to && terrain.isFlyable(x, y, z, jump.cells)) {
					return jump;
				}
			}
		}

		return null;
	}

	// ---- Setting it up ----

	private static Jump[][] findAll() {
		List<Jump[]> columns = new ArrayList<>();
		for (int dx = 1; dx <= FARTHEST; dx++) {
			for (int dz = 0; dz <= dx; dz++) {
				List<Jump> column = new ArrayList<>();
				for (int dy = HIGHEST; dy >= -DEEPEST; dy--) {
					// The next block can be walked to
					if (dx > 1 || dz > 0) {
						addIfPossible(column, new Shape(dx, dy, dz, 0, 0));
					}

					if (dx > 1 && dz == 0) {
						addIfPossible(column, new Shape(dx, dy, 0, 0, 1));
						addIfPossible(column, new Shape(dx, dy, 0, 0, -1));
					}
				}

				if (!column.isEmpty()) {
					addAllDirections(columns, column, dx, dz);
				}
			}
		}

		return columns.toArray(Jump[][]::new);
	}

	/** A jump works the same in all directions, so one eighth of them is enough to try. */
	private static void addAllDirections(final List<Jump[]> columns, final List<Jump> column, final int dx, final int dz) {
		for (int swap = 0; swap < (dx == dz ? 1 : 2); swap++) {
			for (int signX = 1; signX >= -1; signX -= 2) {
				for (int signZ = 1; signZ >= (dz == 0 ? 1 : -1); signZ -= 2) {
					int first = signX;
					int second = signZ;
					boolean swapped = swap == 1;
					columns.add(column.stream().map(jump -> turn(jump, first, second, swapped)).toArray(Jump[]::new));
				}
			}
		}
	}

	private static Jump turn(final Jump jump, final int signX, final int signZ, final boolean swap) {
		int[] cells = jump.cells.clone();
		for (int i = 0; i < cells.length; i += 3) {
			int x = signX * jump.cells[i];
			int z = signZ * jump.cells[i + 2];
			cells[i] = swap ? z : x;
			cells[i + 2] = swap ? x : z;
		}

		Shape old = jump.shape;
		int dx = signX * old.dx();
		int dz = signZ * old.dz();
		int sideX = signX * old.sideX();
		int sideZ = signZ * old.sideZ();
		return new Jump(swap ? new Shape(dz, old.dy(), dx, sideZ, sideX) : new Shape(dx, old.dy(), dz, sideX, sideZ), cells, jump.cost);
	}

	private static void addIfPossible(final List<Jump> column, final Shape shape) {
		JumpPlanner.Space space = new NothingElse(shape);
		JumpPlanner planner = new JumpPlanner(Abilities.NORMAL, space, 0.0, 0.0, 0.0, shape);
		int starts = 0;
		List<Double> good = new ArrayList<>();
		for (double start = FIRST_START; start <= LAST_START; start += START_STEP) {
			starts++;
			if (planner.onGround(standing(start, shape)) != Move.BACK_UP) {
				good.add(start);
			}
		}

		if (good.size() >= starts * ENOUGH_STARTS) {
			JumpBody body = standing(good.get(good.size() / 2), shape);
			column.add(new Jump(shape, fly(planner, space, body, shape.dy()), shape.isNeo() ? NEO_COST : COST));
		}
	}

	private static JumpBody standing(final double start, final Shape shape) {
		return new JumpBody(start, 0.0, start * shape.dz() / shape.dx(), 0.0, 0.0, 0.0, true);
	}

	/** Goes through with it, and returns all blocks touched on the way, in that order. */
	private static int[] fly(final JumpPlanner planner, final JumpPlanner.Space space, final JumpBody body, final int dy) {
		IntArrayList cells = new IntArrayList();
		boolean jumped = false;
		while (!jumped || body.vy > 0.0 || body.y + body.vy > dy) {
			if (body.onGround) {
				boolean supported = space.isSupported(body.x, body.y, body.z);
				jumped = planner.onGround(body) == Move.JUMP;
				planner.tick(body, planner.run(body.x, body.z, jumped), jumped);
				body.onGround = supported && !jumped;
			} else {
				planner.tick(body, planner.inAir(body), false);
			}

			addTouched(body, cells);
		}

		return cells.toIntArray();
	}

	private static void addTouched(final JumpBody body, final IntArrayList cells) {
		// Blocks have their middle at whole numbers here
		for (int y = (int)Math.floor(body.y); y < body.y + JumpBody.HEIGHT; y++) {
			for (int x = (int)Math.round(body.x - JumpBody.HALF_WIDTH); x <= Math.round(body.x + JumpBody.HALF_WIDTH); x++) {
				for (int z = (int)Math.round(body.z - JumpBody.HALF_WIDTH); z <= Math.round(body.z + JumpBody.HALF_WIDTH); z++) {
					if (!contains(cells, x, y, z)) {
						cells.add(x);
						cells.add(y);
						cells.add(z);
					}
				}
			}
		}
	}

	private static boolean contains(final IntArrayList cells, final int x, final int y, final int z) {
		for (int i = 0; i < cells.size(); i += 3) {
			if (cells.getInt(i) == x && cells.getInt(i + 1) == y && cells.getInt(i + 2) == z) {
				return true;
			}
		}

		return false;
	}

	/** Nothing but the block to jump from and the one to land on. For a neo, also an endless wall in between. */
	private record NothingElse(Shape shape) implements JumpPlanner.Space {
		private static final double REACH = 0.5 + JumpBody.HALF_WIDTH;

		@Override
		public boolean isSupported(final double x, final double y, final double z) {
			return isOver(x, z, 0);
		}

		@Override
		public boolean isFree(final double x, final double y, final double z) {
			if (y < 0.0 && isOver(x, z, 0) || y < this.shape.dy() && Math.abs(x - this.shape.dx()) < REACH && Math.abs(z - this.shape.dz()) < REACH) {
				return false;
			}

			for (int wall = 1; this.shape.isNeo() && wall < this.shape.dx(); wall++) {
				if (isOver(x, z, wall)) {
					return false;
				}
			}

			return true;
		}

		private static boolean isOver(final double x, final double z, final int blockX) {
			return Math.abs(x - blockX) < REACH && Math.abs(z) < REACH;
		}
	}
}
