# Robotnik's Mansion

Sonic and Tails are invited to supper at Robotnik’s family mansion.
There’s one odd instruction at the bottom of the invitation. If you
hear your name, don’t answer.

Ten rooms lead from the front door to the clock tower. Eight kinds of
guest are waiting, including three bosses. Each room hides a souvenir.
Look closely at the handwriting on the invitation. The guests seem to
know more about it than the host does.
This example runs on the published Mod API 0.8.0 with the player's
locked-on Sonic 3 & Knuckles game.

## Play

With Java 25 and the game set up in OpenGGF, run this at the repository root.

```sh
python3 examples/build_example.py robotniks-mansion --run
```

To build a JAR for Mod Manager, omit `--run`. The output is
`target/examples/robotniks-mansion/robotniks-mansion.jar`. On Android, use the
[example build](../../android/README.md#build-with-example-mods). In
**Mods → Discover** choose **Robotnik’s Mansion → Show in Mods**.
Switch it on, choose **Apply**, then start its card on the games shelf.

| Action | Touch or pad | Default keyboard |
| --- | --- | --- |
| Move or lean | Left and Right | Left and Right |
| Shade lamp, heave, search or confirm | A or C | Space |
| Use a door | Up | Up |
| Duck under steam or open the map between catches | Down | Down |
| Pause | Start or B | Enter or Escape |
| Go back | B | Escape |

You can also tap a menu choice or click it with the mouse. On the map,
use the arrows to change floors and tap a door to go there. In the sticker
book, tap a guest to read the entry. Tap the selected guest again to see
their challenges, then choose **Rematch**. The arrows beside the page
number turn the pages.

Read the invitation and press A, C or Space to walk in together. Once the
furniture starts moving, run clear of the red crosses on the rug. Tails
needs time to build something. Watch the three parts at the top of the
screen. Getting hit here knocks you back a little and costs no rings.
Sonic catches the gadget automatically.

On a return visit, press Start or Enter on the invitation to begin with
the gadget. You can also pause during the scene and choose **Skip scene**.
After the opening, Start turns one page at a time. On the second page of
a clue or during supper, press Back to read the previous line.

Walk towards the eyes. Hold the lamp button to shade the light, then let go
when the guest peeks out. Wait for the gold glint for extra time. Wait too
long and the guest gets to say boo first.

Once the horn catches hold, lean away from the guest. Watch the carpet.
You can lose ground if you let go. Keep leaning and tap the lamp button
each time the line fills with gold. Nothing flies at you during the first
catch. Take as long as you like. If you get stuck, a hint appears above
Sonic for just the action you need.

Later guests put up more of a fight. The little pad above Sonic shows
which way to pull. It turns green when you have it right. A flying scarf
can take the line right over your head. Follow the arrow to change sides.
A palm means to let go of the controls. A down arrow means to duck.
Watch the little gold bar to see how long to hold still.

If a hat or a teapot turns red and starts to rattle, the line goes slack.
Watch for crosses on the rug. As soon as they appear, run clear. The
object will land where the cross was. If it clips you, chase your ring
before it stops bouncing. Some guests throw in pairs. One might still
be taking aim while you dodge the other.

In the Cloakroom, watch what happens to the red hat when you walk in.
The marks follow your feet until they close into a cross. Pick a spot
for the hat to land, then step clear. There’s a way to catch Swoosh
in two pulls. You can still finish in three if you miss the chance.

Each boss makes a grand entrance the first time you meet. Press the
lamp button to skip it, or visit the sticker book for a repeat performance.

Every five brass nuts buys an upgrade at the kitchen workbench. The
long hose reaches further. The twin reel catches a pair in one flash.
The flywheel takes a little longer to wind up. Use the same lamp button
for all three. When the horn rings, it’s Tails calling from the kitchen.

Once a room lights up, check the furniture for a sparkle. Each secret has
a hint in the book. On the map you can tackle the Gallery and Library in
either order. The Laundry and Boiler Room work the same way. Leave a room
halfway through and the guest you caught will still be in the book.
If you lose all three rings, Tails puts the kettle on and you can try again.

### Fittings and challenges

Pick **Fittings** in the kitchen to attach one of four souvenirs to the horn.
It costs nothing to switch or go back to the plain horn.

| Fitting | What changes |
| --- | --- |
| Red top hat | Stops the first hit in a catch. Take it off to earn a clean pin. |
| Teapot | More time to release the lamp, less time for a gold pull. |
| Tuning fork | A longer window for gold pulls. Tap too early and the reel sticks for longer. |
| Odd sock | Find your footing faster during a pull. Walk more slowly in the dark. |

Each guest has three pins. Flash on gold and pull quickly for the gold
ribbon. For a clean catch, leave the hat behind and avoid hits, slips and
early taps. The third pin is for a trick peculiar to that guest. Try luring
a throw onto the brass plate, then run clear. You can earn the pins on
different visits. The book offers free rematches even in the middle of a
fight. Afterwards you return to the same spot with the same rings.

After supper you can still explore, practise, replay the last scene in
the kitchen and find all 18 stickers. Look on both sides of the photo.

### After hours

Choose **After hours** on the title screen. **Challenges** opens the
sticker book after the first catch. There are two other games.

- **Hide and Seek** is open from the start. Pick a room and study the
  shelf for as long as you like. Press the lamp button to turn off the
  lights. Which object changed? Point to it and confirm, or tap it.
  Each room has three rounds. Find the change on your first guess for
  a star. Miss one and you can keep looking. There are 30 stars to find.
- **The Long Night** opens after the story. Choose between two doors
  six times, then visit the clock. The blue door is worth one hour.
  The red door adds a dare and pays two. Take them all to win back
  thirteen hours. You start with two rings, all three upgrades and
  a plain horn. A clean catch restores one ring, up to three.
  Pause to take a break. If you leave, you can start the catch again at
  the same door. A missed pull still counts and a ring left bouncing on
  the floor is lost. Pause warns you while you can still go back for it.

A gold star beside a game means you found all 30 changes on the first try,
won all 13 hours or earned all 24 challenge pins. You can collect the
stars and pins over as many visits as you like.

## Saves

The mod uses its own storage under `mods/robotniks-mansion/`. It writes
`night.sav` after a catch, secret, purchase or change of room. The previous
valid entry goes into `night.bak`. Continue returns to the last safe point
in the room. If you left during the opening, you’ll have the gadget ready
for your first catch. If you left during supper, the conversation starts again.
A broken entry can recover from the spare copy.
A newer save stays untouched until you explicitly choose to start over.
The third save format reads both earlier formats. You keep your purchases,
stickers and gold ribbons. If you finished an earlier version, you can see
the new ending from the kitchen.

The two after-hours games share a separate `hours.sav` and `hours.bak`.
Your chosen door, rings, records and stars survive starting a new story.
Once open, The Long Night stays open for your next invitation.
If you came here from a different game, its save is untouched.

## How it works

- [Arrival](src/main/java/mansion/Arrival.java) times the walk, the assembly
  of the horn and the throw. The player moves Sonic through three single throws
  using the same [Volley](src/main/java/mansion/Volley.java) as later fights.
  [FirstCatch](src/main/java/mansion/FirstCatch.java) watches for missed
  inputs. Only time spent playing counts towards a hint.
- [Tug](src/main/java/mansion/Tug.java) handles a single catch in 60 Hz ticks.
  [Tow](src/main/java/mansion/Tow.java) models a loose line under tension,
  shoe grip and two independent velocities. The reel measures the distance
  won back from the guest. [House](src/main/java/mansion/House.java) owns
  the controls, rooms and pages. [Prompt](src/main/java/mansion/Prompt.java)
  reads the same state to show the next input and acknowledge a held direction.
- Volley takes over the line between
  pulls. It marks up to three places on the rug and tracks one loose ring.
  [VolleyView](src/main/java/mansion/VolleyView.java) shows which pieces of
  furniture are dangerous. Everything else can bounce off you harmlessly.
- [Umbrella](src/main/java/mansion/Umbrella.java) springs open at the
  start of the Cloakroom to show what the stand can do. The same patch of
  rug that makes the umbrella twitch during aiming trips the spring on
  impact. [Tug](src/main/java/mansion/Tug.java) gives you a moment to
  heave before the scarf comes loose. Missing it costs no ground.
- [Journal](src/main/java/mansion/Journal.java) stores stable room names and a
  versioned checkpoint. Doors and brass nuts follow the guests already found.
- [Trick](src/main/java/mansion/Trick.java) connects a guest to a particular
  room. [Fitting](src/main/java/mansion/Fitting.java) checks the souvenir
  pages. [Chimes](src/main/java/mansion/Chimes.java) gives the player all
  the time they need for the last input.
- [AfterHours](src/main/java/mansion/AfterHours.java) borrows the rematch
  equipment and keeps the story packed away. [Games](src/main/java/mansion/Games.java)
  reconstructs the same doors from the saved deal. [HideAndSeek](src/main/java/mansion/HideAndSeek.java)
  deals distinct shapes from the room props so colour alone is never the clue.
- [Art](src/main/java/mansion/Art.java) assembles one sheet on scene entry.
  [RoomView](src/main/java/mansion/RoomView.java) cuts the torch beam from
  the lit half of each plate. [RoomProps](src/main/java/mansion/RoomProps.java)
  keeps a fixed pool of loose objects. A faint draught gives away a hiding
  guest. The fight lifts the china and pulls the curtains. Each room settles
  again as the lights come on.
- [Dust](src/main/java/mansion/Dust.java) keeps a fixed pool of motes
  drifting in three dimensions. [Light](src/main/java/mansion/Light.java)
  tests the depth of each one against the cone of the torch. A fleck can
  pass in front of the light or carry its glow away. The furniture
  hides distant specks. The nearest ones drift in front of Sonic.
- [MenuLayout](src/main/java/mansion/MenuLayout.java) keeps the menu art
  and the tap targets together. With the touch controls on a narrow display,
  the map and album sit above the pad. The boss portrait hangs below the
  nameplate, clear of the buttons on either side.
- The budget at 60 Hz is 16.67 ms per frame. The target for the mod itself
  is 2.5 ms to update and record a catch, six draws or fewer, no allocations
  in steady play and no texture uploads during a fight. The host owns its
  draw command list. Room changes load a new static plate.
- [NightWalk](src/test/java/mansion/NightWalk.java) plays through with button
  inputs. [HouseTest](src/test/java/mansion/HouseTest.java) also interrupts a
  catch and exercises damaged, newer and unwritable saves.
  [WorkshopTest](src/test/java/mansion/WorkshopTest.java) tries the rooms
  in reverse order and collects the 24 pins. [AfterHoursTest](src/test/java/mansion/AfterHoursTest.java)
  checks the deals, the separate save and the memory game.

### Replay a complete game

To check a change to the controls or drawing code, record the test's button
presses and play them back through the [scene capture tool](../../docs/modding/guides/mod-scenes.md).
The capture needs your own S3&K game. Use a fresh output directory for each
run so the title screen starts with an empty save. These commands are for
Bash at the root of the engine checkout.

```bash
python3 tools/testing/maven_queue.py -Dmse=off test-compile dependency:build-classpath \
  -Dmdep.outputFile=target/examples-classpath.txt
mod=examples/robotniks-mansion
cp="target/test-classes:target/classes:$(cat target/examples-classpath.txt)"
out=$(mktemp -d target/mansion-run-XXXXXX)
mkdir "$out/tests"
javac --release 25 -cp "$cp" -d "$out/tests" "$mod"/src/{main,test}/java/mansion/*.java
java -cp "$out/tests:$cp:$mod/src/main/resources" org.junit.platform.console.ConsoleLauncher \
  execute --select-package mansion --fail-if-no-tests
java -cp "$out/tests:$cp:$mod/src/main/resources" mansion.NightWalk > "$out/night.csv"
java --enable-native-access=ALL-UNNAMED -Dopenggf.headless.gl=surfaceless-egl -cp "$cp" \
  com.openggf.mods.code.ExampleModCapture --rom s3k.gen --mod "$mod" --out "$out" \
  --input-csv "$out/night.csv" --ticks "$((1 + $(tail -1 "$out/night.csv" | cut -d, -f1)))" \
  --every 3000 --width 400 --audio "$out/mix.wav"
```

This saves the sound, a frame every 50 seconds and one at the end.
For just the opening, pass `quick` or `hints` after `mansion.NightWalk`.
The first run clears the hall without help. The second takes a hit and
waits for each hint. Replace `--every 3000` with `--every 0 --frames "$out/frames"`
to keep all 60 frames per second. Change `--width` to 320, 352, 528 or
800 to check another display size with the same inputs.

Pass `dodge` or `umbrella` to play the two routes through Swoosh’s catch,
or `dust` to walk past the window and turn the torch. The three recordings
begin with the same trip through the hall.

Use `seek` for one shelf, `long` for the story followed by a Long Night,
or `tour` for one continuous run with all 18 stickers, 24 pins, 30 stars
and 13 hours. Keep the same input file when comparing widths.

## Art and sound

The following original pixel art is by the OpenGGF contributors under
the [MIT licence](LICENSE). The plates and sprites use an integer pixel
grid and eight levels per colour channel. Most were drawn with custom brushes.
Concept pictures were made with OpenAI ImageGen for composition and colour
studies only. No concept pixels are included.

| File in `src/main/resources/art` | Process |
| --- | --- |
| `hall.png`, `cloak.png`, `parlour.png`, `banquet.png` | Built up furniture, curtains, architecture and patterned tiles. Painted moonlight and shadow with separate palette ramps for each light state. |
| `gallery.png`, `library.png`, `music.png` | Built carved frames, bookcases and an organ on the same grid, then painted the window light into both states. |
| `laundry.png`, `boiler.png`, `tower.png` | Plotted mirrors, pipes and a clock face in the two room palettes. Left space for moving hands and steam. |
| `company.png` | Drew the upper floors’ guests, their expressions, outfits, key, new souvenirs, clockwork, steam, family portraits, flying objects, motion cues and fittings by hand on the grid. Matched proportions against enlarged local poses. |
| `guests.png` | Drew the bellhop, scarf attendant, cook and lid in 64-pixel cells. Used enlarged local poses as a guide to proportions, then drew the outfits, tails, whiskers and expressions from scratch. |
| `cards.png` | Drew enamel watch faces, chain links, brass trim, a ribbon, target marks and warning sparks on the same grid. The game adds portraits from the guest sheets and sets the gold lettering in the player's language. |
| `kit.png`, `details.png` | Drew the horn, wheels, coupling, invitation, sparkles, trinkets and catch effects. Aligned the horn to enlarged native hand positions in a local preview. The game packs eight tiny dust shapes into the space the stippled beam used to occupy. |
| `umbrella.png` | Plotted the brass stand, spring, silk folds, scarf knot and arrows by hand with a scripted pixel brush in [Aseprite](tools/art/umbrella.aseprite). Export the visible layers at 1×. The game mirrors the two half canopies on the 32 × 160 strip. |
| `props.png` | Drew the letters, cups, hats, clock parts, paintings, curtain hems, control symbols, three sizes of a temple mark and wind strokes. Drew and inspected the rotations on the same grid. |
| `kitchen.png` | Drew a copper stove, crockery and workbench around a chalk drawing of the horn. |
| `manor.png` | Drew the moonlit house, trees, clouds and ironwork in layers on the pixel grid. |
| `lettering.png` | Drew each capital and its bevel as an original outline, then finished the highlights, eyes and ruby in [Aseprite](tools/art/lettering.aseprite). The 224 × 98 sign uses 15 opaque colours. Export the visible layers at 1× to keep the blink inside the O. |
| `album.png` | Drew a stitched album, brass clasps and ribbons, then made miniature versions of the rooms for the cutaway map. |

[Keepsake](src/main/java/mansion/Keepsake.java) contains the original
pixel drawings from the invitation. Both poses and the little star are
drawn by hand, one character per pixel, and packed below the dust on the
actor sheet. The brass plates, challenge pins and door frames are drawn
in code. The shelf uses the loose objects from the rooms. All these
additions use the same MIT licence.

[ArrivalView](src/main/java/mansion/ArrivalView.java) uses the same artwork
for the parts on the desk and the kitchen doorway. The cord and the shaft
of moonlight are strips of colour. On entry, the game turns the workbench
horn through eight angles and packs them into the actor sheet. The shadows
follow the walking poses from the player’s ROM and the guest sheet.
[Art](src/main/java/mansion/Art.java) draws Tails the same way in the room,
his shadow and the speech ribbon. His tails are part of the walking and
jumping frames. For other poses, the game draws a separate swish behind
him or a spinning pair above him, both from the player’s ROM.

The [shelf picture](../../tools/modding/marketplace/covers/robotniks-mansion.png)
uses the same licence. For this 104 × 60 picture we drew the house and
moon around the bellhop and his key with the same brushes and palette.

Sonic, Tails, Robotnik, the rings, sound effects, FM instruments and drum
samples come from the player's game at run time. OpenGGF supplies the
fonts and menu helpers. The licence covers the original contributions
only. No cartridge art, audio, song data or recordings are distributed here.

### Original score

The OpenGGF contributors composed the music for this example with OpenSMPS
Deck under the same MIT licence. **Thirteen O’Clock** opens with a four-note
question on the clock in three beats. In **Everything Comes Loose** the
same phrase slips into four beats and the bass answers it. The chase
continues through doors and missed catches. Listen to it slow down as
you look for the next guest. After 16 seconds of searching the hall
clock takes over again.

In the kitchen, **Two Lumps for the Ghost** lets the answer go first.
Listen for the clock replying between clinks of the cups. At supper
the two voices come together in E major for **A Seat for Everyone**.

In **Hands off the Clock!** the trumpet climbs from C♯ to E and leaps
to the C♯ above. Timpani answer on C♯ and G♯. The clock still asks its
question, quietly, on celesta. Each boss starts on a different eight-bar
phrase of this march in C♯ minor. The dining hall opens with the brass
call. In the music room the organ and trumpet trade the call over a
descending bass. In the tower the horns double the tune an octave below.
The music plays right through the fight, even when a guest stops for a chat.

[The editable projects](tools/music) contain the original note events and
references to the player's S3K instruments. Each portable export includes a
manifest and an encoded sequence in hex with empty instrument slots.
[The resource builder](generate_resources.py) checks the hashes, stock
references and empty slots and restores the sequence when building the JAR.
After editing a score, export a redacted portable S3K package with its
existing ID and run the importer from this directory.

```sh
python3 generate_resources.py --import-songs /path/to/thirteen.smps.zip
```

[Soundtrack](src/main/java/mansion/Soundtrack.java) cycles through different
openings when you return to the hall, the chase or the kitchen. The driver
starts each song at the beginning, so we rotate whole clips in Deck projects
before export. A suffix such as `-9` means the first bar you hear is bar 9.
Only the five original scores need editing.

After importing a change to any loop with alternate openings, regenerate
its packages. For example, with the OpenSMPS Deck headless JAR in `$deck`
and the path to your S3&K game in `$rom`, refresh the two hall openings
as follows. Use the next package version for your edit.

```bash
dir=$(mktemp -d)
python3 generate_resources.py --entrances "$dir"
for id in thirteen-9 thirteen-21
do
  java -jar "$deck" compile-package "$dir/$id.smps.json" "$dir/$id.smps.zip" \
    --portable --driver s3k --rom "$rom" --package-id "$id" --package-version 1.1.1 \
    --license MIT --author "OpenGGF contributors"
  python3 generate_resources.py --import-songs "$dir/$id.smps.zip"
done
```
