# ApexBot 0.1.2

## An in-game menu
Press **B** in a world to open it. You can change the key in Minecraft's controls. On a server, you need the mod too, and you have to be an operator.

- **Kits:** make a kit from your inventory, give it an icon, look at it, equip it, or give it to players and bots.
- **Gamerules:** turn every rule on or off with a click, for all bots, for a team or for a single bot.
- **Difficulties:** choose how well bots fight with your mouse wheel, again for all, a team or one bot.
- **Teams:** create teams, choose who is in them, spawn bots, give out kits, and start or stop fights.
- **Moves:** record a move, save it or try again, and teach it to bots and whole teams.
- **Builds:** save what you have built, see where it will go before bots build it, and watch a progress bar. Send more bots, or stop them.
- **Home:** what is new, and whether there is an update. For that, it asks GitHub when you first open the menu. Nothing is downloaded by itself.
- **Settings:** turn the mod on or off, **Customize** the menu, or change how bots fight under **Bot config**. The same screen opens from Mod Menu and with `/apexbot config`.
- **Customize:** make the menu smaller or bigger than the rest of the game, turn its animations off, and choose the item you select builds with.

## Changed
- You now select builds with a **golden axe** instead of a wooden axe or a stick. You can choose any other item in the menu, or with `/bot build tool_item set`. An item you have chosen before stays.
- Turning the mod off or on in the settings counts at once. In a world, it asks first.

## Added
- **Turned builds:** add `90`, `180` or `270` at the end of `/bot build start`.
- `/bot build stop <build>` sends its builders away, and `/bot build rename` gives a build another name.
- **Gamerules for teams:** `/apexbot gamerule pearling false reds`. A bot's own rule wins over the one of its team.
- `/apexbot team rename`, `/apexbot team color` and `/apexbot team stop`.
- `/apexbot move rename`, and `/apexbot move give` for the items a move takes.
- The commands for moves also take the name of a team.
- `/apexbot difficulty hard` without names is for all bots, also those you spawn later.

For Minecraft 26.3 and 26.4.1 (Fabric).
