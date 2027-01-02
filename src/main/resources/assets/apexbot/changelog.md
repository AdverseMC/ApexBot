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

## Changed
- **Only for Minecraft 26.4.1.** The last version for 26.3 is 0.1.5.

## Fixed
- `/apexbot help move` did not mention `/apexbot move frequency`.
- `/nametag off` still showed the names of those behind walls if you have the mod EntityCulling. Now all names are off.

Made by AdverseMC, for Minecraft 26.4.1 (Fabric).
