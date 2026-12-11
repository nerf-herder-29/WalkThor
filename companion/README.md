# WalkThor companions

Small mods that run inside a game (in Eden) and talk to WalkThor on the same device, so the
bottom screen can show what's happening in the game, live.

## Breath of the Wild (Switch 1.6.0) — step 1: hello

`botw/main.cpp` only connects to WalkThor (127.0.0.1, port 47290), says hello and sends a
heartbeat every second. It reads nothing from the game and changes nothing.

It's built by the "Companion mod" workflow (exlaunch, devkitA64). The built mod is committed to
`companion/dist/WalkThor-Companion-BotW.zip`, holding `exefs/subsdk9`.

To try it in Eden: long-press Breath of the Wild → Addons → Install → Mods and content → choose
the zip (or copy its `exefs` folder into `load/01007EF00011E000/WalkThor Companion/` in Eden's
data folder). Start the game; after about ten seconds WalkThor's Diagnostics should say the
companion is connected.

No game code or assets are included: the mod only calls the game's own functions by name.
