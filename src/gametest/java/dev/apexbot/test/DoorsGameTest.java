package dev.apexbot.test;

import static dev.apexbot.test.ClimbGameTest.target;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;
import static dev.apexbot.test.CrystalGameTest.ground;

import dev.apexbot.ai.ApexBot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/** Bots go through doors and gates, and open them if they have to. */
public final class DoorsGameTest {
	private static final int SIZE = 16;
	private static final int WALL = 8;

	/** @param step how much higher the floor behind the wall is, with the door on it */
	private record Case(String name, Block door, Direction facing, boolean open, int step, boolean passes) {
	}

	private static final List<Case> CASES = List.of(
		new Case("DoorShut", Blocks.OAK_DOOR, Direction.SOUTH, false, 0, true),
		new Case("DoorOther", Blocks.SPRUCE_DOOR, Direction.NORTH, false, 0, true),
		new Case("DoorOpen", Blocks.OAK_DOOR, Direction.SOUTH, true, 0, true),
		new Case("DoorStep", Blocks.BIRCH_DOOR, Direction.NORTH, false, 1, true),
		new Case("DoorGate", Blocks.OAK_FENCE_GATE, Direction.SOUTH, false, 0, true),
		new Case("DoorIronOpen", Blocks.IRON_DOOR, Direction.SOUTH, true, 0, true),
		new Case("DoorIron", Blocks.IRON_DOOR, Direction.SOUTH, false, 0, false)
	);

	private static void put(final GameTestHelper helper, final Vec3 corner, final int x, final int y, final int z, final BlockState block) {
		helper.getLevel().setBlock(BlockPos.containing(corner).offset(x, y, z), block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	/** A wall from one side to the other, with only this door in it. */
	private static BlockPos wall(final GameTestHelper helper, final Vec3 corner, final Block door, final Direction facing, final boolean open, final int step) {
		for (int x = 1; x < SIZE; x++) {
			for (int y = 0; y < 6; y++) {
				put(helper, corner, x, y, WALL, Blocks.STONE.defaultBlockState());
			}

			for (int z = WALL + 1; step > 0 && z < SIZE; z++) {
				put(helper, corner, x, 0, z, Blocks.STONE.defaultBlockState());
			}
		}

		BlockState state = door.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing).setValue(BlockStateProperties.OPEN, open);
		put(helper, corner, 6, step, WALL, state);
		put(helper, corner, 6, step + 1, WALL, door instanceof DoorBlock ? state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER) : Blocks.AIR.defaultBlockState());
		return BlockPos.containing(corner).offset(6, step, WALL);
	}

	private static boolean isOpen(final GameTestHelper helper, final BlockPos door) {
		return helper.getLevel().getBlockState(door).getValue(BlockStateProperties.OPEN);
	}

	/** There and back again. */
	@GameTest(maxTicks = 700)
	public void goesThroughDoors(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<Vec3> corners = new ArrayList<>();
		List<BlockPos> doors = new ArrayList<>();
		int[] there = new int[CASES.size()];
		int[] back = new int[CASES.size()];
		int[] ticks = {0};
		for (Case one : CASES) {
			Vec3 corner = ground(helper, 200000 + 40 * bots.size(), SIZE);
			doors.add(wall(helper, corner, one.door, one.facing, one.open, one.step));
			ApexBot bot = dummy(helper, one.name, corner.add(11.5, 0, 3.5), "sword");
			run(helper, "apexbot gamerule pathfinding true " + one.name);
			run(helper, "apexbot gamerule doors true " + one.name);
			bots.add(bot);
			corners.add(corner);
		}

		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				for (int i = 0; i < bots.size(); i++) {
					Vec3 goal = corners.get(i).add(3.5, CASES.get(i).step, 13.5);
					helper.assertTrue(run(helper, "bot go " + goal.x + " " + goal.y + " " + goal.z + " " + bots.get(i).name()) == 1, "cannot go");
				}
			})
			.thenExecuteFor(500, () -> {
				ticks[0]++;
				for (int i = 0; i < bots.size(); i++) {
					Vec3 pos = bots.get(i).body().player().position().subtract(corners.get(i));
					if (there[i] == 0 && pos.z > 13.0 && !bots.get(i).orders().isTravelling()) {
						there[i] = ticks[0];
						Vec3 goal = corners.get(i).add(11.5, 0, 3.5);
						run(helper, "bot go " + goal.x + " " + goal.y + " " + goal.z + " " + bots.get(i).name());
					} else if (there[i] > 0 && back[i] == 0 && pos.z < 4.0 && !bots.get(i).orders().isTravelling()) {
						back[i] = ticks[0];
					}
				}
			})
			.thenExecute(() -> {
				log("doors: there after %s, back after %s", Arrays.toString(there), Arrays.toString(back));
				for (int i = 0; i < bots.size(); i++) {
					Case one = CASES.get(i);
					helper.assertValueEqual(back[i] > 0, one.passes, one.name + " came back");
					helper.assertValueEqual(isOpen(helper, doors.get(i)), one.passes, one.name + ": door open");
				}

				remove(bots.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	/** Many at once, and two clicks would close the door again. With the gamerule off, nobody opens it. */
	@GameTest(maxTicks = 700)
	public void chasesItsTargetThroughADoor(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		List<BlockPos> doors = new ArrayList<>();
		List<int[]> crews = List.of(new int[] {1, 1}, new int[] {8, 1}, new int[] {1, 0}, new int[] {1, 2});
		boolean[] hurt = new boolean[crews.size()];
		int[] flips = new int[crews.size()];
		boolean[] open = new boolean[crews.size()];
		for (int crew = 0; crew < crews.size(); crew++) {
			Vec3 corner = ground(helper, 201000 + 40 * crew, SIZE);
			doors.add(wall(helper, corner, Blocks.OAK_DOOR, Direction.SOUTH, false, 0));
			// The last one stands in the doorway
			ApexBot target = target(helper, "DoorTarget" + crew, corner.add(crew == 3 ? 6.5 : 10.5, 0, crew == 3 ? 9.5 : 13.5));
			targets.add(target);
			for (int i = 0; i < crews.get(crew)[0]; i++) {
				ApexBot bot = spawn(helper, "DoorChaser" + crew + "x" + i, corner.add(2.5 + 1.5 * i, 0, 3.5), "sword", "hard");
				run(helper, "apexbot gamerule pearling false " + bot.name());
				run(helper, "apexbot gamerule building false " + bot.name());
				run(helper, "apexbot gamerule doors " + (crews.get(crew)[1] > 0) + " " + bot.name());
				run(helper, "apexbot start " + bot.name() + " " + target.name());
				bots.add(bot);
			}
		}

		helper.startSequence()
			.thenExecuteFor(400, () -> {
				for (int crew = 0; crew < crews.size(); crew++) {
					hurt[crew] |= targets.get(crew).body().player().hurtTime > 0;
					boolean now = isOpen(helper, doors.get(crew));
					flips[crew] += now != open[crew] ? 1 : 0;
					open[crew] = now;
				}
			})
			.thenExecute(() -> {
				log("doors in fights: targets hit %s, doors opened or closed %s times", Arrays.toString(hurt), Arrays.toString(flips));
				for (int crew = 0; crew < crews.size(); crew++) {
					boolean allowed = crews.get(crew)[1] > 0;
					helper.assertValueEqual(hurt[crew], allowed, "crew " + crew + " hit its target");
					helper.assertValueEqual(flips[crew], allowed ? 1 : 0, "crew " + crew + ": how often the door was opened or closed");
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}
}