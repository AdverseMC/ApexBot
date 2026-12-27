# ApexBot for Fabric

PvP bots with real player physics, tested on Minecraft 26.3 and 26.4.1. The mod runs on the server; players don't
need it installed. The only dependency is Fabric API; with Mod Menu there is also a [settings screen](#the-settings-screen). There is one small mixin, which leaves bots out when
Minecraft checks whether the server is full, and a class tweaker of a few lines, which opens what `/nick` needs and what makes large crowds cheap.

Bots fight in five modes: sword, diamond SMP, mace, crystal and TNT minecart. They choose by
their items, and with items for several modes they mix them in one fight. Kits, teams, settings and the bots
themselves survive restarts, and how they fight can be changed on a settings screen or in a config file.

The original version, a script for Carpet Mod also made by AdverseYT, is in [carpet-script](carpet-script). You don't need it to use the mod.

## Try it

Put the jar for your Minecraft version and Fabric API in `mods`. **Each Minecraft series needs its own jar**, because 26.4
changed how commands are defined. All commands need operator permissions (level 2). To build the jars (Java 25):

```
gradlew assemble
gradlew assemble -Pminecraft_version=26.4.1 -Pfabric_api_version=0.170.0+26.4.1
```

They end up in `build/libs/<mod version>` as `apexbot-<mod version>+mc<version>.jar`.

The mod comes without kits. Put on what a bot should have, then:

```
/kit create diamond_smp
/apexbot spawn Bot1
/kit give diamond_smp Bot1
/apexbot start Bot1 @p
```

| Command | What it does |
| --- | --- |
| `/apexbot help [command]` | All commands of the mod. With a command, such as `/apexbot help team`: everything it can do |
| `/apexbot spawn <name>` | Spawns a bot on the block you look at, with the skin of the account of that name, and the name as its owner writes it: `dream` becomes `Dream`. Replaces a bot of that name. Upper and lower case do not matter in any command |
| `/apexbot mass_spawn <number_of_bots>` | Spawns up to 1000 bots in a square around you, one on each block, with the names and skins of random Minecraft accounts. Nothing is left of them once they die or are removed |
| `/apexbot start <bot> <targets>` | Fights the targets one after the other, nearest first (`focus_time` is how long it stays with one) |
| `/apexbot stop [bots]`, `kill [bots]` | Without names: all bots that can fight, so not those from `/bot spawn`. `kill` also forgets the bot's settings |
| `/apexbot difficulty <easy\|medium\|hard\|extreme> <bots>`, `difficulty list` | |
| `/apexbot combat_mode <auto\|sword\|diamond_smp\|mace\|cpvp\|tnt_minecart> <bots>` | `auto` is the default: the bot goes by its items, see [below](#combat-mode-auto). Any other mode stays, whatever the bot is given |
| `/apexbot stats <bot>` | State, difficulty, mode, team, health, position, targets, gamerules |
| `/apexbot debug <bot>` | What goes on inside a bot: target, keys, route, cooldowns, every behaviour, items |
| `/apexbot debug` | How many bots do what, and how much server time the AI takes |
| `/apexbot config` | Opens the [settings screen](#the-settings-screen) for the server's settings. Needs the mod in your own game too |
| `/apexbot config show <setting>`, `config reload` | Explains a setting and shows its value everywhere; reads `config.json` again |
| `/apexbot team create\|delete\|add\|remove\|list` | Teammates never target each other, and avenge each other. Whether they can hurt each other: `friendly_fire` below |
| `/apexbot team mass_spawn <number_of_bots> <team>` | The same, and they join the team |
| `/apexbot team start <team> <other_teams>` | All bots of the team fight everyone in the other teams, players included. Counts who is there at that moment |
| `/apexbot team kit <kit> <team>` | Gives everyone in the team a kit, and says which combat modes its bots now use |
| `/apexbot team difficulty <easy\|medium\|hard\|extreme> [team]` | For all bots of the team, and those that join later. Without a team: your own, or the only one |
| `/apexbot team difficulty list [team]` | One difficulty per team; `mixed` if single bots were changed since |
| `/kit create\|delete\|list\|give\|equip` | `create` copies what you carry |
| `/apexbot kit <kit> <targets>` | The same as `/kit give` |
| `/apexbot gamerule [rule] [true\|false\|auto] [bot]` | What bots may do. Without a bot: all. `all` as rule: every rule except `friendly_fire` |
| `/apexbot gamerule friendly_fire <true\|false\|auto> [team]` | Whether teammates can hurt each other. Off by default. Without a team: all teams. A team's own setting wins; `auto` makes it follow all teams again |
| `/heal [targets]` | Full health, food and saturation. Without targets: yourself. `/heal @a !Steve`: everyone but Steve |
| `/nick <targets> <nickname>` | Gives players or bots another name, with the skin of the Minecraft account that has it. If there is none, a default skin. Up to 16 characters, spaces too. Targets: a name or a selector, such as `@s` or `@a[name=!Steve]` |
| `/skin <targets> <chosen_player>` | Gives players or bots the skin of any Minecraft account, and leaves their names alone. Targets as in `/nick`. `/unnick` undoes it |
| `/unnick [targets]` | Back to the real name and skin. Without targets: yourself |
| `/healthdisplay [true\|false]` | Shows everyone's health below their name, such as "20 ❤". On unless you turn it off, for each world |
| `/invsee <target>` | Opens the inventory of a player or bot, with armor and offhand. You can take, put and move items as in a chest; changes show at once |

Wherever several players are accepted, use names, selectors, and `!` to leave someone out: `/apexbot start Bot1 @a !Steve`.
A misspelled name cancels the command.

### Bots as fake players: `/bot`

Bots from `/bot spawn` have no brain of their own. They do what you tell them, and nothing else: they do not fight, strafe, eat, sort their items or take
revenge, and difficulty, combat mode, gamerules and taught moves do not apply to them. Only `follow`, `go` and `build` make them find their way. This is
remembered when the world is closed. For a bot that fights, use `/apexbot spawn`; the commands below work for those too.

These work like Carpet's `/player`. Bots go at the end, as names, selectors and `!name`. **Without any, the command is for all bots**:
`/bot sneak` for everyone, `/bot sneak Bot1 Bot2` for two.

| Command | What it does |
| --- | --- |
| `/bot help [command]` | All `/bot` commands. With a command, such as `/bot help build`: everything it can do |
| `/bot follow <player> [bots]` | Follows a player or another bot and stops 2 to 4 blocks away. Waits if they die or change dimension |
| `/bot go <x y z> [bots]` | Walks there, and tells you when it has arrived. Gives up after 30 seconds without getting closer |
| `/bot stop [bots]` | Ends everything: these commands, and fighting |
| `/bot attack [once\|continuous\|interval <ticks>] [bots]` | Left click. `continuous` holds the button: it breaks blocks, and hits whoever is in front each time the weapon is ready |
| `/bot use [once\|continuous\|interval <ticks>] [bots]` | Right click. `continuous` holds the button, for eating, blocking and drawing a bow |
| `/bot jump`, `drop`, `dropStack`, `swapHands` | With the same options. `drop` throws one of the held item, `dropStack` all of them |
| `/bot sneak`, `unsneak`, `sprint`, `unsprint` `[bots]` | Holds the key, also while following or going |
| `/bot move <forward\|backward\|left\|right\|stop> [bots]` | Holds the key. Unlike `go`, this walks off cliffs. `stop` also ends `follow` and `go` |
| `/bot look <north\|east\|south\|west\|up\|down> [bots]`, `look <yaw> <pitch>`, `look at <x y z>`, `look player <player>` | Turns the head once |
| `/bot turn <left\|right\|back> [bots]`, `turn <yaw> <pitch>` | The same, from where it is looking now |
| `/bot hotbar <1-9> [bots]` | Holds that slot |
| `/bot mount [bots]`, `dismount` | Gets on the nearest boat, minecart, horse or saddled animal within 3 blocks. `move` steers animals, but not boats |
| `/bot keys <bot> [keys]` | Holds exactly these: forward back left right jump sneak sprint. Without keys, releases all |
| `/bot spawn <name> [x y z]`, `remove <bots>`, `removeall`, `list` | Spawns a bot without a brain where you stand, or at a position |
| `/bot verify` | A bot copies your movement for 15 seconds, then compares your jump height, speed and size in chat |

`follow` and `go` find their way as in a fight: around obstacles, over gaps, up ladders, and with blocks from the inventory. A bot that has to
fight does that first, and then carries on. After `attack`, `use`, `hotbar`, `sneak` and the like it does only what it is told, so it does not eat
or repair by itself until you use `/bot stop`. These commands are not saved: after a restart, bots stand still.

### Building: `/bot build`

Build something, save it, and have any number of bots build it again together somewhere else.

| Command | What it does |
| --- | --- |
| Wooden axe or stick | Left-click one corner of what you have built, right-click the opposite one. White dots show the selection. Operators only. While sneaking, both work as usual |
| `/bot build tool_item set <item>` | Select with this item instead. Applies to everyone and stays that way. Tab offers every item in the game |
| `/bot build save <name>` | Saves the blocks in the selection, each by its distance from the center. A build of the same name is replaced |
| `/bot build start <build> <x y z> <creative\|survival> <number_of_bots>` | Spawns that many bots next to the place, and they build it around that position. Tab offers the block you look at, `~ ~ ~` is where you stand. The same command again sends more bots to help |
| `/bot build list`, `info <build>`, `delete <build>` | `info` lists the size and the materials |
| `/bot stop [bots]` | Stops them. Starting the build again in the same place carries on with what is missing |

- **The position** is the middle of the lowest layer. The block you look at is part of the ground, so the lowest layer replaces it. To build on top of the ground, use `~ ~ ~` or a y that is one higher.
  With an even width there is no exact middle, so it is the one with the lower coordinates.
- **In creative mode** bots fly and need nothing. **In survival mode** they walk. They are given their share of the materials, diamond tools and scaffolding at the start, and more of whatever runs out, so nothing is ever missing.
  To get higher up they climb on scaffolding, which stays until everything is built and is taken away at the end. Falling does not hurt them, because they jump off roofs.
- **They share the work.** The ground is divided so that each bot has a part of its own with about as many blocks as the others. When one has finished its part, what is left is divided again,
  and whoever has to wait in its own part helps anywhere else. Every block that can be placed gets placed: nobody waits for a part of the build that has nothing to do with theirs. Parts that hang in the air get helper
  blocks in several places at once, so 100 bots built a castle of 6800 blocks in under a minute in tests. Doors and gates come last, so that nobody
  is locked in or out. If there are pistons, whatever powers them comes after that.
- **Every block ends up exactly as it was saved**, with its direction, the bends of wires, the delay of repeaters and so on. If a bot cannot place a block the right way round from anywhere, it is turned after the click. What no bot could get to
  is put in at the end without a click, and the message in the chat says which blocks that were.
- **When it is finished** the bots leave. Those you have stopped or given other orders stay.
- **Not copied:** the contents of chests, the text on signs, item frames, paintings and other entities. What nobody can place, such as portals, is left out, and `save` says so.
- **Blocks in the way** are removed where the build has a block. Where it has air, the terrain stays. Builds are not turned.
- A bot that is attacked fights first. Builds are not continued after a restart. If you stop all bots, the scaffolding they have put up so far stays.

### Teaching bots: `/apexbot move`

You do something once, and bots do it too, adapted to their opponent.

| Command | What it does |
| --- | --- |
| `/apexbot move record <name>` | Records you, up to 30 seconds. A bot called Apprentice, who looks like Herobrine, appears where you look, as your opponent. It takes no damage and does nothing. Hits knock it back, but explosions such as wind charges and Wind Burst do not. It leaves when the recording ends |
| `/apexbot move record stop`, `cancel` | Saves it, or not. A recording of the same name is replaced |
| `/apexbot move teach\|forget <move> <bots>` | From now on, they use it in their fights, or no longer. For `forget`, Tab offers only the bots that know the move |
| `/apexbot move use <move> <bots>` | They do it as soon as it fits, within 20 seconds, whether they were taught it or not |
| `/apexbot move list`, `info <move>`, `delete <move>` | `info` says what the mod understood, which items it takes, and how often it worked for whom |

A move, for example: stand where you would begin, look at the spot for your opponent, `/apexbot move record slam`, do it, `/apexbot move record stop`, then `/apexbot move teach slam Bot1`.

- **Moves** should be short, a combo of 2 to 10 seconds. Bots keep the order and the rhythm, but aim at their own opponent, come closer if they are too far away, and wait with
  a hit until it can land. They begin only if the distance is about right and they have the items. An item can be replaced by one of its kind, such as another sword.
  Moves that hurt somebody are used more often. `taught_move_frequency` says how often, and the gamerule `taught_moves` turns them off.
- **When something goes wrong** in a move, the bot does that part again, up to three times: it flies another round if the spear missed, puts the anchor down again if it was blown up,
  or jumps again. If that does not help, it goes on without that part, and gives up only if nothing after it makes sense.
- **With an elytra**, bots do not repeat the keys, because fireworks burn for a random time. They fly the recorded way out, and aim at the opponent on the way in.
- **An insta cart** (a shot from a bow with Flame, then rail and TNT minecart) counts as one trick, which bots do with their own timing.

## Changing how bots fight

Each difficulty is better than the one before it. **Easy** bots hit slowly, miss often, strafe in long predictable circles, react late to
shields and dives, hide behind their own shield a lot, eat late, and flee early. **Extreme** bots hit at full charge, hardly ever miss, go for a critical hit every time and
jump for the next one as soon as they land (**hard** bots do that less often),
change direction constantly, react at once, rarely block (`block_chance`), and keep attacking after a totem saved them (`fight_with_totem`), as **hard** ones do too. More haste is not always better: a sword hit before 12 ticks is weak, and
mace bots that dive without a pause lose to those that also use their sword.

### Speeds instead of single numbers

What belongs together is one setting: `Anchor speed` moves the time between placing, charging and blowing up an anchor and the pause before the
next one. Such a setting goes from 0 to 100. Easy bots have 25, medium 50, hard 75 and extreme 100, and 0 is slower than easy. In between, all the
numbers behind it are in between as well, so they always fit together, and no value can break a bot. An easy bot with a crystal speed of 100 is as fast with
crystals as an extreme one, and still easy in everything else.

Others have a unit of their own, such as the health below which a bot eats, or the durability below which it repairs its armor. They only go as far as
bots still fight sensibly. What always has to be the same, such as the time to eat an apple or from a jump to its critical hit, cannot be changed.

### The settings screen

With [Mod Menu](https://modrinth.com/mod/modmenu) installed: Mods, ApexBot, and the configure button at the top right.

- **Mode** chooses which settings you see. `Global` has those that matter in every combat mode, such as attack speed, eating and retreating, and the ones for the server. A combat mode has only what is special about it: `Crystal speed` for crystals, `Elytra mace speed` for mace. `All` shows everything.
- **Difficulty** chooses whose values you change: those of all bots, or only of one difficulty. A value for one mode and difficulty wins over one for all. `Mixed` means that the
  value now differs between them; setting one there makes it the same for all that have no value of their own.
- **Sliders** have a box next to them to type a number. What is not allowed, such as -1 or a speed above 100, turns red and cannot be saved. Only the settings for the server as a whole also take higher numbers than their sliders, in red as a warning. With the slider selected, the arrow keys move it in single steps.
- **ApexBot: Enabled** (green) or **ApexBot: Disabled** (red) says whether the mod is on. Click it to turn the whole mod off or on again when you save, also in an open world. While it is off, there are no bots and none of its commands, for example to
  try out `apexbot.sc` from the `carpet-script` folder, which has an `/apexbot` command too. Bots, teams and settings are kept, and come back. If the script did not load because the mod was on, use
  `/script load apexbot` afterwards, and `/script unload apexbot` before you turn the mod on again.
  Without Mod Menu, and on a server, turn it on again with `"enabled": true` under `server` in `config.json` and `/reload`.
- **Hover** over a setting to see what it does, what higher and lower values change, and the default. For `Mixed` ones, a warning comes first.
- **Reset** puts one setting back, **Reset all** everything, for all modes and difficulties. Nothing is written before **Save**, which leaves the screen open. In an open world, bots use the new values at once.

From Mod Menu, it edits the `config.json` on your own computer, for your own worlds.

**On a server**, operators open the same screen with `/apexbot config`. It shows the server's settings, and saving changes the server's
`config.json`. The operator needs the same version of the mod in their own game, but not Mod Menu, and nobody else needs anything. The
server checks every change again. If somebody else has changed the settings meanwhile, it refuses, so that nothing is overwritten.
Without the mod in your game, edit the file on the server and run `/apexbot config reload`.

### The file

`config/apexbot/config.json` appears at the first start. Put only what you want to change in it, then run `/apexbot config reload`
(or `/reload`). Bots use the new numbers at once.

```json
{
  "server": { "look_up_skins": false },
  "tuning": {
    "all": { "repot_speed": 80, "easy": { "style_speed": 10 } },
    "sword": {
      "all": { "block_chance": 10 },
      "hard": { "critical_hits": 50, "attack_speed": 60 }
    }
  }
}
```

- `all` applies to every mode, or to every difficulty of a mode. The one for every mode can also have a section per difficulty. The
  more specific value wins, and a mode counts more than a difficulty: `sword.all` beats `all.easy`.
- `config-defaults.json` next to it lists every setting with its default and an explanation. It is written anew at every start, so
  changes there do nothing.
- Mistakes (unknown names, impossible values) are listed by the command and in the log, and skipped. If the file is not valid
  JSON, everything stays as it was. Only the settings screen ever changes a `config.json` that exists.
- `server` has: `enabled`, `look_up_skins`, `path_nodes_per_tick`, `look_around_ticks`, `save_interval`, and `log_bot_states`, which writes
  every change of a bot's state to the log.

## What is saved, and where

| File | Contents |
| --- | --- |
| `config/apexbot/config.json` | Your changes to the settings, see above |
| `config/apexbot/kits.json` | Your kits, for all worlds. Appears with the first `/kit create` |
| `config/apexbot/known_accounts.json` | Names and skins of random accounts from earlier crowds, so that the next one needs fewer answers from Mojang. Can be deleted |
| `config/apexbot/moves/<name>.json`, `builds/<name>.json` | Moves you have recorded and builds you have saved, for all worlds. The files can be copied to others, and replaced while the server runs |
| `<world>/apexbot/teams.json` | Members of each team, online or not, and its own `friendly_fire` and `difficulty` |
| `<world>/apexbot/bots.json` | Gamerules, and for each bot: whether it has a brain, difficulty, combat mode, own gamerules, moves it was taught, position, skin, nickname. Also whether the health display is on |

**Kits** are all in one file, `config/apexbot/kits.json`, which can be copied to others. You may edit or
replace the file while the server runs; the next kit command uses the new one. Kits that cannot be read (say, an item from
another version) are refused with the reason, but stay in the file.

After a restart, bots stand where they were, with the inventory, health and effects they had. They do not go on fighting until
told to. Settings are saved within 5 seconds, positions whenever the world is saved, so a crash costs little. A bot that died
does not come back, but one spawned with its name gets its settings again. `/apexbot kill` forgets them.

A file that is damaged is copied to `<name>.broken-<time>` before anything replaces it.

## How it is organised

| Package | Contents | Knows about |
| --- | --- | --- |
| `api` | Interfaces: `BotBodies` (spawn, find, remove), `BotBody` (one bot), `BotControls` (keys and view direction), `BotBackend` (all of it, plus server events) | Minecraft types only |
| `entity` | The fake player behind those interfaces | `api`, `network`, `team` |
| `network` | The connection to nobody, looking up skins, and `ConfigPackets`, what is sent for `/apexbot config` | Minecraft types, `config` |
| `ai` | `BotManager` runs all bots, `ApexBot` is what one bot knows, a `Brain` decides what it does | `api`, `team`, `config` |
| `ai.nav` | Finding a way, jumps over gaps included, and not walking off cliffs | Minecraft types only |
| `team`, `kit`, `config` | Teams, kits, gamerules, their files, and all numbers of the AI | Minecraft types only |
| `teach` | Recording a player: `Recorder` watches, a `Recording` is frames (where, which keys) and acts (clicks), `Recordings` are the files | Minecraft types, `config` |
| `build` | `Selections` is what players have selected, a `Build` is the saved blocks, `Builds` are the files. `BuildSite` is one order that several bots share: it divides the ground among them, and knows which block is next for whom. `BlockWork` knows what to click to get a certain block. `Supplies` is what survival bots are given | Minecraft types, `config`, `api`, `text` |
| `nick` | Nicknames: who really is who, and showing it to the clients | `api`, `network`, `health` |
| `health` | The health below names, with vanilla's scoreboard | Minecraft types only |
| `spawn` | Crowds: random names, places to stand, and spawning a few bots per tick | `ai`, `api`, `network` |
| `mixin` | Leaves bots out of the player limit | `api` |
| `gui` | The settings screen, made only of Minecraft's own widgets so that resource packs apply to it. `ConfigEditor` in `config` does the work. Opened by Mod Menu, or by `ServerConfig` when a server sends its settings. Never loaded on a server | `config`, `network`, `ApexBots` |
| `text` | `Paint`: the colors of everything the mod says. Names, values and side notes are only marked in messages; which color that is, is decided here | nothing else |
| `command` | `/apexbot`, with one class per group of subcommands, `/bot` (`BotCommand`, `OrderCommands`, `BuildCommand`), `/kit`, `/heal`, `/nick`, `/skin`, `/healthdisplay` and `/invsee` | everything above |
| `ApexBots`, `BotFile`, `FakePlayersMod` | Put the above together, save the bots, and connect it to Fabric's events | everything |

The AI never moves a bot itself. It presses keys, clicks and turns the view through `api`, so clicks obey reach, cooldowns
and line of sight, and either side can be replaced without touching the other:

- **Another physics backend:** implement `BotBackend`, and create it in the constructor of `ApexBots`.
- **Another AI, or a new combat mode:** write a `Brain`, name it in `CombatMode`, add its numbers to
  `resources/apexbot/profiles.json`, `slowest` included, and what items it needs to `Arsenal`. `Director` then mixes it with the others.
- **A new number for the AI:** add a field to `Tuning`, with other values for some difficulties in `profiles.json`. Players do not see it.
- **A new setting:** add a field with `@Setting` to `Options` or `ServerSettings`. It is then in the config, the defaults file,
  the command and the settings screen. With `@Dial`, it goes from 0 to 100 and moves the fields of `Tuning` named there, along the difficulties in
  `profiles.json` (`Ladder` does that; `slowest` there is what 0 means). Without, it sets the field of the same name. `@Group` on a field starts a new heading. `modes` lists the combat modes it matters in, and so where the screen shows it; without, it is global.

### Combat mode auto

`Arsenal` knows what each mode needs. The first one a bot has everything for is the one it is ready with:

| Mode | Items |
| --- | --- |
| `tnt_minecart` | TNT minecarts, rails and arrows (also in a shulker box, with the gamerule `restock`), and a bow with Flame. Or, with the gamerule `xbow`, a crossbow, flint and steel, and logs or planks |
| `cpvp` | End crystals and obsidian, or respawn anchors and glowstone |
| `mace` | A mace, and wind charges or an elytra with fireworks |
| `diamond_smp` | Two of: shield, axe, water bucket, ender pearls, cobwebs |
| `sword` | Anything else |

With items for one of the first three modes, the bot fights just as if that mode had been chosen for it. With items for several, `Director` lets them take
turns, along with `diamond_smp` or `sword`. Each turn is a few attacks. What comes next is drawn at random, but these make a mode more likely:

- **The situation:** the mace from further away and under an open sky, explosions only if the bot can survive them and no teammate is close, the sword up close.
- **What goes well together:** a minecart after the sword, crystals after the mace, the mace after crystals.
- **Variety:** whatever has not been used for longest.

Changing modes takes 20 ticks on easy and 4 on extreme (`style_speed`), in which the bot only moves. The next attack also waits until the target
can be hurt again. Nothing is ever interrupted for it: no jump, no meal, no half-built attack. A mode whose items have run out is given up after three seconds.
`Director` only swaps the `Brain`, and knows nothing about how any of them fights.

### The modes

`MeleeBrain` handles sword and diamond SMP. Each tick, the first of these with something to do gets the bot: washing away
cobwebs, repairing armor, cobweb and pearl retreats, totem, bracing against dives, potions, golden apples, chasing with
pearls, opening up webbed targets, putting a cobweb on the target, and finally `Melee`, the fight itself.

`WebTrap` puts one cobweb where the feet of the target are, or will be in a moment. It does that right after a hit or while coming closer, so it costs hardly any hits, and never where the bot
or a teammate would be caught too. After that, the bot hits above the cobweb. It works in sword, diamond SMP and mace mode, with cobwebs from the kit. `web_frequency` in the config says how often
(every 15 seconds on easy, 5 on extreme), and the gamerule `web_trap` turns it off.

A bot stays with its target for `focus_time` ticks, or until that one dies or is more than 6 blocks away (32 for mace), and then goes for whoever is
closest. `WebEscape` pours water on top of cobwebs at the feet, even if the bot only touches a corner, steps away from those beside its head, and washes
away the ones it is inside of. Where water evaporates, it steps away from all of them. If that fails, it tries another way: water on the web's side or top, or a pearl.

`MaceBrain` is a `MeleeBrain` that keeps a totem in the offhand and attacks from the air with `MaceAttack` whenever it can: up with
the elytra and fireworks (or a wind charge when close), down onto the target, elytra off, mace out. It needs a mace, and for the
two ways up an elytra with fireworks, or wind charges. Potions are thrown first. On a raised shield it may hit with the axe one
tick before the mace; a smash that a shield blocks does not launch the bot. If everyone is dead, or you stop it in the air, it glides down.
After a wind burst, it opens the elytra as soon as it stops rising and dives back down with a firework. Among three or more enemies, it attacks
again rather than eating or blocking. Below `retreat_hp`, it uses a wind charge at its feet and throws a pearl away from everyone.
It rarely chases with pearls while it has an elytra and fireworks.
With a **spear that has Lunge**, it also gets to targets 4 to 13 blocks away with only a wind charge: up, a stab with the spear that throws it
at the target, and down with the mace. `mace_lunge_chance` says how often, if there is another way too. The lunge needs more than six points of food, like for players.

`CrystalBrain` is the `cpvp` mode. `CrystalAttack` looks at what is around the target and does the first of these that is possible, one
click at a time: hit a crystal, blow up a charged anchor, charge an anchor, place an anchor, place a crystal, place obsidian. So it also
uses what the enemy has placed. It only sets off what hurts the target and is not too close to itself (`cp_min_self`), or to a teammate.
Crystals need a clear view, like for a player. In between the bot uses its sword, and an axe on a raised shield. There is always
a totem in the offhand, and with low health a second one in the main hand. From further away it shoots slow falling arrows with a
crossbow. Anchors are not used where they would set the spawn point, as in the Nether.

`MinecartBrain` is the `tnt_minecart` mode. `MinecartAttack` has two ways to blow up a TNT minecart next to the target. With a **Flame
bow** it shoots first, slowly, and puts down rail and minecart while the arrow is in the air. With a **crossbow**, on hard and extreme, rail
and minecart come first, then a fire in front of them, a log or planks for cover, and the shot through the fire. The bow gets a log too
where there is room for one, which on flat ground is rare. In between the bot uses its sword, throws potions, repairs its armor
and throws pearls, also to try from another side after 15 seconds without a good place. It needs rails, TNT minecarts, arrows
and a Flame bow; for the crossbow also flint and steel and logs or planks. `Restock` gets away when supplies run low, puts down a shulker box from the
inventory, takes what is needed, breaks the box and picks it up again. The gamerules `xbow` and `restock` turn off
the crossbow and that, and `minecart_speed` and `pearl_chasing` in the config set how often things happen.

**Parkour** works in every mode, and is part of finding a way: if the shortest or only way to the target has gaps, the bot jumps over them.
It can jump up to 4 blocks far, diagonally, one block up (then up to 3 blocks far) and three down, and around a wall 1 or 2 blocks long that stands in the
way (a neo). A way ends wherever the target can be hit from. If it cannot be hit from anywhere, the bot stops a few blocks short instead
of standing below it. The gamerule `pathfinding` turns all of this off. The parts, each of which uses only the ones above it:

| Class | What it does |
| --- | --- |
| `JumpBody` | Moves a player by one tick, in numbers only. The only copy of the game's movement formulas |
| `JumpPlanner` | Tries jumps out with `JumpBody`, and says which keys to press next |
| `JumpTable` | All jumps that are possible, and the blocks each needs to be empty. Made with `JumpPlanner` when the server starts, in about 0.1 s. Nothing in it is typed in by hand |
| `PathFinder` | Uses the table like any other step, but only in places next to a gap or a wall |
| `Navigator` | Keeps the way, and forgets for 30 seconds about jumps that did not work |
| `Parkour` (in `ai`) | Presses the keys: run-up, jump, steering, stopping. Once in the air, nothing else gets to interrupt it |

To allow or forbid jumps, change the limits at the top of `JumpTable`; to make a kind of jump rarer, raise its `COST`. Jumps too hard to rely on
are left out by `ENOUGH_STARTS`. That is where neos around a wall 3 blocks long belong: the best try found was still a centimeter short.

`Climb` and `Junk` work in every mode. When the way to the target leads over a ladder, `Climb` takes it up or down. When there is no way
at all, it builds one with blocks from the inventory: a pillar under its feet, or a bridge, sneaking backwards. It borrows the last
hotbar slot for that and puts the item back. The gamerule `building` turns off pillars and bridges, `pathfinding` the ladders too. Which
blocks it uses is in the item tag `apexbot:building_blocks`, which a data pack can change. `Junk` throws away one stack of useless items every
10 ticks during a fight, unless the gamerule `cleanup` is off. **It throws away everything the bots do not know how to use**, also when it came
with a kit: food other than golden apples, empty shulker boxes, and spare armor without Mending. What a bot wears stays.
`Doors` opens doors, copper doors and fence gates that the way leads through, in fights and for `/bot go` and `/bot follow`. They stay open. `Terrain` marks them as `DOOR`, and `PathFinder` only leads straight through, never
around a corner in the doorway. Closed iron doors count as walls, open ones do not. `BotManager.mayOpen` keeps two bots from clicking on the same door at once, which would close it again. The gamerule `doors` turns it off;
bots then only use doors that are open. Trapdoors are not opened.

`Planks` crafts logs of any wood into planks, in every mode, for `Climb` to build with. A stack of logs becomes four stacks of planks, so it makes only as many as fit with one slot left empty (more with a
shulker box, as many as `Restock` needs for what is in there), throws nothing away for them, and goes on when there is room again. Logs that a taught move needs stay logs. The gamerule `crafting` turns it off.

`Orders` is what `/bot` tells a bot. For a bot without a brain (`ApexBot.hasBrain`), it is all that ever runs. It walks with the same `Footwork`, `Parkour` and `Climb` as the fighting modes. While it follows or goes somewhere, the
brain runs too and does what is urgent; while it holds keys or clicks, only `Orders` runs. To add a command, see the comment at the top of `OrderCommands`.

**Building**, for `Orders`. What has to be done is in the package `build`, how one bot does it is here:

| Class | What it does |
| --- | --- |
| `BuildJob` | One bot at work: takes a block from the `BuildSite`, goes there, clicks, and checks whether it worked |
| `BuildSpots` | Where a bot can stand or hover to reach a block, and where scaffolding leads up to a roof. `WalkMap` in `ai.nav` tells it where the bot can walk to |
| `BuildAim` | Where to look, so that the block ends up the right way round |
| `Hover` | Flying in creative mode, along a way found by `AirPath` in `ai.nav` |

**Taught moves** come from a `Recording`:

| Class | What it does |
| --- | --- |
| `MovePlan` | A recording seen from the opponent: distances and angles instead of positions. Each click becomes a `Step` such as `HIT` or `PLACE` |
| `MoveRun` | One bot doing a move once. Here is what it waits for, what it does again after a mistake (`recover`), and when it gives up |
| `Flight` | Where to look and when to press jump while a move is done with an elytra |
| `TaughtMoves` | When a bot uses which move. It comes before `Director`, so it works in every combat mode |
| `MoveBook` | All plans, shared by the bots |
| `Clicks` | Finding items, and aiming at the right side of a block |
The crystal and minecart modes are both an `ExplosiveBrain`, which has all they share: keeping the distance, getting out of craters, totems, the sword. `Blasts`
decides whom an explosion would hurt.

**Blast Protection cancels wind**, for bots as for players: each level on each piece takes away 15% of the push from wind charges and
Wind Burst. One piece with level 4 leaves 40%, two leave nothing. Netherite only softens the
ordinary knockback of a direct hit by somebody else's wind charge. A target that cannot be hurt, such as a player in creative mode,
or one that blocks with a shield, gives no Wind Burst launch either.

`src/mc26.3` and `src/mc26.4` each hold a few small classes with what differs between versions, among them `Arguments` for commands,
`ExplosionPush`, which reads from a packet how an explosion pushes a player, and `DrawnList`, how a list on a screen is drawn.
Everything else is shared.

The `entity` and `network` packages:

- `ClientSimulatedPlayer`: the part of player movement that normally runs on the player's computer (sprinting rules,
  sneaking, using items, being pushed out of blocks). The physics itself is vanilla's, inherited unchanged.
- `FakeServerPlayer`: the bot. Mostly about keeping the client's and the server's view of a player apart, see below.
- `FakeConnection`: a network connection to nobody. Drops all packets except knockback and teleports, which it hands to a
  `ClientSide`: the bot.
- `FakePlayerManager`: logs bots in and cleans up after them.
- `SkinLookup`: asks Mojang for the account of a given name and its skin, without holding up the server.

## Two decisions about what a bot is

**Bots extend `ServerPlayer`, not `Player`.** They have to show up in `/list`, `@a` and `@p`, and the lists behind those and
`level.players()` can only hold `ServerPlayer`. So the bot is one, with a connection that has no socket behind it.

**No custom entity type.** `FabricDefaultAttributeRegistry` is for new entity types. A new type would not be a player to
the game, and everyone would need the mod on their client to see it. Bots use the vanilla player type, which already has
its attributes.

## Client and server disagree about a player, and it matters

For a real player, some things exist twice, and PvP depends on the difference. Bots reproduce both sides:

- **Pausing.** Pausing singleplayer also stops the bots, in the air or in the middle of a fight, and they carry on from there.
  While a world is open to others, Minecraft itself never pauses.
- **Explosions.** Bots are pushed by the same packet as real players, so mods that change explosions affect both alike.
- **Velocity.** The server does not know how fast you are running. Knockback is calculated without it and then replaces
  your velocity. A bot with a single velocity would take too little knockback when running at its attacker.
- **Sprinting.** After you land a sprint-hit while holding sprint, you keep running, but the server considers you walking
  until you release and press again. That is why W-tapping works. **Bots have the same limitation, so
  they W-tap in combos, and stop sprinting before a critical hit.**
- **Fireworks.** What pushes a gliding player is their own computer's copy of the firework, two ticks behind the server's.
- **Geysers.** Sulfur springs push both velocities, the server's on the server and the client's on the player's own computer. `Geysers` runs
  vanilla's code a second time for bots, so they are launched exactly like players, from standing, running or gliding.
- **Reaction time.** A bot starts to move one tick after a hit, like a player without lag. It also means the order in
  which bots are processed gives nobody an advantage.

## Details of how bots fight

The shield comes down when a critical jump starts, the bot stops sprinting
before it falls (the game allows no critical hits while sprinting), hard and extreme bots chain critical hits, and it only picks up water it has poured itself. In mace mode:

- Bots hit from 3 blocks away, like players. So they steer towards where the target will be when they arrive.
- Whether a hit is a smash attack depends on the game's own fall distance, not on an estimate from the highest point.
- The axe comes first only against a shield that is actually raised. Otherwise it would just weaken the mace.
- With no targets left, a bot high up opens its elytra again instead of falling.

In crystal mode:

- The sword hits only when it is charged, and only while there is nothing to blow up. Right after switching to it, a hit does next to no damage.
- If nothing can be reached or seen for a second, the bot closes in for the sword and may place more obsidian.
- A click that does nothing, as under spawn protection, is not repeated in the same place for two seconds.
- Anchors stay unused with a teammate within 8 blocks of the target, because they hurt everyone. For crystals, 5 blocks are enough.
- Explosions that cannot reach the target, because a block or the edge of a crater is in between, are not worth a crystal.
- A bot stuck in a crater throws a pearl to get out, because it cannot dig, and builds only with blocks it has picked up. If no pearl helps, it walks about, takes a drop that its health or a totem allows, or blasts a way to the target.
- A crossbow that is already loaded is fired at once.

In TNT minecart mode:

- The arrow really has to burn, so the bow needs Flame, and an arrow that misses the minecart does nothing.
- Items leave a shulker box by shift-click, and the box is dug up at the speed of the pickaxe. If you stop the bot
  meanwhile, it still packs up its box, instead of getting it back out of thin air. If it cannot get back to the box in time, the box stays there.
- A bot that cannot get away from its enemy to restock gives up after a moment, instead of running against the wall of a crater.

In all modes:

- Junk is thrown away only in a fight, so that a bot keeps what you give it for `/bot use`.
- Building blocks are no junk as long as the gamerule `building` is on: a bot keeps two stacks for its bridges.
- Planks and logs of any wood are kept, not only oak.
- A pillar is started only with enough blocks to get up, and a bridge not above a target further down, which would only wall it in.
- After a try that led nowhere, the bot waits 10 seconds before the next one.

## Tests

```
gradlew runGameTest      # The rest of the game treats bots as players; nothing is left behind; bots fight, eat, retreat...; files; config; cost of 200 bots
gradlew physicsTest      # Opens three game windows and compares a bot with a real client, tick by tick
```

The world of the server tests is kept between runs. If duels no longer end in time, delete `build/run/gameTest/world`: craters pile up in it. Even in a new one, about 2 in 100 minecart duels never end, because both bots are stuck at different depths of a crater. Then `minecartFightsEndWithAWinner` fails. Run it again before looking for a mistake.

`OptionsGameTest` lets bots fight with every setting at its lowest, middle and highest, and with random mixtures. That is hundreds of fights: with the environment variable
`APEXBOT_PART` set to `1/5`, it plays the first fifth of them. To run only some tests, set `JAVA_TOOL_OPTIONS` to `-Dfabric-api.gametest.filter=*:options_game_test_mace*`.

`physicsTest` plays 74 scenarios. A real client and a bot get the same keys on identical courses, and their positions
have to match to a millionth of a block in every tick, along with ground contact, sprinting, height, health and hunger.
Reports are written to `build/run/physicsPart*/parity-report.txt`. It also runs
`/bot verify`, checks the Tab list, `/list` and a skin (needs internet), has a bot attack the player,
closes and reopens a world with bots in it, uses `/nick` and `/skin` on bots and the player (needs internet), checks the health below names, what Tab offers, and clicks
around in `/invsee`, and uses the settings screen with mouse and keyboard (`APEXBOT_ONLY=config-screen` for just that, `APEXBOT_ONLY=config-on-off` for only turning the mod off and on). These have an allowance:

- *Another player walking into you* may differ by 0.2 blocks. A real client sees other players about 3 ticks in the past on
  26.3 and 4 on 26.4, so it is pushed later. A bot sees them where they are. Measured: 0.04 blocks on 26.3, 0.19 on 26.4.1.
- *Wind charge at your feet* may differ by 0.001 blocks and *mace with wind burst* by 0.002, because 26.4 rounds the push on its
  way to the client.
- *Thrown wind charge* may differ by 0.3 blocks. The game throws every wind charge slightly off its aim, at random.
- *Walking into a low ceiling* and *own sprint-hit*: a real client's sprint state flickers for a tick or two, probably
  because the server repeats its old state back to it. The position is the same.

The comparison runs in real time, so a busy computer can upset it: run it with nothing else going on. Even then,
the real client sometimes gets a push one tick late. So a scenario that differs is played up to three times, and only counts as
different if it is every time; the report lists the others as `RETRY`. A game window that
stays open after its last scenario is Fabric's test framework failing to close it; the results are already written.

Set `APEXBOT_ONLY` to part of a scenario's name to run just that, and `APEXBOT_BOTS` and `APEXBOT_KIT` to change the number of bots
and their kit in the brawl.

## Updating to a new Minecraft version

1. Change `minecraft_version` and `fabric_api_version` in `gradle.properties`, or pass them with `-P` as above. The version of Mod Menu is at the top of `build.gradle`.
2. Run both tests. If `predictionsAreExact` fails, the movement formulas have changed: correct `JumpBody`, and the jumps adapt by themselves.
3. If it does not compile or start, the cause is most likely the commands. Versions after 26.3 use `src/mc26.4`; for another
   breaking change, add a folder and choose it at the top of `build.gradle`.
4. If the physics differ, compare `net.minecraft.client.player.LocalPlayer` between the two versions. `aiStep`,
   `applyInput`, `modifyInput` and the sprinting checks have their counterpart in `ClientSimulatedPlayer`. Nothing else
   copies vanilla logic, except `jumpFromGround` in `FakeServerPlayer` and the formulas in `JumpBody`.

## Performance

Measured with `runGameTest` on 26.3, one test at a time in a new world. A server has 50 ms per tick.

| Bots | Moving and hitting, no AI | Everyone against everyone, full SMP kits, 64x64 blocks |
| --- | --- | --- |
| 200 | 10 ms per tick | 21 ms per tick |
| 500 | 22 ms per tick | 43 ms per tick |

The AI is about 8% of that. The rest is what Minecraft does for every player. The same brawl of 200 in crystal mode, on a floor too thin
for craters, takes 20 ms per tick. With items for every mode, it costs about as much as the brawl with SMP kits (`APEXBOT_KIT=everything`).

Looking for jumps costs nothing measurable on flat ground. On ground that is nothing but pillars, steps and holes, 200 bots take about 1.5 ms
per tick more than without it (16 instead of 15 ms, on 26.4.1).

What makes large numbers possible, mostly in `FakeServerPlayer`:

- Bots have no locator bar. Otherwise each step of each bot updates a marker for every other bot.
- Bots are never sent chunks, and so never track the entities around them.
- Bots don't work towards advancements, which are checked on every inventory change. Not preparing them either saves over a quarter of the time
  that spawning a bot takes.
- Pathfinding shares one budget per tick between all bots, and terrain lookups are cached for the tick.
- Chunk loading is only updated when a bot enters another chunk section.

## Known limits

- Bots that build do not open doors. In survival mode, they can fail to reach blocks that are walled in or high up. Those are put in at the end without a click.
- Recordings leave out what happens in chests and other screens, dropping items, and swapping hands.
- A taught move is repeated, not understood: bots do not invent variations or judge why it worked.
- In taught moves, only minecarts shot with a bow count as one trick. Those with a crossbow are repeated click by click, and miss more often.
- Boats and minecarts cannot be steered by bots. `/bot attack continuous` does not swing at air.
- An idle bot leaves its hotbar as it is, apart from putting weapons, food, potions and armor where it expects them. The rest is cleared away when a fight starts.
- Bots jump only from and to full blocks that are not slippery: no slabs, stairs, ice, slime, fences or ladders. They do walk over slabs and stairs.
- Effects such as Speed are taken into account while jumping, but not in what the bot believes to be possible: it does not look for longer jumps.
- Looking up a skin sends the bot's name to Mojang, unless `look_up_skins` is off. Without internet, or if no such account exists, the skin is a default one, and the name stays as it was typed.
  The bot does not get the account's UUID, so it never touches that player's saved data.
- `/nick` sends the new name to Mojang, whatever `look_up_skins` says. Without an answer the skin is a default one. Which one,
  Minecraft chooses by the player's UUID, so it is always the same for the same player.
- Mojang gives out about 200 skins per minute, and only a few more after that. Bots of a crowd that miss out start with a default skin and get
  their own later, at some 25 per minute. Until those minutes are over, `/nick` and `/skin` may not get an answer either.
- A crowd of 100 takes about 2 seconds, nearly all of it waiting for Mojang.
- Mojang has no random accounts to offer. Random names are pairs of words, nearly all of which somebody has taken; those nobody has are skipped.
- `/skin` also asks Mojang. It copies what the account wears now, cape included, and does not follow later changes. Accounts that never chose
  a skin have none to copy.
- The health display uses the scoreboard's place below names. If a map already shows something there, that stays until `/healthdisplay true`.
  Minecraft keeps scores by name, so players who share a nickname also share the number.
- A nickname replaces the name for everything on the server; the UUID stays, so inventory, operator rights and bans do too. Players lose it
  when they leave, bots when they die or are removed. Bots keep it over a restart.
- Minecraft keeps teams and scores by name. They move along with a nickname, but players of the same name have to be in the same team.
- `/ban <nickname>` and `/op <nickname>` may mean the real owner of that name. Use `/unnick` first.
- If the owner of a singleplayer world opened to LAN has a nickname, the real owner of that name must not join: the game would take them
  for the owner of the world.
- `/invsee` closes when the target dies or leaves. It does not work on yourself, because the same slots would be on the screen twice.
- Bots count as players for nearly everything: sleeping, mob spawning, join and leave messages, and a file in
  `playerdata`.
- With `friendly_fire` off, teammates can still hurt each other with respawn anchors, because the game does not know who set one off.
- `/team modify pb_<team> friendlyFire` does the same as the gamerule for that team. The team name is in lower case there.
- Vanilla teams are cleared when a bot dies or is removed, `/apexbot` teams are not.
- Auto-jump and double-tap sprinting are not included. Both are options of the client, not physics.
