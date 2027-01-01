# ApexBot 0.1.5

## Added
- **A new look for the whole menu:** dark obsidian and gold, with the categories at the top. Click a kit, move or build to select it, and everything you can do with it is right beside or below it. Gamerules are in groups at the left, with an icon and a short explanation for each. Home shows how many bots, teams and kits there are.
- **Preview of moves:** "Preview" on the Moves page plays a recorded move in 3D, with you and the Apprentice. You can turn, move and zoom the view, pause, go tick by tick, or play it at half or quarter speed. A timeline shows your clicks and which keys you held, and "Path" shows the whole way.
- **How often each bot uses each move:** "Frequency..." on the Moves page has a slider for every bot that knows the move, and for teams and all bots, from every 120 to every 2 seconds. "Auto" leaves it to the difficulty. As a command, with 1 to 600 seconds: `/apexbot move frequency <move> <seconds|auto> <bots>`.
- **A clear box around your build selection,** instead of white dots: white edges, see-through sides, the first corner in red and the second in blue. You see it while the golden axe is in either hand. "Show in the world" has the same box. Needs the mod in your own game, otherwise you still see dots.
- **Positions for spawning:** `/apexbot spawn <name> <x y z>`, `/apexbot mass_spawn <number_of_bots> <x y z>` and `/apexbot team mass_spawn <number_of_bots> <team> <x y z>`. Of a crowd, the bot in the middle stands at the position.
- **Every command except `/nametag` works in command blocks:** impulse, repeating, chain and in a minecart. Commands for yourself, such as `/heal` or `/kit equip <kit>`, are for the closest player there.
- **`/nametag on` and `/nametag off`** show and hide all names above heads, and the health below them, only for you. It gives more FPS in large fights: with 100 bots in view, 501 instead of 387. Needs the mod in your own game, and works on every server then.
- **Remove a number of bots:** from a build with "Fewer bots..." next to "More bots...", and from a team with "Remove bots..." under "Edit...". As commands: `/bot build mass_remove <number_of_bots> <build>` and `/apexbot team mass_remove <number_of_bots> <team>`. Bots that are still on their way count too, and players stay.

## Changed
- **"Taught move frequency" is gone** from the bot config, because every bot now has its own frequency for each move. If you had changed it, that no longer counts, and all moves start on "Auto".
- **"For:" on the Gamerules and Difficulties pages** suggests All bots, Team and Bot, as the chat does for commands. After "Team:" or "Bot:", it suggests their names.
- **Everything that is being built** is in one list, under "In progress" on the Builds page.
- **All settings are on one screen,** with Customize, Bot config and Apprentice config at the left.
- **In a repeating command block**, commands that spawn bots, start a build or a recording, or open a screen run once when it is turned on. Before, `/bot build start` sent more builders every tick.
- Bots spawned by a command block without a position appear on top of it, not inside it.
- `/nick` and `/skin` do nothing if somebody has that name and skin already.
- **Builders in survival mode** stand on top of obsidian and other hard blocks to mine them, if they can.
- **The whole selection is made right:** builders dig stairs to buried blocks and put back what they dug away. They also remove grass and snow, fill up springs of water and lava, and keep away from lava.

## Fixed
- **Builders in survival mode** sometimes began to take their scaffolding away while a block was still missing. They then had to put it up again for that block. Now they finish building first. The more they have to climb, the more time they get.
- **Mining was blocked by other builders**, who placed blocks in front of or around a bot that was mining. Now they wait until it is done, and cannot push it away.
- **Blocks that builders gave up on** were put in without a click, or stayed wrong. In tests with arenas full of obsidian, that was 4 to 13 blocks each time, and is now none.
- Builders got stuck in cobwebs.
- **Several pearls in the air:** when a move such as a pearl with a wind charge failed, the bot threw the next pearl before the last one had landed, and was teleported away later. Now it waits for the pearl to land first, in moves and in fights.

Made by AdverseMC, for Minecraft 26.3 and 26.4.1 (Fabric).
