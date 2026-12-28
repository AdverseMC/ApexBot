package dev.apexbot.config;

/**
 * Every number that shapes how a bot fights. Players never see these: they change {@link Options}, and a {@link Ladder}
 * turns those into numbers that fit together. The values here are the ones that never change, unless {@code profiles.json} has others for
 * a combat mode or difficulty.
 *
 * <p>Times are in ticks, distances in blocks, and health in half hearts.
 */
public final class Tuning {
	// ---- Changing styles ----

	/** How long it takes to change its hotbar to another combat mode. Lower: mixes styles faster. Higher: longer pauses. */
	public int modeDelay = 12;
	/** Pause between two taught moves, plus up to half as much at random. Lower: uses them more often. */
	public int taughtMoveCd = 100;

	// ---- Hitting ----

	/** Time between sword hits. 12 is fully charged. Lower: more hits, but weaker ones below 12. Higher: easier to fight. */
	public int swordCd = 13;
	/** Time between axe hits. Lower: more hits, but weaker if not charged. */
	public int axeCd = 20;
	/** How close a target has to be to get hit. Lower: easier to outrange. Above 3: only swings earlier, because the game allows no longer reach. */
	public double reach = 3.1;
	/** How much of the way to the target the aim moves per tick. Lower: misses moving targets more. 1: instant. */
	public double aimSpeed = 0.55;
	/** How far off the aim can be. Higher: more misses. 0: perfect aim. A player is 0.6 blocks wide. */
	public double aimJitter = 0.15;
	/** How often it jumps for a critical hit. Higher: more hits with 1.5 times the damage. 0: never. */
	public double critChance = 0.4;
	/** How often it jumps for the next critical hit as soon as it lands, instead of waiting for its sword to charge first. Higher: critical hits follow each other faster, and it strafes and blocks less in between. 0: never. */
	public double critChain = 0;
	/** Time from the jump to the hit. Too low: hits while rising, so not critical. Higher: hits later in the fall. */
	public int critJumpDelay = 6;
	/** Pause between critical jumps when the target is over 2 blocks away. Lower: jumps more often. */
	public int critJumpCdFar = 14;
	/** Pause between critical jumps when the target is within 2 blocks. Lower: jumps more often. */
	public int critJumpCdNear = 14;
	/** How soon after a hit it notices that a shield blocked it. Lower: notices sooner. */
	public int hitCheck = 2;
	/** Pause before it breaks a shield with its axe again. Lower: breaks shields more often. A broken shield is out for 100 ticks anyway. */
	public int axeLockout = 100;
	/** How fast it takes out its axe against a shield. Lower: a shield protects you for less time. */
	public int axeSwapDelay = 3;
	/** How often it swaps weapons in the tick of a hit, if that is worth it. Higher: breaks shields without a pause, and hits harder with the right enchantments. 0: never. */
	public double attributeSwapChance = 0.4;
	/** Sword bots keep knocking the target back with sprint hits. The gamerule combo overrides this, unless it is auto. */
	public boolean comboByDefault = false;
	/** Time between hits in a combo. Higher: slower combos. Never faster than normal sword hits. */
	public int comboCd = 12;
	/** How long it stops walking after each combo hit, to knock back again. Too low: less knockback. Higher: falls behind the target. */
	public int comboReset = 2;

	// ---- Choosing a target ----

	/** How long it stays with one target before it picks the closest. Lower: changes targets more in group fights. */
	public int focusTime = 100;
	/** Changes target at once if this one is further away and another is closer. Lower: changes sooner. Higher: keeps chasing. */
	public double focusDist = 6;

	// ---- Moving ----

	/** How likely it changes direction each time it may. Higher: less predictable. 0: always circles the same way. */
	public double strafeFlipChance = 0.7;
	/** Shortest time it strafes one way. Lower: quick, jittery strafing. Higher: long circles. */
	public int strafeMinTicks = 8;
	/** Random time added to each strafe, up to this. Higher: longer strafes that are harder to predict. */
	public int strafeExtraTicks = 22;
	/** Deepest drop it takes on purpose. Higher: follows down cliffs, for half a heart per block above 3. Lower: takes detours. */
	public int maxDrop = 3;
	/** Sneaks at edges with a deeper drop than this. Only counts above the deepest drop. Higher: sneaks less, so it is faster but easier to knock off. */
	public int ledgeDrop = 0;
	/** How many positions one search for a way may check. Higher: finds harder ways, for more lag. */
	public int pathNodes = 500;
	/** How often it checks its way again. Lower: reacts to changes sooner, for more lag. */
	public int pathReplan = 10;

	// ---- Shield ----

	/** Blocks when the target is closer than this. Higher: blocks earlier and more. Below 3: often hit first. 0: never. */
	public double blockDist = 4.6;
	/** How often it raises its shield between two of its own hits, unless it chains critical hits. Lower: more aggressive. Higher: more defensive. It always lowers the shield once it can hit again. */
	public double blockChance = 0.5;
	/** How much further away the target must be before the shield comes down. Higher: blocks longer. 0: the shield may flicker. */
	public double shieldHysteresis = 0.3;
	/** How far ahead it guesses where the target will be, for blocking. Higher: blocks sooner when rushed. */
	public int shieldPredictTicks = 3;
	/** Shortest time a shield stays up. Higher: blocks longer and hits less. */
	public int shieldMinHold = 4;
	/** Time after a hit before it blocks, if the shield is in the hotbar. Lower: blocks sooner, but loses sword charge. */
	public int hotbarShieldWindow = 14;
	/** Blocks per tick at which someone coming at it counts as an attack to block. Lower: also blocks slower rushes. Sprinting is about 0.28. */
	public double braceSpeed = 0.45;
	/** How long before the impact the shield goes up. Higher: blocks dives earlier. Below 5: too late. */
	public double braceLead = 14;
	/** Ignores dives that will miss it by more than this. Higher: blocks more dives. */
	public double braceMiss = 3.5;
	/** How long it keeps blocking once it no longer sees the dive. Higher: safer, but fights back later. */
	public int braceHold = 8;

	// ---- Staying alive ----

	/** Eats a golden apple below this health. Higher: survives longer, but uses more apples. */
	public double eatHp = 10;
	/** How likely it eats when it should. Decided every 3 seconds. Lower: often keeps fighting instead. */
	public double eatChance = 1;
	/** How long it holds the apple. Below 32: the apple is never finished. */
	public int eatTime = 34;
	/** Pause between apples. Lower: eats faster. Never less than the time between sword hits plus 12. */
	public int eatCd = 40;
	/** Takes its totem into the offhand at this health. Higher: dies less, but has no shield meanwhile. */
	public double totemHp = 4;
	/** Puts the totem away above this health. Higher: keeps it longer. Lower: gets its shield back sooner. */
	public double recExitHp = 10;
	/** Keeps attacking while its totem is in the offhand. Off: backs away behind its shield until it has recovered. */
	public boolean fightWithTotem = false;
	/** Puts the totem away after this time anyway. Higher: keeps it longer when it cannot heal. */
	public int recTimeout = 600;
	/** Runs away to heal below this health, if it has something to eat. Higher: flees earlier. 0: never. */
	public double runHp = 9;
	/** Covers itself with cobwebs to heal below this health. Higher: hides earlier. 0: never. */
	public double bubbleHp = 7;
	/** Gets away with a pearl below this health. Higher: flees earlier, but uses more pearls. 0: never. */
	public double retreatHp = 6;
	/** Pause before it runs, hides in cobwebs or throws a pearl to get away again. Each has its own. Lower: escapes more often, but uses more pearls. */
	public int retreatCd = 500;
	/** Retreats only from targets closer than this. Higher: also flees from distant ones. */
	public double retreatEnemyDist = 8;
	/** How far away a retreat pearl is aimed. Higher: gets further away, up to the range of a pearl. */
	public double retreatDist = 30;
	/** How steeply a retreat pearl is thrown. Higher: over walls, but slower. 0.21 is about 12 degrees, 1 is 45. */
	public double retreatUp = 0.21;

	// ---- Potions ----

	/** Throws no potions below this health. Lower: also throws them in trouble. */
	public double buffMinHp = 6;
	/** Pause between potions. Lower: has all effects sooner. */
	public int buffCd = 10;
	/** Renews an effect when less time than this is left. Higher: fewer gaps, but more potions. 0: only once it has run out. */
	public int buffRenew = 100;

	// ---- Ender pearls ----

	/** Pause between pearls thrown after a target. Lower: chases faster, but uses more pearls. The game itself allows one every 20. */
	public int pearlCd = 400;
	/** Throws none after a target if it has no more than this, to be able to get away. Higher: keeps more. */
	public int pearlReserve = 4;
	/** Chases with pearls only beyond this distance. Lower: throws more pearls. Higher: runs instead. */
	public double pearlMinDist = 18;
	/** Throws no chase pearls below this health, because landing hurts. Lower: riskier. A pearl costs 5 health without armor. */
	public double pearlMinHp = 7;
	/** A target that moves this far in one tick has thrown a pearl. Lower: also follows short pearls. */
	public double pearlJump = 8;
	/** How long it may throw a pearl after an escaping target. Higher: lets fewer escape. */
	public int pearlWindow = 60;
	/** How long it waits for its pearl to land. Higher: allows for long throws. Lower: carries on sooner. */
	public int pearlTimeout = 80;
	/** How much higher it aims pearls at far targets. Too low: falls short. Too high: flies over. */
	public double pearlArc = 0.0067;
	/** How far ahead of a moving target pearls are aimed. 0: where it is now. 1: where it will be. Higher: ahead of it. */
	public double pearlLead = 1;
	/** How often it chases with a pearl if it could also fly. Lower: uses its elytra more. */
	public double pearlChaseChance = 1;
	/** Chases flying targets only beyond this distance. Lower: throws pearls at closer ones too. */
	public double flyDist = 14;

	// ---- Cobwebs and water ----

	/** Pause before it washes itself out of cobwebs again. Lower: is stuck less. */
	public int webCd = 10;
	/** Pause before it drops cobwebs behind itself again. Lower: harder to follow, but uses more cobwebs. */
	public int webDropCd = 100;
	/** Pause before it puts another cobweb on its target. Lower: holds it in place more often, but uses more cobwebs. */
	public int webTrapCd = 200;
	/** How far towards the enemy it drops cobwebs. Higher: closer to you. Lower: may get stuck itself. */
	public double webDropDist = 2;
	/** How long it runs away after dropping cobwebs. Higher: gets further away. Lower: is back sooner. */
	public int webRunTime = 40;
	/** How long it waits for water poured from above to clear a cobweb. Too low: gives up too early. Higher: loses more time if it fails. */
	public int webTopWait = 10;
	/** How long it waits for water poured at its feet to clear a cobweb. Too low: gives up too early. Higher: loses more time if it fails. */
	public int webDownWait = 20;
	/** How long it waits for water poured beside it to clear a cobweb. Too low: gives up too early. Higher: loses more time if it fails. */
	public int webSideWait = 30;
	/** Gives up washing itself free after this time. Lower: fights from inside the cobweb sooner. */
	public int webMaxTime = 160;
	/** Gives up on one step of washing itself free after this time. Lower: tries another way sooner. */
	public int webStageTime = 40;
	/** How far away it can pour water. Higher: reaches further, up to about 4.5 like a player. */
	public double webWaterReach = 4.2;
	/** How often it tries to wash away an enemy's cobwebs before a break. Higher: more stubborn. */
	public int webWaterTries = 3;
	/** How long it aims at the feet of an enemy in cobwebs instead. Higher: aims low for longer. */
	public int webFeetTime = 40;
	/** Pause before it pours water again after it worked. Only counts above the pause between washing free. */
	public int waterRefillDelay = 5;

	// ---- Mace ----

	/** Pause between landing and the next attack from the air. Lower: dives almost nonstop, much harder. Higher: fights more on the ground. */
	public int smashCd = 60;
	/** Pause between jumps with a wind charge. Lower: jumps more, but uses more charges. */
	public int windChargeCd = 100;
	/** Pause between flights with the elytra. Lower: flies more, but uses more fireworks. */
	public int elytraBoostCd = 100;
	/** Closer than this, it jumps with a wind charge instead of flying. Higher: uses wind charges more. */
	public double maceKiteDist = 5;
	/** How far above the target it flies before it dives. Higher: more damage, but slower and easier to dodge. */
	public int maceClimb = 22;
	/** Takes off its elytra this close to the target. Gliding hits do no extra damage. Higher: more damage, but harder to steer. Too low: hits while gliding. */
	public double maceSwapDist = 9;
	/** Flies back down at the target after a hit has thrown it up. On: Wind Burst leads to dive after dive. */
	public boolean maceRekite = false;
	/** Takes off its elytra this close on a repeated dive. Higher: more damage, but harder to steer. Too low: hits while gliding. */
	public double maceRekiteSwap = 6;
	/** How often it lunges with a spear at targets 4 to 13 blocks away, if there is another way. Higher: lunges more. Needs a spear with Lunge. */
	public double maceLungeChance = 0.6;
	/** Time between fireworks on a repeated dive. Lower: dives faster, but uses more fireworks. */
	public int maceRekiteRocketCd = 12;
	/** How often it breaks a raised shield with its axe right before the mace hits. Higher: shields help less against the mace. */
	public double stunSlamChance = 0.4;
	/** Time from the axe hit to the mace hit. Higher: more time to get away. At least 1. */
	public int stunSlamDelay = 1;
	/** Pause before it breaks a shield in the air again. Lower: breaks shields more often. */
	public int stunSlamLockout = 40;

	// ---- Crystals ----

	/** Time between placing crystals and blowing them up. Lower: much faster and far more damage. Higher: much easier. */
	public int cpDelay = 5;
	/** The same for placing, charging and blowing up anchors. */
	public int cpAnchorDelay = 5;
	/** Never sets off an explosion closer to itself than this. Higher: safer, but misses chances. Lower: hurts itself more. */
	public double cpMinSelf = 3;
	/** Pause between respawn anchors. Lower: more anchors. Higher: mostly crystals. */
	public int cpAnchorCd = 60;
	/** How long it needs to put a new totem into its offhand. Lower: much harder to kill. */
	public int cpTotemDelay = 5;
	/** Pause between slow falling arrows. Lower: shoots more from far away. */
	public int cpBowCd = 240;

	// ---- TNT minecarts ----

	/** Pause between TNT minecarts. Lower: more explosions. Higher: more sword fighting. */
	public int tmCartCd = 60;
	/** Also uses a crossbow for minecarts: a bigger explosion, but slower. Off: only without a Flame bow. The gamerule xbow can forbid it. */
	public boolean tmXbow = false;
	/** Pause between minecarts with the crossbow. Lower: uses the crossbow more. */
	public int tmXbowCd = 200;
	/** Pause between chase pearls. Lower: harder to get away from. */
	public int tmChaseCd = 400;

	// ---- Inventory ----

	/** How often it refills its hotbar. Lower: refills faster, for a little more lag. Higher: may run out in a fight. */
	public int refillInterval = 10;
	/** Pause between throwing away useless items. Lower: cleans up faster. The gamerule cleanup turns it off. */
	public int junkDelay = 10;

	// ---- Repairing armor ----

	/** Repairs armor when a piece has less durability left than this. Higher: repairs earlier and more often. 0: never. */
	public double mendingThreshold = 0.05;
	/** Repairs up to this much durability. Higher: lasts longer, but uses more bottles at once. */
	public double mendingReserve = 0.6;
	/** Repairs once the enemy is further away than this. Higher: runs further first. Lower: repairs close to the fight. */
	public double mendingSafeDist = 20;
	/** Stops repairing when the enemy is closer than this. Higher: easier to interrupt. */
	public double mendingResumeDist = 8;
	/** Repairs anyway after trying to get away for this long. Lower: starts sooner. Higher: runs for longer. */
	public int mendingRetreatTimeout = 100;
	/** Repairs for at least this long before an enemy can interrupt it. Higher: repairs more, but fights back later. */
	public int mendingThrowWindow = 60;
	/** How far away it aims a pearl to get away for repairs. Higher: gets further away. */
	public double mendingPearlDist = 25;
	/** Time between XP bottles. Lower: repairs faster. */
	public int mendingThrowDelay = 2;
	/** How long it waits for the XP after the last bottle. Lower: faster, but may waste bottles. */
	public int mendingCollectDelay = 20;
	/** Durability it expects from one bottle. Higher: throws fewer before it checks. Lower: may waste some. */
	public int mendingAvgRepair = 14;
	/** Most bottles it throws before it checks the armor. Higher: faster, but may waste some. */
	public int mendingMaxBurst = 10;
	/** Most bottles for one repair. Higher: repairs more at once. 0: never repairs. */
	public int mendingMaxXp = 128;
	/** How often it checks its armor. Lower: notices worn armor sooner. */
	public int mendingCheckInterval = 10;
	/** Pause before the next try after it ran out of bottles. Lower: tries again sooner. */
	public int mendingFailCooldown = 200;
}
