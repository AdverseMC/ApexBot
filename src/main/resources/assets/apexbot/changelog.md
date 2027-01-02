# ApexBot 0.1.6

## Added
- **Practice:** a new category in the menu with bots made for practicing, each in a box of its own.
- **Stun slam,** the first one: the **Stunslammer** holds up its shield all the time, so that you can practice to disable it with an axe and hit with the mace right after. You can change its shield delay, explosion and knockback resistance, health, inventory, whether it looks at you, and more.
- **Combo:** runs at you and never hits back, so that you can practice long combos. It shows how many hits your combo has, and your longest one. You can change how far it follows you, how soon a combo ends, whether it strafes or jumps, and more.
- **As many of these bots as you want,** each with its own settings. **Apply changes** respawns a bot where it is, with everything you have changed.
- `/apexbot practice` does the same with commands.
- **World,** a new button on the Home page, for map makers. **Export to world** puts your kits, moves, builds and settings into the folder of the world, so that everyone who downloads your map has them. **Import from world** copies those of a map to your own, and **Delete all data from world** takes them out again. Whatever is replaced or deleted is kept in a backup.
- **Your own kits, moves and builds work in every map,** next to those of the map. The menu has a row for each, **This world** and **Own**, which open with a click. Both can have a `sword`. In commands, yours is then `own.sword`.
- `/apexbot world` does the same with commands.
- **Crafting for moves:** bots craft what their taught moves take out of what is in their kit, such as oak logs into planks and then into pressure plates, buttons or doors.
- **Junk config,** a new part of the settings: decide for every item whether bots throw it away or keep it.

## Changed
- **Only for Minecraft 26.4.1.** The last version for 26.3 is 0.1.5.
- **Bots only start a taught move if it can work:** they need enough of every item, and the right weather and dimension if something in the move depends on them, such as a thunderstorm for Channeling.
- The gamerule **Crafting** is now about everything that bots craft, not only planks.
- **New names for gamerules** in the menu: Revenge, Xbow-carting, Restock shulkers, Web bubbles, Web trapping, Pathfinding, Bridges & Towers, Shield-disables and Junk management. In commands, they are called the same as before.

## Fixed
- `/apexbot help move` did not mention `/apexbot move frequency`.
- `/nametag off` still showed the names of those behind walls if you have the mod EntityCulling. Now all names are off.

Made by AdverseMC, for Minecraft 26.4.1 (Fabric).
