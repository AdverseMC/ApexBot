# ApexBot for Fabric

Made by AdverseMC.

PvP bots with real player physics, for Minecraft 26.4.1. The mod runs on the server; players don't
need it installed. The only dependency is Fabric API; with the mod in your own game too, there is a [menu](#the-menu), and with Mod Menu its [settings](#the-settings). It has few mixins: two that it needs, one for `/nametag`, and five that only make
large crowds faster and can be turned off. [UPDATE_GUIDE.md](UPDATE_GUIDE.md) lists them all. If you work on the code, start with [AGENTS.md](AGENTS.md).

Bots fight in five modes: sword, diamond SMP, mace, crystal and TNT minecart. They choose by
their items, and with items for several modes they mix them in one fight. Kits, teams, settings and the bots
themselves survive restarts, and how they fight can be changed on a settings screen or in a config file.

The original version, a script for Carpet Mod also made by AdverseMC, is in [carpet-script](carpet-script). You don't need it to use the mod.

## Try it

Put the jar and Fabric API in `mods`. All commands need operator permissions (level 2). To build the jar (Java 25):

```
gradlew assemble
```

It ends up in `build/libs/<mod version>` as `apexbot-<mod version>+mc26.4.1.jar`.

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
| `/apexbot spawn <name> [x y z]` | Spawns a bot on the block you look at, or at a position, with the skin of the account of that name, and the name as its owner writes it: `dream` becomes `Dream`. Replaces a bot of that name. Upper and lower case do not matter in any command |
| `/apexbot mass_spawn <number_of_bots> [x y z]` | Spawns up to 1000 bots in a square around you, or around a position, one on each block. The one in the middle stands at the position, or on the ground below it. They come with the names and skins of random Minecraft accounts. Nothing is left of them once they die or are removed |
| `/apexbot start <bot> <targets>` | Fights the targets one after the other, nearest first (`focus_time` is how long it stays with one) |
| `/apexbot stop [bots]`, `kill [bots]` | Without names: all bots that can fight, so not those from `/bot spawn`. `kill` also forgets the bot's settings |
| `/apexbot difficulty <easy\|medium\|hard\|extreme> [bots]`, `difficulty list` | Without bots: for all, also those in teams and those spawned later, which otherwise start on medium. Whatever was chosen last counts |
| `/apexbot combat_mode <auto\|sword\|diamond_smp\|mace\|cpvp\|tnt_minecart> <bots>` | `auto` is the default: the bot goes by its items, see [below](#combat-mode-auto). Any other mode stays, whatever the bot is given |
| `/apexbot stats <bot>` | State, difficulty, mode, team, health, position, targets, gamerules |
| `/apexbot debug <bot>` | What goes on inside a bot: target, keys, route, cooldowns, every behaviour, items |
| `/apexbot debug` | How many bots do what, and how much server time the AI takes |
| `/apexbot config` | Opens the [settings screen](#the-settings) for the server's settings. Needs the mod in your own game too |
| `/apexbot config show <setting>`, `config reload` | Explains a setting and shows its value everywhere; reads `config.json` again |
| `/apexbot team create\|delete\|add\|remove\|list` | Teammates never target each other, and avenge each other. Whether they can hurt each other: `friendly_fire` below. The [menu](#the-menu) can do the same |
| `/apexbot team rename <team> <new_name>` | Members, settings, score and a running fight stay. Bots that are still being spawned for the team join it too |
| `/apexbot team color <color\|none> <team>` | One of Minecraft's 16 colors, for the names of the members above their heads, in the player list and in the chat, and for the outline of those that glow |
| `/apexbot team mass_spawn <number_of_bots> <team> [x y z]` | The same, and they join the team |
| `/apexbot team mass_remove <number_of_bots> <team>` | That many bots of the team leave the game. Bots from `mass_spawn` go first, the last ones before the others, and those still on their way count too. Players stay |
| `/apexbot team start <team> <targets>` | All bots of the team fight the targets: other teams, names, selectors, and `!` to leave out a player or a whole team, such as `reds blues`, `reds @a !Steve` or `reds @a !greens`. Never their own team. Counts who is there at that moment |
| `/apexbot team stop <team>` | All bots of the team stop fighting. Whoever still hits them is attacked again, unless the gamerule `revenge` is off |
| `/apexbot team stats [team]` | How many are alive, kills and deaths, difficulty, combat mode, which teams it is after and how many of those are left, gamerules. Kills count players and bots since the fight began, also if the last hit made them fall, and start at 0 with the next `team start`. Not saved. Without a team: your own, or the only one |
| `/apexbot team kit <kit> <team>` | Gives everyone in the team a kit, and says which combat modes its bots now use |
| `/apexbot team difficulty <easy\|medium\|hard\|extreme> [team]` | For all bots of the team, and those that join later. Without a team: your own, or the only one |
| `/apexbot team difficulty list [team]` | One difficulty per team; `mixed` if single bots were changed since |
| `/kit create\|delete\|list\|give\|equip` | `create` copies what you carry. The [menu](#the-menu) can do the same |
| `/apexbot kit <kit> <targets>` | The same as `/kit give` |
| `/apexbot practice spawn <practice>` | Another bot made for practicing something, such as `stun_slam`. It appears where you look, or at a position. The [menu](#the-menu) can do all of this too, and explains it |
| `/apexbot practice set <bot> <setting> <value>`, `show`, `reset` | Changes the settings of one bot, shows them, or puts everything back as it was at first. With a practice such as `stun_slam` instead of a bot, it is about the bots you spawn from then on |
| `/apexbot practice items <bot>`, `kit <bot> <kit>` | Opens what it carries, or gives it a kit |
| `/apexbot practice apply <bot>` | Respawns the bot where it is, with everything that was changed. Until then, it stays as it was. With a practice: all its bots |
| `/apexbot practice remove <bot>`, `list` | Removes one bot, or all of a practice. Lists what there is to practice, and the bots |
| `/apexbot world` | What this world has of its own, for [maps that others download](#for-map-makers) |
| `/apexbot world export\|import\|delete [what]` | Copies your kits, moves, builds and settings into this world, or those of the world to your own, or takes them out of the world again. `what` is some of `kits moves builds settings`. Without it, all of them, but `import` leaves your settings alone unless you name them. `delete ... bots` also removes all bots, teams and gamerules |
| `/apexbot gamerule [rule] [true\|false\|auto] [bot\|team]` | What bots may do. Without a bot or team: all. A bot's own value wins over that of its team, and that over the one for all. `auto` makes a team follow all bots again (`combo` really has an automatic). `all` as rule: every rule except `friendly_fire`, but `all auto` resets that too. If a bot and a team have the same name, the bot is meant. The [menu](#the-menu) can do the same |
| `/apexbot gamerule friendly_fire <true\|false\|auto> [team]` | Whether teammates can hurt each other. Off by default. Without a team: all teams. A team's own setting wins; `auto` makes it follow all teams again |
| `/heal [targets]` | Full health, food and saturation. Without targets: yourself. `/heal @a !Steve`: everyone but Steve |
| `/nick <targets> <nickname>` | Gives players or bots another name, with the skin of the Minecraft account that has it. If there is none, a default skin. Up to 16 characters, spaces too. Targets: a name or a selector, such as `@s` or `@a[name=!Steve]` |
| `/skin <targets> <chosen_player>` | Gives players or bots the skin of any Minecraft account, and leaves their names alone. Targets as in `/nick`. `/unnick` undoes it |
| `/unnick [targets]` | Back to the real name and skin. Without targets: yourself |
| `/healthdisplay [true\|false]` | Shows everyone's health below their name, such as "20 ❤". On unless you turn it off, for each world |
| `/nametag [on\|off]` | Shows or hides all names above heads, and the health below them, only for you. Gives more FPS in large fights. Needs the mod in your own game, and then works on every server, without being an operator. Stays as it is until you change it |
| `/invsee <target>` | Opens the inventory of a player or bot, with armor and offhand. You can take, put and move items as in a chest; changes show at once |

Wherever several players are accepted, use names, selectors, and `!` to leave someone out: `/apexbot start Bot1 @a !Steve`.
A misspelled name cancels the command.

### In command blocks

All commands except `/nametag`, which belongs to your own game, work in every kind of command block: impulse, repeating, chain and in a minecart, with or without a condition, with redstone or always active.

- **Without a name, they are for the closest player** who is not a bot: `/heal`, `/unnick`, `/kit create`, `/kit equip`, `/bot build save`, `/apexbot move record`, `/invsee`, `/apexbot config` and `/bot verify`. `@p` is vanilla's, and can also be a bot.
- **In a repeating command block**, commands that spawn bots, remove a number of them, start a build or a recording, or open a screen run once when it is turned on, and not 20 times per second. Turn it off and on to run them again. All others, such as `/heal @p`, run every tick.
- **Without a position**, bots appear on top of the command block.
- Positions must be loaded for `/apexbot mass_spawn` and `/bot build start`.
- What comes later, such as whether Mojang knows a skin, is in the log of the server, and in the chat of operators if the gamerule `command_block_output` is on.

Functions of data packs follow the same rules.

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
| Golden axe | Left-click one corner of what you have built, right-click the opposite one. A box with white edges and see-through sides shows the selection, with the first corner in red and the second in blue, as long as you hold the axe in either hand. Selecting only works with it in the main hand. Edges behind blocks are fainter. Without the mod in your own game, you see white dots along the edges instead. Operators only. While sneaking, it works as usual |
| `/bot build tool_item set <item>` | Select with this item instead. Applies to everyone and stays that way. The [menu](#the-menu) can do the same, under Settings, Customize. Tab offers every item in the game |
| `/bot build save <name>` | Saves the blocks in the selection, each by its distance from the center. A build of the same name is replaced |
| `/bot build start <build> <x y z> <creative\|survival> <number_of_bots> [north\|east\|south\|west]` | Spawns that many bots next to the place, and they build it around that position, turned so that its north side faces the direction you add. Without one, or with `north`, it stands as it was saved. Tab offers the block you look at, `~ ~ ~` is where you stand. The same command again sends more bots to help |
| `/bot build mass_remove <number_of_bots> <build>` | That many of its builders leave, the last ones first. Those still on their way count too. The others go on. If nobody is left, it stops |
| `/bot build stop <build>` | The bots that are building it leave, everywhere. What they have built stays, scaffolding too |
| `/bot build list`, `info <build>`, `delete <build>` | `info` lists the size and the materials |
| `/bot build rename <build> <new_name>` | Bots that are building it go on |
| `/bot stop [bots]` | Stops them. Starting the build again in the same place carries on with what is missing |

- **The position** is the middle of the lowest layer. The block you look at is part of the ground, so the lowest layer replaces it. To build on top of the ground, use `~ ~ ~` or a y that is one higher.
  With an even width there is no exact middle, so it is the one with the lower coordinates.
- **In creative mode** bots fly and need nothing. Into a closed room they go through the wall as spectators, and are back in creative mode before they click. **In survival mode** they walk. They are given their share of the materials, diamond tools and scaffolding at the start, and more of whatever runs out, so nothing is ever missing.
  To get higher up they climb on scaffolding, which stays until everything is built and is taken away at the end. They climb down on it, too. Where scaffolding cannot stand, such as on leaves or slabs, they put a block of dirt under it, which also goes at the end. Falling hurts them as it does any player, but it heals, and they never get hungry. Beside a deep drop, nobody can push them off.
  A bot that is locked in walks out if there is a way. If not, it digs its way out, and the hole is closed again. All of this takes much longer than in creative mode.
- **They share the work.** The ground is divided so that each bot has a part of its own with about as many blocks as the others. When one has finished its part, what is left is divided again,
  and whoever has to wait in its own part helps anywhere else. Every block that can be placed gets placed: nobody waits for a part of the build that has nothing to do with theirs. Parts that hang in the air get helper
  blocks in several places at once, so 100 bots built a castle of 6800 blocks in under a minute in tests. Doors and gates come last, so that nobody
  is locked in or out. If there are pistons, whatever powers them comes after that.
  Working out where to stand has a time limit in each tick, shared by all bots of a build, so that many of them do not slow down the game (`PLANNING_NANOS` in `BuildSite`).
- **Every block ends up exactly as it was saved**, with its direction, the bends of wires, the delay of repeaters and so on. If a bot cannot place a block the right way round from anywhere, it is turned after the click. What no bot could get to
  is put in at the end without a click, and the message in the chat says which blocks that were.
- **When it is finished** the bots leave. Those you have stopped or given other orders stay.
- **Not copied:** the contents of chests, the text on signs, item frames, paintings and other entities. What nobody can place, such as portals, is left out, and `save` says so.
- **Size:** at most 1,000,000 blocks without air, and 10,000,000 for the whole selection including air. All of the selection has to be loaded to save it. From 100,000 blocks on, `save`, `info` and `start` warn that this may cause stutters,
  or in red that not enough RAM is allocated: 1.5 GB for the game and 1 GB for each million blocks. That is an estimate, and it only warns: the bots build anyway. The numbers are in `BuildLimits`.
- **Blocks in the way** are removed first, everywhere in the box that was selected, also where the build has air. So terrain, or another build that reaches into this box, goes too: select closely around what you save.
  At the end the bots look again, for example for what somebody has put there meanwhile. Grass and snow go too. Springs of water and lava are filled up with dirt, which goes again at the end. Only a lake or sea that goes on outside of the box stays, and so do bedrock and portals.
- **Mining in survival mode** takes long for hard blocks such as obsidian. If it can, a bot stands on top of the block. Nobody places anything between it and the block, or where it stands, and nobody can push it. Somebody may still walk through its view, and then it has to begin again.
- **Buried blocks:** if nobody can get to a block that is wrong or missing, the bots dig stairs to it, through other blocks of the build. They put all of that back afterwards.
- **Turned builds** keep the middle in the same place. Stairs, doors, rails, redstone and so on turn with them. The saved file does not change.
- A bot that is attacked fights first. Builds are not continued after a restart. If you stop all bots, the scaffolding they have put up so far stays.

### Teaching bots: `/apexbot move`

You do something once, and bots do it too, adapted to their opponent.

| Command | What it does |
| --- | --- |
| `/apexbot move record <name>` | Records you, up to 30 seconds. A bot called Apprentice, who looks like Herobrine, appears where you look, as your opponent. It takes no damage and does nothing. Hits knock it back, but explosions such as wind charges and Wind Burst do not, unless you change that in the [Apprentice config](#the-settings). It leaves when the recording ends |
| `/apexbot move record stop`, `cancel` | Saves it, or not. A recording of the same name is replaced |
| `/apexbot move teach\|forget <move> <bots>` | From now on, they use it in their fights, or no longer. For `forget`, Tab offers only the bots that know the move. Here and below, `<bots>` can also be the name of a team, which means the bots in it right now |
| `/apexbot move frequency <move> <seconds\|auto> <bots>` | How often they use this move in a fight, from every second to every 600. Each bot can use each of its moves at another rate. `auto`, as at first: as often as their difficulty says |
| `/apexbot move give <move> <bots>` | Gives them the items they lack for it, enchanted as in the recording: one of each tool, a stack of what is used up, and arrows for a bow. Nothing they have is replaced. Something similar they have counts, such as another sword |
| `/apexbot move use <move> <bots>` | They do it as soon as it fits, within 20 seconds, whether they were taught it or not |
| `/apexbot move rename <move> <new_name>` | Bots in this world still know it. Moves are shared by all your worlds, but what bots know is not, so those in other worlds have to be taught it again |
| `/apexbot move list`, `info <move>`, `delete <move>` | `info` says what the mod understood, which items it takes, how often it worked for whom, and who uses it at a rate of their own |

A move, for example: stand where you would begin, look at the spot for your opponent, `/apexbot move record slam`, do it, `/apexbot move record stop`, then `/apexbot move teach slam Bot1`. The [menu](#the-menu) can do all of it too, and with the mod installed, **B** ends any recording.

- **Moves** should be short, a combo of 2 to 10 seconds. Bots keep the order and the rhythm, and look where you looked, seen from your opponent. They only aim
  themselves to land a hit or to get the right block. They come closer before they begin with a step, not while they charge an item, and wait with a hit until it can land. They begin only if the distance is about right and everything the move takes is there, see below. An item can be replaced by one of its kind, such as another sword.
  Before a throw, they get as fast or as slow as you were, because pearls, potions and wind charges take over the speed of whoever throws them. Throws right after each other, such as a pearl and the wind charge that catches it, keep their exact rhythm.
  The gamerule `taught_moves` turns them off.
- **How often:** all moves on `auto` share one pause after each move, about 15 seconds for easy bots, 10 for medium, 6 for hard and 4 for extreme ones. Of those, the ones that hurt somebody are used more often. A move with a number of seconds comes up at that rate, a little earlier or later each time, whatever the other moves do. If it does not fit right then, for example because the opponent is too far away, the bot does it as soon as it does. After any move, it fights normally for at least a second.
- **When something goes wrong** in a move, the bot does that part again, up to two more times: it flies another round if the spear missed, puts the anchor down again if it was blown up,
  or takes off again if a trident did not launch it. If that does not help, it goes on without that part, and gives up only if nothing after it makes sense.
- **After a pearl**, the move goes on when the bot has landed, however long that takes. If the pearl went somewhere else, the bot throws another one, up to two more times. Before each new try it waits until its last pearl has landed, and a moment longer, so there is never more than one in the air. Every throw in Minecraft is a little random, so that happens to players too.
- **Attribute swaps** are repeated: if you took a weapon in hand in the same tick as the hit, bots hold the one from before until the hit is possible, and swap in that moment. `info` says "swapped from". The gamerule `attribute_swap` is only about ordinary fights.
- **A bot drops a move** and fights normally if the opponent gets away, if it is low on health, or if the move takes a few seconds longer than you did. That does not count as a failure of the
  move, except for the time. A move counts as "worked" only if the important steps did and somebody was hurt, if there were hits in it. `info` says what went wrong last.
- **Everything has to be there,** or bots do not begin: enough of each item for the whole move, arrows for a bow, and something to glide with for a flight. The weather and the dimension only count if something in the move depends on them:
  Riptide needs rain or water, a thrown trident with Channeling a thunderstorm and the open sky above the target, a burning arrow no rain, beds a dimension where they explode, respawn anchors one where they do, and a water bucket one where water does not evaporate. After `/apexbot move use`, `/apexbot debug` says what was missing.
- **Bots craft what is missing** out of what they carry, over several steps if needed: with oak logs in the kit and a move that takes oak pressure plates, they make planks and then plates. The same goes for buttons, doors and everything else with a recipe, also one from a datapack. It has to be exactly the item of the move, so spruce logs do not become oak plates.
  They begin only if they can finish, use up nothing with enchantments or a name, and need no crafting table, not even for large recipes. The gamerule `crafting` turns it off.
- **With a trident,** on the way down, they aim at where the opponent will be. They can still miss somebody who turns around.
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

### The menu

Press **B** in a world. The key is in Minecraft's controls, under ApexBot. At the top are the categories, with Home in the middle.

Home:

- **What is new** in the version you have. If there is a newer one, what is new in it comes first, and **Download** opens its page.
- **Updates:** the first time you open the menu after starting the game, the mod asks GitHub for its list of releases. It sends nothing about you, and never downloads anything itself. Betas, and versions without a jar for your Minecraft version, do not count.
- **World** puts your kits, moves, builds and settings into this world, see [For map makers](#for-map-makers). Only for operators.
- **Settings** opens [the settings](#the-settings). On a server, operators get those of the server, as with `/apexbot config`.

Kits:

- **+ Create a kit** shows the items in your inventory, asks for a name, and makes a kit from them. The name can have spaces. In commands, leave them out: the kit `My sword` is `/kit give Mysword`. That is why there cannot be a kit `Mysword` too.
- **Click a kit** to select it. At the right is what is in it, with buttons to equip it, to see every item in its slot, or to give it to others: tick players and bots, or type what `/kit give` takes, such as `@a !Steve`.
- **Edit...** chooses its icon, out of every item in the game, renames or duplicates it, overwrites the kit with your inventory, or deletes it. Without a chosen icon, it is the first item in the kit.

Gamerules:

- **For:** says whose rules these are: all bots, a team or a single bot. Click it, and it suggests `All bots`, `Team` and `Bot`, as the chat does for commands: choose with the arrow keys and Tab or Enter, or with a click. After `Team:` or `Bot:`, it suggests the names of all teams or bots in the same way, one at a time: the arrow keys and the mouse wheel lead to the others.
- **At the left** are the groups of rules. Click one to see its rules.
- **Click a rule** to turn it on or off. Gold is on. Combos can also be automatic: turn the mouse wheel over it, or click the value beside the one in the middle. Point at a rule for an explanation, and for where its value comes from, such as `like team reds`.
- **Reset all** makes a bot follow its team again, a team follow all bots, and for all bots everything goes back to the default. It asks first.
- Nothing counts before **Apply changes**. You can change rules for several teams and bots, and apply them together. If you leave the page with changes, it lists them and asks whether to apply or discard them, or to keep editing. Escape on that question goes back too, and loses nothing.

Difficulties:

- **For:** works as for the gamerules.
- **Turn the mouse wheel** to choose a difficulty. As with the gamerules, it counts after **Apply changes**. Clicking the one above or below does the same, and so do the arrow keys. If the bots do not all have the same one, it says `Mixed`, and how many have which.
- For all bots, it also counts for those in teams and those spawned later. For a team, also for bots that join it later. Whatever was chosen last counts.
- What a difficulty means can be changed in the [bot config](#the-settings).

Teams:

- **+ Create a team** asks for its name. Every team has a row that says how many of its members are alive and how many kills it has, and is brought up to date every second. Point at it for deaths, difficulty and whom it is attacking.
- **The buttons of a team** let it attack others (tick teams and players, or type what `/apexbot team start` takes), stop it, choose its members, spawn bots in it where you stand, or give it a kit.
- **Members:** a tick counts at once. Whoever is in another team moves over. `Add shown` and `Remove shown` are for everyone the search finds.
- **Edit...** renames, colors or deletes a team, or removes some of its bots.

Moves:

- **+ Record a move** asks for a name, and closes the menu. The Apprentice appears where you look. Do the move once, then press **B**: that ends the recording at once, and you choose whether to save it, try again or discard it. A recording that waits for this is saved if you leave the game. After 30 seconds, or when you die, a recording ends and is saved by itself.
- **Click a move** to select it. At the right is which items it takes and how many bots know it. Its icon is what you hit with last, unless you choose another.
- **Teach...:** a tick counts at once, and the one of a team is for all its bots.
- **Frequency...** has a slider for each bot that knows the move, and for teams and all bots: further right is more often, from every 120 to every 2 seconds. **Auto** leaves it to the difficulty.
- **Use...** lets bots that are fighting do it now, and **Items...** gives bots what it takes.
- **Preview** plays the move in 3D, with you and the Apprentice. Drag to turn it, drag with the right mouse button to move it, and turn the mouse wheel to zoom. Below is what you clicked and which keys you held: click or drag there to go to that moment. **Space** pauses, the arrow keys go one tick back or ahead, and it can play at half or quarter speed. **Path** shows the whole way with each click. The ground is always plain, blocks are only shown if the move places, breaks or clicks on them, and the flight of what is thrown or shot is estimated, because recordings do not have that. **Details** has every step as text, and how often the move worked.
- **Edit...** chooses its icon, renames it, records it again or deletes it. When you record it again, the old one stays until you save the new one.

Builds:

- **+ Save a build** saves what you have selected with the golden axe, and asks for a name.
- **Point at a build** to see its size and number of blocks. Its icon is the build itself, unless you choose an item. The block it has most of stands in for it until the server has read the build. While bots are building it, a bar shows how far they are, in all places together, and is brought up to date every second.
- **Click a build** to select it. The buttons at the bottom are for that one. **Materials** says what it takes in survival mode. **Build...** asks where, with how many bots, in which mode and which way its north side faces. **Show in the world** closes the menu, and a white box shows the room it takes on top of the block you look at, up to 100 blocks away. **B** builds it there, and sneaking with **B** goes back to the menu with that place filled in. Only you see the box.
- **Preview** shows the build in 3D. Drag to turn it, drag with the right mouse button to move it, and turn the mouse wheel to zoom. Faint lines with N, E, S and W show its directions, as it was saved. The slider at the bottom hides the upper layers, to look inside. Grass, leaves and water have the color of the biome you are in, and chests, signs and banners are shown without what is in or on them, because builds do not save that. A build of a million blocks takes a second or two. Only if more than a million faces can be seen, which takes gaps nearly everywhere, it asks for fewer layers.
- **In progress** at the left shows everything that is being built, with a bar for each place. You can send more bots there, remove some of them, or stop those that are building. Building it again in the same place carries on with what is missing.
- **Edit...** chooses its icon or removes the chosen one, renames it, replaces it with what you have selected now, or deletes it.

Practice:

- **A box for each thing to practice,** with bots made for it. **Spawn** puts another bot where you look, up to 99, and **Remove all** takes them away.
- **Stun slam:** the Stunslammer holds up its shield all the time. Disable the shield with an axe, and hit with a mace right after. Above your hotbar, you read how many hearts your hit takes through its armor, whatever its health, whether it was a stun slam (the mace at most a second after the axe), or that the shield has blocked it.
- **Combo:** the bot of that name runs at you and never hits back. Keep hitting it. Above your hotbar, you read how many hits your combo has, and once it is over, how long it was and your longest one since the bot was spawned. Only hits by hand count, and only those that push it: another one within half a second does not. In commands, this practice is called `combos`, because `Combo` is the first bot.
- **Edit...** lets you choose one of the bots, or **New ones** for all that you spawn from then on, in all worlds. Each bot has settings of its own, which are saved with the world. Both kinds have: health, and whether the bot walks from side to side, heals between your tries, takes no damage (on at first, with endless Resistance), comes back after it died, and keeps its items from wearing out. The Stunslammer also has: how long the shield stays down, resistance to knockback and explosions, and whether it keeps looking at you, sneaks, and walks back to its place. Combo also has: whether it runs at you, up to which distance (16 blocks at first), the longest break between two hits of a combo (1 second at first), and whether it jumps now and then. Point at one for an explanation.
- **Apply changes** respawns the bot where it is now, with everything you have changed. Until then, it stays as it was. It also helps if something is wrong with a bot.
- **Inventory...** opens what it carries, like a chest. At first, the Stunslammer has the best netherite armor and a shield with Unbreaking III and Mending. Combo has the best diamond armor, because netherite takes away 40% of the knockback. The Stunslammer uses any shield in its offhand or hotbar. **Kit...** replaces everything with a kit, and **Reset** brings back the first settings and items. `/invsee` and `/kit give` change what it carries at once.

Except for Home, the menu does the same as `/kit`, `/apexbot gamerule`, `/apexbot difficulty`, `/apexbot team`, `/apexbot move`, `/bot build` and `/apexbot practice`, so only operators can use it, and everything it shows is kept on the server. On a server, both sides need the same version of the mod.

### The settings

With [Mod Menu](https://modrinth.com/mod/modmenu) installed: Mods, ApexBot, and the configure button at the top right. Or without it, in the [menu](#the-menu): Home, Settings.

At the left are the four parts described below, and this toggle:

- **ApexBot is on** (green) or **ApexBot is off** (red) says whether the mod is on. Click it to turn the whole mod off or on again, at once, also in an open world. There, it asks first. While it is off, there are no bots and none of its commands, for example to
  try out `apexbot.sc` from the `carpet-script` folder, which has an `/apexbot` command too. Bots, teams and settings are kept, and come back. If the script did not load because the mod was on, use
  `/script load apexbot` afterwards, and `/script unload apexbot` before you turn the mod on again.
  On a server, it can only be turned on again with `"enabled": true` under `server` in `config.json` and `/reload`.
  If the server refuses, it stays as it was.

The parts:

- **Customize** is about the menu itself, and what you see in the game:
  - **Size** makes it smaller or bigger than the rest of the game, by one step of Minecraft's GUI scale, which itself stays as it is. While the menu is open, what is behind it has the same size. It only offers what your window has room for.
  - **Animations** can be turned off. Then everything changes at once.
  - **Saturation** shows it as a golden outline on the hunger bar, and exhaustion as dots behind it. With food in your hand, the bars also show how much hunger, saturation and health it would give, and every food says so in its tooltip. On a server without this mod, the saturation can be a little old, and there is no exhaustion, because Minecraft does not tell your game.
  - **Effect timers** shows the time left and the level on the icons of potion effects. The last 20 seconds are red. Effects of a beacon have no time, because they start over all the time.
  - **Zoom** brings things closer while you hold **Z**, and the mouse wheel changes how much. The key is in Minecraft's controls, under ApexBot.
  - These three are off until you turn them on, and only on your own computer. If you have another mod for the same, such as AppleSkin, Effect Timer Plus or Zoomify, that one is used instead.
  - **Tool** is the item to select builds with. **Change...** lets you choose out of every item in the game. It is kept on the server, and the same for every operator.
- **Bot config** changes how bots fight. It edits `config.json`.
- **Apprentice config** is about the Apprentice, your opponent while you record a move, and works like the gamerules: **Knockback resistance** (your hits do not push it), **Explosion resistance** (neither do wind charges and Wind Burst), **No gravity** (it does not fall) and **Glowing** (a bright outline, also through walls). Only explosion resistance is on at first. It counts from the next recording on, for everyone on the server.
- **Junk config** has every item in the game, to decide what bots do with it. Click on one: **red** is junk, which they throw away in a fight even if they could use it. Click again: **green** is always kept. Once more, and bots decide themselves, as they do about everything you have not chosen. **Search** finds items, and **Show** only those you have chosen. It is the same for all bots, and needs the gamerule `cleanup` (**Junk management** in the menu).

On these four, nothing counts before **Apply changes** either, and leaving with changes asks.

In the bot config:

- **Search** finds settings by their name or what they do.
- **Mode** chooses which settings you see. `Global` has those that matter in every combat mode, such as attack speed, eating and retreating, and the ones for the server. A combat mode has only what is special about it: `Crystal speed` for crystals, `Elytra mace speed` for mace. `All` shows everything.
- **Difficulty** chooses whose values you change: those of all bots, or only of one difficulty. A value for one mode and difficulty wins over one for all. `Mixed` means that the
  value now differs between them; setting one there makes it the same for all that have no value of their own.
- **Sliders** have a box next to them to type a number. What is not allowed, such as -1 or a speed above 100, turns red and cannot be applied. Only the settings for the server as a whole also take higher numbers than their sliders, in red as a warning. With the slider selected, the arrow keys move it in single steps.
- **Hover** over a setting to see what it does, what higher and lower values change, and the default. For `Mixed` ones, a warning comes first.
- **Reset** puts one setting back, **Reset all** everything, for all modes and difficulties. The mod stays on or off. Nothing is written before **Apply changes**, which leaves the screen open. In an open world, bots use the new values at once.

From Mod Menu, it edits the `config.json` on your own computer, for your own worlds.

**On a server**, operators open the same screen with `/apexbot config`. It shows the server's settings, and applying them changes the server's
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
- `server` has: `enabled`, `look_up_skins`, `hide_crowds_on_locator_bar`, `path_nodes_per_tick`, `look_around_ticks`, `save_interval`, and `log_bot_states`, which writes
  every change of a bot's state to the log.

## What is saved, and where

| File | Contents |
| --- | --- |
| `config/apexbot/config.json` | Your changes to the settings, see above |
| `config/apexbot/kits.json` | Your kits, for all worlds. Appears with the first `/kit create` |
| `config/apexbot/kit_icons.json` | The icons chosen for them in the menu |
| `config/apexbot/known_accounts.json` | Names and skins of random accounts from earlier crowds, so that the next one needs fewer answers from Mojang. Can be deleted |
| `config/apexbot/moves/<name>.json`, `builds/<name>.json` | Moves you have recorded and builds you have saved, for all worlds. The files can be copied to others, and replaced while the server runs |
| `config/apexbot/move_icons.json`, `build_icons.json` | The icons chosen for moves and builds in the menu |
| `config/apexbot/build_tool.json` | The item to select builds with, for all worlds |
| `config/apexbot/apprentice.json` | What the Apprentice is like, for all worlds |
| `config/apexbot/junk.json` | Which items are `"junk"` and which ones bots `"keep"`, for all worlds. After editing it, use `/apexbot config reload` |
| `config/apexbot/practice.json` | Settings and items of new bots for practicing, for all worlds. Appears with the first change. Those of each bot are in the `bots.json` of its world |
| `config/apexbot/menu.json` | The size of the menu, whether it is animated, and whether saturation, effect timers, zoom and name tags are on. Only on your own computer |
| `config/apexbot/build_list.json` | Size, number of blocks and most common block of every build, so that the menu does not have to read them all. Can be deleted |
| `<world>/apexbot/teams.json` | Members of each team, online or not, and its own `friendly_fire`, `difficulty`, `gamerules` and `color` |
| `<world>/apexbot/bots.json` | Gamerules and difficulty for all bots, and for each bot: whether it has a brain, own difficulty, combat mode, own gamerules, moves it was taught, position, skin, nickname. Also whether the health display is on |

A world can also have its own `kits.json`, `moves`, `builds`, icons, `config.json`, `practice.json`, `apprentice.json` and `junk.json` in `<world>/apexbot`, see [For map makers](#for-map-makers). What was replaced or deleted there or here is kept in `config/apexbot/backups`.

**Kits** are all in one file, `config/apexbot/kits.json`, which can be copied to others. You may edit or
replace the file while the server runs; the next kit command uses the new one. Kits that cannot be read (say, an item from
another version) are refused with the reason, but stay in the file.

After a restart, bots stand where they were, with the inventory, health and effects they had. They do not go on fighting until
told to. Settings are saved within 5 seconds, positions whenever the world is saved, so a crash costs little. A bot that died
does not come back, but one spawned with its name gets its settings again. `/apexbot kill` forgets them.

A file that is damaged is copied to `<name>.broken-<time>` before anything replaces it.

### For map makers

Kits, moves, builds and settings are on your computer, for all your worlds. Somebody who downloads your map does not have them. So before
you share it, open the menu in it, click **World** on the Home page, and then **Export to world**. They are then in the folder of the world.

- **Export to world** copies yours into the world. What has the same name there is replaced, everything else stays. It is a copy: if you change yours later, export them again.
- **Import from world** copies those of the world to your own, for all your worlds. If a name is taken, yours stays, and the new one gets a number, such as `sword_2`. Only settings replace yours, and it asks first.
- **Delete all data from world** takes them out of the world. Yours stay. With a tick, all bots, teams and gamerules go too.

Everyone who plays the map needs the mod, and still has their own kits, moves and builds there. The menu shows them in two rows, **This world** and **Own**.
Click a row to open or close it. At first, **This world** is open and **Own** is closed. The menu remembers that until you close the game, and opens **Own** when there is something new in it.

If both have a `sword`, the menu calls both of them that, because you see which row each is in. In commands, `sword` means the one of the map, so command blocks always give the right one. Your own is `own.sword` there, as in `/kit give own.sword @s`.
What you create is always your own. What you edit, rename or delete changes where it is.

Settings cannot be mixed. If the world has its own, those count there, and changing them there only changes that world: how good bots are, how new practice bots are set up, and the Apprentice.
What is about you or your computer never gets into a world: the look of the menu, the tool to select builds with, and the settings of the server.

## How it is organised

| Package | Contents | Knows about |
| --- | --- | --- |
| `api` | Interfaces: `BotBodies` (spawn, find, remove), `BotBody` (one bot), `BotControls` (keys and view direction), `BotBackend` (all of it, plus server events) | Minecraft types only |
| `entity` | The fake player behind those interfaces | `api`, `network`, `team` |
| `network` | The connection to nobody, looking up skins, `ConfigPackets`, what is sent for `/apexbot config`, and `KitPackets`, `GamerulePackets`, `DifficultyPackets`, `TeamPackets`, `MovePackets`, `BuildPackets`, `PracticePackets`, `WorldPackets`, `ApprenticePackets` and `JunkPackets`, the same for the menu | Minecraft types, `config`, `teach` |
| `ai` | `BotManager` runs all bots, `ApexBot` is what one bot knows, a `Brain` decides what it does. Bots for practicing have a `Drill` instead, such as `Stunslammer` and `ComboRunner`. `BasicDrill` is what they share | `api`, `team`, `config` |
| `ai.nav` | Finding a way, jumps over gaps included, and not walking off cliffs | Minecraft types only |
| `team`, `kit`, `config` | Teams, kits, gamerules, their files, and all numbers of the AI | Minecraft types only |
| `practice` | What can be practiced: each `Practice` has a box in the menu and a bot. `PracticeSetting` is what can be changed about them, `PracticeSetups` the file | `kit`, `config` |
| `world` | What a world can have of its own, for maps. `WorldFiles` copies it there and back, a `FileChange` makes sure that all of it happens or nothing. That both places are used at once is done by `Shelves` in `config`, where each place is a `Shelf` | `config`, `kit` |
| `teach` | Recording a player: `Recorder` watches, a `Recording` is frames (where, which keys) and acts (clicks), `Recordings` are the files. `Recorders` has everyone who is recorded, and the recordings that wait for a decision in the menu | Minecraft types, `config` |
| `build` | `Selections` is what players have selected, a `Build` is the saved blocks, `Builds` are the files, and `BuildList` is what the menu shows about them. `BuildLimits` says how big they can be, and warns about big ones. `BuildSite` is one order that several bots share: it divides the ground among them, and knows which block is next for whom. `BuildSites` has all of them. `Placements` is who is looking for a place in the world, and `Outlines` tells the game of each player which boxes to draw (`BoxesInWorld` in `gui` does that), or draws white `Dots` for those without the mod. `BlockWork` knows what to click to get a certain block. `Supplies` is what survival bots are given | Minecraft types, `config`, `api`, `text` |
| `nick` | Nicknames: who really is who, and showing it to the clients | `api`, `network`, `health` |
| `health` | The health below names, with vanilla's scoreboard | Minecraft types only |
| `spawn` | Crowds: random names, places to stand, and spawning a few bots per tick. `PracticeBots` spawns those for practicing, and brings them back | `ai`, `api`, `network` |
| `crowd` | Makes large crowds cheap: who is real (`PlayersAndBots`), who is nearest (`NearestPlayers`), what is solid (`Crowds`) | `api` |
| `mixin` | Leaves bots out of the player limit and of what is sent to everyone, and notices stabs with a spear for recordings. Those in `mixin.performance` are only for speed. All are in `UPDATE_GUIDE.md` | `api`, `crowd`, `entity` |
| `gui` | The settings and the menu, with a look of their own: `Style` has its colors and draws its frames, buttons and toggles, and `DrawnButton`, `DrawnSlider`, `DrawnTextBox` and `DrawnList` are Minecraft's widgets with that look, for each Minecraft version. Items come from `MenuItems`, because before the first world Minecraft cannot make any. `SettingsScreen` has four `SettingsPart`s: `CustomizePart`, `ConfigPart`, for which `ConfigEditor` in `config` does the work, `ApprenticePart` and `JunkPart`. Opened by the menu, by Mod Menu, or by `ServerConfig` when a server sends its settings. `MainMenu` has the key of the menu, `MainScreen` its categories (`CategoryBar`), each of which is a `Page`. Everything that moves is a `Glide`; screens are `SlidingScreen`s and lists `SmoothList`s. Where changes only count once they are applied, the page or part has `Edits`, which ask before they are lost; `RuleEdits` are those of rules. `RuleBox` is a rule with its toggle, `SideList` the list at the left of a page, and `ScrollWheel` is for choosing one of several values. A `WidgetGrid` has boxes in rows and columns, if needed in two `Fold`s, which open and close. A `BoxesPage` shows things that are kept on the server, an `IconsPage` with everything about the selected one at the right. Every window is a `LayoutScreen`, a `QuestionScreen` asks or tells something, and what the pages open are `MenuScreen`s, such as `AskScreen` for something to type, `ChooseWhoScreen` for players, `TickListScreen` for ticks that count at once, `WorldPartsScreen` for what to copy into a world, which the `WorldScreen` opens, `TextScreen` for something to read (`TextList`, also used for the changelog, which `ChangelogText` turns into text) and `IconScreen` for icons. `RecordingScreen` is what the key opens while a move is recorded. `SuggestBox` is a box with suggestions as for commands, for any page, and `WhoseBar` is the one for all bots, a team or a single bot. The names, groups and explanations of the gamerules are in `Gamerule`, and those for the Apprentice in `ApprenticeRule`. `MenuSize` changes the scale while the menu is open. Each `Extra` is something in the game itself that can be turned off: `FoodOverlay` and `FoodTooltip` (a `Meal` is what a food does, `FoodPackets` in `network` is what the server tells), `EffectTimers` and `Zoom`. `Extras` connects them with the game. `NameTags` is `/nametag`. `PreviewScreen` shows a build in 3D: its `BuildView` handles the mouse, a `BuildModel` is every face that can be seen (`BlockFaces`, and `FluidFaces` for each Minecraft version), and `BuildRenderer` draws a `BuildPicture` of it, with a `BuildCompass` below. `BuildIcon` draws a small one the same way. `MovePreviewScreen` plays a recorded move: a `Replay` is everybody and everything at any moment of it, with `Actor`s, which are players that are in no world, on a `Stage` with the ground and the blocks. What is thrown is a `Flight`. `MoveView` handles the mouse (`ModelView` is what it has in common with `BuildView`), `MoveRenderer` draws a `MovePicture`, `Timeline` has the keys and clicks, and `ActText` says what happens. `FrequencyScreen` has a `FrequencyRow` for each bot. Never loaded on a server | `config`, `update`, `kit`, `team`, `teach`, `spawn`, `network`, `ApexBots` |
| `update` | `Updates` looks for a newer version, on each `Site` that has the mod. The address of the mod on Modrinth belongs into `Site`; without it, only GitHub is asked. Only used by the menu | nothing else |
| `text` | `Paint`: the colors of everything the mod says. Names, values and side notes are only marked in messages; which color that is, is decided here | nothing else |
| `command` | `/apexbot`, with one class per group of subcommands, `/bot` (`BotCommand`, `OrderCommands`, `BuildCommand`), `/kit`, `/heal`, `/nick`, `/skin`, `/healthdisplay` and `/invsee`. `KitRequests`, `GameruleRequests`, `DifficultyRequests`, `TeamRequests`, `MoveRequests`, `BuildRequests`, `PracticeRequests`, `WorldRequests`, `ApprenticeRequests` and `JunkRequests` do for the menu what the commands do. What can be done with a team, a move, a build or the files of a world is in `TeamActions`, `MoveActions`, `BuildActions` and `WorldActions`, for both | everything above |
| `ApexBots`, `BotFile`, `FakePlayersMod` | Put the above together, save the bots, and connect it to Fabric's events | everything |

The AI never moves a bot itself. It presses keys, clicks and turns the view through `api`, so clicks obey reach, cooldowns
and line of sight, and either side can be replaced without touching the other:

- **Another physics backend:** implement `BotBackend`, and create it in the constructor of `ApexBots`.
- **Another AI, or a new combat mode:** write a `Brain`, name it in `CombatMode`, add its numbers to
  `resources/apexbot/profiles.json`, `slowest` included, and what items it needs to `Arsenal`. `Director` then mixes it with the others.
- **Something new to practice:** add an entry to `Practice`, its first items to `PracticeSetup`, and a `Drill` for what its bot does. Its box, edit screen and commands are then there.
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
cobwebs, repairing armor, totem, getting away to heal, bracing against dives, potions, golden apples, chasing with
pearls, opening up webbed targets, putting a cobweb on the target, and finally `Melee`, the fight itself.

`Retreat` gets a hurt bot away in stages, depending on its health (1 heart is 2 health, the numbers are those of extreme bots):

| Below | What it does |
| --- | --- |
| `eat_hp` (16) | Backs off while eating a golden apple |
| `run_hp` (12) | Turns around and runs, then eats |
| `bubble_hp` (8) | Covers itself with cobwebs (`WebBubble`) and eats in there |
| `totem_hp` (6) | Takes a totem into the offhand, whatever else it is doing |
| `retreat_hp` (3) | Throws a pearl, then eats |

Running, cobwebs and pearls each have their own pause of `retreat_cd`. `WebBubble` first stops in the middle of a block, looks which blocks the body is in, and fills exactly those. It replaces what is
broken. The crystal and minecart modes have no bubble and do not run. When a totem has saved the bot, `TotemSwap` notices in the same tick: the shield goes back into the offhand, and all potions are thrown again before anything else.

Pearls are meant to last: there is a long pause between those thrown after a target (`pearl_cd`), and the last few (`pearl_reserve`) are only for getting away.

`WebTrap` puts one cobweb where the feet of the target are, or will be in a moment. It does that right after a hit or while coming closer, so it costs hardly any hits, and never where the bot
or a teammate would be caught too. After that, the bot hits above the cobweb. It works in sword, diamond SMP and mace mode, with cobwebs from the kit. `web_frequency` in the config says how often
(every 15 seconds on easy, 5 on extreme), and the gamerule `web_trap` turns it off.

`AttributeSwap` changes weapons in the tick of a hit. Minecraft then still counts the damage and the charge of the weapon from before, but the enchantments and everything else of the new one. All modes use it, for three things:
an axe against a raised shield, without the pause for changing weapons; whatever on the hotbar would hurt more, which is mostly a mace with Breach against armor; and the mace for a smash, after falling with the axe or sword in hand.
It asks the game what each weapon would do, so it knows no certain items. A mace with Breach gets a free slot on the hotbar if there is one. `attribute_swap_chance` says how often (15% of the hits on easy, 40% on medium, 70% on hard, all on extreme), and the gamerule `attribute_swap` turns it off.

A bot stays with its target for `focus_time` ticks, or until that one dies or is more than 6 blocks away (32 for mace), and then goes for whoever is
closest. `WebEscape` pours water on top of cobwebs at the feet, even if the bot only touches a corner, steps away from those beside its head, and washes
away the ones it is inside of. Where water evaporates, it steps away from all of them. If that fails, it tries another way: water on the web's side or top, or a pearl.
`WaterPickup` goes back for water that was left behind. In diamond SMP mode, a bot whose last bucket is empty fills it at the nearest water within 16 blocks, whoever poured that. This comes before fighting, but not before staying alive.
If it cannot get to that water, it tries other water, or fights on.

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
What somebody has chosen in the junk config (`JunkRules`) counts more than all of that. Whatever a taught move takes, or can be crafted from, stays too.
`Doors` opens doors, copper doors and fence gates that the way leads through, in fights and for `/bot go` and `/bot follow`. They stay open. `Terrain` marks them as `DOOR`, and `PathFinder` only leads straight through, never
around a corner in the doorway. Closed iron doors count as walls, open ones do not. `BotManager.mayOpen` keeps two bots from clicking on the same door at once, which would close it again. The gamerule `doors` turns it off;
bots then only use doors that are open. Trapdoors are not opened.

`Planks` crafts logs of any wood into planks, in every mode, for `Climb` to build with. A stack of logs becomes four stacks of planks, so it makes only as many as fit with one slot left empty (more with a
shulker box, as many as `Restock` needs for what is in there), throws nothing away for them, and goes on when there is room again. Logs that a taught move needs stay logs. The gamerule `crafting` turns it off.

`MoveCrafting` crafts what taught moves take, first for doing each of them once, then for up to four times. `CraftingBook` looks the recipes up by what comes out. A plan is made on a `Draft` of the inventory, and only its first step is carried out, so it always fits to what the bot has by then.
`MoveConditions` says what keeps a move from working right now. To add a condition, ask there whether a `Step` of the move depends on it.

`Orders` is what `/bot` tells a bot. For a bot without a brain (`ApexBot.hasBrain`), it is all that ever runs. It walks with the same `Footwork`, `Parkour` and `Climb` as the fighting modes. While it follows or goes somewhere, the
brain runs too and does what is urgent; while it holds keys or clicks, only `Orders` runs. To add a command, see the comment at the top of `OrderCommands`.

**Building**, for `Orders`. What has to be done is in the package `build`, how one bot does it is here:

| Class | What it does |
| --- | --- |
| `BuildJob` | One bot at work: takes a block from the `BuildSite`, goes there, clicks, and checks whether it worked |
| `BuildSpots` | Where a bot can stand or hover to reach a block, and where scaffolding leads up to a roof. `WalkMap` in `ai.nav` tells it where the bot can walk to |
| `BuildAim` | Where to look, so that the block ends up the right way round |
| `Tunnel` | A bot on foot digs its way out of a closed room, or into one, along a way found by `DigPath` in `ai.nav` |
| `Hover` | Flying in creative mode, along a way found by `AirPath` in `ai.nav`, or through walls as a spectator |

**Taught moves** come from a `Recording`:

| Class | What it does |
| --- | --- |
| `MovePlan` | A recording seen from the opponent: distances and angles instead of positions. Each click becomes a `Step` such as `HIT` or `PLACE` |
| `MoveRun` | One bot doing a move once. Here is what it waits for, what it does again after a mistake (`recover`), and when it gives up |
| `Flight` | Where to look and when to press jump while a move is done with an elytra |
| `TaughtMoves` | When a bot uses which move. It comes before `Director`, so it works in every combat mode |
| `MoveBook` | All plans, shared by the bots |
| `Clicks` | Finding items, and aiming at the right side of a block |
| `SoftLanding` | Wind charge at the ground before a deep fall ends. `MaceAttack` uses it too |
The crystal and minecart modes are both an `ExplosiveBrain`, which has all they share: keeping the distance, getting out of craters, totems, the sword. `Blasts`
decides whom an explosion would hurt.

**Blast Protection cancels wind**, for bots as for players: each level on each piece takes away 15% of the push from wind charges and
Wind Burst. One piece with level 4 leaves 40%, two leave nothing. Netherite only softens the
ordinary knockback of a direct hit by somebody else's wind charge. A target that cannot be hurt, such as a player in creative mode,
or one that blocks with a shield, gives no Wind Burst launch either.

What Minecraft changes often is kept in small classes, among them `Arguments` for commands,
`ExplosionPush`, which reads from a packet how an explosion pushes a player, and `DrawnList`, how a list on a screen is drawn.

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
before it falls (the game allows no critical hits while sprinting), hard and extreme bots chain critical hits, and it does not go for other water while it still has a full bucket. In mace mode:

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
gradlew runClientGameTest # Uses the menu and the settings screen with mouse and keyboard. Only the menu: environment variable APEXBOT_ONLY=main-menu, only saturation, effect timers and zoom: APEXBOT_ONLY=extras, only the previews of builds and moves: APEXBOT_ONLY=preview, only name tags: APEXBOT_ONLY=nametag
gradlew physicsTest      # Opens three game windows and compares a bot with a real client, tick by tick
```

The tests are in `src/gametest`, which is not part of the repository. The mod builds without them. The world of the server tests is kept between runs. If duels no longer end in time, delete `build/run/gameTest/world`: craters pile up in it. Even in a new one, about 2 in 100 minecart duels never end, because both bots are stuck at different depths of a crater. Then `minecartFightsEndWithAWinner` fails. Run it again before looking for a mistake.

`OptionsGameTest` lets bots fight with every setting at its lowest, middle and highest, and with random mixtures. That is hundreds of fights: with the environment variable
`APEXBOT_PART` set to `1/5`, it plays the first fifth of them. To run only some tests, set `JAVA_TOOL_OPTIONS` to `-Dfabric-api.gametest.filter=*:options_game_test_mace*`.

`physicsTest` plays 74 scenarios. A real client and a bot get the same keys on identical courses, and their positions
have to match to a millionth of a block in every tick, along with ground contact, sprinting, height, health and hunger.
Reports are written to `build/run/physicsPart*/parity-report.txt`. It also runs
`/bot verify`, checks the Tab list, `/list` and a skin (needs internet), has a bot attack the player,
closes and reopens a world with bots in it, uses `/nick` and `/skin` on bots and the player (needs internet), checks the health below names, what Tab offers, and clicks
around in `/invsee`, and uses the settings screen with mouse and keyboard (`APEXBOT_ONLY=config-screen` for just that, `APEXBOT_ONLY=config-on-off` for only turning the mod off and on). These have an allowance:

- *Another player walking into you* may differ by 0.2 blocks. A real client sees other players about 4 ticks in the past,
  so it is pushed later. A bot sees them where they are. Measured: 0.19 blocks.
- *Wind charge at your feet* may differ by 0.001 blocks and *mace with wind burst* by 0.002, because the game rounds the push on its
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

See [UPDATE_GUIDE.md](UPDATE_GUIDE.md).

## Publishing a version

1. Change `version` in `gradle.properties`, and write what is new into `src/main/resources/assets/apexbot/changelog.md`. Its first line is `# ApexBot <version>`. The menu shows headings, lists, bold text, code and simple tables. `MainMenuTest` compares how it begins, so change it there, too.
2. Make a release on GitHub with the tag `v<version>`, the same text, and the jar. Its name has to stay as it is, because the end, `+mc26.4.1.jar`, tells the mod which Minecraft version it is for.
3. Do not mark it as a pre-release, or players will not hear about it.

## Performance

Measured on 26.3 with an i5-12400F. The server has 50 ms for each tick; as long as it needs less, the game runs at its full 20 ticks per second.

| | 0.1.3 | 0.1.4 |
| --- | --- | --- |
| 500 against 500, SMP kits, hard | 122 ms per tick | 42 ms per tick |
| 1000 against 1000, SMP kits, hard | 394 ms per tick | 79 ms per tick |
| 1000 builders in creative mode, a build of 61,000 blocks | 70 ms per tick | 22 ms per tick |
| 1000 builders in survival mode, the same build | 64 ms per tick | 23 ms per tick |

So on this computer a thousand bots can fight, or build, at full speed. With two thousand fighting, the game runs at about 12 ticks per second instead of 20. The AI is a fifth of what a fight costs. The rest is what Minecraft does for every player,
and grows with their number, no longer with its square. How many of them your own game can draw is another matter: that is up to your graphics card.

Looking for jumps costs nothing measurable on flat ground. On ground that is nothing but pillars, steps and holes, 200 bots take about 1.5 ms
per tick more than without it (16 instead of 15 ms, on 26.4.1).

What makes large numbers possible:

- Bots in the same place are found by small columns instead of one by one, and the nearest player by squares of the ground (`BotsInSection`, `NearestPlayers`).
- Bots with the same targets share one list (`TargetLists`).
- Nothing is sent to bots: no chunks, sounds, particles or messages. They track no entities and have no locator bar.
- With more than 50 bots, their dots leave the locator bars of players (`LocatorDots`), because drawing them costs FPS. Real players keep theirs.
  `hide_crowds_on_locator_bar` turns this off. The dots come back at 40 bots, so that they do not flicker during a fight.
- `/nametag off` saves drawing the names. With 100 bots in view, a client went from 500 to 698 FPS.
- Clients that have the mod draw held items faster (`DrawGroupMixin`). Everything looks the same.
- Bots don't work towards advancements, which are checked on every inventory change. Not preparing them either saves over a quarter of the time
  that spawning a bot takes.
- After an autosave, bots are saved a few per tick (`BotSaves`). Before, a thousand bots stopped the game for 8 seconds every five minutes.
- Bots with random names are not saved when they die. Nobody can spawn them again.
- Pathfinding shares one budget per tick between all bots, and terrain lookups are cached for the tick.
- Chunk loading is only updated when a bot enters another chunk section.
- Builders look for the next block only near where they are, and find each other by place (`Nearby`).
## Other mods

Tested together with Sodium, Lithium, C2ME, FerriteCore, EntityCulling, ImmediatelyFast, ScalableLux, MoreCulling and Iris. All of them can be installed at the same time.

## Known limits

- In survival mode, bots that build can fail to reach some blocks, mostly high up. They try again as long as that gets more of them right, and only what is left then is put in at the end without a click. The chat says what that was. A single bot is slow: an arena with 35 blocks of obsidian takes it about ten minutes.
- Builders stay away from lava, but now and then it still catches one. The others go on without it.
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
  `playerdata`. Those with random names are not saved when they leave.
- With a thousand builders in survival mode, a build of 61,000 blocks took about 14,000 ticks (12 minutes), and taking the scaffolding away afterwards takes much longer than that: they wait for each other to come down. Smaller crews are better there.
- Saving a thousand bots after an autosave takes about a minute, a few per tick. If the server crashes in between, some of them come back with what they had at the last one.
- With `friendly_fire` off, teammates can still hurt each other with respawn anchors, because the game does not know who set one off.
- `/team modify pb_<team> friendlyFire` does the same as the gamerule for that team. The team name is in lower case there.
- Vanilla teams are cleared when a bot dies or is removed, `/apexbot` teams are not.
- Auto-jump and double-tap sprinting are not included. Both are options of the client, not physics.
