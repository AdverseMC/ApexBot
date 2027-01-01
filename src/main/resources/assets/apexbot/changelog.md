# ApexBot 0.1.4

## Faster
- **Large fights:** 1000 against 1000 needs about a fifth of the computing power it needed before, and 500 against 500 about a third. On a computer with an i5-12400F, 500 against 500 now run at the full 20 ticks per second.
- **Large builds:** 1000 builders need about a third of the computing power, in creative and in survival mode, and the game keeps its full 20 ticks per second on that computer.
- **No more freezes with many bots:** Minecraft saves everyone every five minutes, which stopped the game for up to 8 seconds with a thousand bots. They are now saved a few at a time.
- **More FPS with many bots in view:** about twice the FPS with 1000 armed bots standing in view, and a smaller gain in fights. Everything looks the same. Only for players who have the mod installed themselves.
- **Locator bar:** with more than 50 bots, their dots are hidden, because they cost FPS. Real players keep theirs. To always see all dots, turn off "Hide crowds on locator bar" in the settings.
- **Deaths:** bots with random names are no longer saved when they die, because nobody can spawn them again. That also leaves fewer files in your world.
- Bots fight, move and build as before.
- **Other mods:** tested together with Sodium, Lithium, C2ME, FerriteCore, EntityCulling, ImmediatelyFast, ScalableLux, MoreCulling and Iris (without a shader pack).

## FPS with 1000 armed bots
Measured on a computer with an i5-12400F, together with the other mods named above. Fights differ each time, so those numbers are rough.

| | Without the fix | With the fix |
|---|---|---|
| Standing in view, 26.3 | 17 FPS | **42 FPS** |
| Standing in view, 26.4.1 | 20 FPS | **46 FPS** |
| Fighting, 26.3 | 26 FPS | **38 FPS** |
| Fighting, 26.4.1 | 33 FPS | **41 FPS** |

## For developers
- `UPDATE_GUIDE.md` explains how to move the mod to another Minecraft version, and `AGENTS.md` how the code is organised.
- What only makes the mod faster can be turned off with one line, and everything still works.

Made by AdverseMC, for Minecraft 26.3 and 26.4.1 (Fabric).
