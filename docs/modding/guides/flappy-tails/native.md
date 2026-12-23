# Path A, Flappy Tails in the native game

*Part 1 of the [Flappy Tails tutorial](README.md) asked whether to bend the native game or replace the screen. This page explores the native road. If you are using an unpacked creator kit, or if you already know you want the full five-zone game, skip straight to [part 2, a scene of your own](02-first-scene.md).*

You do not have to build the native version from scratch because it already exists as the maintained **`sample-flappy`** gallery sample. Its source lives in an OpenGGF source checkout at [`src/test/resources/mods/sample-flappy-src`](../../../../src/test/resources/mods/sample-flappy-src/README.md), and the [native-Tails Flappy build-along](../native-tails-flappy.md) walks through every class in detail. This page gets it running, shows the four pieces it uses, gives you a few quick edits to try, and explains where the native road hits its wall.

## Build and play it (source checkout)

The sample is an ordinary creator project. Its `build.sh` script uses Maven to convert its generated sky and pipe art, compile the Java and package a jar with `ggfmod` against the engine and SDK jars from your checkout. Run these commands from the repository root.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests package
version=$(python3 -c 'import xml.etree.ElementTree as ET; print(ET.parse("pom.xml").findtext("{*}version"))')
out=$(mktemp -d "$PWD/target/sample-flappy-XXXXXXXX")
sh src/test/resources/mods/sample-flappy-src/build.sh \
  "$PWD/target/OpenGGF-$version.jar" \
  "$PWD/target/OpenGGF-$version-openggf-mod-sdk.jar" \
  "$out/project"
mkdir -p mods
cp "$out/project/target/sample-flappy-mod.jar" mods/
```

Launch OpenGGF, open the **Mod Manager**, enable **Sample Flappy**, trust it and choose **Apply**. Then choose **Sonic 3 & Knuckles** and start a **new game** (No Save, or an empty save slot).

**How you know it worked.** Instead of Angel Island, you drop straight into a short custom sky with Tails already flying. Pressing A, B or C flaps, pipes slide in from the right, and passing one increments the counter the HUD now calls `SCORE`. Hitting a pipe or leaving the top or bottom of the screen triggers an ordinary S3K death with lives and a level restart.

**If something goes wrong.** If **Sample Flappy** does not appear in the Mod Manager, check that `mods/sample-flappy-mod.jar` exists in the directory where you launched OpenGGF and click **Apply** to rescan. If a new game still opens Angel Island, confirm you picked an empty slot or No Save rather than continuing an existing save. Disable the mod at any time to restore normal Angel Island starts.

## What it is made of

The entire sample is three Java classes registering four small, zone-scoped rules.

1. **A game-start zone.** `FlappySampleMod` registers `flappy-garden` as the fresh-game destination with no progression anchor (meaning it sits outside the normal campaign route). New games land there, while existing saves and stock zones stay untouched.
2. **A launch team.** For `flappy-garden` only, Tails starts as the sole player.
3. **An input filter.** Left and right are stripped from gameplay input while raw input is still recorded, so replays and rewind stay deterministic.
4. **A HUD profile.** The stock score row is hidden and the rings row is relabelled `SCORE`.

Inside the level, `FlappyController` moves the real Tails to a fixed horizontal column, switches on his real flight controller and, every frame, pins his X position and refills his flight timer (the same `double_jump_property` byte that the ROM's Marble Garden Act 2 scripted flight sets). Everything vertical is the engine's own Tails. Six `FlappyPipe` objects form a fixed pool that the controller scrolls and recycles, keeping stable object identities so rewind restores them cleanly.

The [native-Tails Flappy build-along](../native-tails-flappy.md) covers each piece in full, including palette ownership, the fixed camera and rewind.

## Try changing the native game

Each edit below is one line in the sample's source under `src/test/resources/mods/sample-flappy-src/project/`. Rebuild and copy the jar with the same `build.sh` steps to see the change.

- **Faster pipes.** `FlappyController.PIPE_SPEED` is measured in 1/256 of a pixel per frame, so `0x200` is two pixels a frame. Change it to `0x280` for two and a half pixels a frame.
- **Let Tails get tired.** Delete the `setDoubleJumpProperty((byte) FLIGHT_REFILL)` line in `FlappyController.update`. Now the engine's own eight-second timer runs down. Tails droops into his tired animation, stops climbing and plays the S3K tired-flight sound. You wrote no flight code at all, you simply stopped overriding the ROM's timer.
- **Wider gaps.** `FlappyPipe.gapTop()` and `gapBottom()` sit 48 pixels above and below the gap's centre. Raising `48` gives you more breathing room.
- **Relabel the HUD.** `FlappySampleMod.flappyHud()` lists every HUD row with its label, metric, position, digits and warning rule.

## Where the native road ends

`sample-flappy` is a clear teacher of the native Mod API precisely because it touches so little of Tails. That same restraint shows the boundary as soon as you want Flappy Tails to look and feel like a complete arcade game.

- **The look is still a level.** A mod zone draws level tiles and object sprites. An S3K mod zone cannot borrow a stock zone's background, parallax, palette cycles or events (the [S3K mod-zone adapter](../../../architecture/designs/2026-07-14-s3k-mod-zone-adapter-design.md) rules that out on purpose), so the sample uses a generated sky strip and a still camera.
- **ROM art for objects is Sonic 2 only.** `registerRomObjectArt` materialises object art from a Sonic 2 ROM. An S3K patch cannot pull Angel Island's trees or a Buggernaut as a pipe or badnik, so the pipes must be original generated art.
- **Menus and retries are overlays.** Title screens, results and medals would sit on top of a running level, and every crash goes through the stock death, life loss and level reload unless you replace those flows as well.

None of these is a bug. Each is a deliberate boundary of what a native patch can safely change. Going past them means taking the other road.

## Take the scene road

A mod scene draws the whole screen itself from the same S3K ROM, giving you Angel Island's real parallax, pillars cut from the act's real ground, Tails' real frames and each zone's real title card. You write Tails' movement in Java, and by porting the ROM's routine line for line you keep his exact native feel.

Continue to **[Part 2, a scene of your own](02-first-scene.md)**.
