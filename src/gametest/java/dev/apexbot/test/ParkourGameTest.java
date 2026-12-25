package dev.apexbot.test;

import static dev.apexbot.test.ClimbGameTest.target;
import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;
import static dev.apexbot.test.CrystalGameTest.damage;
import static dev.apexbot.test.MinecartGameTest.clear;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.nav.JumpBody;
import dev.apexbot.ai.nav.JumpPlanner;
import dev.apexbot.ai.nav.JumpTable;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

/** Bots that have to jump over gaps to get to their target. Below is nothing, so every mistake is deadly. */
public final class ParkourGameTest {
	private static final int Y = 100;
	private static final int Z = 8000;
	private static final int SIZE = 60;

	/** One bot, its target at the end of the course, and when it first hit it. */
	private static final class Course {
		private final String name;
		private final ApexBot bot;
		private final ApexBot target;
		private long arrivedAfter = -1L;

		private Course(final String name, final ApexBot bot, final ApexBot target) {
			this.name = name;
			this.bot = bot;
			this.target = target;
		}

		/** With a sword, the hits count. The other modes may fight from further away, or in other ways. */
		private boolean hasArrived() {
			return damage(this.target).hits > 0 || !this.bot.mode().id().equals("sword") && this.bot.body().player().distanceTo(this.target.body().player()) < 6.0F;
		}
	}

	/** All the courses of one test, side by side and run at the same time. */
	private static final class Courses {
		private final GameTestHelper helper;
		private final String prefix;
		private int nextX;
		private final List<Course> all = new ArrayList<>();

		private Courses(final GameTestHelper helper, final String prefix, final int x) {
			this.helper = helper;
			this.prefix = prefix;
			this.nextX = x;
		}

		private void put(final BlockPos pos, final Block block) {
			this.helper.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		private void fill(final BlockPos from, final BlockPos to, final Block block) {
			BlockPos.betweenClosed(from, to).forEach(pos -> this.put(pos, block));
		}

		/** Clears the next place for a course, and returns the block in its middle. */
		private BlockPos place() {
			BlockPos middle = new BlockPos(this.nextX + SIZE / 2, Y, Z);
			BlockPos.betweenClosed(middle.offset(-SIZE / 2, -12, -SIZE / 2), middle.offset(SIZE / 2 - 1, 12, SIZE / 2 - 1)).forEach(pos -> {
				if (!this.helper.getLevel().getBlockState(pos).isAir()) {
					this.put(pos, Blocks.AIR);
				}
			});
			this.nextX += SIZE;
			return middle;
		}

		/** Single blocks that far apart, then a platform with the target at its far end. */
		private void jumps(final String name, final Rotation rotation, final int... offsets) {
			BlockPos start = this.place();
			BlockPos pos = start;
			this.put(pos, Blocks.STONE);
			for (int i = 0; i < offsets.length; i += 3) {
				pos = pos.offset(new BlockPos(offsets[i], offsets[i + 1], offsets[i + 2]).rotate(rotation));
				this.put(pos, Blocks.STONE);
			}

			this.fill(pos.offset(new BlockPos(0, 0, -1).rotate(rotation)), pos.offset(new BlockPos(6, 0, 1).rotate(rotation)), Blocks.STONE);
			this.start(name + " " + rotation.getSerializedName(), start, pos.offset(new BlockPos(5, 0, 0).rotate(rotation)));
		}

		/** One jump, onto the near end of a walkway one block wide. */
		private void oneJump(final JumpPlanner.Shape shape) {
			int dx = shape.dx();
			int dz = shape.dz();
			BlockPos start = this.place();
			BlockPos landing = start.offset(dx, shape.dy(), dz);
			Direction away = Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
			this.put(start, Blocks.STONE);
			this.fill(landing, landing.relative(away, 5), Blocks.STONE);
			for (int i = 1; shape.sideX() + shape.sideZ() != 0 && i < Math.abs(dx + dz); i++) {
				// Open on one side only
				BlockPos wall = start.relative(away, i);
				this.fill(wall.above(), wall.above(4).offset(-3 * shape.sideX(), 0, -3 * shape.sideZ()), Blocks.STONE);
			}

			this.start(shape.toString(), start, landing.relative(away, 5));
		}

		/** Puts a bot and its target on top of these blocks. */
		private Course start(final String name, final BlockPos from, final BlockPos to) {
			return this.start(name, from, to, "sword");
		}

		private Course start(final String name, final BlockPos from, final BlockPos to, final String kit) {
			String botName = this.prefix + this.all.size();
			ApexBot target = target(this.helper, botName + "T", Vec3.atBottomCenterOf(to.above()));
			ApexBot bot = spawn(this.helper, botName, Vec3.atBottomCenterOf(from.above()), kit, "medium");
			CombatGameTest.keepMode(this.helper, bot);
			// Neither flying nor falling
			clear(bot, Items.ELYTRA);
			clear(bot, Items.WIND_CHARGE);
			run(this.helper, "apexbot gamerule pearling false " + botName);
			run(this.helper, "apexbot gamerule building false " + botName);
			run(this.helper, "apexbot start " + botName + " " + target.name());
			Course course = new Course(name, bot, target);
			this.all.add(course);
			return course;
		}

		/** Succeeds once every bot has hit its target. */
		private void runAll(final int ticks) {
			long start = this.helper.getLevel().getGameTime();
			this.helper.onEachTick(() -> this.all.forEach(course -> {
				if (course.arrivedAfter < 0L && course.hasArrived()) {
					course.arrivedAfter = this.helper.getLevel().getGameTime() - start;
				}
			}));
			this.helper.startSequence()
				.thenWaitUntil(() -> this.helper.assertTrue(
					this.helper.getLevel().getGameTime() - start >= ticks || this.all.stream().allMatch(course -> course.arrivedAfter >= 0L), "not there yet"
				))
				.thenExecute(() -> {
					List<String> failed = new ArrayList<>();
					for (Course course : this.all) {
						log("parkour %s: %s", course.name, course.arrivedAfter < 0L ? "FAILED" : course.arrivedAfter + " ticks");
						if (course.arrivedAfter < 0L) {
							Vec3 off = course.bot.body().player().position().subtract(course.target.body().player().position());
							failed.add(course.name + " at " + off + " from the target: " + course.bot.describe().getString().lines().limit(8).toList());
						}

						remove(course.bot, course.target);
					}

					this.helper.assertTrue(failed.isEmpty(), String.join("\n", failed));
				})
				.thenSucceed();
		}
	}

	private static int[] repeat(final int times, final int dx, final int dy, final int dz) {
		int[] offsets = new int[3 * times];
		for (int i = 0; i < times; i++) {
			offsets[3 * i] = dx;
			offsets[3 * i + 1] = dy;
			offsets[3 * i + 2] = dz;
		}

		return offsets;
	}

	/** {@link JumpBody} has its own copy of the game's formulas. If an update changes those, this shows it. */
	@GameTest(maxTicks = 60)
	public void predictionsAreExact(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 31000, 30);
		ApexBot bot = dummy(helper, "Predicted", corner.add(3.5, 0, 3.5), "sword");
		Vec3 start = corner.add(3.5, 0, 3.5);
		JumpBody body = new JumpBody(start.x, start.y, start.z, 0.0, 0.0, 0.0, true);
		int[] tick = {0};
		double[] worst = {0.0};
		helper.startSequence()
			.thenIdle(5)
			.thenExecute(() -> bot.body().controls().look(-90.0F, 0.0F))
			.thenExecuteFor(40, () -> {
				if (tick[0] > 0) {
					boolean jump = tick[0] == 8;
					body.tick(JumpBody.Abilities.NORMAL, 1.0, 0.0, true, jump);
					if (body.y <= start.y) {
						body.y = start.y;
						body.vy = 0.0;
						body.onGround = true;
					}

					worst[0] = Math.max(worst[0], bot.body().player().position().distanceTo(new Vec3(body.x, body.y, body.z)));
				}

				tick[0]++;
				bot.body().controls().setInput(new Input(true, false, false, false, tick[0] == 8, false, true));
			})
			.thenExecute(() -> {
				log("predicted jump is off by %.4f blocks at most", worst[0]);
				helper.assertTrue(worst[0] < 0.02, "the prediction is off by " + worst[0]);
				remove(bot);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 900)
	public void jumpsStraight(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Straight", 32000);
		for (Rotation rotation : Rotation.values()) {
			for (int gap = 1; gap <= 4; gap++) {
				courses.jumps(gap + " apart", rotation, repeat(3, gap + 1, 0, 0));
			}

			courses.jumps("down", rotation, 3, -1, 0, 4, -2, 0, 5, -3, 0);
		}

		courses.runAll(800);
	}

	@GameTest(maxTicks = 900)
	public void jumpsDiagonally(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Diagonal", 36000);
		int[][] offsets = {{1, 1}, {2, 2}, {3, 3}, {4, 4}, {2, 1}, {3, 1}, {4, 1}, {3, 2}, {4, 2}, {4, 3}};
		for (int[] offset : offsets) {
			for (int side = -1; side <= 1; side += 2) {
				courses.jumps(offset[0] + " and " + side * offset[1], Rotation.values()[courses.all.size() % 4], repeat(3, offset[0], 0, side * offset[1]));
			}
		}

		courses.runAll(800);
	}

	@GameTest(maxTicks = 900)
	public void jumpsUp(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Up", 39000);
		int[][] offsets = {{2, 0}, {3, 0}, {4, 0}, {1, 1}, {2, 1}, {3, 1}, {2, 2}, {3, 2}};
		for (int[] offset : offsets) {
			courses.jumps(offset[0] + " and " + offset[1] + " and up", Rotation.values()[courses.all.size() % 4], repeat(3, offset[0], 1, offset[1]));
		}

		courses.jumps("up and down", Rotation.NONE, 3, 1, 0, 3, 0, 1, 4, -1, 0, 3, 1, 0);
		courses.runAll(800);
	}

	/** The table says what is possible, so a bot has to be able to do all of it. Each jump in one direction or another. */
	@GameTest(maxTicks = 900)
	public void makesEveryJumpInTheTable(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Table", 50000);
		int number = 0;
		for (int i = 0; i < JumpTable.JUMPS.length; i++) {
			for (JumpTable.Jump jump : JumpTable.JUMPS[i]) {
				// All directions of a jump are next to each other in the table
				if (number++ % 5 == 0 || jump.shape().sideX() + jump.shape().sideZ() != 0) {
					courses.oneJump(jump.shape());
				}
			}
		}

		log("%d jumps in the table, %d of them neos", number, courses.all.stream().filter(course -> course.name.matches(".*side.=-?1.*")).count());
		courses.runAll(800);
	}

	@GameTest(maxTicks = 1300)
	public void jumpsInEveryMode(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Mode", 70000);
		for (String kit : List.of("sword", "diamond_smp", "Mace", "CPVP", "tnt_minecart")) {
			BlockPos start = courses.place();
			// Bedrock, so that nobody blows up the way
			courses.fill(start.offset(-1, 0, -1), start.offset(1, 0, 1), Blocks.BEDROCK);
			courses.put(start.offset(4, 0, 0), Blocks.BEDROCK);
			courses.put(start.offset(7, 1, 1), Blocks.BEDROCK);
			courses.fill(start.offset(11, 0, -3), start.offset(19, 0, 5), Blocks.BEDROCK);
			courses.start(kit, start, start.offset(16, 0, 1), kit);
		}

		courses.runAll(1200);
	}

	/** Each bot is hurt at another moment, so some want to eat while they are running towards the edge. */
	@GameTest(maxTicks = 900)
	public void isNotInterruptedAtTheEdge(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Hungry", 76000);
		for (int i = 0; i < 40; i++) {
			courses.jumps("hurt after " + i, Rotation.values()[i % 4], i % 2 == 0 ? repeat(3, 1, 1, 1) : repeat(3, 3, 0, 0));
		}

		int[] tick = {0};
		helper.onEachTick(() -> {
			if (tick[0] < courses.all.size()) {
				courses.all.get(tick[0]).bot.body().player().setHealth(9.0F);
			}

			tick[0]++;
		});
		courses.runAll(800);
	}

	/** A step up from a single block, starting everywhere on its rim, where the middle of the bot is over nothing. */
	@GameTest(maxTicks = 400)
	public void getsUpFromTheRim(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Rim", 80000);
		for (double x = -0.75; x <= 0.2; x += 0.19) {
			for (double z = -0.75; z <= 0.76; z += 0.15) {
				BlockPos start = courses.place();
				courses.put(start, Blocks.STONE);
				courses.fill(start.offset(1, 1, 0), start.offset(7, 1, 2), Blocks.STONE);
				Course course = courses.start("from " + Math.round(100 * x) + " " + Math.round(100 * z), start, start.offset(6, 1, 1));
				Vec3 rim = Vec3.atBottomCenterOf(start.above()).add(x, 0.0, z);
				course.bot.body().player().teleportTo(rim.x, rim.y, rim.z);
			}
		}

		courses.runAll(200);
	}

	/** Potions change how far a jump goes, and the table knows nothing of that. */
	@GameTest(maxTicks = 900)
	public void jumpsWithEffects(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Effect", 71000);
		for (Holder<MobEffect> effect : List.of(MobEffects.SPEED, MobEffects.JUMP_BOOST, MobEffects.SLOW_FALLING)) {
			for (int gap = 1; gap <= 3; gap++) {
				courses.jumps(effect.getRegisteredName() + " " + gap + " apart", Rotation.NONE, repeat(3, gap + 1, 0, 0));
				courses.all.getLast().bot.body().player().addEffect(new MobEffectInstance(effect, 2000, 1));
			}
		}

		courses.runAll(800);
	}

	/** Around a gap it would be much further. */
	@GameTest(maxTicks = 400)
	public void takesTheShortcut(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Shortcut", 72000);
		BlockPos start = courses.place();
		courses.fill(start.offset(0, 0, 0), start.offset(2, 0, 20), Blocks.STONE);
		courses.fill(start.offset(3, 0, 18), start.offset(5, 0, 20), Blocks.STONE);
		courses.fill(start.offset(6, 0, 0), start.offset(12, 0, 20), Blocks.STONE);
		courses.start("shortcut", start, start.offset(11, 0, 0));
		courses.runAll(60);
	}

	/** A steep mountain. Its paths have gaps and end at cliffs, and the target is on the summit. */
	@GameTest(maxTicks = 1300)
	public void climbsAMountain(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Mountain", 73000);
		for (int seed = 0; seed < 6; seed++) {
			BlockPos foot = courses.place().offset(-10, -8, 0);
			RandomSource random = RandomSource.create(seed);
			BlockPos pos = foot;
			courses.fill(foot.offset(-4, 0, -4), foot.offset(1, 0, 4), Blocks.STONE);
			int turn = 1;
			for (int height = 1; height <= 12; height++) {
				// A ledge, then a gap to the next one, back and forth along the slope
				int length = 1 + random.nextInt(3);
				int gap = 2 + random.nextInt(2);
				boolean corner = Math.abs(pos.getZ() - foot.getZ() + turn * (gap + length)) > 9;
				BlockPos next = corner ? pos.offset(3, 1, 0) : pos.offset(0, 1, turn * gap);
				turn = corner ? -turn : turn;
				pos = next.offset(0, 0, turn * length);
				courses.fill(next, pos, Blocks.STONE);
				// The slope itself is too steep to walk
				courses.fill(next.offset(1, -1, 0), pos.offset(1, 0, 0), Blocks.STONE);
			}

			courses.fill(pos, pos.offset(4, 0, 2), Blocks.STONE);
			courses.start("mountain " + seed, foot, pos.offset(4, 0, 0));
		}

		courses.runAll(1200);
	}

	/** On a block two high, a target can be hit from the ground, but not from right below. */
	@GameTest(maxTicks = 400)
	public void hitsFromBelow(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Below", 74000);
		BlockPos start = courses.place();
		courses.fill(start.offset(-2, 0, -8), start.offset(14, 0, 8), Blocks.STONE);
		courses.fill(start.offset(9, 1, 0), start.offset(9, 2, 0), Blocks.STONE);
		courses.start("on a pillar", start, start.offset(9, 2, 0));
		courses.runAll(200);
	}

	@GameTest(maxTicks = 400)
	public void doesNotStandBelowTheTarget(final GameTestHelper helper) {
		Courses courses = new Courses(helper, "Under", 75000);
		BlockPos start = courses.place();
		courses.fill(start.offset(-8, 0, -8), start.offset(14, 0, 8), Blocks.STONE);
		courses.put(start.offset(6, 7, 0), Blocks.STONE);
		Course far = courses.start("far", start, start.offset(6, 7, 0));
		courses.put(start.offset(-6, 7, 0), Blocks.STONE);
		Course near = courses.start("right below", start.offset(-6, 0, 0), start.offset(-6, 7, 0));
		helper.startSequence()
			.thenIdle(100)
			.thenExecuteFor(100, () -> {
				for (Course course : List.of(far, near)) {
					double distance = course.bot.body().player().position().subtract(course.target.body().player().position()).horizontalDistance();
					helper.assertTrue(distance > 2.0 && distance < 5.0, course.name + ": " + distance + " blocks from below the target, " + course.bot.describe().getString());
				}
			})
			.thenExecute(() -> remove(far.bot, far.target, near.bot, near.target))
			.thenSucceed();
	}
}