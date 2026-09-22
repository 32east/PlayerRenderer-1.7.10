# PlayerRenderer — Minecraft 1.7.10

A paper doll for Minecraft 1.7.10 / Forge, built for the GT New Horizons modpack: your player model drawn in a
corner of the HUD, animated live, the way Bedrock Edition shows it. Where it sits, how big it is, how it turns and
when it shows are all configurable, in a settings screen or by dragging it around with the mouse.

## Features

| | |
|---|---|
| Paper doll on the HUD | position and size as a share of the screen, X/Y/Z rotation, mirroring, four corner presets |
| Turning | *Lock*: the doll always faces you and only tilts its head up and down; *Look Around*: it faces you, its head follows where you look and its shoulders follow a little; *Unlock*: it turns with you in the world |
| Postures | sneaking, riding (the mount is drawn too), Et Futurum Requiem's elytra; *Auto*, *Manual*, *Force standing* or no offset |
| Details | hurt flash, arm swing, world light with a minimum, light direction, name tags of other players |
| Visibility | toggle key (F8), hide under F3, hide while a screen is open, show only while sprinting/sneaking/flying/riding |
| Other entities | show another player by name; in Et Futurum's spectator mode, show what you are spectating |
| Settings screen | tabs, sliders, reset buttons, tooltips; opens from a key (unbound by default) or Forge's mod list |
| Visual editor | left drag moves the doll, right drag turns it, the wheel resizes it |
| Languages | English, Russian, Simplified and Traditional Chinese |

Settings are stored in `config/playerrenderer.json`.

### Notes for GT New Horizons

- Angelica caches the HUD and redraws it only a few dozen times a second. The doll is therefore not drawn from
  `RenderGameOverlayEvent`; it is drawn every frame at the end of the frame (or just before an open screen draws
  itself), so it stays smooth.
- SkinPort swaps in its own player renderer; the doll uses whatever renderer is registered, so 64×64 skins and
  slim arms show on the doll too, and so do layers other mods draw on the player.
- A layer that throws while the doll is drawn is caught and logged (three times at most); it does not crash the game,
  and the GL matrix stacks are unwound.

## Building

The GTNH gradle plugin needs a Java 25 JVM, and its source patching step needs Azul Zulu 21; both are expected in
`C:\jdk\` (see `org.gradle.java.installations.paths` in `gradle.properties`). `build.sh` points `JAVA_HOME` at JDK 25.

```sh
./build.sh build        # unit tests + build/libs/playerrenderer-<version>.jar (the reobfuscated one)
./build.sh installMod   # copies it into the GTNH mods folder as playerrenderer.jar; refuses while the game runs
```

The version comes from the git tag; with commits after the tag the jar name carries the commit.

## Tests

- **Unit tests** (`./build.sh test`): config model and validation, the JSON file (broken files, unknown keys,
  wrong types, atomic writes), the rotation and posture maths, the "visible during activity" timer, and the language
  files (every key the code uses exists in every language).
- **In-game test** (`./build.sh runClient -Pautotest`): boots a flat world and checks the doll by drawing it alone
  into an offscreen framebuffer and measuring the pixels — placement and size, the mirrored doll being the exact
  mirror image, looking around, pitch limits, sneaking offsets, hurt flash, arm swing, sleeping, night light, a pig
  and a boat under the rider (and hiding part of it), another player's name tag, the GL state left behind, and a
  layer that throws. It also clicks through the settings screen and the visual editor, presses the keys, and saves
  screenshots to `run/client/screenshots`. Results: `run/client/playerrenderer-autotest.txt`. When it is done the
  game stays open, and quits by itself after a minute without any input.
  `-PautotestScenario=boat` runs a short look at a rider in a boat instead of the whole suite.
- **In the real pack**: `python scripts/launch_gtnh.py -Dplayerrenderer.autotest=true -Dplayerrenderer.autotest.menuWait=300`
  runs the same test inside the installed GT New Horizons (world `prtest`). It keeps the pack's own settings: the
  doll's settings go to a scratch file for the run and the video settings are put back before it quits.
