package dev.apexbot.config;

/**
 * What players can change about how bots fight, for each combat mode and difficulty. No value that is allowed here can break a bot.
 *
 * <p>One with a {@link Dial} moves all the numbers in {@link Tuning} that belong together. The others set the field of the same name
 * in {@link Tuning}, percentages as a part of 1. Those without {@code modes} matter in every mode, and are under Global on the config screen. The defaults come from {@code profiles.json}, so there are none here.
 */
public final class Options {
	@Group("Changing styles")
	@Setting(label = "Style change speed", value = "How fast it changes to another combat mode", max = 100, unit = Unit.PERCENT,
		effect = "Higher: shorter pauses between styles.")
	@Dial("modeDelay")
	public int styleSpeed;
	@Setting(label = "Taught move frequency", value = "How soon it uses a move you have taught it again. This is not a chance", max = 100, unit = Unit.PERCENT,
		effect = "Higher: shorter pauses between two moves, about 15 seconds at 25 and 4 at 100. In between, it fights normally.")
	@Dial("taughtMoveCd")
	public int taughtMoveFrequency;

	@Group("Hitting")
	@Setting(label = "Attack speed", value = "How fast it hits with its sword and axe", max = 100, unit = Unit.PERCENT,
		effect = "Higher: more hits. At 100, it hits as soon as the weapon is charged.")
	@Dial({"swordCd", "axeCd"})
	public int attackSpeed;
	@Setting(label = "Aim", value = "How well it follows a moving target, and from how far it hits", max = 100, unit = Unit.PERCENT,
		effect = "Higher: misses less.")
	@Dial({"aimSpeed", "aimJitter", "reach"})
	public int aim;
	@Setting(label = "Critical hits", modes = {"diamond_smp", "mace", "sword"}, value = "How often it jumps for critical hits, and how fast they follow each other", max = 100, unit = Unit.PERCENT,
		effect = "0: never. 100: with every hit it can. In sword mode, does nothing while Combos are on.")
	@Dial({"critChance", "critChain", "critJumpCdFar", "critJumpCdNear"})
	public int criticalHits;
	@Setting(label = "Shield breaking speed", value = "How fast and how often it breaks a shield with its axe", max = 100, unit = Unit.PERCENT,
		effect = "Higher: your shield protects you less.")
	@Dial({"axeSwapDelay", "axeLockout", "hitCheck"})
	public int shieldBreaking;
	@Setting(label = "Attribute swaps", value = "How often it changes weapons in the very moment of a hit, if that is worth it", max = 100, unit = Unit.PERCENT,
		effect = "Higher: breaks shields without a pause, and gets more out of an axe or a mace with Breach. 0: never.")
	public int attributeSwapChance;
	@Setting(label = "Combos", modes = "sword", value = "Keeps knocking the target back with sprint hits, instead of critical hits",
		effect = "The gamerule combo overrides this, unless it is auto.")
	public boolean comboByDefault;
	@Setting(label = "Time with one target", value = "How long it stays with one target before it picks the closest", min = 20, max = 600, unit = Unit.TICKS,
		effect = "Lower: changes targets more in group fights.")
	public int focusTime;

	@Group("Moving")
	@Setting(label = "Strafing", value = "How quickly it changes direction while it circles its target", max = 100, unit = Unit.PERCENT,
		effect = "Higher: harder to hit. Lower: long, predictable circles.")
	@Dial({"strafeFlipChance", "strafeMinTicks", "strafeExtraTicks"})
	public int strafing;

	@Group("Shield")
	@Setting(label = "Chance to block", modes = {"diamond_smp", "mace", "sword"}, value = "How often it raises its shield between two of its own hits", max = 100, unit = Unit.PERCENT,
		effect = "Higher: more defensive. Lower: more aggressive.")
	public int blockChance;
	@Setting(label = "Shield reaction speed", value = "How early it sees an attack or a dive coming, and how fast it lowers the shield again", max = 100, unit = Unit.PERCENT,
		effect = "Higher: blocks in time more often.")
	@Dial({"blockDist", "shieldPredictTicks", "shieldMinHold", "braceLead"})
	public int shieldReaction;

	@Group("Staying alive")
	@Setting(label = "Eat a golden apple below", value = "Eats a golden apple below this health", max = 16, unit = Unit.HEALTH,
		effect = "Higher: survives longer, but uses more apples. 0: never.")
	public int eatHp;
	@Setting(label = "Eating speed", value = "How soon it eats the next golden apple", max = 100, unit = Unit.PERCENT,
		effect = "Higher: shorter pauses between apples. Eating one takes the same time.")
	@Dial({"eatCd", "eatChance"})
	public int eatingSpeed;
	@Setting(label = "Take the totem at", value = "Holds a totem at this health or below", max = 16, unit = Unit.HEALTH,
		effect = "Higher: dies less. 0: never takes one in time.")
	public int totemHp;
	@Setting(label = "Fight on with the totem", modes = {"diamond_smp", "mace", "sword"}, value = "Keeps attacking after it has swapped its shield for a totem",
		effect = "Off: backs away until it has recovered.")
	public boolean fightWithTotem;
	@Setting(label = "Run away below", modes = {"diamond_smp", "mace", "sword"}, value = "Runs away to heal below this health, if it has something to eat", max = 16, unit = Unit.HEALTH,
		effect = "Higher: flees earlier. 0: never.")
	public int runHp;
	@Setting(label = "Web bubble below", modes = {"diamond_smp", "mace", "sword"}, value = "Covers itself with cobwebs to heal below this health", max = 16, unit = Unit.HEALTH,
		effect = "Higher: hides earlier. 0: never.")
	public int bubbleHp;
	@Setting(label = "Retreat below", value = "Throws a pearl to get away below this health", max = 12, unit = Unit.HEALTH,
		effect = "Higher: flees earlier. 0: never.")
	public int retreatHp;
	@Setting(label = "Retreat frequency", value = "How soon it retreats again after the last time", max = 100, unit = Unit.PERCENT,
		effect = "Higher: runs, hides and throws pearls to get away more often, but uses more pearls.")
	@Dial("retreatCd")
	public int retreatFrequency;

	@Group("Potions and hotbar")
	@Setting(label = "Repot speed", modes = {"diamond_smp", "tnt_minecart", "mace", "sword"}, value = "How fast it throws new potions when effects run out", max = 100, unit = Unit.PERCENT,
		effect = "Higher: has its effects back sooner, and also throws potions in trouble.")
	@Dial({"buffCd", "buffMinHp"})
	public int repotSpeed;
	@Setting(label = "Hotbar refill speed", value = "How fast it moves new items from its inventory to its hotbar", max = 100, unit = Unit.PERCENT,
		effect = "Higher: hardly ever runs out in a fight.")
	@Dial("refillInterval")
	public int refillSpeed;

	@Group("Ender pearls")
	@Setting(label = "Pearl chasing", value = "How often and how well it follows its target with pearls", max = 100, unit = Unit.PERCENT,
		effect = "Higher: harder to get away from, but uses more pearls. It always keeps a few to get away itself.")
	@Dial({"pearlCd", "pearlMinDist", "pearlMinHp", "pearlLead", "pearlWindow", "tmChaseCd"})
	public int pearlChasing;

	@Group("Cobwebs")
	@Setting(label = "Cobweb escape speed", modes = {"diamond_smp", "mace", "sword"}, value = "How soon it washes itself out of a cobweb again", max = 100, unit = Unit.PERCENT,
		effect = "Higher: is stuck less.")
	@Dial("webCd")
	public int webEscapeSpeed;
	@Setting(label = "Cobweb frequency", modes = {"diamond_smp", "mace", "sword"}, value = "How often it puts cobwebs on you and behind itself, and washes away yours", max = 100, unit = Unit.PERCENT,
		effect = "Higher: harder to move and to follow, but uses more cobwebs.")
	@Dial({"webDropCd", "webTrapCd"})
	public int webFrequency;

	@Group("Repairing armor")
	@Setting(label = "Repair armor below", modes = {"diamond_smp", "tnt_minecart", "mace", "sword"}, value = "Repairs its armor with XP bottles when a piece has less durability left than this", max = 50, unit = Unit.PERCENT,
		effect = "Higher: repairs earlier and more often. 0: never.")
	public int mendingThreshold;

	@Group(value = "Mace", modes = "mace")
	@Setting(label = "Elytra mace speed", value = "How soon it takes off with its elytra for the next dive", max = 100, unit = Unit.PERCENT,
		effect = "Higher: dives more, and at 100 again as soon as a hit throws it up.")
	@Dial({"elytraBoostCd", "smashCd", "maceRekite", "maceKiteDist"})
	public int elytraMaceSpeed;
	@Setting(label = "Wind charge mace speed", value = "How soon it jumps with a wind charge for the next smash", max = 100, unit = Unit.PERCENT,
		effect = "Higher: jumps more, but uses more wind charges.")
	@Dial({"windChargeCd", "smashCd"})
	public int windChargeSpeed;
	@Setting(label = "Chance of a spear lunge", value = "How often it lunges with a spear at targets 4 to 13 blocks away, if there is another way", max = 100, unit = Unit.PERCENT,
		effect = "Higher: lunges more. Needs a spear with Lunge.")
	public int maceLungeChance;
	@Setting(label = "Stun slams", value = "How often it breaks a raised shield with its axe right before the mace hits", max = 100, unit = Unit.PERCENT,
		effect = "Higher: shields help less against the mace. 0: never.")
	@Dial({"stunSlamChance", "stunSlamLockout"})
	public int stunSlams;

	@Group(value = "Explosions", modes = {"cpvp", "tnt_minecart"})
	@Setting(label = "Totem speed", value = "How fast it puts a new totem into its offhand", max = 100, unit = Unit.PERCENT,
		effect = "Higher: much harder to kill.")
	@Dial("cpTotemDelay")
	public int totemSpeed;
	@Setting(label = "Safe distance from explosions", value = "Never sets off an explosion closer to itself than this", min = 2, max = 3.5, unit = Unit.BLOCKS,
		effect = "Higher: safer, but misses chances. Lower: hurts itself more.")
	public double cpMinSelf;

	@Group(value = "Crystals and anchors", modes = "cpvp")
	@Setting(label = "Crystal speed", value = "How fast it places crystals and blows them up", max = 100, unit = Unit.PERCENT,
		effect = "Higher: far more damage.")
	@Dial("cpDelay")
	public int crystalSpeed;
	@Setting(label = "Anchor speed", value = "How fast it places, charges and blows up respawn anchors, and how soon it uses the next one", max = 100, unit = Unit.PERCENT,
		effect = "Higher: more anchors. Lower: mostly crystals.")
	@Dial({"cpAnchorDelay", "cpAnchorCd"})
	public int anchorSpeed;
	@Setting(label = "Slow falling arrows", value = "How often it shoots slow falling arrows from far away", max = 100, unit = Unit.PERCENT,
		effect = "Higher: shoots more.")
	@Dial("cpBowCd")
	public int slowFallingArrows;

	@Group(value = "TNT minecarts", modes = "tnt_minecart")
	@Setting(label = "TNT minecart speed", value = "How soon it uses the next TNT minecart, and whether it uses a crossbow for them too", max = 100, unit = Unit.PERCENT,
		effect = "Higher: more explosions. From 75, also with the crossbow. The gamerule xbow can forbid that.")
	@Dial({"tmCartCd", "tmXbow", "tmXbowCd"})
	public int minecartSpeed;
}
