# OpenGGF 0.9.prerelease — Development changelog

Unreleased. Work on `next` for the release after 0.8; `develop` work belongs in
[CHANGELOG.0.8.prerelease.md](CHANGELOG.0.8.prerelease.md). Add entries under the
matching area heading; see the
[documentation policy](docs/guide/contributing/documentation-policy.md#release-note-destination).

## Gameplay and presentation

- Mix characters from different games in **Game Setup → Team**. Try Sonic 2
  Tails with Sonic 3&K Knuckles, or switch between four versions of Sonic in
  Heroes mode. Pick a game for each player, then adjust sprites, moves and
  sounds in **Advanced**. **Gameplay** sets shared movement rules and the
  save screen. The existing **Borrow from** presets still work.
- Keep music and sound effects at their own volumes when rewind ends.
  A channel borrowed by an effect could play a note from the level music
  at the effects volume, even with music muted.
- Rewind no longer closes a Sonic 2 level when you let go while its music is
  still loading.
- Add Android 10 host support for immersive display, Back, frame pacing and audio.
  The Android launcher shows the current OpenGGF logo.
  Title screens and gameplay use fixed offsets for batched tile draws on Android,
  avoiding up to six OpenGL ES calls per batch.
  The Sonic 2 title draws the curved edge of the logo in 60 passes at native
  size, down from 160. It combines strips inside each tile column to preserve
  the outline on scaled displays.
  ROM imports accept providers without file metadata, and ROM copies stay out of backups.
  Android's own text shaper draws Arabic, Bengali, Hindi, Thai and Urdu with
  the bundled fonts. These languages previously showed empty boxes.
  Signed release builds keep the whole engine like the tested local builds.
  The previous release rules renamed fields that rewind reads by name, so the
  first rewind capture in a level closed the app.
  **Extras → Open-source licences** shows the licences and notices the APK carries,
  listing each bundled library with its licence. The setup guide says the app keeps its
  own copy of each imported game, and the app shows the version the APK was released under.

- Keep the Sonic CD title and special stages at full speed on Android. They sent
  each changed cloud or floor tile to the graphics chip separately and dropped to
  about 30 pictures a second on a Galaxy S21 Ultra, which made the music stutter.
  Tiles now go in one batch.

- Draw the horizon behind Sonic CD's special stage floor out to the edges in
  widescreen. A black strip showed on both sides of the original picture. Special
  stage 8's sky, which is one screen wide, now carries on past its edges too.

- Fill the sides of Sonic CD's opening movie in widescreen. The patterned border
  around the picture now carries on out to both edges of the window, in the attract
  sequence and in Visual Mode, where black bars used to show.

- Paint every row of Sonic CD's title and special stages at every window size. On
  some graphics hardware a dark line one pixel high could cross the picture, for
  example at 21:9 on a 2400 x 1080 screen.

- Keep Sonic CD's backdrops still in native widescreen while a level's title card
  leaves. The background moved sideways for about a third of a second and then
  moved back, just before control began. It also moved when the player died, or a
  time warp began, close to either end of a level.

- Show a progress bar while Sonic CD checks its disc. After the title fades, a
  check that runs longer than a quarter of a second shows the game's name over a
  meter that fills with the real share of the disc hashed, then the game starts at
  once. The check itself is unchanged. The setup guide counts a found Sonic CD disc
  among the games ready, as its row's check mark already did.

- Start Sonic CD without re-checking an unchanged disc. After a CHD passes the
  whole-disc check, the app keeps a machine-local note of the file's path, size,
  modification time, file key and header hashes, and the player's later starts,
  title preview and menu music reuse the result while every field still matches.
  Each hunk is still checked against its own CRC as it is read. CUE/BIN sets,
  uncompressed CHDs, tools, tests and replays always check the whole disc.

- Restore level terrain and fullscreen effects on Android emulators using SwiftShader.
  On large Android displays, ordinary levels draw terrain at game resolution
  and reuse matching tiles to hide sprites. Scaling that picture takes less
  work while the title card slides over it. Sprites and touch controls keep
  their original placement and resolution. The widescreen camera copies
  the scroll buffer once per picture when it reaches a boundary.
  Angel Island also avoids allocating a background framebuffer as wide as the level.
  Levels with an input overlay now use the same checks for the window framebuffer
  as other levels. This reduces graphics state queries in Sonic 3 & Knuckles.
  Ordinary levels keep the cheaper drawing path after Sonic 2's two-player demo.
- Keep Sonic 2's scenery in step with the player on slopes. Chemical Plant's
  steel towers are visible again and the skyline continues past the first
  screen of buildings. The ripples keep their rhythm from Emerald Hill
  through the title screen into Chemical Plant, including after a rewind.
- Keep Sonic 2's player sprites intact when the animation changes. A new pose
  could briefly show pieces of the previous one, or Sonic could flip upside
  down for a frame as the slope changed. The optional Player Bounds outline
  follows the displayed pose.
- Reduce stage-entry stalls in Native widescreen by comparing dormant sprite
  poses directly and finding their animation periods in a single pass.
- Lower generated record methods to direct bytecode in the Android package.
  Rewind and Jackson use a packaged record index across Android 10 and later.
- Size the Android PCM queue from the device's reported burst and writable
  capacity, and refill a starved track without waiting for the full startup reserve.

- With FPS and Display Pacing both on Auto, a slow draw can now share
  the next picture across up to four due game updates. This helps keep
  gameplay and audio at 60 Hz NTSC or 50 Hz PAL. Video capture, screenshots,
  stepping and rewind keep their own pictures. Choose Exact pacing or a
  numeric limit at the region rate for an individual picture per update
  on a display that can show them. A 59 Hz report still qualifies for NTSC.
- Under host load, display interpolation yields first. Optional in-between
  pictures are skipped when drawing them, including a VSync wait, would delay
  the next gameplay frame. Repeated late frames pause interpolation until the
  host shows sustained headroom, with longer waits after a failed restore. The setting itself is never changed, and
  live diagnostics count late updates, skipped optional pictures and updates
  recovered by Auto.

- Android setup shows your screen size and highlights the aspect ratio that
  uses the most space with your scaling setting. In Balanced or Enhanced,
  preview the borders and choose that ratio, Native 4:3 or another preset.
  Wide 16:9 fills the height of a 20:9 phone with Fit scaling.
  Hold the floating pad and slide to steer. A cyan ring confirms contact and
  gold arrows show the active direction. The steering finger stays on the pad
  while a second finger can jump. Touch works with physical controllers off.
  Swipe between game cards, tap Help for a touch guide, and tap choices in
  Settings or the arrows and reset buttons in Game Setup. Native menus show
  a gold check and Back. Tap a Data Select slot, title choice, level row or
  Sonic 2 Competition card to select it, then tap it again to confirm.
  On the Sonic CD title menu, tap an arrow to change the option and the
  option itself to choose it.
  In Blue Spheres, Back returns to the game shelf. In Options and the
  Competition menu, it returns to the game's title screen.
  Mystic Cave now opens in
  split-screen without the menu resetting the player camera. The touch pause
  panel can return to the game shelf. Resuming drops the shelf's audio events,
  fixing a crash on the next music fade. Choose the side of the movement pad,
  Jump, Pause and Rewind independently, or swap all four at once. Existing
  layouts carry over. Size, opacity and vibration remain adjustable.
  The Android setup guide leads with individual ROM
  import and explains the Download folder restriction before opening the folder picker.
  Tapping a setup confirmation selects the visible choice even when it overlaps a game row.
  Keyboard and controller input restores their prompts.
- Improve gameplay, stage-load and title-screen performance across Sonic 1,
  Sonic 3 & Knuckles and Android OpenGL ES:
  - Trim Sonic 1 background tilemaps to their native height, scan only active
    columns during incremental shifts, batch title-screen layers and cut redundant
    Special Stage GL queries.
  - Index dormant sprite poses and formation parts by priority, share Sonic 1
    ring draw handles, and remove per-object callback and primitive-boxing
    allocations on ring and touch-response hot paths.
  - Reduce slowdown while the Angel Island title card slides over the level
    on Android. The HUD still draws above the card.
  - Batch Sonic 3 & Knuckles PLC, KosM, AniPLC, title-card and terrain-swap
    atlas uploads per VBlank, reuse unchanged rewind tile snapshots, remove
    redundant per-frame GL queries and GLES `glFinish()` stalls, and skip
    `ScopedValue` lookups outside level preparation.
  - Prepare the sprite and water shaders during OpenGL ES startup. On
    Android's SwiftShader renderer this avoids pauses when Angel Island's
    first sprite and title card appear and when the water surface enters
    view in Hydrocity.

## Modding and tools

- Make your own levels, sprites and mods in the
  [level editor](docs/guide/creating/level-editor.md):
  - Draw animated sprites in the new
    [Sprite Studio](docs/guide/creating/sprite-studio.md). It has a pixel editor
    with palettes, mirror drawing and an onion skin, and it imports PNG files. Art
    copies between sprites, new looks and the ground.
  - Choose what a sprite does without code: enemies that throw things, bosses,
    blocks, moving platforms, springs, switches, keys, friends who talk and more.
    Enemies walk on your blocks and turn at them. Pick what each sprite sounds like
    from a list you can listen to.
  - Give characters, enemies and objects a new look by drawing over them.
  - Draw ground that joins up by itself and looks like its zone, with slopes or
    ledges. Place loops, hills, bridges and other ready-made pieces, or paint the
    ground and pull its shape up or down by hand.
  - Set goals and rules for a level, such as a time limit, rings or enemies
    needed to finish, weather, darkness and low gravity.
  - Drag, resize and box-select objects and rings directly on the level, and lock
    or hide what's in the way. Lay rings in shapes, save stamps to reuse, and pick
    from a library of pictures. Undo now also covers camera limits and resizing.
  - See the whole level as a map, and where you ran in your last test play.
  - Start from a template in the look of any zone, or from a copy of one of the game's
    levels, and follow a short tour. The new level has the zone's own scrolling
    background, and a copy keeps its moving tiles. The project hub keeps your last five
    saves and recovers unsaved work after a crash.
  - Share a level as one file with a cover picture. A friend drops it on the
    window and plays, for now only in the Linux download, where it runs in a
    protected process. Later it starts from **Play** in **Mods**, and New Game stays
    the original game. Bundle several levels into a campaign, add your own music, and
    share single sprites too.
  - Title cards show the name of your level in any alphabet. Levels that share a
    name are the acts of one zone.
- Exporting a campaign and importing art from the level editor no longer close the
  game in the downloaded packages.
- Sonic 3 & Knuckles campaigns made in the editor go on after their second level.
- Custom levels show spikes, springs and badniks in Sonic 2 and Sonic 3 & Knuckles
  with their usual colours.
- The questions of the setup guide can be answered with the keys or a controller
  while the mouse rests on them.
- Accented capital letters are as tall as plain ones in menus.
- Custom Sonic 3 & Knuckles levels keep their score labels and terrain colours
  when they load while another level is still fading in.
- Play mods in a separate, restricted game process on supported builds.
  Choose a package and the games it can read in **Mods**. This also applies
  to the [Android examples](android/README.md#build-with-example-mods).
  A [separate Android build](android/README.md#build-a-sideload-distribution)
  supports sideloaded mods and has its own app ID and saves.
  Choose any pair of cartridges for two-game routes. Try a mod without
  sharing existing saves, or keep a separate save for each selection.
  Android sessions can check and play Ogg Vorbis music packs. Repackage
  older Android JARs with [the converter](android/README.md#import-a-mod)
  if they use native record annotations that can crash Android 14.
  See [installation and recovery](docs/modding/installing-mods.md).
- Desktop players can pair two controllers without giving a mod network access.
  Each player keeps a separate save even when both run from the same folder.
- Build a [signed mod catalogue](docs/modding/formats/catalogue.md) with
  `ggfmod`. The creator kit includes submission checks and a review workflow
  for music packs, object reskins and editor campaigns.
- Improve mod rendering, runtime dispatch and Android launch performance:
  - Batch adjacent mod overlay rectangles into a single draw call, pre-decode
    compact font glyphs and batch pixel-aligned scene images in a shared RGBA8
    atlas. Fractional scales and positions retain standalone texture sampling.
    Scenes without packed images need only one texel for solid fills. Reuse
    streaming upload memory within a scene and release it when the scene closes.
  - Cache mod callback reflection without retaining unloaded classloaders,
    avoid redundant Android caller stack walks, reuse per-tick mutator snapshots,
    verify bundled mod JARs in a single SHA-256 pass, and reuse asynchronous
    `MediaCodec` Vorbis decoders on Android.
- The all-mods Java download includes [Post Two Ambush](examples/hardened-s3k/README.md).
  Choose it in Mods on a supported installation. The standard download still includes three mods.
- [Mods → Discover](docs/modding/installing-mods.md#mods-bundled-with-openggf)
  lets you browse bundled mods offline by category, read their descriptions
  and locate a missing base ROM. Open [Online mods](docs/modding/installing-mods.md#online-mods)
  to choose a signed source. **WebZone packs** offers data packs, screenshots
  and one-version rollback. **Marketplace** offers isolated trials, installs
  and updates with pinned dependencies. Desktop and Android session builds
  include both [feed settings](CONFIGURATION.md#optional-mod-catalogue).
  The player only contacts the source you choose. It checks for changed
  dependencies and honours known withdrawals even for local copies.
- Start a [music pack](docs/modding/quickstarts/music-pack.md) for Angel Island
  with `ggfmod init island-song --id island-song --kind music --game s3k`.
  Use `ggfmod music-tracks` to pick another song by name. A bad track number
  now points to the field in the mod manifest.
- [Preview music and sprite edits](docs/modding/quickstarts/preview.md)
  with `ggfmod preview`. Save to reload. If an edit fails, the last working
  preview stays available. Use `ggfmod run --zone` with `--act` to start
  a local data pack in a chosen act.
- [Redraw one playable pose](docs/modding/quickstarts/playable-skin.md)
  without writing Java. Make a blank template from your cartridge ROM,
  add `--id` to generate the manifest and package just the new art.
- Mods can add [switches, choices and sliders](docs/modding/settings.md)
  to **Settings → Mods**. Select **Open game menu** when starting a session.
  Use **Details** to read the help for each option. Try the ring count,
  colours and jump height in [Hello Scene](examples/hello-scene/README.md).
- In **Mods → Discover**, look for **SOURCE** on bundled examples.
  The [lesson](docs/modding/guides/discover-examples.md) gives you the
  credits, matching kit, a file to change and the command to build it.
- Three Openings uses the desktop host for controller input and its window
  icon. Each game receives only the shared pad, including when touch controls
  are enabled. The selected game's audio uses the shared speaker queue.
  Scripted runs capture the last displayed frame and close cleanly even
  when that frame arrives late.

## Maintenance and release preparation

- The shared renderer uses the OpenGL 4.1 core and OpenGL ES 3.0 feature
  subset. Linux component pixel tests can select either API with surfaceless EGL.
  After drawing a tilemap, scene effects now restore the previous texture on
  the unit used by the second atlas page.
- Prepared the shared boot, menu, level-load, rewind and save paths for Android
  by isolating desktop runtime services and using the engine PNG codec. The
  Android package backports newer Java calls for Android 10. Each APK build
  compiles the engine afresh to exclude stale desktop classes. The engine can
  register level placements without requiring a newer Android lookup API.
- Run the live engine through a platform host for windowing, input, storage,
  ROM file selection, lifecycle and PCM output. GLFW and OpenAL remain the
  desktop implementations. The Android app runs the cartridge hub and games
  with OpenGL ES, deduplicated Android file picking (including `.chd` disc
  images), touch/gamepad/keyboard controls, AudioTrack recovery and noisy-route
  handling, zero-CPU background suspend parking, and a shrunk `release` build
  variant. Closing the engine also clears its pending restart notices so
  later settings changes in the same process cannot revive them.
