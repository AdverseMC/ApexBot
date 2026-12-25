package dev.apexbot.test;

import dev.apexbot.entity.FakeServerPlayer;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SimpleExplosionDamageCalculator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.PotentSulfurBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.PotentSulfurState;

final class Scenarios {
	/** Wind charges never fly perfectly straight, so no two launches are the same. */
	private static final double WIND_CHARGE_SPREAD = 0.3;

	private Scenarios() {
	}

	private static Scenario scenario(final String name) {
		return new Scenario(name);
	}

	static List<Scenario> all() {
		return List.of(
			// Ground movement
			scenario("walk and stop").hold(30, "forward").hold(15, ""),
			scenario("walk backwards and sideways").hold(10, "back").hold(10, "left").hold(10, "right back").hold(10, ""),
			scenario("sprint and stop").hold(30, "forward sprint").hold(15, ""),
			scenario("diagonal sprint").hold(12, "forward left sprint").hold(12, "forward right sprint").hold(10, ""),
			scenario("sneak").hold(25, "forward sneak").hold(10, "forward left sneak").hold(10, ""),
			scenario("sprint, then sneak").hold(15, "forward sprint").hold(15, "forward sprint sneak").hold(15, "forward sprint").hold(10, ""),
			scenario("sprint with speed II").prepare(player -> effect(player, new MobEffectInstance(MobEffects.SPEED, 600, 1))).hold(25, "forward sprint").hold(10, ""),
			scenario("too hungry to sprint").prepare(player -> player.getFoodData().setFoodLevel(4)).hold(20, "forward sprint").hold(10, ""),
			scenario("turning while sprinting")
				.hold(8, "forward sprint", -90.0F, 0.0F).hold(8, "forward sprint", -60.0F, 10.0F).hold(8, "forward sprint", -120.0F, -20.0F).hold(8, "", 30.0F, 0.0F),

			// Jumping
			scenario("jump on the spot").hold(1, "jump").hold(20, ""),
			scenario("hold jump").hold(40, "jump").hold(15, ""),
			scenario("sprint-jumping").hold(5, "forward sprint").hold(45, "forward sprint jump").hold(20, ""),
			scenario("air strafing")
				.hold(8, "forward sprint").hold(1, "forward sprint jump").hold(4, "forward left sprint", -110.0F, 0.0F).hold(4, "right", -70.0F, 0.0F).hold(12, "back"),
			scenario("jump with jump boost II").prepare(player -> effect(player, new MobEffectInstance(MobEffects.JUMP_BOOST, 600, 1))).hold(1, "jump").hold(25, ""),
			scenario("slow falling").prepare(player -> effect(player, new MobEffectInstance(MobEffects.SLOW_FALLING, 600, 0))).hold(30, "jump forward").hold(20, ""),

			// Falling
			scenario("falling 12 blocks").startHeight(12).course(c -> c.set(0, 11, 0, Blocks.STONE.defaultBlockState())).hold(50, "forward").hold(10, ""),
			scenario("falling onto slime").startHeight(8)
				.course(c -> {
					c.floor(Blocks.SLIME_BLOCK);
					c.set(0, 7, 0, Blocks.STONE.defaultBlockState());
				})
				.hold(8, "forward").hold(70, ""),

			// Obstacles
			scenario("running into a wall").course(c -> c.fill(6, 0, -5, 6, 3, 5, Blocks.STONE)).hold(35, "forward sprint").hold(10, ""),
			scenario("sliding along a wall").course(c -> c.fill(0, 0, 2, 40, 3, 2, Blocks.STONE)).hold(40, "forward sprint", -84.0F, 0.0F).hold(10, ""),
			scenario("slabs and stairs")
				.course(c -> {
					c.fill(5, 0, -5, 7, 0, 5, Blocks.STONE_SLAB);
					c.fill(8, 0, -5, 8, 0, 5, Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
					c.fill(9, 0, -5, 14, 0, 5, Blocks.STONE);
				})
				.hold(45, "forward sprint").hold(10, ""),
			scenario("sneaking at an edge").startHeight(3).course(c -> c.fill(-2, 2, -2, 2, 2, 2, Blocks.STONE)).hold(50, "forward sneak").hold(20, "forward left sneak").hold(5, ""),
			scenario("sneaking under a low ceiling").course(c -> {
				c.fill(3, 1, -5, 8, 1, 5, Blocks.STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP));
			}).hold(50, "forward sneak").hold(60, "forward sprint").hold(10, ""),
			// stateMismatches: the real client flickers, because the server repeats its previous "sprinting" flag back to it one tick late
			scenario("walking into a low ceiling").stateMismatches(2).course(c -> c.fill(3, 1, -5, 8, 1, 5, Blocks.STONE)).hold(30, "forward sneak").hold(30, "forward sprint").hold(10, ""),

			// Special blocks
			scenario("ice").course(c -> c.floor(Blocks.ICE)).hold(30, "forward sprint").hold(30, ""),
			scenario("sprint-jumping on ice").course(c -> c.floor(Blocks.PACKED_ICE)).hold(35, "forward sprint jump").hold(15, ""),
			scenario("soul sand").course(c -> c.floor(Blocks.SOUL_SAND)).hold(30, "forward sprint").hold(10, ""),
			scenario("honey").course(c -> c.floor(Blocks.HONEY_BLOCK)).hold(30, "forward sprint jump").hold(10, ""),
			scenario("cobweb").course(c -> c.fill(4, 0, -5, 6, 1, 5, Blocks.COBWEB)).hold(50, "forward sprint").hold(15, "forward jump"),
			scenario("ladder")
				.course(c -> {
					c.fill(2, 0, -1, 2, 8, 1, Blocks.STONE);
					c.fill(1, 0, 0, 1, 8, 0, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
				})
				.hold(35, "forward").hold(12, "sneak").hold(12, "").hold(10, "jump").hold(30, "back"),

			// Water
			scenario("wading").course(c -> c.fill(3, -1, -4, 20, -1, 4, Blocks.WATER)).hold(50, "forward sprint").hold(15, ""),
			scenario("swimming")
				.course(Scenarios::pool)
				.hold(10, "forward").hold(20, "forward sprint", Scenario.FORWARD, 40.0F).hold(30, "forward sprint").hold(20, "forward sprint", Scenario.FORWARD, -50.0F).hold(10, ""),
			scenario("floating and sinking").course(Scenarios::pool).hold(12, "forward").hold(15, "sneak").hold(30, "jump").hold(15, ""),

			// Geysers of the sulfur springs
			scenario("standing on a geyser")
				.course(c -> {
					geyser(c, 0, 3, 3, 0, 1);
					c.fill(4, 0, -5, 4, 2, 5, Blocks.STONE);
				})
				.hold(16, "forward").hold(80, ""),
			scenario("running over geysers").course(c -> geyser(c, 0, 5, 9, 2, 1)).hold(50, "forward sprint").hold(30, ""),
			scenario("jumping on a deep geyser").startHeight(4)
				.course(c -> {
					c.fill(-5, 0, -5, 40, 3, 5, Blocks.STONE);
					geyser(c, 4, 4, 6, 1, 4);
				})
				.hold(18, "forward jump").hold(60, "").hold(40, "back sprint").hold(30, ""),
			scenario("gliding over a geyser").startHeight(14)
				.course(c -> {
					geyser(c, 2, 6, 14, 2, 3);
					c.fill(-1, 13, -1, 0, 13, 1, Blocks.STONE);
				})
				.prepare(player -> player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA)))
				.hold(14, "forward").hold(2, "jump").hold(40, "", -90.0F, 25.0F),
			// Gliding
			scenario("elytra").startHeight(30)
				.course(c -> c.fill(-1, 29, -1, 0, 29, 1, Blocks.STONE))
				.prepare(player -> player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA)))
				.hold(14, "forward").hold(2, "jump").hold(20, "", -90.0F, 30.0F).hold(15, "", -100.0F, -20.0F).hold(10, "", -80.0F, 20.0F),
			scenario("elytra with a firework").startHeight(20)
				.course(c -> c.fill(-1, 19, -1, 0, 19, 1, Blocks.STONE))
				.prepare(player -> player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA)))
				.hold(14, "forward").hold(2, "jump").hold(4, "", -90.0F, 20.0F).then(firework()).hold(10, "", -90.0F, 20.0F).hold(8, "", -110.0F, -40.0F)
				.then(noFireworks()).hold(8, "", -90.0F, 30.0F),

			// Being hit
			scenario("hit while standing").then(hit(1.5, 0.0, false)).hold(25, ""),
			scenario("sprint-hit while standing").then(hit(1.5, 0.0, true)).hold(30, ""),
			scenario("sprint-hit from an angle").then(hit(1.5, 1.0, true)).hold(30, ""),
			scenario("hit while running at the attacker").hold(15, "forward sprint").then(hit(2.0, 0.0, false)).hold(12, "forward sprint").hold(10, ""),
			scenario("sprint-hit while running at the attacker").hold(15, "forward sprint").then(hit(2.0, 0.0, true)).hold(15, "forward sprint").hold(10, ""),
			scenario("sprint-hit while running away").hold(12, "forward sprint").then(hit(-2.0, 0.0, true)).hold(12, "forward sprint").hold(10, ""),
			scenario("hit in the middle of a jump").hold(8, "forward sprint").hold(5, "forward sprint jump").then(hit(2.0, 0.0, true)).hold(20, "forward sprint").hold(10, ""),
			scenario("combo of three sprint-hits").hold(6, "forward sprint")
				.then(hit(2.0, 0.0, true)).hold(12, "forward sprint").then(hit(2.0, 0.0, true)).hold(12, "forward sprint").then(hit(2.0, 0.0, true)).hold(12, "forward sprint").hold(10, ""),
			scenario("hit again while still invulnerable").then(hit(1.5, 0.0, true)).hold(5, "").then(hit(1.5, 0.0, true)).hold(25, ""),
			scenario("hit with knockback resistance").prepare(player -> player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE)))
				.then(hit(1.5, 0.0, true)).hold(25, ""),
			scenario("hit by a mob while standing").then(mobHit(1.5)).hold(30, ""),
			scenario("hit by a mob while running").hold(12, "forward sprint").then(mobHit(2.0)).hold(15, "forward sprint").then(mobHit(2.0)).hold(15, "forward sprint").hold(10, ""),
			scenario("sprint-hit while falling").startHeight(8).course(c -> c.fill(0, 7, 0, 0, 7, 0, Blocks.STONE)).hold(13, "forward").then(hit(2.0, 0.0, true)).hold(25, ""),
			scenario("sprint-hits on ice").course(c -> c.floor(Blocks.ICE)).hold(12, "forward sprint").then(hit(2.0, 0.0, true)).hold(12, "forward sprint").then(hit(2.0, 0.0, true)).hold(25, ""),
			scenario("sprint-hits against a wall").course(c -> c.fill(-2, 0, -5, -2, 4, 5, Blocks.STONE))
				.then(hit(1.5, 0.0, true)).hold(11, "").then(hit(1.5, 0.0, true)).hold(11, "").then(hit(1.5, 0.0, true)).hold(25, ""),
			scenario("sprint-hits in water").course(Scenarios::pool).hold(25, "forward").then(hit(1.5, 0.0, true)).hold(12, "forward jump").then(hit(1.5, 0.0, true)).hold(25, ""),
			scenario("own sprint-hit slows you down").stateMismatches(1).hold(8, "forward sprint").then(standAt(4.0, 1.2)).hold(6, "forward sprint").attack().hold(15, "forward sprint").hold(10, ""),
			// Cannot be exact: a real client sees the other player about 3 ticks in the past on 26.3 and 4 on 26.4, a bot does not
			scenario("another player walking into you").tolerance(0.2).then(walkInto(3.0)).hold(40, ""),
			// 26.4 rounds this velocity on its way to the client, 26.3 does not
			scenario("wind charge at your feet").tolerance(1.0E-3).hold(8, "forward sprint").then(windCharge()).hold(40, "forward sprint"),
			windBurst(1, Armor.NONE),
			windBurst(2, Armor.NONE),
			windBurst(3, Armor.NONE),
			windBurst(1, Armor.PROTECTION),
			windBurst(3, Armor.PROTECTION),
			windBurst(3, Armor.BLAST_PROTECTION),
			windBurst("mace with wind burst 3 on a shield", 3, Armor.PROTECTION, true),
			ownWindCharge(Armor.NONE),
			ownWindCharge(Armor.PLAIN),
			ownWindCharge(Armor.PROTECTION),
			ownWindCharge(Armor.BLAST_PROTECTION),
			hitByWindCharge(Armor.NONE),
			hitByWindCharge(Armor.PLAIN),
			hitByWindCharge(Armor.PROTECTION),
			scenario("thrown wind charge after changing armor").tolerance(WIND_CHARGE_SPREAD).prepare(Armor.BLAST_PROTECTION::putOn)
				.then((victim, attacker) -> Armor.PROTECTION.putOn(victim)).hold(4, "", Scenario.FORWARD, 90.0F)
				.then(throwWindCharge()).hold(45, "", Scenario.FORWARD, 90.0F),
			scenario("explosion while standing").then(explosion(2.0)).hold(30, ""),
			scenario("explosion while running").hold(12, "forward sprint").then(explosion(2.0)).hold(15, "forward sprint").hold(15, "")
		);
	}

	/** Always erupting, under that many blocks of water. The water's surface is at the height {@code top}. */
	private static void geyser(final Scenario.Course c, final int top, final int x0, final int x1, final int halfWidth, final int water) {
		int sulfur = top - water - 1;
		c.fill(x0 - 1, sulfur - 1, -halfWidth - 1, x1 + 1, top - 1, halfWidth + 1, Blocks.STONE);
		c.fill(x0, sulfur - 1, -halfWidth, x1, sulfur - 1, halfWidth, Blocks.LAVA);
		c.fill(x0, sulfur, -halfWidth, x1, sulfur, halfWidth, Blocks.POTENT_SULFUR.defaultBlockState().setValue(PotentSulfurBlock.STATE, PotentSulfurState.CONTINUOUS));
		c.fill(x0, sulfur + 1, -halfWidth, x1, top - 1, halfWidth, Blocks.WATER);
	}
	private static void pool(final Scenario.Course c) {
		c.fill(2, -1, -5, 39, 7, 5, Blocks.STONE);
		c.fill(-5, 0, -5, 1, 7, 5, Blocks.STONE);
		c.fill(1, 0, -4, 38, 7, 4, Blocks.WATER);
		c.fill(-1, 0, -1, 1, 7, 1, Blocks.WATER);
	}

	private static void effect(final ServerPlayer player, final MobEffectInstance effect) {
		player.addEffect(effect);
	}

	/** The attacker steps in at this distance from the victim (x ahead, z to the side), hits once, and leaves again. */
	private static Scenario.Action hit(final double x, final double z, final boolean sprinting) {
		return (victim, attacker) -> {
			var home = attacker.position();
			float yaw = (float)Math.toDegrees(Math.atan2(x, -z));
			attacker.snapTo(victim.getX() + x, victim.getY(), victim.getZ() + z, yaw, 0.0F);
			attacker.setSprinting(sprinting);
			attacker.attack(victim);
			attacker.setSprinting(false);
			attacker.setDeltaMovement(0.0, 0.0, 0.0);
			attacker.snapTo(home, 0.0F, 0.0F);
		};
	}

	private static Scenario.Action mobHit(final double x) {
		return (victim, attacker) -> {
			var home = attacker.position();
			attacker.snapTo(victim.getX() + x, victim.getY(), victim.getZ());
			victim.hurtServer(victim.level(), victim.damageSources().mobAttack(attacker), 3.0F);
			attacker.snapTo(home);
		};
	}

	private static Scenario.Action standAt(final double x, final double z) {
		return (victim, attacker) -> attacker.snapTo(victim.getX() + x, victim.getY(), victim.getZ() + z);
	}

	/** The attacker walks at the victim from the side and keeps walking. */
	private static Scenario.Action walkInto(final double distance) {
		return (victim, attacker) -> {
			attacker.connection.teleport(victim.getX() + 0.1, victim.getY(), victim.getZ() - distance, 0.0F, 0.0F);
			((FakeServerPlayer)attacker).setInput(new Input(true, false, false, false, false, false, false));
		};
	}

	private static Scenario.Action windCharge() {
		var calculator = new SimpleExplosionDamageCalculator(false, false, Optional.of(1.22F), Optional.empty());
		return (victim, attacker) -> victim.level()
			.explode(null, null, calculator, victim.getX() + 0.2, victim.getY(), victim.getZ(), 1.2F, false, Level.ExplosionInteraction.NONE);
	}

	/** One that burns until {@link #noFireworks}, because usually how long is random. */
	private static Scenario.Action firework() {
		return (victim, attacker) -> {
			ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
			rocket.set(DataComponents.FIREWORKS, new Fireworks(100, List.of()));
			victim.level().addFreshEntity(new FireworkRocketEntity(victim.level(), rocket, victim));
		};
	}

	private static Scenario.Action noFireworks() {
		return (victim, attacker) -> victim.level()
			.getEntitiesOfClass(FireworkRocketEntity.class, victim.getBoundingBox().inflate(20.0), rocket -> rocket.getOwner() == victim)
			.forEach(FireworkRocketEntity::discard);
	}

	private enum Armor {
		NONE, PLAIN, PROTECTION, BLAST_PROTECTION;

		void putOn(final ServerPlayer player) {
			if (this == NONE) {
				return;
			}

			var enchantments = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
			Map.of(
				EquipmentSlot.HEAD, Items.NETHERITE_HELMET, EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE,
				EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS, EquipmentSlot.FEET, Items.NETHERITE_BOOTS
			).forEach((slot, item) -> {
				ItemStack piece = new ItemStack(item);
				if (this != PLAIN) {
					piece.enchant(enchantments.getOrThrow(this == PROTECTION ? Enchantments.PROTECTION : Enchantments.BLAST_PROTECTION), 4);
				}

				player.setItemSlot(slot, piece);
			});
		}

		@Override
		public String toString() {
			return switch (this) {
				case NONE -> "no armor";
				case PLAIN -> "netherite armor";
				case PROTECTION -> "protection 4 armor";
				case BLAST_PROTECTION -> "blast protection 4 armor";
			};
		}
	}

	/** Jumps off a wind charge that the player really throws, so everything vanilla does with one is included. */
	private static Scenario ownWindCharge(final Armor armor) {
		return scenario("thrown wind charge, " + armor).tolerance(WIND_CHARGE_SPREAD).prepare(armor::putOn).hold(4, "", Scenario.FORWARD, 90.0F)
			.then(throwWindCharge()).hold(45, "", Scenario.FORWARD, 90.0F);
	}

	/** Somebody else's wind charge, which also does damage and ordinary knockback. */
	private static Scenario hitByWindCharge(final Armor armor) {
		return scenario("hit by a wind charge, " + armor).tolerance(2.0E-3).prepare(armor::putOn).hold(8, "")
			.then((victim, attacker) -> {
				attacker.snapTo(victim.getX() + 4.0, -60.0, victim.getZ(), 90.0F, 0.0F);
				WindCharge charge = new WindCharge(attacker, victim.level(), victim.getX() + 3.0, victim.getY() + 1.5, victim.getZ());
				// Without the usual randomness
				charge.shoot(-3.0, -1.2, 0.0, 1.5F, 0.0F);
				victim.level().addFreshEntity(charge);
			}).hold(50, "");
	}

	private static Scenario.Action throwWindCharge() {
		return (victim, attacker) -> Items.WIND_CHARGE.use(victim.level(), victim, InteractionHand.MAIN_HAND);
	}

	/** A smash attack in the middle of a fall, which throws the player up again. */
	private static Scenario windBurst(final int level, final Armor armor) {
		return windBurst("mace with wind burst " + level + ", " + armor, level, armor, false);
	}

	private static Scenario windBurst(final String name, final int level, final Armor armor, final boolean onShield) {
		// 26.4 rounds this velocity, see "wind charge at your feet"
		return scenario(name).tolerance(2.0E-3).startHeight(8)
			.course(c -> c.set(0, 7, 0, Blocks.STONE.defaultBlockState()))
			.prepare(player -> {
				armor.putOn(player);
				ItemStack mace = new ItemStack(Items.MACE);
				mace.enchant(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.WIND_BURST), level);
				player.setItemSlot(EquipmentSlot.MAINHAND, mace);
			})
			.hold(5, "forward").hold(4, "")
			.then((victim, attacker) -> {
				if (onShield) {
					attacker.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
					((FakeServerPlayer)attacker).look(90.0F, 0.0F);
					((FakeServerPlayer)attacker).holdUse(true);
				}
			})
			.hold(6, "")
			.then((victim, attacker) -> {
				attacker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
				attacker.setHealth(1024.0F);
				attacker.snapTo(victim.getX() + 1.0, -60.0, victim.getZ(), 90.0F, 0.0F);
			})
			.hold(2, "")
			// Not a click, which would reach the server a tick later in some runs
			.then((victim, attacker) -> victim.attack(attacker)).hold(50, "");
	}

	private static Scenario.Action explosion(final double x) {
		return (victim, attacker) -> victim.level().explode(null, victim.getX() + x, victim.getY(), victim.getZ() + 0.5, 2.0F, false, Level.ExplosionInteraction.NONE);
	}
}
