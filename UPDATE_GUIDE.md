# Porting ApexBot to another Minecraft version

For whoever does it, person or AI agent, without knowing the project. Read [AGENTS.md](AGENTS.md) first: it says how the code is organised and how to build it.

Most of the mod only uses ordinary public Minecraft classes, so most of a port is fixing what the compiler complains about. This file lists the rest: every place that relies on how Minecraft works inside.

## Step by step

1. **Back up** the whole folder, `src/gametest` included. Git does not have the tests.
2. **Find the versions** on https://fabricmc.net/develop: Minecraft, Fabric Loader, Loom, Fabric API. For Mod Menu, look at https://modrinth.com/mod/modmenu/versions.
3. **Try it without changing a file:**
   ```
   gradlew compileJava -Pminecraft_version=<version> -Pfabric_api_version=<version>
   ```
   The version of Mod Menu is in `gradle.properties`. A new Loom may need a new Gradle (`gradle/wrapper/gradle-wrapper.properties`), and a new Minecraft may need a new Java (`build.gradle`, `compatibilityLevel` in both mixin files, `java` in `fabric.mod.json`).
4. **Look at Minecraft's source:** `gradlew genSources` with the same `-P` options, then open the `-sources.jar` it names. Minecraft 26 is not obfuscated, so there are no mappings to choose. If a class is gone, search for the old one's text in the new source.
5. **Class tweaker errors** come first, because nothing compiles before they are gone. See the table below.
6. **Compiler errors:** most of them are in the classes of the section "What changes often".
7. **Mixin errors** show up when the game starts, not when compiling. See the table below. Start with `gradlew runGameTest`.
8. **Run the tests** in the order of the section "What to check".
9. **Set the new versions** in `gradle.properties`, and update them in `README.md`, `AGENTS.md` and the last line of `changelog.md`.

If you are stuck on performance code, turn it off first and port everything else: see "Turning off the performance mixins".

## What changes often

The mod is for one Minecraft version at a time. These small classes keep what Minecraft likes to change away from everything else, so look here first:

| Class | What it knows |
| --- | --- |
| `command/Arguments` | The argument types and suggestions of commands |
| `command/ChestSlot` | The constructor of `Slot` |
| `gui/DrawnButton`, `DrawnList`, `DrawnScreen`, `DrawnSlider`, `DrawnTextBox`, `DrawnWidget` | How widgets are drawn |
| `gui/GuiParts` | Pictures, lines and boxes of the menus, and the overlay |
| `gui/FluidFaces` | Faces of water and lava, for the preview of builds |
| `teach/PacketFormat` | Which registries a packet knows, for sending a recorded move |
| `network/ExplosionPush` | Which packet pushes a player in an explosion |

Do not use reflection or version checks while the game runs.
## Mixins

There are two files in `src/main/resources`. Every injection has to find its target, or the game stops with an error that names the method. That is on purpose: a mixin that silently does nothing would be harder to notice.

### `apexbot.mixins.json`: the mod needs these

| Mixin | Target | What it does | Without it | Fabric API instead? |
| --- | --- | --- | --- | --- |
| `PiercingWeaponMixin` | `PiercingWeapon.attack`, start | Tells the recorder that a player has stabbed with a spear | Recorded moves lack stabs | No. There are events for attacking an entity or block, but none for a stab, which can hit nothing |
| `EntityRendererMixin` (clients only) | `EntityRenderer.extractNameTags` with two distances, start, and the final `submitNameDisplay`, start | For `/nametag off`: everything is too far away for a name, and names that other mods add, such as EntityCulling behind walls, are not drawn | `/nametag` does nothing. Delete `NameTags` too then | No. It has events for drawing a player, but none for the name |
| `PlayerListMixin.countRealPlayers` | `PlayerList.canPlayerLogin`, `players.size()` | Bots do not count towards the player limit | Eight bots lock people out of a singleplayer world | No. Fabric's login events come too late to let somebody in |
| `PlayerListMixin.notToBots` | Reading `players` in `broadcast`, `broadcastAll` (2×), `broadcastSystemMessage`, `saveAll` | Sends nothing to bots, and leaves saving them to `BotSaves` | Slower. An autosave with 1000 bots stops the game for seconds | No |
| `PlayerListMixin.isWorthSaving` | The call of `save` in `PlayerList.remove` | Bots with random names are not saved when they die | Slower, and files that nobody needs | No |

### `apexbot.performance.mixins.json`: only for speed

They are in the package `dev.apexbot.mixin.performance`. They change no result, only how long it takes: the server tests pass without them, too. The numbers are shares of a tick with 1000 against 1000 bots, before the mixin.

| Mixin | Target | What it does | Share | Fabric API instead? |
| --- | --- | --- | --- | --- |
| `EntitySectionMixin` | `EntitySection.add`, `remove`, `getEntities` (2×) | Finds entities by small columns (`BotsInSection`) where at least six bots are in a section | about half | No |
| `ServerLevelMixin` | Overrides `getEntityCollisions` and `getNearestPlayer` (3×), one injection in `sendParticles` | Skips entities that are not solid, and finds the nearest player by squares (`NearestPlayers`) | about a fifth, together with `PlayerListMixin` | No. The events that feed it are from Fabric already, see `Crowds` |
| `ChunkMapMixin` | `ChunkMap.isChunkTracked`, `getPlayersCloseForSpawning` | Bots have no chunks. For the number of mobs, bots who stand together count once | about 13% | No |
| `EnchantmentHelperMixin` | `EnchantmentHelper.tickEffects` | Bots remember which enchantments do something every tick (`TickingEnchantments`) | about 7% | No |
| `DrawGroupMixin` (clients only) | `RenderTypeFeatureRenderer.Group.getOrAddDraw`, start and end | Remembers which solid things are drawn together, instead of searching a list for every held item. That search never finds what glints | half of a frame with 1000 armed bots in view | No. It has no part in how Minecraft groups what it draws |

If `getOrAddDraw` is gone or no longer searches a list (`drawRenderTypes.indexOf`), delete `DrawGroupMixin`: Minecraft has solved it itself. It must leave out see-through things (`hasBlending`), or the order of overlapping name tags changes. Minecraft may draw everything else in a group in any order: its option `DEBUG_SHUFFLE_MODELS` even mixes it up.

### Turning off the performance mixins

Delete `"apexbot.performance.mixins.json"` from `mixins` in `fabric.mod.json`. Everything works as before, only slower with many bots. Or delete a single name in that file. `Crowds` notices by itself if `ServerLevelMixin` is missing, and `ChunkMapMixin` does nothing then.

## Class tweaker

`src/main/resources/apexbot.classtweaker` opens fields and methods that are private in Minecraft. Every group of lines has a comment that says what for. If one is gone, look for what replaced it. These are the ones that need thought:

| Entry | Used by | If it is gone |
| --- | --- | --- |
| `ServerLevel.players`, `PlayerList.players` | `Crowds` puts a `PlayersAndBots` there, a list that also knows who is real | Leave out the two lines in `Crowds`. `PlayersAndBots.real` works with any list |
| `ChunkMap.playerMap`, `distanceManager`, `TrackedEntity.lastSectionPos` | `FakeServerPlayer.enterSection` | Call `super` or `ChunkMap.move` there, as it does for spectators |
| `Player.inventoryMenu` (made mutable) | Constructor of `FakeServerPlayer`: a menu that does not compare every slot every tick | Leave out that assignment |
| `PlayerList.advancements` | `FakePlayerManager.prepareAdvancements` | Leave out the method. Bots then take longer to spawn |
| `PlayerList.save` | `BotSaves` | Take `saveAll` out of `PlayerListMixin`, and vanilla saves bots again |
| `TargetingConditions.range` | `ServerLevelMixin` | Use -1 as the range |
| `PlayerChunkSender.maxUnacknowledgedBatches` | `FakeServerPlayer.stopChunkSending` | Find another way to never send chunks to bots. This one matters for memory, too |

## Code that follows Minecraft's own

It compiles even if Minecraft has changed, so compare the source of both versions by hand:

| Here | Follows | Notice it by |
| --- | --- | --- |
| `entity/ClientSimulatedPlayer` | `LocalPlayer`: `aiStep`, `applyInput`, `modifyInput`, sprinting, and `Player.updatePlayerPose` | `gradlew physicsTest` |
| `FakeServerPlayer.jumpFromGround` | `LivingEntity.jumpFromGround` | `gradlew physicsTest` |
| `FakeServerPlayer.enterSection` | `ChunkMap.move` | Bots are invisible, or stay behind, after crossing a chunk border |
| `ai/nav/JumpBody` | Movement in the air and on the ground | The test `predictionsAreExact` |
| `entity/TickingEnchantments` | `EnchantmentHelper.tickEffects` | Soul speed does nothing for bots |
| `entity/BotsInSection` | `EntitySection.getEntities` | Bots cannot hit or push each other in a crowd |
| `entity/Geysers` | Pushing by sulfur springs | Bots are not launched |
| `ServerLevelMixin` | `ServerEntityGetter.getNearestPlayer`, `EntityGetter.getEntityCollisions` | Monsters ignore bots, or bots walk through boats |
| `entity/FakePlayerManager.logIn` | What the server does when somebody logs in | Bots cannot be hurt, or do not show up in `/list` |
| `build/BlockWork` | Which click gives which block state | The tests of `BuildGameTest` |

Also check what is new in the game: another weapon, food or block may need an entry in `BotItems` or `BlockWork`. The rest treats unknown items as things to ignore.

## What to check

1. `gradlew assemble`.
2. Server tests, a group at a time (see `AGENTS.md`): `fake_player`, `build_game_test`, `combat`, `mass_spawn`, `saving_game`, then the rest.
3. `gradlew physicsTest`, with nothing else running. It compares bots with a real client to a millionth of a block.
4. `gradlew runClientGameTest` for the menus.
5. **The jar itself, in a real game,** not started by Gradle. Spawn a bot, let it fight, build and take items from a shulker box, and open the menu. Loom's `ServerProductionRunTask` and `ClientProductionRunTask` can do it with the tests, if `fabric-gametest-api-v1` or `fabric-client-gametest-api-v1` is added to their mods.
6. By hand: `/apexbot mass_spawn` with two teams, `/bot build start` with creative and survival bots, `/nick`, `/invsee`, leaving and opening the world again with bots in it.

Without `src/gametest`, do step 6 thoroughly, and add: jumping over gaps, fighting in water, boats, elytra, spears, crystals and minecarts.
