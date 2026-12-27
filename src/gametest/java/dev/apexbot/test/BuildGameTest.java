package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.fill;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.build.BlockWork;
import dev.apexbot.build.Build;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.Builds;
import dev.apexbot.build.Selections;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Saving a selection, and having bots build it somewhere else. */
public final class BuildGameTest {
	private static final int FIELD = 40;
	/** From the original to the copy. */
	private static final int APART = 20;

	/** An empty field, whose corner is just above the ground. */
	private static BlockPos field(final GameTestHelper helper, final int x) {
		BlockPos corner = BlockPos.containing(arena(helper, x, FIELD));
		fill(helper, corner, corner.offset(FIELD, 24, FIELD), Blocks.AIR);
		ChunkPos.rangeClosed(ChunkPos.containing(corner), ChunkPos.containing(corner.offset(FIELD, 0, FIELD))).forEach(chunk -> helper.getLevel().setChunkForced(chunk.x(), chunk.z(), true));
		AABB around = AABB.encapsulatingFullBlocks(corner.offset(-20, -5, -20), corner.offset(FIELD + 20, 24, FIELD + 20));
		helper.onEachTick(() -> helper.getLevel().getEntitiesOfClass(Mob.class, around).forEach(Mob::discard));
		return corner;
	}

	private static BlockState block(final GameTestHelper helper, final String text) {
		try {
			return BlockStateParser.parseForBlock(helper.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK), text, false).blockState();
		} catch (CommandSyntaxException e) {
			throw new AssertionError(text, e);
		}
	}

	private static void set(final GameTestHelper helper, final BlockPos pos, final String text) {
		// Without telling the neighbours, so that half a door stays until the other half is there
		helper.getLevel().setBlock(pos, block(helper, text), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	private static ApexBot builder(final GameTestHelper helper, final String name, final Vec3 at, final GameType mode) {
		ApexBot bot = mod(helper).manager().spawned(dummy(helper, name, at, "").body(), false);
		bot.body().player().setGameMode(mode);
		return bot;
	}

	/** Whoever selects and saves. */
	private static ApexBot owner(final GameTestHelper helper, final String name, final BlockPos corner) {
		return builder(helper, name, Vec3.atBottomCenterOf(corner), GameType.CREATIVE);
	}

	/** Everyone who works on a build right now. */
	private static List<ApexBot> crew(final GameTestHelper helper, final String name) {
		return mod(helper).manager().all().stream().filter(bot -> bot.orders().site() != null && bot.orders().site().name().equals(name)).toList();
	}

	private static String names(final List<ApexBot> bots) {
		return String.join(" ", bots.stream().map(ApexBot::name).toList());
	}
	private static int save(final GameTestHelper helper, final ApexBot who, final BlockPos one, final BlockPos other, final String name) {
		mod(helper).selections().select(who.body().player(), one, true);
		mod(helper).selections().select(who.body().player(), other, false);
		return run(helper, "execute as " + who.name() + " run bot build save " + name);
	}

	private static int start(final GameTestHelper helper, final String name, final BlockPos center, final String mode, final int count) {
		return run(helper, "bot build start " + name + " " + center.getX() + " " + center.getY() + " " + center.getZ() + " " + mode + " " + count);
	}

	/** Remembers who has come, as soon as all are there. */
	private static void meet(final GameTestHelper helper, final String name, final int count, final List<ApexBot> bots) {
		List<ApexBot> now = crew(helper, name);
		helper.assertValueEqual(now.size(), count, "builders");
		bots.addAll(now);
	}

	/** They leave when they have finished. */
	private static boolean isOver(final List<ApexBot> bots) {
		return bots.stream().noneMatch(bot -> bot.body().isSpawned());
	}
	/** For the message when they take too long. */
	private static String doing(final List<ApexBot> bots) {
		return "still building: " + String.join(" | ", bots.stream().limit(4).map(bot -> bot.body().player().position() + " " + bot.describe().getString().replace('\n', ' ')).toList());
	}

	/** What differs between the original and the copy. Everything that is not right is logged. */
	private static int compare(final GameTestHelper helper, final String name, final BlockPos center) {
		Map<String, Integer> wrong = new TreeMap<>();
		int count = 0;
		for (Map.Entry<BlockPos, BlockState> block : mod(helper).builds().get(name).blocks().entrySet()) {
			BlockPos pos = center.offset(block.getKey());
			BlockWork.Step step = BlockWork.next(helper.getLevel(), pos, block.getValue());
			if (step.kind() != BlockWork.Kind.DONE) {
				count++;
				wrong.merge(block.getValue() + " at " + block.getKey().toShortString() + " is " + helper.getLevel().getBlockState(pos), 1, Integer::sum);
			}
		}

		log("%s: %d wrong after %d ticks %s", name, count, helper.getTick(), wrong.keySet());
		return count;
	}

	/** Blocks in the empty field around the copy that nobody asked for. Not even water may be there. */
	private static int strays(final GameTestHelper helper, final Crew crew) {
		int count = 0;
		for (BlockPos pos : BlockPos.betweenClosed(crew.center.offset(-8, 0, -8), crew.center.offset(8, 14, 8))) {
			BlockPos place = pos.subtract(crew.center);
			boolean isHalf = crew.build.blocks().get(place.below()) instanceof BlockState below && below.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || helper.getLevel().getBlockState(pos).is(BlockTags.BEDS)
				|| helper.getLevel().getBlockState(pos).is(Blocks.PISTON_HEAD);
			if (!helper.getLevel().getBlockState(pos).isAir() && !crew.build.blocks().containsKey(place) && !isHalf) {
				count++;
				log("%s: stray %s at %s", crew.name, helper.getLevel().getBlockState(pos), place.toShortString());
			}
		}

		return count;
	}

	/** Blocks whose state is not exactly what was saved. Only grass may have turned to dirt, or the other way round. */
	private static int inexact(final GameTestHelper helper, final Crew crew) {
		int count = 0;
		for (Map.Entry<BlockPos, BlockState> block : crew.build.blocks().entrySet()) {
			BlockState now = helper.getLevel().getBlockState(crew.center.offset(block.getKey()));
			boolean isGround = now.is(Blocks.DIRT) || now.is(Blocks.GRASS_BLOCK);
			if (!now.equals(block.getValue()) && !(isGround && BlockWork.isSame(now, block.getValue()))) {
				count++;
				log("%s: %s is %s instead of %s", crew.name, block.getKey().toShortString(), now, block.getValue());
			}
		}

		return count;
	}

	/** Blocks near the copy that nobody asked for. */
	private static int leftovers(final GameTestHelper helper, final String name, final BlockPos center) {
		Map<BlockPos, BlockState> blocks = mod(helper).builds().get(name).blocks();
		int count = 0;
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-8, 0, -8), center.offset(8, 14, 8))) {
			BlockState state = helper.getLevel().getBlockState(pos);
			boolean partOfOther = BlockWork.next(helper.getLevel(), pos, Blocks.AIR.defaultBlockState()).kind() == BlockWork.Kind.DONE || state.getBlock() == Blocks.WATER
				|| blocks.values().stream().anyMatch(wanted -> wanted.is(state.getBlock()) && !state.is(Blocks.DIRT));
			if (!partOfOther && !blocks.containsKey(pos.subtract(center))) {
				count++;
				log("%s: %s is left at %s", name, state, pos.subtract(center).toShortString());
			}
		}

		return count;
	}

	private static void finish(final GameTestHelper helper, final String name, final ApexBot owner) {
		run(helper, "bot build delete " + name);
		remove(owner);
	}
	/** A house with a bit of everything that is hard to place. */
	private static void house(final GameTestHelper helper, final BlockPos low) {
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 9; z++) {
				boolean wall = x == 0 || z == 0 || x == 8 || z == 8;
				boolean corner = (x == 0 || x == 8) && (z == 0 || z == 8);
				set(helper, low.offset(x, 0, z), wall ? "stone_bricks" : "oak_planks");
				for (int y = 1; y < 5; y++) {
					if (wall) {
						set(helper, low.offset(x, y, z), corner ? "oak_log[axis=y]" : y == 2 && (x + z) % 3 == 0 ? "glass" : "cobblestone");
					}
				}

				set(helper, low.offset(x, 5, z), wall && !corner ? "spruce_log[axis=" + (x == 0 || x == 8 ? "z" : "x") + "]" : "spruce_planks");
				String stairs = z == 0 ? "south" : z == 8 ? "north" : x == 0 ? "east" : "west";
				set(helper, low.offset(x, 6, z), wall ? "oak_stairs[facing=" + stairs + ",half=bottom]" : (x + z) % 2 == 0 ? "stone_slab[type=double]" : "stone_slab[type=bottom]");
			}
		}

		set(helper, low.offset(4, 1, 0), "oak_door[facing=south,half=lower,hinge=left,open=false]");
		set(helper, low.offset(4, 2, 0), "oak_door[facing=south,half=upper,hinge=left,open=false]");
		set(helper, low.offset(0, 1, 4), "spruce_door[facing=east,half=lower,hinge=right,open=true]");
		set(helper, low.offset(0, 2, 4), "spruce_door[facing=east,half=upper,hinge=right,open=true]");
		set(helper, low.offset(4, 4, 4), "lantern[hanging=true]");
		set(helper, low.offset(1, 3, 2), "wall_torch[facing=east]");
		set(helper, low.offset(7, 3, 6), "wall_torch[facing=west]");
		set(helper, low.offset(1, 1, 1), "chest[facing=south,type=left]");
		set(helper, low.offset(2, 1, 1), "chest[facing=south,type=right]");
		set(helper, low.offset(6, 1, 1), "red_bed[facing=north,part=head]");
		set(helper, low.offset(6, 1, 2), "red_bed[facing=north,part=foot]");
		set(helper, low.offset(7, 1, 7), "furnace[facing=west]");
		set(helper, low.offset(6, 1, 7), "crafting_table");
		set(helper, low.offset(6, 2, 7), "candle[candles=3]");
		set(helper, low.offset(7, 2, 7), "potted_poppy");
		set(helper, low.offset(1, 1, 7), "oak_stairs[facing=south,half=top]");
		set(helper, low.offset(2, 1, 7), "oak_slab[type=top]");
		set(helper, low.offset(3, 1, 7), "oak_trapdoor[facing=north,half=bottom,open=true]");
		set(helper, low.offset(4, 1, 4), "red_carpet");
		set(helper, low.offset(2, 1, 4), "repeater[facing=west,delay=3]");
		set(helper, low.offset(7, 1, 4), "ladder[facing=west]");
		set(helper, low.offset(7, 2, 4), "ladder[facing=west]");
		set(helper, low.offset(5, 2, 7), "stone_button[face=wall,facing=north]");
		set(helper, low.offset(4, 7, 4), "oak_fence");
		set(helper, low.offset(4, 8, 4), "torch");
		// Floats, with something below it
		set(helper, low.offset(1, 10, 1), "gold_block");
		set(helper, low.offset(1, 9, 1), "lantern[hanging=true]");
		// A pond on the roof, and wet things
		for (int x = 5; x < 8; x++) {
			for (int z = 5; z < 8; z++) {
				set(helper, low.offset(x, 7, z), x == 6 && z == 6 ? "water" : "stone_bricks");
			}
		}

		set(helper, low.offset(6, 8, 5), "stone_slab[type=bottom]");
		set(helper, low.offset(2, 7, 6), "sand");
		set(helper, low.offset(2, 8, 6), "sand");
		set(helper, low.offset(2, 7, 2), "oak_log[axis=x]");
	}

	@GameTest(maxTicks = 4000)
	public void buildsAHouseTogether(final GameTestHelper helper) {
		BlockPos corner = field(helper, 150000);
		BlockPos low = corner.offset(3, 0, 3);
		ApexBot owner = owner(helper, "Mason", corner);
		List<ApexBot> bots = new ArrayList<>();
		BlockPos center = low.offset(4 + APART, 0, 4);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				house(helper, low);
				int saved = save(helper, owner, low.offset(8, 10, 8), low, "test_house");
				helper.assertTrue(saved > 400, "saved " + saved);
				helper.assertValueEqual(start(helper, "test_house", center, "creative", 4), 4, "builders");
			})
			.thenWaitUntil(() -> meet(helper, "test_house", 4, bots))
			.thenExecute(() -> bots.forEach(bot -> helper.assertTrue(bot.body().player().isCreative() && !items(bot).contains(stack -> stack.is(Items.SCAFFOLDING)) && !bot.hasBrain(), bot.name() + " is not a creative builder")))
			.thenWaitUntil(() -> helper.assertTrue(isOver(bots), doing(bots)))
			.thenExecuteAfter(1, () -> {
				int wrong = compare(helper, "test_house", center);
				int left = leftovers(helper, "test_house", center);
				helper.assertTrue(wrong == 0, wrong + " blocks are wrong");
				helper.assertTrue(left == 0, left + " helper blocks are left");
				finish(helper, "test_house", owner);
			})
			.thenSucceed();
	}

	/** They are given everything. They have to climb, and clean up after themselves. */
	@GameTest(maxTicks = 6000)
	public void buildsInSurvivalMode(final GameTestHelper helper) {
		BlockPos corner = field(helper, 151000);
		BlockPos low = corner.offset(5, 0, 5);
		ApexBot owner = owner(helper, "Settler", corner);
		List<ApexBot> bots = new ArrayList<>();
		BlockPos center = low.offset(2 + APART, 0, 2);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				for (int x = 0; x < 5; x++) {
					for (int z = 0; z < 5; z++) {
						boolean wall = x == 0 || z == 0 || x == 4 || z == 4;
						for (int y = 0; y < 4; y++) {
							if (wall && !(x == 2 && z == 0 && y < 2)) {
								set(helper, low.offset(x, y, z), "cobblestone");
							}
						}

						set(helper, low.offset(x, 4, z), "oak_planks");
					}
				}

				save(helper, owner, low, low.offset(4, 4, 4), "test_hut");
				helper.assertValueEqual(start(helper, "test_hut", center, "survival", 2), 2, "builders");
			})
			.thenWaitUntil(() -> meet(helper, "test_hut", 2, bots))
			.thenExecute(() -> {
				for (ApexBot bot : bots) {
					helper.assertTrue(bot.body().player().gameMode() == GameType.SURVIVAL, bot.name() + " is not in survival mode");
					for (Item item : List.of(Items.COBBLESTONE, Items.OAK_PLANKS, Items.SCAFFOLDING, Items.DIAMOND_PICKAXE)) {
						helper.assertTrue(items(bot).contains(stack -> stack.is(item)), bot.name() + " has no " + item);
					}
				}
			})
			.thenWaitUntil(() -> helper.assertTrue(isOver(bots), doing(bots)))
			.thenExecuteAfter(1, () -> {
				int wrong = compare(helper, "test_hut", center);
				int left = leftovers(helper, "test_hut", center);
				helper.assertTrue(wrong == 0, wrong + " blocks are wrong");
				helper.assertTrue(left == 0, left + " helper blocks are left");
				finish(helper, "test_hut", owner);
			})
			.thenSucceed();
	}

	/** High walls, a roof and something that hangs in the air. Nothing they put up to climb on may go before the end, and all of it has to go then. */
	@GameTest(maxTicks = 9000)
	public void climbsOnScaffolding(final GameTestHelper helper) {
		BlockPos corner = field(helper, 155000);
		BlockPos low = corner.offset(5, 0, 5);
		ApexBot owner = owner(helper, "Rigger", corner);
		List<ApexBot> bots = new ArrayList<>();
		BlockPos center = low.offset(3 + APART, 0, 3);
		AABB around = new AABB(center).inflate(16.0);
		int[] scaffolding = new int[2];
		helper.onEachTick(() -> {
			List<ApexBot> crew = crew(helper, "test_tower");
			if (!crew.isEmpty() && !crew.getFirst().orders().site().describe().startsWith("taking away")) {
				int count = 0;
				for (BlockPos pos : BlockPos.betweenClosed(center.offset(-8, 0, -8), center.offset(8, 14, 8))) {
					count += helper.getLevel().getBlockState(pos).is(Blocks.SCAFFOLDING) ? 1 : 0;
				}

				scaffolding[1] += Math.max(0, scaffolding[0] - count);
				scaffolding[0] = Math.max(scaffolding[0], count);
			}
		});
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				for (BlockPos pos : BlockPos.betweenClosed(low, low.offset(6, 9, 6))) {
					int x = pos.getX() - low.getX();
					int z = pos.getZ() - low.getZ();
					boolean wall = x == 0 || z == 0 || x == 6 || z == 6;
					if (pos.getY() == low.getY() + 9 || wall && !(x == 3 && z == 0 && pos.getY() < low.getY() + 2)) {
						set(helper, pos, "stone_bricks");
					}
				}

				set(helper, low.offset(3, 12, 3), "gold_block");
				save(helper, owner, low, low.offset(6, 12, 6), "test_tower");
				helper.assertValueEqual(start(helper, "test_tower", center, "survival", 4), 4, "builders");
			})
			.thenWaitUntil(() -> meet(helper, "test_tower", 4, bots))
			.thenWaitUntil(() -> helper.assertTrue(isOver(bots), doing(bots)))
			.thenExecuteAfter(1, () -> {
				log("%d scaffolding at most, %d gone too early", scaffolding[0], scaffolding[1]);
				int wrong = compare(helper, "test_tower", center);
				int left = leftovers(helper, "test_tower", center);
				int drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around, drop -> drop.getItem().is(Items.SCAFFOLDING)).size();
				helper.assertTrue(wrong == 0, wrong + " blocks are wrong");
				helper.assertTrue(left == 0, left + " helper blocks are left");
				helper.assertTrue(drops == 0, drops + " scaffolding lies around");
				helper.assertTrue(scaffolding[0] > 0 && scaffolding[1] == 0, scaffolding[0] + " scaffolding, " + scaffolding[1] + " gone too early");
				finish(helper, "test_tower", owner);
			})
			.thenSucceed();
	}

	/** Some stop in the middle of it, others join, and the outcome is the same. */
	@GameTest(maxTicks = 3000)
	public void carriesOnAfterAStop(final GameTestHelper helper) {
		BlockPos corner = field(helper, 152000);
		BlockPos low = corner.offset(5, 0, 5);
		ApexBot owner = owner(helper, "Early", corner);
		List<ApexBot> first = new ArrayList<>();
		List<ApexBot> everyone = new ArrayList<>();
		List<ApexBot> last = new ArrayList<>();
		BlockPos center = low.offset(2 + APART, 0, 2);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				fill(helper, low, low.offset(5, 5, 5), Blocks.BRICKS);
				save(helper, owner, low, low.offset(5, 5, 5), "test_cube");
				start(helper, "test_cube", center, "creative", 2);
			})
			.thenWaitUntil(() -> meet(helper, "test_cube", 2, first))
			.thenExecuteAfter(60, () -> start(helper, "test_cube", center, "creative", 2))
			.thenWaitUntil(() -> meet(helper, "test_cube", 4, everyone))
			.thenExecute(() -> {
				helper.assertValueEqual(everyone.stream().map(bot -> bot.orders().site()).distinct().count(), 1L, "sites for the same build");
				run(helper, "bot stop " + names(first));
				helper.assertValueEqual(crew(helper, "test_cube").size(), 2, "builders after two have stopped");
			})
			.thenExecuteAfter(60, () -> {
				helper.assertTrue(!first.getFirst().body().player().getAbilities().flying, "still flies");
				run(helper, "bot stop " + names(everyone));
			})
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(!isOver(everyone), "left although they were only stopped");
				remove(everyone.toArray(ApexBot[]::new));
				start(helper, "test_cube", center, "creative", 2);
			})
			.thenWaitUntil(() -> meet(helper, "test_cube", 2, last))
			.thenWaitUntil(() -> helper.assertTrue(isOver(last), doing(last)))
			.thenExecuteAfter(1, () -> {
				helper.assertValueEqual(compare(helper, "test_cube", center), 0, "wrong blocks");
				finish(helper, "test_cube", owner);
			})
			.thenSucceed();
	}

	/** What a crowd costs, and that it is faster than a few. */
	@GameTest(maxTicks = 3000)
	public void buildsWithACrowd(final GameTestHelper helper) {
		BlockPos corner = field(helper, 153000);
		BlockPos low = corner.offset(3, 0, 3);
		ApexBot owner = owner(helper, "Crowd", corner);
		List<ApexBot> bots = new ArrayList<>();
		BlockPos center = low.offset(6 + APART, 0, 6);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				// A dome, most of it over nothing
				for (BlockPos pos : BlockPos.betweenClosed(low, low.offset(12, 7, 12))) {
					double distance = Math.sqrt(pos.distSqr(low.offset(6, 0, 6)));
					if (distance > 5.2 && distance < 6.6) {
						set(helper, pos, "white_concrete");
					}
				}

				save(helper, owner, low, low.offset(12, 7, 12), "test_dome");
				helper.assertValueEqual(start(helper, "test_dome", center, "creative", 20), 20, "builders");
			})
			.thenWaitUntil(() -> meet(helper, "test_dome", 20, bots))
			.thenWaitUntil(() -> helper.assertTrue(isOver(bots), doing(bots)))
			.thenExecuteAfter(1, () -> {
				log("%d blocks with 20 bots", mod(helper).builds().get("test_dome").blocks().size());
				helper.assertValueEqual(compare(helper, "test_dome", center), 0, "wrong blocks");
				helper.assertValueEqual(leftovers(helper, "test_dome", center), 0, "helper blocks left");
				finish(helper, "test_dome", owner);
			})
			.thenSucceed();
	}

	/** A build of a player, as it was saved. */
	private static Build saved(final GameTestHelper helper, final String name) {
		try (InputStream file = BuildGameTest.class.getResourceAsStream("/builds/" + name + ".json")) {
			Path folder = Files.createTempDirectory("apexbot-builds");
			Files.copy(file, folder.resolve(name + ".json"));
			return new Builds(folder, helper.getLevel().registryAccess()).get(name);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	/** One crew at work, and what it spends its time on. */
	private static final class Crew {
		private final String name;
		private final int size;
		private final BlockPos center;
		private final Build build;
		private final List<ApexBot> bots = new ArrayList<>();
		private BuildSite site;
		private int ticks;
		private int idle;
		private int going;
		private int clicking;

		private Crew(final String name, final int size, final BlockPos center, final Build build) {
			this.build = build;
			this.name = name;
			this.size = size;
			this.center = center;
		}

		private void watch(final GameTestHelper helper) {
			if (this.bots.isEmpty()) {
				List<ApexBot> now = crew(helper, this.name);
				if (now.size() == this.size) {
					this.bots.addAll(now);
					this.site = now.getFirst().orders().site();
				}

				return;
			}

			this.ticks += isOver(this.bots) ? 0 : 1;
			for (ApexBot bot : crew(helper, this.name)) {
				String doing = bot.describe().getString();
				if (doing.contains("going there")) {
					this.going++;
				} else if (doing.contains("clicks")) {
					this.clicking++;
				} else {
					this.idle++;
				}
			}
		}
	}

	/** No way in or out once it is finished. */
	private static Build box() {
		Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		for (BlockPos pos : BlockPos.betweenClosed(-3, 0, -3, 3, 5, 3)) {
			boolean inside = Math.abs(pos.getX()) < 3 && Math.abs(pos.getZ()) < 3 && pos.getY() > 0 && pos.getY() < 5;
			if (!inside) {
				blocks.put(pos.immutable(), Blocks.STONE_BRICKS.defaultBlockState());
			}
		}

		blocks.put(new BlockPos(0, 1, 0), Blocks.TORCH.defaultBlockState());
		return new Build(new Vec3i(7, 6, 7), blocks);
	}

	/** Everything that has a direction in all of its directions, and redstone that is switched on. */
	private static void machine(final GameTestHelper helper, final BlockPos low) {
		for (BlockPos pos : BlockPos.betweenClosed(low, low.offset(12, 0, 12))) {
			set(helper, pos, "smooth_stone");
		}

		String[] all = {"north", "south", "east", "west", "up", "down"};
		String[] sixWays = {"piston", "dispenser", "barrel", "observer", "end_rod"};
		for (int i = 0; i < sixWays.length; i++) {
			for (int side = 0; side < all.length; side++) {
				set(helper, low.offset(2 * side, 1, 2 * i), sixWays[i] + "[facing=" + all[side] + "]");
			}
		}

		String[] flat = {"white_glazed_terracotta", "comparator", "furnace", "oak_stairs", "lectern", "anvil"};
		for (int i = 0; i < flat.length; i++) {
			for (int side = 0; side < 4; side++) {
				set(helper, low.offset(2 * i, 2 * (side / 2) + 1, 10 + 2 * (side % 2)), flat[i] + "[facing=" + all[side] + "]");
				set(helper, low.offset(2 * i, 2, 10 + 2 * (side % 2)), "smooth_stone");
			}
		}

		for (int i = 0; i < 4; i++) {
			set(helper, low.offset(12, 1, 2 * i), "oak_sign[rotation=" + (4 * i + 1) + "]");
			set(helper, low.offset(11, 1, 2 * i + 1), "hopper[facing=" + all[i] + "]");
			set(helper, low.offset(1 + 2 * i, 1, 1), "note_block[note=" + (3 * i + 2) + "]");
		}

		// A piston held out by a lever, one by a block of redstone, and a lamp at the end of a wire that bends
		BlockPos on = low.offset(0, 6, 0);
		for (BlockPos pos : BlockPos.betweenClosed(on, on.offset(12, 0, 6))) {
			helper.getLevel().setBlock(pos, block(helper, "smooth_stone"), Block.UPDATE_ALL);
		}

		String[] live = {
			"3 1 1 gold_block", "0 1 1 stone", "0 2 1 lever[face=floor,facing=north,powered=true]", "1 1 1 sticky_piston[facing=east]", "5 1 1 redstone_block", "6 1 1 piston[facing=up]",
			"10 1 1 redstone_block", "10 1 2 redstone_wire", "10 1 3 redstone_wire", "9 1 3 redstone_wire", "8 1 3 repeater[facing=east,delay=3]", "7 1 3 redstone_lamp", "4 1 5 stone",
			"4 1 4 redstone_wall_torch[facing=north]", "4 1 3 redstone_wire"
		};
		for (String line : live) {
			String[] words = line.split(" ");
			BlockPos pos = on.offset(Integer.parseInt(words[0]), Integer.parseInt(words[1]), Integer.parseInt(words[2]));
			BlockState state = block(helper, words[3]);
			helper.getLevel().setBlock(pos, state, Block.UPDATE_ALL);
			helper.getLevel().neighborChanged(pos, state.getBlock(), null);
		}
	}

	/** Pistons that are extended stay that way, and nothing gets pushed around while it is being built. */
	@GameTest(maxTicks = 6000)
	public void buildsWorkingRedstone(final GameTestHelper helper) {
		BlockPos low = field(helper, 158000).offset(5, 0, 5);
		ApexBot owner = owner(helper, "Engineer", low.offset(-4, 0, -4));
		List<Crew> crews = new ArrayList<>();
		helper.onEachTick(() -> crews.forEach(crew -> crew.watch(helper)));
		helper.startSequence()
			.thenExecuteAfter(5, () -> machine(helper, low))
			.thenWaitUntil(() -> {
				helper.assertTrue(helper.getLevel().getBlockState(low.offset(1, 7, 1)).getValue(BlockStateProperties.EXTENDED), "the piston of the original is not extended");
				helper.assertTrue(helper.getLevel().getBlockState(low.offset(7, 7, 3)).getValue(BlockStateProperties.LIT), "the lamp of the original is off");
			})
			.thenExecuteAfter(40, () -> {
				helper.assertTrue(save(helper, owner, low, low.offset(12, 9, 12), "test_machine") > 300, "not saved");
				for (String crew : List.of("creative 1", "creative 4", "creative 10", "survival 3")) {
					BlockPos center = field(helper, 158100 + 100 * crews.size()).offset(20, 0, 20);
					String[] words = crew.split(" ");
					String name = "test_machine_" + words[0] + words[1];
					Build build = mod(helper).builds().get("test_machine");
					mod(helper).builds().put(name, build);
					crews.add(new Crew(name, Integer.parseInt(words[1]), center, build));
					start(helper, name, center, words[0], Integer.parseInt(words[1]));
				}
			})
			.thenWaitUntil(() -> crews.forEach(crew -> helper.assertTrue(!crew.bots.isEmpty() && isOver(crew.bots), crew.name + " " + doing(crew.bots))))
			.thenExecuteAfter(20, () -> {
				int wrong = check(helper, crews);
				finish(helper, "test_machine", owner);
				helper.assertTrue(wrong == 0, wrong + " blocks are wrong");
			})
			.thenSucceed();
	}

	/** Compares everything that was built with what was saved. */
	private static int check(final GameTestHelper helper, final List<Crew> crews) {
		int wrong = 0;
		for (Crew crew : crews) {
			int all = Math.max(1, crew.idle + crew.going + crew.clicking);
			// One block without a click is bad luck, but more than that is a bug
			wrong += inexact(helper, crew) + strays(helper, crew) + Math.max(0, crew.site.putInDirectly() - 1);
			log("%s: %d ticks, %d put in directly, idle %d%%, going %d%%, clicking %d%%", crew.name, crew.ticks, crew.site.putInDirectly(), 100 * crew.idle / all, 100 * crew.going / all, 100 * crew.clicking / all);
			run(helper, "bot build delete " + crew.name);
		}

		return wrong;
	}

	/** Builds of a player: a door with 14 pistons that all have to face the right way, and a house. */
	@GameTest(maxTicks = 9000)
	public void buildsExactlyWhatWasSaved(final GameTestHelper helper) {
		List<Crew> crews = new ArrayList<>();
		for (String build : List.of("flushdoor", "house", "box")) {
			for (String crew : List.of("creative 1", "creative 4", "creative 10", "survival 1", "survival 4")) {
				BlockPos center = field(helper, 160000 + 100 * crews.size()).offset(20, 0, 20);
				String[] words = crew.split(" ");
				String name = "test_" + build + "_" + words[0] + words[1];
				Build what = build.equals("box") ? box() : saved(helper, build);
				mod(helper).builds().put(name, what);
				crews.add(new Crew(name, Integer.parseInt(words[1]), center, what));
				start(helper, name, center, words[0], Integer.parseInt(words[1]));
			}
		}

		helper.onEachTick(() -> crews.forEach(crew -> crew.watch(helper)));
		helper.startSequence()
			.thenWaitUntil(() -> crews.forEach(crew -> helper.assertTrue(!crew.bots.isEmpty() && isOver(crew.bots) || helper.getTick() > 8900, crew.name + " " + doing(crew.bots))))
			.thenExecuteAfter(1, () -> {
				int wrong = check(helper, crews);
				helper.assertTrue(wrong == 0, wrong + " blocks are wrong");
			})
			.thenSucceed();
	}

	/** Halls with floors over nothing, towers whose tops stick out, a mast, and a ring in the air. */
	private static Build castle() {
		Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState wood = Blocks.OAK_PLANKS.defaultBlockState();
		for (BlockPos pos : BlockPos.betweenClosed(-19, 0, -19, 19, 28, 19)) {
			int y = pos.getY();
			int far = Math.max(Math.abs(pos.getX()), Math.abs(pos.getZ()));
			int tower = Math.max(Math.abs(Math.abs(pos.getX()) - 14), Math.abs(Math.abs(pos.getZ()) - 14));
			boolean mast = pos.getX() == 0 && pos.getZ() == 0;
			boolean arm = y == 24 && (pos.getX() == 0 || pos.getZ() == 0) && far <= 6;
			BlockState block = null;
			if (tower == 4 && y < 22 || tower == 5 && y == 22 || tower <= 4 && y == 23) {
				block = stone;
			} else if (far == 14 && y < 14 && tower > 4) {
				block = stone;
			} else if (far <= 14 && y == 0 || far < 14 && y == 7 && tower > 4) {
				block = wood;
			} else if (far <= 16 && y == 14 && tower > 4) {
				block = wood;
			} else if (mast && y > 14 || arm || y == 19 && far == 8) {
				block = stone;
			} else if (y == 13 && far < 14 && tower > 4 && pos.getX() % 4 == 0 && pos.getZ() % 4 == 0) {
				block = Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);
			}

			if (block != null) {
				blocks.put(pos.immutable(), block);
			}
		}

		return new Build(new Vec3i(39, 29, 39), blocks);
	}

	/** Until the end, most of a big crew has to have something to do. */
	@GameTest(maxTicks = 3000)
	public void keepsABigCrewBusy(final GameTestHelper helper) {
		BlockPos corner = BlockPos.containing(arena(helper, 170000, 60));
		fill(helper, corner, corner.offset(60, 34, 60), Blocks.AIR);
		ChunkPos.rangeClosed(ChunkPos.containing(corner), ChunkPos.containing(corner.offset(60, 0, 60))).forEach(chunk -> helper.getLevel().setChunkForced(chunk.x(), chunk.z(), true));
		BlockPos center = corner.offset(30, 0, 30);
		Build build = castle();
		mod(helper).builds().put("test_castle", build);
		Crew crew = new Crew("test_castle", 100, center, build);
		int[] before = new int[4];
		helper.startSequence()
			.thenExecuteAfter(5, () -> helper.assertValueEqual(start(helper, "test_castle", center, "creative", 100), 100, "builders"))
			.thenWaitUntil(() -> {
				crew.watch(helper);
				if (crew.ticks % 100 == 0 && crew.site != null) {
					log("castle after %d: %.1f ms per tick, %s, idle %d, going %d, clicking %d", crew.ticks, helper.getLevel().getServer().getAverageTickTimeNanos() / 1.0E6, crew.site.describe(), (crew.idle - before[0]) / 100, (crew.going - before[1]) / 100, (crew.clicking - before[2]) / 100);
					before[0] = crew.idle;
					before[1] = crew.going;
					before[2] = crew.clicking;
				}

				helper.assertTrue(!crew.bots.isEmpty() && isOver(crew.bots), doing(crew.bots));
			})
			.thenExecuteAfter(1, () -> {
				log("castle: %d blocks in %d ticks", build.blocks().size(), crew.ticks);
				int wrong = check(helper, List.of(crew));
				helper.assertTrue(wrong == 0, wrong + " blocks are wrong");
			})
			.thenSucceed();
	}
	@GameTest
	public void selectsWithAnyItem(final GameTestHelper helper) throws IOException {
		Path file = Files.createTempDirectory("apexbot-tool").resolve("build_tool.json");
		helper.assertTrue(new Selections(file).toolName().contains("wooden axe"), "the default");
		helper.assertTrue(new Selections(file).setTool(Items.BLAZE_ROD) && new Selections(file).toolName().contains("Blaze Rod"), "not remembered: " + new Selections(file).toolName());
		Files.writeString(file, "{\"item\": \"no such item\"}");
		helper.assertTrue(new Selections(file).toolName().contains("wooden axe"), "a wrong item in the file");
		helper.assertValueEqual(run(helper, "bot build tool_item set air"), 0, "an empty hand");
		helper.assertValueEqual(run(helper, "bot build tool_item set nonsense"), 0, "an item that does not exist");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void keepsBuildsInFiles(final GameTestHelper helper) throws IOException {
		BlockPos corner = field(helper, 154000);
		ApexBot who = builder(helper, "Drawer", Vec3.atBottomCenterOf(corner.offset(2, 0, 2)), GameType.CREATIVE);
		Path folder = Files.createTempDirectory("apexbot-builds");
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				helper.assertValueEqual(run(helper, "execute as Drawer run bot build save test_none"), 0, "saved without a selection");
				helper.assertValueEqual(save(helper, who, corner.offset(5, 0, 5), corner.offset(9, 2, 9), "test_none"), 0, "saved air");
				set(helper, corner.offset(5, 0, 5), "oak_stairs[facing=west,half=top]");
				set(helper, corner.offset(8, 2, 9), "stone");
				set(helper, corner.offset(7, 0, 7), "nether_portal[axis=x]");
				helper.assertValueEqual(save(helper, who, corner.offset(5, 0, 5), corner.offset(9, 2, 9), "Test_Two"), 2, "blocks");
				Build build = mod(helper).builds().get("test_two");
				helper.assertTrue(block(helper, "stone").equals(build.blocks().get(new BlockPos(1, 2, 2))), "not measured from the center: " + build.blocks());
				helper.assertTrue(block(helper, "oak_stairs[facing=west,half=top]").equals(build.blocks().get(new BlockPos(-2, 0, -2))), "stairs: " + build.blocks());
				Builds files = new Builds(folder, helper.getLevel().registryAccess());
				helper.assertTrue(files.put("Same", build), "not saved");
				helper.assertValueEqual(new Builds(folder, helper.getLevel().registryAccess()).get("same"), build, "what was read");
				try {
					Files.writeString(folder.resolve("old.json"), "{\"kind\": \"build\", \"facing\": \"east\", \"frames\": [], \"actions\": []}");
				} catch (IOException e) {
					throw new AssertionError(e);
				}

				helper.assertTrue(files.get("old") == null && files.problem("old").contains("older version"), "old file: " + files.problem("old"));
				helper.assertValueEqual(run(helper, "bot build info test_two"), 2, "/bot build info");
				helper.assertTrue(run(helper, "bot build list") >= 1, "/bot build list");
				helper.assertValueEqual(run(helper, "bot build start test_two " + corner.getX() + " 5000 " + corner.getZ() + " creative 2"), 0, "builders above the world");
				helper.assertValueEqual(run(helper, "bot build start test_two " + corner.getX() + " " + corner.getY() + " " + corner.getZ() + " spectator 2"), 0, "builders in spectator mode");
				helper.assertValueEqual(run(helper, "bot build delete test_two"), 1, "deleted");
				helper.assertTrue(!mod(helper).builds().contains("test_two"), "still there");
				remove(who);
			})
			.thenSucceed();
	}
}
