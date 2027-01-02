# ApexBot for whoever works on the code

Start here if you do not know the project, whether you are a person or an AI agent. `README.md` is about using the mod and has the details of how bots behave. `UPDATE_GUIDE.md` is about moving to another Minecraft version.

ApexBot adds PvP bots that are real server-side players with a player's physics. They fight in five modes, work in teams, find their way, build, and repeat moves that they were taught.

## Rules

- **Behave like a player.** Bots press keys and click. They have no reach, speed or knowledge that a player could not have, and what they cannot do, a player cannot do either.
- **Never copy code from other mods**, whatever their license.
- **Few mixins.** First look for a Fabric event, an override in `FakeServerPlayer`, or a line in the class tweaker. A new mixin needs a reason in its comment and a line in `UPDATE_GUIDE.md`. If it is only for speed, it belongs into `apexbot.performance.mixins.json`, needs a measured gain, and must not change results.
- **No kits, recordings or builds in the mod.** Players make their own.
- **Only for Minecraft 26.4.1.** No code, folders or checks for other versions.
- **Files of older versions keep working:** config, kits, teams, bots, moves and builds.
- Do not commit logs, recordings, worlds or tests. `src/gametest` stays out of Git.
- Style: tabs, `final` parameters, `this.` for fields, short comments in plain words that say why.

## Build

Needs a JDK 25 or newer. Everything else is downloaded by Gradle.

```
gradlew assemble
```

The jars are in `build/libs/<version of the mod>`. The one without `-sources` is the mod. `gradlew build` also runs all server tests if `src/gametest` is there, which takes a quarter of an hour or more.

| Dependency | Where its version is | For |
| --- | --- | --- |
| Minecraft 26.4.1 | `gradle.properties` | |
| Fabric Loader, Loom | `gradle.properties` | |
| Fabric API | `gradle.properties` | Events, commands, packets. The only thing players need |
| MixinExtras | comes with Fabric Loader | `@ModifyExpressionValue`, `@WrapWithCondition` |
| Mod Menu | `gradle.properties` | Only to compile the button there. The mod runs without it |

Minecraft 26 is not obfuscated, so the names in the code are Mojang's own, and there are no mappings to configure.

| File in `src/main/resources` | For |
| --- | --- |
| `fabric.mod.json` | Entry points, mixin files, versions. `build.gradle` fills in `${version}` and `${minecraft}` |
| `apexbot.mixins.json`, `apexbot.performance.mixins.json` | Mixins, see `UPDATE_GUIDE.md` |
| `apexbot.classtweaker` | Private parts of Minecraft that the mod uses, each with a comment |
| `apexbot/profiles.json` | The numbers of the AI for each difficulty |
| `assets/apexbot/changelog.md` | Shown in the menu |

## Architecture

```
 commands (command)   menu on the client (gui)
          \            /  packets (network)
           v          v
            ApexBots                puts everything together, one per running server
           /    |    \
  BotManager  Kits    BuildSites    BotTeams, Recordings, Builds, Config ...
      |
   ApexBot (ai)                     what one bot knows; its Brain decides
      |  presses keys, clicks, turns: BotControls
      v
   api: BotBody, BotControls, BotBackend
      ^
      |  implements
   entity: FakeServerPlayer, FakePlayerManager      network: FakeConnection
      |
   Minecraft
```

The table of all packages is in `README.md`, "How it is organised". How far each is from Minecraft's internals:

| Layer | Packages | Changes with Minecraft |
| --- | --- | --- |
| Plain Java | `config`, `update`, `world` (nearly) | Never |
| Logic | `ai`, `build`, `team`, `kit`, `practice`, `teach`, `spawn`, `text` | Only if public classes such as `BlockState` or `ItemStack` do. They use no packets, no client classes, no Fabric and no mixins. Keep it that way |
| Seam | `api` | Hardly ever |
| Minecraft-specific | `entity`, `crowd`, `mixin`, `network`, `nick`, `health` | Often |
| Commands and menus | `command`, `gui` | Often, mostly drawing |

### One tick

1. Minecraft ticks its worlds. `Crowds` tells `ServerLevelMixin` when that begins and ends: nobody walks in between, so positions can be remembered.
2. Minecraft ticks its connections. Each `FakeConnection` calls `FakeServerPlayer.tickAsClient`, which does what a client and its server do for a player: mouse, keys, physics.
3. `ApexBots.tick`, at the end: every `ApexBot` looks around and chooses the keys for the next tick. Then a few bots are spawned or saved.

So a bot reacts one tick late, as a player without lag does, and the order of bots gives nobody an advantage.

### For large crowds

The cost of a bot must not depend on how many others there are. If you write something that looks at all players for each bot, it is a million steps per tick with a thousand bots.

| Need | Use |
| --- | --- |
| The nearest players | `BotManager.players(level)`, a `NearestPlayers` |
| Everybody who is not a bot | `PlayersAndBots.real(list)` |
| Builders near a block | `BuildSite.workersAt`, `workersTo`, both `Nearby` |
| Blocks to build near a bot | `BuildSite.chooseAnywhere` |
| Targets of a team | `TargetLists`: bots share lists, which never change |

## Tests

They are in `src/gametest`, only on the author's computer. If you have them, run what your change touches, one group at a time:

```
set JAVA_TOOL_OPTIONS=-Dfabric-api.gametest.filter=*:combat_game_test*
gradlew runGameTest
```

The name of a group is that of its class with underscores. `README.md`, "Tests", has the rest. Good to know:

- A test that seems to hang usually has bots that cannot reach each other. Set a time limit and look into it.
- These fail now and then without a mistake, because fights are random. Run them again: `takesTheShortcut`, `pearlsAfterATargetThatGotAway`, `shootsMinecartsWithTheCrossbow`, `minecartFightsEndWithAWinner`, `isNotInterruptedAtTheEdge`, `usesEverythingInOneFight`, `recoversRightAfterATotem`, `getsOutOfOneCobwebAfterAnother` (if the mace bot hardly lands), `diamondSmpBotsFightWithAnyOptions` (only mixtures 5 and 9, which hardly attack).
- `repairsBelowTheChosenDurability` always fails if all tests run at once, because others change the difficulty of every bot. Alone, it has to pass.
- `divesOntoItsTarget` passes with the rest of `mace_game_test`, but fails when it runs alone, in 0.1.3 as well.
- Client tests sometimes hang at the title screen, before a test begins, or when a world is closed while its server is behind. That is Fabric's test tool: stop the game and run it again.
- The game itself sometimes crashes in `shaderc.dll` while it starts, without ApexBot as well: `exit value -1073741819`, and no crash report. Seen with Java 25.0.5.1 on Windows. Run it again.
- Tests share one world. Give a new one names and coordinates that no other test has.
- Pictures of Fabric's test tool are drawn during a tick, so boxes in the world can be missing. `Shown.save` takes what the player really saw.
- Do not let a client test resize its window: on 26.4.1, the game itself then loses the graphics device, even without a menu.
- `PerfGameTest` only measures. `war` has two teams, `crew` builders. Environment variables: `APEXBOT_WAR` (bots per team), `APEXBOT_BUILDERS`, `APEXBOT_BUILD_MODE=survival`, `APEXBOT_MOST_TICKS`. To see where the time goes, add `-XX:StartFlightRecording` to `JAVA_TOOL_OPTIONS`.
- The world of the tests is in `build/run/gameTest/world`. Delete it if results are strange.

## Finding a mistake

| What happens | Look at |
| --- | --- |
| The game does not start, `InvalidInjectionException` or `MixinApplyError` | The mixin named there, then `UPDATE_GUIDE.md` |
| A bot does something odd | `/apexbot debug <name>` or the class of what it does: `BotState` names it, `ApexBot.tick` leads there |
| One bot does nothing, the log says "AI of bot" | An exception in its brain. Only that bot is turned off |
| Bots move differently from players | `/bot verify`, then `physicsTest` |
| A build does not go on | `BuildSite`: why a cell is not in `ready`, `isTooFarAhead`, `isAboveGap`, `outOfReachFor` |
| Builders clear up although blocks are missing | `BuildSite.tick`, where everyone gives up: `giveUpTicks`, `NOBODY_BUSY` and `holeUntil` must be longer than bots may have to climb or wait. It is rare, so let 20 or more builds go up at once in a test, and make these times shorter to force it |
| Blocks are put in without a click | `BuildSite.postpone`, which gives a block up after some tries, and `uncover`, which digs to it. `ArenaResetGameTest` shows it: log who calls `postpone`, and what is around the block |
| Mining begins again and again | `BuildSite.isInMinersWay`, and what the crosshair of the bot is on: a block, or somebody who walks past |
| A command does not work in a command block | `CommandBlocks`. Use `person` instead of `getPlayerOrException`, `once` for what must not happen every tick, and `listening` if an answer comes later |
| Lag | `/apexbot debug`, which says how long a tick and the AI take, or Minecraft's F3+L, then `UPDATE_GUIDE.md`, "Mixins": is one of them missing? |

## Unfinished, and known problems

- What bots cannot do is in `README.md`, "Known limits".
- Fights cost about 0.04 ms per bot and tick on an i5-12400F, nearly all of it Minecraft's own work for a player. So a thousand bots fighting run at 20 ticks per second there, two thousand do not.
- About 1 in 20 splash potions that a bot throws at its own feet disappears without an effect. Not understood yet; `recoversRightAfterATotem` shows it.
- The server's cost is one thing, drawing two thousand players another. The mod only speeds up one search there (`DrawGroupMixin`) and hides the dots of crowds on the locator bar (`LocatorDots`). What is left is Minecraft building every model anew for every frame.
- A thousand builders in survival mode take scaffolding away very slowly (about 1 block in 2 ticks, with 16,000 to go), because `BuildSite.scanForClearing` keeps every column that somebody may still need. It was the same in 0.1.3.
- Saving a bot takes several milliseconds. An autosave with a thousand bots is spread over about a minute. If the server crashes in between, some bots come back with what they had at the last one. `/save-all` and stopping the server save everyone at once, and take a while with many bots.

### Other mods

- **Optimization mods work.** Tested on 2026-12-30, all at once: Sodium, Lithium, C2ME, FerriteCore, EntityCulling, ImmediatelyFast, ScalableLux, MoreCulling and Iris. The main server tests, the tests of the menus, overlays and preview, and `physicsTest` pass with them. 1000 against 1000 is about a tenth slower with all of them, and no single one is the cause.
- To test this again, add `-Dfabric.addMods=<folder with jars>` to `JAVA_TOOL_OPTIONS`.
- With C2ME, chunks stay loaded for longer. The test of the build menu then fails with "saves what is not loaded", although the build is saved correctly.
- **Lithium, C2ME and others** change places near those of `EntitySectionMixin`, `ServerLevelMixin` and `ChunkMapMixin`. If the game does not start with a new version of one, turn off `apexbot.performance.mixins.json` as described in `UPDATE_GUIDE.md`. Moonrise was not tested.
- **Mods that ask who is a real player** see bots as players, which is what makes them work with everything. `player instanceof BotBody` tells them apart.
- **Mods that count players, or save something for each**, do that for bots, too.
- **Mods that replace `ServerLevel.players` or `PlayerList.players`** undo `PlayersAndBots`. Bots work the same, but slower.
