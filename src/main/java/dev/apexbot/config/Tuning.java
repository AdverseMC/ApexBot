package dev.apexbot.config;

/**
 * Every number that shapes how a bot fights. The values here are the defaults. {@code profiles.json} inside the mod
 * overrides some of them for each combat mode and difficulty, and {@code config.json} on the server overrides both.
 *
 * <p>Times are in ticks, distances in blocks, and health in half hearts.
 */
public final class Tuning {
	@Group(value = "Changing styles", perMode = false)
	@Setting(label = "Time to change styles", value = "How long it takes to change its hotbar to another combat mode", slider = 100, unit = Unit.TICKS,
		effect = "Lower: mixes styles faster. Higher: longer pauses.")
	public int modeDelay = 12;
	@Setting(label = "Time between taught moves", value = "Pause between two taught moves, plus up to half as much at random", slider = 600, unit = Unit.TICKS,
		effect = "Lower: uses them more often.")
	public int taughtMoveCd = 100;

	@Group("Hitting")
	@Setting(label = "Time between sword hits", value = "Time between sword hits. 12 is fully charged", slider = 40, unit = Unit.TICKS,
		effect = "Lower: more hits, but weaker ones below 12. Higher: easier to fight.")
	public int swordCd = 13;
	@Setting(label = "Time between axe hits", value = "Time between axe hits", slider = 60, unit = Unit.TICKS,
		effect = "Lower: more hits, but weaker if not charged.")
	public int axeCd = 20;
	@Setting(label = "Hit distance", value = "How close a target has to be to get hit", slider = 3.2, max = 6, unit = Unit.BLOCKS,
		effect = "Lower: easier to outrange. Above 3: only swings earlier, because the game allows no longer reach.")
	public double reach = 3.1;
	@Setting(label = "Aim speed", value = "How much of the way to the target the aim moves per tick", max = 1,
		effect = "Lower: misses moving targets more. 1: instant.")
	public double aimSpeed = 0.55;
	@Setting(label = "Aim error", value = "How far off the aim can be", slider = 3, max = 5, unit = Unit.BLOCKS,
		effect = "Higher: more misses. 0: perfect aim. A player is 0.6 blocks wide.")
	public double aimJitter = 0.15;
	@Setting(label = "Critical hit chance", value = "How often it jumps for a critical hit", max = 1, unit = Unit.SHARE,
		effect = "Higher: more hits with 1.5 times the damage. 0: never.")
	public double critChance = 0.4;
	@Setting(label = "Chain critical hits", value = "How often it jumps for the next critical hit as soon as it lands, instead of waiting for its sword to charge first", max = 1, unit = Unit.SHARE,
		effect = "Higher: critical hits follow each other faster, and it strafes and blocks less in between. 0: never.")
	public double critChain = 0;
	@Setting(label = "Jump to critical hit", value = "Time from the jump to the hit", slider = 12, unit = Unit.TICKS,
		effect = "Too low: hits while rising, so not critical. Higher: hits later in the fall.")
	public int critJumpDelay = 6;
	@Setting(label = "Pause between critical jumps, far", value = "Pause between critical jumps when the target is over 2 blocks away", slider = 100, unit = Unit.TICKS,
		effect = "Lower: jumps more often.")
	public int critJumpCdFar = 14;
	@Setting(label = "Pause between critical jumps, near", value = "Pause between critical jumps when the target is within 2 blocks", slider = 100, unit = Unit.TICKS,
		effect = "Lower: jumps more often.")
	public int critJumpCdNear = 14;
	@Setting(label = "Time to notice a blocked hit", value = "How soon after a hit it notices that a shield blocked it", slider = 20, unit = Unit.TICKS,
		effect = "Lower: notices sooner.")
	public int hitCheck = 2;
	@Setting(label = "Pause between shield breaks", value = "Pause before it breaks a shield with its axe again", slider = 200, unit = Unit.TICKS,
		effect = "Lower: breaks shields more often. A broken shield is out for 100 ticks anyway.")
	public int axeLockout = 100;
	@Setting(label = "Reaction to a shield", value = "How fast it takes out its axe against a shield", slider = 40, unit = Unit.TICKS,
		effect = "Lower: a shield protects you for less time.")
	public int axeSwapDelay = 3;
	@Setting(label = "Combos", value = "Sword bots keep knocking the target back with sprint hits",
		effect = "The gamerule combo overrides this, unless it is auto.")
	public boolean comboByDefault = false;
	@Setting(label = "Time between combo hits", value = "Time between hits in a combo", slider = 40, unit = Unit.TICKS,
		effect = "Higher: slower combos. Never faster than normal sword hits.")
	public int comboCd = 12;
	@Setting(label = "Sprint reset in combos", value = "How long it stops walking after each combo hit, to knock back again", slider = 20, unit = Unit.TICKS,
		effect = "Too low: less knockback. Higher: falls behind the target.")
	public int comboReset = 2;

	@Group("Choosing a target")
	@Setting(label = "Time with one target", value = "How long it stays with one target before it picks the closest", slider = 600, unit = Unit.TICKS,
		effect = "Lower: changes targets more in group fights.")
	public int focusTime = 100;
	@Setting(label = "Distance to give up a target", value = "Changes target at once if this one is further away and another is closer", slider = 64, unit = Unit.BLOCKS,
		effect = "Lower: changes sooner. Higher: keeps chasing.")
	public double focusDist = 6;

	@Group("Moving")
	@Setting(label = "Chance to change direction", value = "How likely it changes direction each time it may", max = 1, unit = Unit.SHARE,
		effect = "Higher: less predictable. 0: always circles the same way.")
	public double strafeFlipChance = 0.7;
	@Setting(label = "Shortest strafe", value = "Shortest time it strafes one way", slider = 100, unit = Unit.TICKS,
		effect = "Lower: quick, jittery strafing. Higher: long circles.")
	public int strafeMinTicks = 8;
	@Setting(label = "Random extra strafe time", value = "Random time added to each strafe, up to this", slider = 100, min = 1, unit = Unit.TICKS,
		effect = "Higher: longer strafes that are harder to predict.")
	public int strafeExtraTicks = 22;
	@Setting(label = "Deepest drop", value = "Deepest drop it takes on purpose", min = 1, max = 20, unit = Unit.BLOCKS,
		effect = "Higher: follows down cliffs, for half a heart per block above 3. Lower: takes detours.")
	public int maxDrop = 3;
	@Setting(label = "Sneak at drops deeper than", value = "Sneaks at edges with a deeper drop than this. Only counts above the deepest drop", slider = 23, max = 60, unit = Unit.BLOCKS,
		effect = "Higher: sneaks less, so it is faster but easier to knock off.")
	public int ledgeDrop = 0;
	@Setting(label = "Route search size", value = "How many positions one search for a way may check", slider = 5000, min = 1, max = 20000,
		effect = "Higher: finds harder ways, for more lag.")
	public int pathNodes = 500;
	@Setting(label = "Time between route checks", value = "How often it checks its way again", slider = 100, unit = Unit.TICKS,
		effect = "Lower: reacts to changes sooner, for more lag.")
	public int pathReplan = 10;

	@Group("Shield")
	@Setting(label = "Block when closer than", value = "Blocks when the target is closer than this", slider = 8, unit = Unit.BLOCKS,
		effect = "Higher: blocks earlier and more. Below 3: often hit first. 0: never.")
	public double blockDist = 4.6;
	@Setting(label = "Chance to block", value = "How often it raises its shield between two of its own hits, unless it chains critical hits", max = 1, unit = Unit.SHARE,
		effect = "Lower: more aggressive. Higher: more defensive. It always lowers the shield once it can hit again.")
	public double blockChance = 0.5;
	@Setting(label = "Extra distance to lower the shield", value = "How much further away the target must be before the shield comes down", slider = 3, unit = Unit.BLOCKS,
		effect = "Higher: blocks longer. 0: the shield may flicker.")
	public double shieldHysteresis = 0.3;
	@Setting(label = "Look ahead for blocking", value = "How far ahead it guesses where the target will be, for blocking", slider = 20, unit = Unit.TICKS,
		effect = "Higher: blocks sooner when rushed.")
	public int shieldPredictTicks = 3;
	@Setting(label = "Shortest block", value = "Shortest time a shield stays up", slider = 60, unit = Unit.TICKS,
		effect = "Higher: blocks longer and hits less.")
	public int shieldMinHold = 4;
	@Setting(label = "Delay for a hotbar shield", value = "Time after a hit before it blocks, if the shield is in the hotbar", slider = 40, unit = Unit.TICKS,
		effect = "Lower: blocks sooner, but loses sword charge.")
	public int hotbarShieldWindow = 14;
	@Setting(label = "Speed that counts as a dive", value = "Blocks per tick at which someone coming at it counts as an attack to block", slider = 3.9,
		effect = "Lower: also blocks slower rushes. Sprinting is about 0.28.")
	public double braceSpeed = 0.45;
	@Setting(label = "Brace ahead of impact", value = "How long before the impact the shield goes up", slider = 40, unit = Unit.TICKS,
		effect = "Higher: blocks dives earlier. Below 5: too late.")
	public double braceLead = 14;
	@Setting(label = "Brace if it lands within", value = "Ignores dives that will miss it by more than this", slider = 10, unit = Unit.BLOCKS,
		effect = "Higher: blocks more dives.")
	public double braceMiss = 3.5;
	@Setting(label = "Keep bracing for", value = "How long it keeps blocking once it no longer sees the dive", slider = 40, unit = Unit.TICKS,
		effect = "Higher: safer, but fights back later.")
	public int braceHold = 8;

	@Group("Staying alive")
	@Setting(label = "Eat a golden apple below", value = "Eats a golden apple below this health", slider = 20, unit = Unit.HEALTH,
		effect = "Higher: survives longer, but uses more apples.")
	public double eatHp = 10;
	@Setting(label = "Chance to eat", value = "How likely it eats when it should. Decided every 3 seconds", max = 1, unit = Unit.SHARE,
		effect = "Lower: often keeps fighting instead.")
	public double eatChance = 1;
	@Setting(label = "Time spent eating", value = "How long it holds the apple", slider = 60, unit = Unit.TICKS,
		effect = "Below 32: the apple is never finished.")
	public int eatTime = 34;
	@Setting(label = "Pause between apples", value = "Pause between apples", slider = 200, unit = Unit.TICKS,
		effect = "Lower: eats faster. Never less than the time between sword hits plus 12.")
	public int eatCd = 40;
	@Setting(label = "Take the totem at", value = "Takes its totem into the offhand at this health", slider = 20, unit = Unit.HEALTH,
		effect = "Higher: dies less, but has no shield meanwhile.")
	public double totemHp = 4;
	@Setting(label = "Put the totem away above", value = "Puts the totem away above this health", slider = 20, unit = Unit.HEALTH,
		effect = "Higher: keeps it longer. Lower: gets its shield back sooner.")
	public double recExitHp = 10;
	@Setting(label = "Fight on with the totem", value = "Keeps attacking while its totem is in the offhand",
		effect = "Off: backs away behind its shield until it has recovered.")
	public boolean fightWithTotem = false;
	@Setting(label = "Hold the totem for at most", value = "Puts the totem away after this time anyway", slider = 2400, unit = Unit.TICKS,
		effect = "Higher: keeps it longer when it cannot heal.")
	public int recTimeout = 600;
	@Setting(label = "Retreat below", value = "Gets away with pearls or cobwebs below this health", slider = 20, unit = Unit.HEALTH,
		effect = "Higher: flees earlier. 0: never.")
	public double retreatHp = 8;
	@Setting(label = "Pause between retreats", value = "Pause between retreats with pearls", slider = 1200, unit = Unit.TICKS,
		effect = "Lower: escapes more often, but uses more pearls.")
	public int retreatCd = 200;
	@Setting(label = "Retreat if the enemy is within", value = "Retreats only from targets closer than this", slider = 50, unit = Unit.BLOCKS,
		effect = "Higher: also flees from distant ones.")
	public double retreatEnemyDist = 8;
	@Setting(label = "Retreat distance", value = "How far away a retreat pearl is aimed", slider = 50, unit = Unit.BLOCKS,
		effect = "Higher: gets further away, up to the range of a pearl.")
	public double retreatDist = 30;
	@Setting(label = "Retreat throw angle", value = "How steeply a retreat pearl is thrown", slider = 1,
		effect = "Higher: over walls, but slower. 0.21 is about 12 degrees, 1 is 45.")
	public double retreatUp = 0.21;

	@Group("Potions")
	@Setting(label = "No potions below", value = "Throws no potions below this health", slider = 20, unit = Unit.HEALTH,
		effect = "Lower: also throws them in trouble.")
	public double buffMinHp = 6;
	@Setting(label = "Pause between potions", value = "Pause between potions", slider = 200, unit = Unit.TICKS,
		effect = "Lower: has all effects sooner.")
	public int buffCd = 10;
	@Setting(label = "Renew effects with less than", value = "Renews an effect when less time than this is left", slider = 1800, unit = Unit.TICKS,
		effect = "Higher: fewer gaps, but more potions. 0: only once it has run out.")
	public int buffRenew = 100;

	@Group("Ender pearls")
	@Setting(label = "Pause between pearls", value = "Pause between pearls", slider = 200, unit = Unit.TICKS,
		effect = "Lower: chases faster. The game itself allows one every 20.")
	public int pearlCd = 25;
	@Setting(label = "Chase if further than", value = "Chases with pearls only beyond this distance", slider = 50, unit = Unit.BLOCKS,
		effect = "Lower: throws more pearls. Higher: runs instead.")
	public double pearlMinDist = 10;
	@Setting(label = "No chase pearls below", value = "Throws no chase pearls below this health, because landing hurts", slider = 20, unit = Unit.HEALTH,
		effect = "Lower: riskier. A pearl costs 5 health without armor.")
	public double pearlMinHp = 7;
	@Setting(label = "Totem before a retreat pearl below", value = "Takes its totem before a retreat pearl below this health", slider = 20, unit = Unit.HEALTH,
		effect = "Higher: safer, but slower.")
	public double pearlDamage = 2;
	@Setting(label = "Jump that counts as a pearl", value = "A target that moves this far in one tick has thrown a pearl", slider = 50, unit = Unit.BLOCKS,
		effect = "Lower: also follows short pearls.")
	public double pearlJump = 8;
	@Setting(label = "Time to follow a pearl", value = "How long it may throw a pearl after an escaping target", slider = 200, unit = Unit.TICKS,
		effect = "Higher: lets fewer escape.")
	public int pearlWindow = 60;
	@Setting(label = "Longest wait for a pearl", value = "How long it waits for its pearl to land", slider = 200, unit = Unit.TICKS,
		effect = "Higher: allows for long throws. Lower: carries on sooner.")
	public int pearlTimeout = 80;
	@Setting(label = "Arc of pearls", value = "How much higher it aims pearls at far targets", slider = 0.02, max = 1,
		effect = "Too low: falls short. Too high: flies over.")
	public double pearlArc = 0.0067;
	@Setting(label = "Lead on moving targets", value = "How far ahead of a moving target pearls are aimed", slider = 2,
		effect = "0: where it is now. 1: where it will be. Higher: ahead of it.")
	public double pearlLead = 1;
	@Setting(label = "Pearl instead of elytra", value = "How often it chases with a pearl if it could also fly", max = 1, unit = Unit.SHARE,
		effect = "Lower: uses its elytra more.")
	public double pearlChaseChance = 1;
	@Setting(label = "Chase flying targets beyond", value = "Chases flying targets only beyond this distance", slider = 50, unit = Unit.BLOCKS,
		effect = "Lower: throws pearls at closer ones too.")
	public double flyDist = 14;

	@Group("Cobwebs and water")
	@Setting(label = "Pause between washing free", value = "Pause before it washes itself out of cobwebs again", slider = 100, unit = Unit.TICKS,
		effect = "Lower: is stuck less.")
	public int webCd = 10;
	@Setting(label = "Pause between dropping cobwebs", value = "Pause before it drops cobwebs behind itself again", slider = 400, unit = Unit.TICKS,
		effect = "Lower: harder to follow, but uses more cobwebs.")
	public int webDropCd = 100;
	@Setting(label = "Distance of dropped cobwebs", value = "How far towards the enemy it drops cobwebs", slider = 4.5, unit = Unit.BLOCKS,
		effect = "Higher: closer to you. Lower: may get stuck itself.")
	public double webDropDist = 2;
	@Setting(label = "Run away after cobwebs for", value = "How long it runs away after dropping cobwebs", slider = 200, unit = Unit.TICKS,
		effect = "Higher: gets further away. Lower: is back sooner.")
	public int webRunTime = 40;
	@Setting(label = "Wait for water from above", value = "How long it waits for water poured from above to clear a cobweb", slider = 60, unit = Unit.TICKS,
		effect = "Too low: gives up too early. Higher: loses more time if it fails.")
	public int webTopWait = 10;
	@Setting(label = "Wait for water at its feet", value = "How long it waits for water poured at its feet to clear a cobweb", slider = 60, unit = Unit.TICKS,
		effect = "Too low: gives up too early. Higher: loses more time if it fails.")
	public int webDownWait = 20;
	@Setting(label = "Wait for water beside it", value = "How long it waits for water poured beside it to clear a cobweb", slider = 60, unit = Unit.TICKS,
		effect = "Too low: gives up too early. Higher: loses more time if it fails.")
	public int webSideWait = 30;
	@Setting(label = "Longest try to wash free", value = "Gives up washing itself free after this time", slider = 600, unit = Unit.TICKS,
		effect = "Lower: fights from inside the cobweb sooner.")
	public int webMaxTime = 160;
	@Setting(label = "Longest single step of it", value = "Gives up on one step of washing itself free after this time", slider = 200, unit = Unit.TICKS,
		effect = "Lower: tries another way sooner.")
	public int webStageTime = 40;
	@Setting(label = "Pouring distance", value = "How far away it can pour water", slider = 4.5, max = 6, unit = Unit.BLOCKS,
		effect = "Higher: reaches further, up to about 4.5 like a player.")
	public double webWaterReach = 4.2;
	@Setting(label = "Tries on an enemy's cobwebs", value = "How often it tries to wash away an enemy's cobwebs before a break", slider = 20,
		effect = "Higher: more stubborn.")
	public int webWaterTries = 3;
	@Setting(label = "Hit the feet in cobwebs for", value = "How long it aims at the feet of an enemy in cobwebs instead", slider = 200, unit = Unit.TICKS,
		effect = "Higher: aims low for longer.")
	public int webFeetTime = 40;
	@Setting(label = "Pause after pouring water", value = "Pause before it pours water again after it worked", slider = 100, unit = Unit.TICKS,
		effect = "Only counts above the pause between washing free.")
	public int waterRefillDelay = 5;

	@Group(value = "Mace", modes = "mace")
	@Setting(label = "Pause between dives", value = "Pause between landing and the next attack from the air", slider = 200, unit = Unit.TICKS,
		effect = "Lower: dives almost nonstop, much harder. Higher: fights more on the ground.")
	public int smashCd = 60;
	@Setting(label = "Pause between wind charge jumps", value = "Pause between jumps with a wind charge", slider = 400, unit = Unit.TICKS,
		effect = "Lower: jumps more, but uses more charges.")
	public int windChargeCd = 100;
	@Setting(label = "Pause between flights", value = "Pause between flights with the elytra", slider = 400, unit = Unit.TICKS,
		effect = "Lower: flies more, but uses more fireworks.")
	public int elytraBoostCd = 100;
	@Setting(label = "Wind charge if closer than", value = "Closer than this, it jumps with a wind charge instead of flying", slider = 7, unit = Unit.BLOCKS,
		effect = "Higher: uses wind charges more.")
	public double maceKiteDist = 5;
	@Setting(label = "Dive height", value = "How far above the target it flies before it dives", slider = 100, min = 5, max = 200, unit = Unit.BLOCKS,
		effect = "Higher: more damage, but slower and easier to dodge.")
	public int maceClimb = 22;
	@Setting(label = "Elytra off within", value = "Takes off its elytra this close to the target. Gliding hits do no extra damage", slider = 30, unit = Unit.BLOCKS,
		effect = "Higher: more damage, but harder to steer. Too low: hits while gliding.")
	public double maceSwapDist = 9;
	@Setting(label = "Dive again after a launch", value = "Flies back down at the target after a hit has thrown it up",
		effect = "On: Wind Burst leads to dive after dive.")
	public boolean maceRekite = false;
	@Setting(label = "Elytra off within, on a repeated dive", value = "Takes off its elytra this close on a repeated dive", slider = 30, unit = Unit.BLOCKS,
		effect = "Higher: more damage, but harder to steer. Too low: hits while gliding.")
	public double maceRekiteSwap = 6;
	@Setting(label = "Chance of a spear lunge", value = "How often it lunges with a spear at targets 4 to 13 blocks away, if there is another way", max = 1, unit = Unit.SHARE,
		effect = "Higher: lunges more. Needs a spear with Lunge.")
	public double maceLungeChance = 0.6;
	@Setting(label = "Time between fireworks on a repeated dive", value = "Time between fireworks on a repeated dive", slider = 40, unit = Unit.TICKS,
		effect = "Lower: dives faster, but uses more fireworks.")
	public int maceRekiteRocketCd = 12;
	@Setting(label = "Chance to break a shield before a smash", value = "How often it breaks a raised shield with its axe right before the mace hits", max = 1, unit = Unit.SHARE,
		effect = "Higher: shields help less against the mace.")
	public double stunSlamChance = 0.4;
	@Setting(label = "Axe to mace", value = "Time from the axe hit to the mace hit", slider = 20, unit = Unit.TICKS,
		effect = "Higher: more time to get away. At least 1.")
	public int stunSlamDelay = 1;
	@Setting(label = "Pause between those", value = "Pause before it breaks a shield in the air again", slider = 200, unit = Unit.TICKS,
		effect = "Lower: breaks shields more often.")
	public int stunSlamLockout = 40;

	@Group(value = "Crystals", modes = {"cpvp", "tnt_minecart"})
	@Setting(label = "Time between steps", value = "Time between placing, charging and blowing up", slider = 40, unit = Unit.TICKS,
		effect = "Lower: much faster and far more damage. Higher: much easier.")
	public int cpDelay = 5;
	@Setting(label = "Safe distance from explosions", value = "Never sets off an explosion closer to itself than this", slider = 12, unit = Unit.BLOCKS,
		effect = "Higher: safer, but misses chances. Lower: hurts itself more.")
	public double cpMinSelf = 3;
	@Setting(label = "Pause between anchors", value = "Pause between respawn anchors", slider = 200, unit = Unit.TICKS,
		effect = "Lower: more anchors. Higher: mostly crystals.")
	public int cpAnchorCd = 60;
	@Setting(label = "Time to replace a totem", value = "How long it needs to put a new totem into its offhand", slider = 40, unit = Unit.TICKS,
		effect = "Lower: much harder to kill.")
	public int cpTotemDelay = 5;
	@Setting(label = "Pause between slow falling arrows", value = "Pause between slow falling arrows", slider = 800, unit = Unit.TICKS,
		effect = "Lower: shoots more from far away.")
	public int cpBowCd = 240;

	@Group(value = "TNT minecarts", modes = "tnt_minecart")
	@Setting(label = "Pause between minecarts", value = "Pause between TNT minecarts", slider = 400, unit = Unit.TICKS,
		effect = "Lower: more explosions. Higher: more sword fighting.")
	public int tmCartCd = 60;
	@Setting(label = "Use the crossbow too", value = "Also uses a crossbow for minecarts: a bigger explosion, but slower",
		effect = "Off: only without a Flame bow. The gamerule xbow can forbid it.")
	public boolean tmXbow = false;
	@Setting(label = "Pause between crossbow minecarts", value = "Pause between minecarts with the crossbow", slider = 600, unit = Unit.TICKS,
		effect = "Lower: uses the crossbow more.")
	public int tmXbowCd = 200;
	@Setting(label = "Pause between chase pearls", value = "Pause between chase pearls", slider = 600, unit = Unit.TICKS,
		effect = "Lower: harder to get away from.")
	public int tmChaseCd = 120;

	@Group("Inventory")
	@Setting(label = "Time between refills", value = "How often it refills its hotbar", slider = 100, min = 1, unit = Unit.TICKS,
		effect = "Lower: refills faster, for a little more lag. Higher: may run out in a fight.")
	public int refillInterval = 10;
	@Setting(label = "Pause between throwing junk away", value = "Pause between throwing away useless items", slider = 100, min = 1, unit = Unit.TICKS,
		effect = "Lower: cleans up faster. The gamerule cleanup turns it off.")
	public int junkDelay = 10;

	@Group("Repairing armor")
	@Setting(label = "Repair below", value = "Repairs armor when a piece has less durability left than this", max = 1, unit = Unit.SHARE,
		effect = "Higher: repairs earlier and more often. 0: never.")
	public double mendingThreshold = 0.05;
	@Setting(label = "Repair up to", value = "Repairs up to this much durability", max = 1, unit = Unit.SHARE,
		effect = "Higher: lasts longer, but uses more bottles at once.")
	public double mendingReserve = 0.6;
	@Setting(label = "Repair if the enemy is beyond", value = "Repairs once the enemy is further away than this", slider = 50, unit = Unit.BLOCKS,
		effect = "Higher: runs further first. Lower: repairs close to the fight.")
	public double mendingSafeDist = 20;
	@Setting(label = "Stop if the enemy is within", value = "Stops repairing when the enemy is closer than this", slider = 50, unit = Unit.BLOCKS,
		effect = "Higher: easier to interrupt.")
	public double mendingResumeDist = 8;
	@Setting(label = "Repair anyway after", value = "Repairs anyway after trying to get away for this long", slider = 600, unit = Unit.TICKS,
		effect = "Lower: starts sooner. Higher: runs for longer.")
	public int mendingRetreatTimeout = 100;
	@Setting(label = "Shortest repair", value = "Repairs for at least this long before an enemy can interrupt it", slider = 400, unit = Unit.TICKS,
		effect = "Higher: repairs more, but fights back later.")
	public int mendingThrowWindow = 60;
	@Setting(label = "Distance of the pearl to get away", value = "How far away it aims a pearl to get away for repairs", slider = 50, unit = Unit.BLOCKS,
		effect = "Higher: gets further away.")
	public double mendingPearlDist = 25;
	@Setting(label = "Time between bottles", value = "Time between XP bottles", slider = 20, unit = Unit.TICKS,
		effect = "Lower: repairs faster.")
	public int mendingThrowDelay = 2;
	@Setting(label = "Wait for the last XP", value = "How long it waits for the XP after the last bottle", slider = 100, unit = Unit.TICKS,
		effect = "Lower: faster, but may waste bottles.")
	public int mendingCollectDelay = 20;
	@Setting(label = "Expected repair per bottle", value = "Durability it expects from one bottle", slider = 22, min = 1,
		effect = "Higher: throws fewer before it checks. Lower: may waste some.")
	public int mendingAvgRepair = 14;
	@Setting(label = "Most bottles in a row", value = "Most bottles it throws before it checks the armor", slider = 64, min = 1,
		effect = "Higher: faster, but may waste some.")
	public int mendingMaxBurst = 10;
	@Setting(label = "Most bottles for one repair", value = "Most bottles for one repair", slider = 640,
		effect = "Higher: repairs more at once. 0: never repairs.")
	public int mendingMaxXp = 128;
	@Setting(label = "Time between armor checks", value = "How often it checks its armor", slider = 200, unit = Unit.TICKS,
		effect = "Lower: notices worn armor sooner.")
	public int mendingCheckInterval = 10;
	@Setting(label = "Pause without bottles", value = "Pause before the next try after it ran out of bottles", slider = 1200, unit = Unit.TICKS,
		effect = "Lower: tries again sooner.")
	public int mendingFailCooldown = 200;
}
