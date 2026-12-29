# ApexBot 0.1.3

## Added
- **Attribute swaps:** bots change weapons in the very moment of a hit. The axe breaks a shield without a pause, a mace with Breach hits as often as a sword, and an axe or sword gives a smash with the mace more damage. Better bots do it more often. The gamerule `attribute_swap` turns it off, and `Attribute swaps` in the bot config says how often.
- **Swaps in moves:** if you swap weapons in the moment of a hit while recording, bots do the same.
- **Preview of builds:** click a build in the menu, then Preview, to see it in 3D. Drag to turn it, drag with the right mouse button to move it, and turn the mouse wheel to zoom. The slider hides the upper layers, so you can look inside. N, E, S and W show its directions. A small picture of each build is also its icon now, unless you have chosen another one.
- **Turning builds:** choose which way the north side faces, instead of 90, 180 or 270 degrees. The same goes for `/bot build start`.
- **Saturation** on the hunger bar, as a golden outline. With food in your hand, you see how much hunger, saturation and health it would give, and every food says so in its tooltip.
- **Effect timers:** the icons of potion effects show how long they last, and their level.
- **Zoom:** hold Z, and turn the mouse wheel for more or less.
- Saturation, effect timers and zoom are off at first. Turn them on in the menu, under Settings, Customize.
- **Apply changes:** gamerules, difficulties and settings only count once you click it. If you leave with changes, the menu lists them and asks whether to apply or discard them.
- **Movement in the menu:** what you open slides in from below, and only the categories slide sideways.
- **Apprentice config** in the settings: knockback resistance, explosion resistance, no gravity and glowing for your opponent while you record a move.

## Fixed
- **Moves with throws**, such as a pearl grapple: bots ran while they threw, so the pearl went somewhere else. Now they are as fast as you were, look the right way first, wait until the pearl has landed, and throw again if it missed.
- **Lunges** with a spear right after taking it in hand were missing in recordings. Record such moves again.
- **Building:** bots now also remove blocks that are in the way where the build has air. Before, a pillar inside a house stayed there. They clear the whole box you selected before they build, and look again at the end.
- So terrain, or another build that reaches into this box, goes too: select closely around what you save. Water, lava, grass, bedrock and portals stay where the build has air.
- **Big builds in survival:** much less lag with many bots, and far fewer of them stand around or get stuck on the way.
- **Builders in survival mode** now behave like players: they climb down on scaffolding instead of jumping off roofs, and falling hurts them. They heal by themselves and need no food. Locked in, they look for a way out, or dig one and close the hole again.
- **Open trapdoors:** bots no longer walk onto them and fall down beside them.
- **Pistons**, such as those of a vault door, no longer push things around when a build is finished.
- **Closed rooms in creative mode:** bots go through the wall as spectators, instead of breaking a block and putting it back.

Made by AdverseMC, for Minecraft 26.3 and 26.4.1 (Fabric).
