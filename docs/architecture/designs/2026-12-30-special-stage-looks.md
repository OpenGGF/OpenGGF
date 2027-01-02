# Special stage displays

[Sonic 2 and Blue Spheres](https://github.com/OpenGGF/OpenGGF/issues/1718)
and [Sonic CD](https://github.com/OpenGGF/OpenGGF/issues/1926) each have a
choice of five displays. Here is what they do in Sonic 2.

| Setting | What it shows |
| --- | --- |
| Original (default) | The game's own 56 pictures of the track, carried on past their edges to fill a wide screen |
| 3D (L) | The same track drawn in 3D and moving smoothly, 112 lines high like the original |
| 3D (M) | The same, 224 lines high, so a dot is the size of a sprite's pixel |
| 3D (H) | The same, at the window's full resolution |
| Modern | A new look for everything: a lit, polished track, solid rings and bombs, smoother runners and sharp lettering |

A player asked for special stages that move smoothly, like Sonic Origins. The
owner asked for more than that: displays that can be swapped at any moment, even
mid-stage, that leave physics and replays exactly as they are, fill a wide
screen, run fast on weak devices and still look like the original.

## Why the originals look like stop motion

| Stage | What moves in steps |
| --- | --- |
| Sonic 1 maze | Turns in 64 steps a circle, about 4 a second at its starting speed |
| Sonic 2 half-pipe | 56 ready-drawn pictures. The game asks for 12 a second at normal speed; the recorded stage 1 shows about 8, because a third of its frames are lag |
| Sonic CD UFO stage | A new floor and sprite table 20 times a second, shown at different times |
| Sonic 3 & Knuckles spheres | Nine ready-drawn floor pictures, with spheres placed from 16 forward and 7 turning tables |

Sonic 2 updates the stage more often than its picture, about 39 times a second
in the recorded stage 1. So most of the smoothness is already there, unseen.

## What the official remakes did

| Remake | What changed | What people said |
| --- | --- | --- |
| Sonic CD (2011) | "The 3D plane turns much more smoothly as the UFOs scale properly in the 3D space", and 16:9 "in both regular and special stages" ([Sonic Retro preview](https://sonicretro.org/2011/08/pax-show-floor-hands-on-preview-of-sonic-cd-on-xbox-live-arcade/)) | |
| Sonic 2 on mobile (2013) | A real polygon half-pipe at 60 fps. Characters, rings and bombs stay sprites ([TV Tropes](https://tvtropes.org/pmwiki/pmwiki.php/YMMV/SonicTheHedgehog2), [Spindash](https://spindash.de/all-review-list/sonic-the-hedgehog-2-review-ios-android)) | "Glorious gliding 3D environment", "almost hypnotic" ([Sonic Stadium](https://old.sonicstadium.org/2014/01/tss-review-sonic-the-hedgehog-2-ios/)) |
| 3D Sonic 2 for 3DS (2015) | M2 tried the polygon version and dropped it because "it would have turned out to be a completely different product". They rebuilt the original pre-drawn pictures with a depth for each pixel, and kept the collision ([interview](https://nintendobserver.com/?p=51323)) | The stage "aged the worst; a slightly shoddy frame rate" ([Nintendo Life](https://nintendolife.com/reviews/3ds-eshop/3d_sonic_the_hedgehog_2)) |
| Sonic Mania (2017) | Sonic 3's spheres at 60 fps, as a bonus stage | Players argue whether it is faster or only smoother ([Steam](https://steamcommunity.com/app/584400/discussions/0/1742231705672899380)) |
| Sonic Origins (2022) | "A completely rebuilt half pipe special stage and update at 60 FPS"; Sonic 1's maze turns "on a per pixel level"; Sonic CD's at 60 ([Digital Foundry summary](https://nintendoeverything.com/sonic-origins-tech-analysis/)) | "So smooth it's eerie" ([Prima](https://primagames.com/reviews/sonic-origins-pc-review)). Sonic 1's is "much faster smooth rotation, which makes them harder" ([GameFAQs](https://gamefaqs.gamespot.com/boards/321892-sonic-origins/80067424?page=1)) |

In the store screenshot we found, the Origins half-pipe is plain: flat polygons
without texture, drawn at low resolution, with hard brightness bands and a
visible seam behind the original sprites.

### What that means for us

- **Smoothness is what people love.** Nearly all the praise above is about
  movement.
- **The picture is where there is room.** Nothing we found gives the half-pipe
  light or material.
- **Changing the art changes the game for some people.** M2 threw a finished
  method away over it. So the original stays the default, and one key brings
  it back.
- **Smoothing must not change how it plays.** Mania's players can't agree on
  whether the spheres got faster. Ours can be checked: the stage runs the same
  code whichever display is showing.
- **Sonic 1 needs its own care.** Some players find the smooth maze harder.

## How it works

```
stage update ──> HalfpipeTick ──> HalfpipeMotion ──> HalfpipeFrame ──> StageLook
(unchanged)      what changed     steady movement    one picture's      draws it
                                                     worth of facts
```

- **The setting** is `S2_SPECIAL_STAGE_DISPLAY`. The stage reads it for every picture.
  `SpecialStageDisplays` tells the engine which setting belongs to the stage on the
  screen, so the shortcut and its message know nothing about Sonic 2. Another
  game's stage can join by implementing that interface with a setting of its own.
- **The stage never sees a display.** Ticks are copies. `Sonic2SpecialStageLookHost`
  makes them only once another display than the original has been shown, and nothing can
  be written back.
  A player who stays with the original pays for none of this.
- **`HalfpipeTrack`** turns the ROM's layout into a 3D path. The half-pipe was
  modelled in 3D before it was stored as pictures, and measuring those pictures
  gives back the shape, the camera and the turn and hill rates.
- **`HalfpipeMotion`** spreads the uneven updates into steady movement for any
  refresh rate. The updates come in bursts, so following each one as it arrives
  makes the picture pulse. Instead it rolls on at their average rate. The game also
  starts on some pictures later than on others, so the scene keeps the screen's own
  even beat, not the time of each start.
- **Nothing shows later than in the original.** The smoothing used to stay 30 ms behind
  the newest update, and a jump showed two or three pictures late. Now it keeps up with
  the newest and carries the movement on from there until the next one comes. The track's
  path is known, and a runner goes where the next update would put them if the same
  buttons stay held. What the stage decides is never guessed: a jump, a landing, a touch,
  a runner's picture and the counters show in the first picture after the stage knows of
  them. Only the letters and the sky follow one update later, because they move in jumps
  that nothing foretells.
- **Lag stays part of the game.** In play the stage skips about a third of its updates,
  as the console did. A skipped update has no number of its own. With one, the smoothing
  would take every skip for a rewind and start again.
- **A picture for every refresh.** On a computer, `LiveFrameRuntime` gives the 3D displays
  and Modern as many pictures as the screen can show. When drawing takes longer than that, it goes
  back to one for each frame of the game. The original stays at 60, because it has
  nothing to show in between. So do phones, to save power. The setting that smooths
  levels plays no part in this.
- **`StageLook`** opens, draws and closes a display. It must draw the same picture for
  the same frame, so a replay, a rewind or a swap can't upset it. `PlainLook` draws all
  three 3D displays; only the number of track lines differs. `ModernLook` draws Modern.
- **Characters and counters come from the ROM** through the frame, so Knuckles, Miles and
  a mod's characters work in every display. No Sega art ships in the engine.
- **Nothing pops up.** The pipe ends 32 radii from the camera, but the ROM paints hoops only
  up to 10 away, arrows up to 14 and arches up to 22. Its picture changes eight times a second,
  so nobody sees them come. When everything moves smoothly you do. In 3D they come out of the
  far end, where they are tiny, and 3D (H) lets them in bit by bit. Hard dots can't fade. In
  3D (L) and (M) an arrow starts when it is a dot high, an arch when its balls can't fall
  between the dots, and hoops where the ROM has them, which is where they are a dot wide.
- **A checkpoint's rings hang on their arch.** The ROM puts seven ring sprites round the balls
  of the third arch ahead and moves them once a picture, as its arches move. In 3D the arches
  never stand still, so the displays place the rings on the balls themselves. They grow with
  them, too. A display that is chosen while the rings are on their way finds the arch they hang
  on from how many steps they have taken.
- **A switch moves nothing.** Every display keeps the original's proportions and
  its places for the runners, rings, bombs and counters. A
  television showed the game's pixels a quarter wider than that.
- **Switching doesn't interrupt play.** A new display needs shaders and textures. In the
  middle of a stage another thread makes those and draws with everything once, because a
  driver may finish a program only when it draws. That thread has a graphics context of
  its own, which shares what it makes with the game's (`GlAside`). Meanwhile the display
  before stays on the screen. Then the game's thread draws one picture that nobody sees,
  and the next one shows. Done all at once on the game's thread, it stopped the game for
  0.1 to 0.2 seconds. Doing a little with each picture wasn't enough either: a phone took
  up to 25 ms over a single shader and missed several pictures in a row. One picture can
  still come late the first time a display is ever opened on a computer with Mesa: both
  threads share a lock there, and the driver holds it while it makes its own shader for
  copying a texture. Loops in our shaders get their length from outside: a driver unrolls
  a loop of known length, and then one of Modern's took five times as long to build. From
  then on the host keeps following the stage while the original is showing. Stages load
  behind a white screen, and each kind of picture the player has used is drawn there in
  turn, so a later switch costs one ordinary picture and the movement carries straight on.
  The wide original makes the sides of its 56 track pictures there, in the first of its
  turns. That takes a phone a quarter of a second.

### What is checked

| Promise | Check |
| --- | --- |
| Physics and replays are identical | A checksum of the whole stage after every row of a recorded stage, with the original only and with the displays taking turns (`TestSonic2SpecialStageDisplays`, `look.sh check`) |
| A display can start at any moment | Every tested frame is drawn by a look that has been running and by one that another thread has just opened; the pictures must match (`TestHalfpipeLook`, `TestS3kLook`, `look.sh check`). A made-up display that takes as long as it likes to open must not hold the game up (`TestLookHost`, `TestGlAside`). The wide original has to be ready when the white screen goes, whichever display had the last turn there (`TestSonic2SpecialStageDisplays`) |
| Switching moves nothing | The counters are compared dot by dot between the displays, in both places the player can put them. Modern writes in letters of its own, which have to lie within a dot of the original's |
| Sonic CD fades in once | The third picture of the fade equals the disc's, dot by dot (`TestCdSpecialStageScreenshotNative`). Every display is there from the first picture that isn't white, and loses red, green and blue at the same moments (`look.sh check scd`) |
| Low-end graphics | `look.sh check` repeats the test on an OpenGL ES 3.2 context, using ES 3.0 features only |
| Nothing shows late | On screens of 60 to 144 Hz every jump, landing, touch and count has to be in the first picture after its update, and the scene within one update of the stage (`TestHalfpipeLook`) |
| Movement is even | The smoothing gets pictures that begin up to 3 ms late, miss a turn or move to another screen (`TestHalfpipeLook`). The frame loop runs against screens of 120 to 240 Hz (`TestLiveFrameLoadShedding`). Skipped updates must leave no gap in the numbers (`Sonic2SpecialStageBootstrapCadenceTest`) |
| Slow phones keep up | Made-up phones of three speeds play the displays, on GL and ES. The quick one must never be slowed down by a measurement (`TestLookHost`, `TestLookPace`) |
| Everything lines up | Films place the original and another display side by side from one run. The shared layer was also measured against the ROM's sprite positions over all seven recorded stages (below) |
| Nothing pops up | On a straight, no picture of the far end may differ from the last twice as much as usual (`TestHalfpipeLook`) |
| A checkpoint's rings move with their arch | The arch of rings has to widen with every picture, around the places the ROM gives it (`TestSonic2SpecialStageDisplays`) |
| The wide original only adds | The ROM's own columns are compared pixel by pixel at 16:9 and 32:9, and each picture's joins against the ROM's edges (`TestHalfpipeSidePictures`) |

### How closely things line up

Distance from the ROM's own sprite to where another display is told to draw it, in pixels
of the original 256x224 screen, over the seven recorded stages:

| What | Half are within | 90% are within |
| --- | --- | --- |
| Runners, on the ground or jumping | 2 | 4 |
| Their shadows | 6 | 12 |
| Emerald, on the track | 2 | 4 |
| Rings and bombs ahead | 5 | 13 |
| Rings and bombs level with the runners | 9 | 26 |

The worst moments are on hills: a runner can be about 25 pixels out for a moment,
because a few of the ROM's hill pictures don't follow the curve of the rest.

They all leave out one ROM fault on purpose. The height of a ring's or bomb's circle is
one signed byte, so `loc_351F8 (s2.asm:71112-71116)` reads 128 and above as a
negative number. On a few hill pictures the object is then drawn 256 lines too high
and vanishes for a moment.

## The original on a wide screen

The ROM's pictures end at the console's 256 columns, and there used to be black bars
beside them. On a wide screen the original now leaves those columns exactly as they are
and draws only what belongs beside them. A 4:3 screen keeps the two narrow bars that the
console's 320-dot modes make of 256 columns.

- **The track.** Each of the ROM's 56 pictures is 128 by 112 dots, shown two pixels
  wide and two high. The 3D pipe agrees with about 95% of them, so it can draw the
  same pictures wider, in the same dots and the same colours. This happens in
  memory when the stage first shows them. No picture ships with the engine.
- **The joins.** Some of the ROM's pictures sit a little off the smooth ride, so each
  has its own small camera correction. After that, each new side slides up or down,
  line by line, to meet the ROM's edge. `look.sh cameras` works the corrections out
  again after a change to the pipe.
- **Rings of straights.** A straight is the same four pictures over and over, and its
  striped rings leave the ROM's columns before they are out of sight. In one picture of
  the four, the sides show such a ring passing the camera. Without it the bands seemed
  to vanish instead of going by.
- **Sprites past the edge.** The ROM deletes letters and knocked-out rings at its own
  edges, and hides rings and bombs level with the camera.
  `Sonic2SpecialStageFlights` carries the first kind on along their paths.
  `Sonic2PerspectiveData.nearer` places the second kind one step nearer than the
  ROM's table goes. Neither exists for the stage itself. A letter flies out whole, so
  for a moment part of it shows inside the old edge after the ROM has dropped it. In
  476 pictures from all seven stages, that was the only change to the ROM's columns.
- **Sprites on the edge.** The console shows 16 sprites on a line, and the counters use
  most of them up. The sides are drawn with limits of their own, or sprites there
  lose a slice at the height of the counters.
- **Counters** stay in the middle or move to the corners, as the player's HUD setting
  says.
- **Very wide screens.** The walls fill the bottom corners at every width up to 32:9.
  Their rims stay in sight, with sky above.

## What the three stages share

`game.specialstage.look` holds everything that isn't about one stage. A game only says
where its things are at a moment, and draws its own ground, sky and objects.

- **Switching** (`LookHost`). One display has the screen while another thread opens the
  next. Phones that are too slow, and pauses, are looked after here too. For every picture
  that the original draws, or that the white screen covers, the clock is put where the stage
  is. So a display starts in the right place, also in a pause.
- **The clock** (`LookMotion`) follows the average rate of the last twenty updates on the
  beat of the screen. Each game supplies its own rate and says when to start again.
- **3D** (`PlainStage`). The ROM's pictures in the colours of the moment, its stars, the order
  in which a picture is drawn, and a ground with fewer lines than the rest, in hard dots or
  smooth. The three resolutions share one painter.
- **Modern** (`ModernScene`, `ModernStage`). Light and materials, rings, emeralds, glints and
  glow, painted runners, drawings and lettering.
- **Shaders** are in `common` for every display, in `modern` for every Modern one, and in
  `halfpipe`, `spheres` and `cd` for one game each.

Both displays of the half-pipe use its camera and its track. `HalfpipePath` works out each
place on the track once and gives the stretch near the camera to the graphics card.

## On slow devices

A phone's screen can have more pixels than its graphics chip can fill in time. So 3D (H)
and Modern look after themselves in all three games. `LookPace` decides and `LookHost` does it.

- **A phone draws Modern's scene with 720 lines at most.** On a screen of 1440 we could
  hardly tell it from the full size, and it takes the chip half the time or less. That is
  worth it even on a phone that is quick enough for more. At full size a Galaxy S21 Ultra
  got warm after seven minutes, cut its chip to less than half its speed, and fell to 30
  pictures a second.
- **Colours and light are worked out in half precision, places in full.** A phone's chip
  does two of the smaller sums at once, and no one can see what they round off. An edge in
  half precision would jitter. `modern/light.glsl` says how to write it, for some drivers
  take a precision statement inside a function for all the rest of the shader too. A
  computer takes no notice of any of this.
- **What nobody would see isn't worked out.** Engravings finer than two pixels, lamps too
  far off to light a place, and everything beside the outline of a star or a stone are
  left out before their sums begin. The sky's colours lie ready in a table.
- **A device that keeps up is left alone.** Nothing is timed there, and apart from that
  limit it draws every pixel. Films never adapt either, because they tell the time by their
  own pictures.
- **Late pictures are counted.** So is every turn of the screen that a display misses, and
  pictures in time slowly make up for that. One hitch or a pause isn't enough. After about
  fifteen missed turns the host times the next pictures. A phone's chip slows down when it
  has little to do, so a single picture would tell how quick it is just then. To see how
  quick it can be, the host draws each of these pictures over and over for 35 ms.
- **The scene gives up pixels only if they are to blame.** If the chip is done in 11 of the
  16.7 ms, something else is slow and the scene keeps its size. Otherwise it gets as many
  pixels as there should be time for. If pictures still come late, it goes on from there.
  Counters and messages always have the screen's full resolution, and so do the
  characters in 3D.
- **The slowest devices show each picture of the scene twice.** When fewer than 640x360
  pixels would be left, 30 pictures a second with more pixels look better. The stage
  still runs at 60.
- **A display remembers what it found out**, so this happens once. Each new stage loads
  behind a white screen, and there a display that lost lines is timed again from full
  size. Nobody sees it, so it can try several sizes in a row, and two of them tell what a
  pixel costs and what costs the same at any size. A phone that was only hot or busy gets
  its sharpness back.
- **The performance panel shows it.** Press P to see the display on the screen, the size of
  its scene and the chip's time for one picture (`SpecialStageMeter`).

A phone keeps an off-screen picture in the same memory as everything else, and moving it
there and back takes time. So each `LookKit.Canvas` says when its depth, or the picture
before, is no longer needed. The 3D displays draw their sky, track and characters straight
onto the screen, one after the other. Smooth edges need four times the memory, and on a
phone only Sonic 2 gets them, where its scene has fewer than 900 lines. Without them the
thin hoops and the rods of the arches break up into dashes there. In 3D (H) at 1357 lines
you can't tell, and Blue Spheres has nothing that thin.

## Modern

Modern gets the same facts for each picture as the 3D displays do, and draws them with
its own geometry, shaders and lettering in `look/modern`.

- **The track** (`Track`) is one mesh that bends along `HalfpipeTrack` in the
  graphics card. It is lit, and lets the sky through a little. The hoops are set into the
  floor instead of lying on it, and stand where the original's striped rings are. They widen
  in a curve where they meet the floor's stripes and the rims. Tubes of light run along both
  rims on brackets, and arches of lamps stand over the pipe where the ROM has its own, each
  foot on a brass plate in the rim. The lamps are the crystals of the blue spheres
  (`modern/crystal.glsl`) in the colour that the stage gives its arches, threaded on the rod
  between two brass cups. A far one is a single glowing bead.
- **Colours** come from the stage's palette. So every stage keeps its own, and fades and
  flashes follow the ROM's. Rings, bombs and emeralds are solid shapes.
- **Runners** (`Actors`) are the ROM's pictures painted again at several times their size,
  with edges that follow the lines of the drawing. Each is painted once, when it is first
  seen, and kept. Any character works, a mod's too.
- **Counters and messages** (`Signs`, `Drawings`) are drawn as shapes, so they are sharp at
  any size. The ROM still decides where every letter is, its colour and how it flies off. The letters,
  flags, wings and hand are our own drawings. A name with a letter that has none is
  painted from the ROM's picture instead. Knuckles has his name over his counter, which the
  ROM leaves empty. Every name stands over the middle of RINGS and its figures, and slides
  along when a ring brings one figure more.
- **The sky** (`Sky`) moves as the ROM's does: sideways with the bends, and up or down only
  on a hill, where it rolls round twice. Each bend takes it on by exactly two of the ROM's
  pictures, so on a straight one of its great diamonds is always right ahead.

## Blue Spheres on a wide screen

The runners give away the camera. `sub_953E (sonic3k.asm:11923-11944)` puts
the centre of the ball $980 below the camera and $100 ahead.
`sub_950C (sonic3k.asm:11903-11917)` and `sub_A206 (sonic3k.asm:13411-13431)`
pitch the view down 45°. The focal length is $100 and the picture is centred
on (160, 112). The runners stand at radius $800, as in
`loc_9010 (sonic3k.asm:11471-11477)`.

`S3kSpecialStageBall` uses that camera in both directions.

- **Placing a sphere.** Each column is five degrees of latitude across the
  ball and each row five degrees of longitude ahead. The sphere centres are
  8.06 units of $100 from the middle, just above the surface. Those dimensions
  come from the pictures. Swapping latitude and longitude missed by 10.74
  dots on average. With latitude across, the mean distance to the centre of
  a ROM pixel is 0.405 dots and the worst is 0.704. All 1,588 nonzero entries
  across 23 tables agree on depth and row. The only horizontal differences
  are 145 ties at exactly x = 160, where the ROM sometimes takes column 159.
  The original still draws its sprites straight from the tables.
- **Finding the floor colour.** Cast a ray through each dot, take its first
  intersection with the ball and undo the turn. Sampling half a dot across
  and 5/16 down gives the same palette index as the ROM at 641,660 of 645,120
  dots across the nine maps. The two rolling pictures use all eight indices
  that `Rotate_SSPal (sonic3k.asm:11053-11079)` cycles. The seven turn pictures
  use just two. Comparing the columns either side of each join at every
  palette step, at most five of the 224 lines change colour.
- **Drawing only the sides.** The 320 original columns keep their ROM tiles.
  The renderer makes the extra tiles in memory as each picture first appears.
  Identical tiles share an atlas slot across all nine pictures. The stars wrap,
  the floor hides the far side of the ball and the extra cells use the same
  grid, sprite mappings and movement on a clear. The ROM drops a whole sphere
  as its centre passes the old edge. Here it stays on its path and overlaps the
  outer 16 original columns until it has left them. The first version pushed it
  clear of those columns instead. That kept all 320 untouched, but spheres
  jumped up to 11 dots sideways and then hung at the edge until their path
  caught up. The two halves of each message keep going
  at 16 dots per update until they leave the wider picture. PERFECT has only
  one update between taking the last ring and reaching the old edge on entry.

`TestSonic3kSpecialStageWidescreen` measures the camera and the joins against
the ROM. `TestS3kWidescreenRightEdge` compares the actual pictures at all five
widths and checks both positions of the counters.

## Blue Spheres in 3D

`S3kLookMotion` reads a view after each accepted stage update. The camera
keeps the low bits of the runner's position and heading which
`Draw_SSSprites (sonic3k.asm:12302-12343)` drops when choosing a picture.
The view also holds the two jump heights in screen pixels, the star scroll,
the split banner and the flight of the spheres on a clear. The cells, poses,
colours and counters come from the latest game state. Rewinding discards
the view history. A pause holds the last view across a change of resolution.

The clock allows one screen refresh before advancing, so the picture of a
pickup follows its update at 60, 120 and 144 Hz. A late update can arrive
after the turn should have begun. The camera spreads the missed angle over
the rest of the turn and stops at the next cardinal direction, as
`loc_95BE (sonic3k.asm:11974-11989)` does. The faster exit spin goes
straight through those directions. The squares keep their colours on the
ball as it spins. Original freezes palette rotation at
`Rotate_SSPal (sonic3k.asm:11053-11060)`, which exchanges light and dark
each time the axis changes.

The ROM calls the axis across the screen latitude. At the end of each
quarter turn the other axis takes its place. Applying that change all at
once would move distant spheres sideways. `S3kSpecialStageBall.cell`
blends the two choices through the turn. For east and north distances
`u` and `v` in radians and a heading `h`, the squared east component is
`sin²(u) (1 − sin²(h) sin²(v))`. The squared north component is
`sin²(v) (1 − cos²(h) sin²(u))`. The height remains `cos(u) cos(v)`,
so the point stays on the unit sphere. `spheres/surface.glsl` solves the
same equations backwards to put the chequers beneath those spheres.

`S3kPlainLook` draws the stars and far side first. The floor hides the
bottoms of the distant sprites as they rise over the horizon. At the crest
both passes draw the same sprite, so the last few dots at the bottom can
appear over half a cell of travel. The near side
uses the original sprite mappings, with small changes of scale between the
16 slots. The last six reuse three drawings in pairs, so the radius there
changes half as fast. The floor has 224 lines in Low, 448 in Medium and one per
output pixel in High. The people and the counters keep their own pixels
at all three resolutions. The same renderer reads the DPLCs, private
palettes and any character pictures supplied by a mod for every display.

## Blue Spheres in Modern

`S3kModernLook` draws the same grid and places the same centres as
`S3kPlainLook`. Both use `spheres/surface.glsl`. In Modern each square is a
pane of coloured glass between brass bars, like the panes of Sonic 2's
half-pipe. A star is cut into its back, over a faint mosaic. The change in
grid coordinates across one output pixel tells `spheres/globe.frag` when to
leave out the mosaic and then the fine lines. One try-out let the far side
of the globe show through the glass. It slid against the panes as the globe
rolled, and the floor seemed to shimmer. So everything inside a pane stays
with it.

The distance to the horizon determines how much of a far sphere, ring or
stone can show. Only the near ones cast shadows.

To light a sphere we need its place in the world. The frame already
has the projection of its centre and the distance to the crest along
the normal to the ground. To recover its depth, `spheres/bead.vert`
uses the same camera and radius as `S3kSpecialStageBall`. With the
camera at E and the ray through the drawing's centre in direction D,
the centre is E + tD. Its dot product with E is `CENTRES × facing`,
so one division gives t. On a clear we undo the rise and spread in
`Draw_SSSprite_FlyAway` (sonic3k.asm:12530-12549) to find the ground
the sphere left. `S3kLookCheck` compares the results of the vertex
shader with Java in a straight, a turn and a clear, on GL and ES.

Each kind of sphere is made of something else:

- Blue and red spheres are clear glass around a glowing crystal
  (`modern/crystal.glsl`, coloured by `spheres/crystal.glsl`). The shader bends the line of sight into the
  crystal and follows it past two faces at the back. It looks up how bright
  it is out there and how close the line came to the light in the middle, so
  every facet shows its own piece of the glow. The crystal stands still on
  the ground, so its facets change as you run past. Two samples in a pixel
  keep their edges smooth. A phone makes do with one. The polish of the glass reflects the same grid
  as the floor.
  A blue sphere turns red from the inside out. It brightens while the runner
  is on it, also through a turn. When the runner steps off, the red runs from
  its heart through the facets to the rim, and on through its glow and over
  the floor. That takes nine updates at the first speed and half as many at
  the last, so it's done before the sphere leaves the picture. The ROM waits
  ten updates at every speed, and at the last one a sphere is below the
  picture by then. The stage forgets a sphere once it's red, so
  `S3kLookMotion` keeps those times. They survive a rewind.
- Bumpers are sand-blasted steel (`spheres/steel.glsl`). Their red enamel
  stars travel down as they approach, following the position of the paint
  in the sixteen ROM drawings.
- The ROM leaves the yellow spheres plain. In Modern they are rubber with
  the skin of a basketball (`spheres/rubber.glsl`). The spring from the
  levels is moulded into it in the same yellow, to show what they do.

The lamp casts their shadows on the floor. Glass adds a spot of light in
its own colour, and the glow of a crystal lights the pane it stands on
(`spheres/shade.frag`). The rest of the glow is around the sphere itself
(`spheres/bead.frag`), so nearer spheres cover it. The host leaves out a
sphere that is behind the horizon or 17 pixels outside the picture. Its glow
and shadow reach further than that, so they fade as it goes.

The two small planets show the sky through their night side. The
runners keep their shadows on the ground during a jump. Both ovals
are drawn together, using the nearer centre at each pixel so their
overlap gets the same shade as the rest.

The grid still decides a sphere's colour. The ring timer sets its angle
and the collision queue tells us how far a sparkle has got. Neither needs
a second clock. The two halves of a message travel with their own wings.
The counters and letters go straight to the output after the scene, even
when `LookPace` asks for fewer lines.

The runners, lettering, rings, emeralds, sparks and glow live in
`game/specialstage/look/modern`. Each game supplies its own camera and
layout. In Blue Spheres the frame already holds projected coordinates,
so the rings and emerald use an orthographic projection with depth
measured from the crest of the ball. A ring has a dark outer wire with
the gold wire just inside. This keeps its edge even as it turns.

The camera sees both emeralds from the side at the horizon. The wider
Super Emerald keeps its flat top parallel to the ground. The round Chaos
Emerald tips up sooner. We look almost straight at its flat top, called
the table, by drawing 3 in `Map_SStageChaosEmerald` (sonic3k.asm:13470-13471).
In the last three drawings the table dips and catches a nearly white light.
Keep the twelve rays visible across it and a narrow coloured rim below.
The rim, shoulder and table take turns defining the height of the cut.
Scale to the tallest of the three to keep the outline round as it tips.
Both stones cast coloured light on the ground around their foot. The
Super Emerald stands on a point, so its contact shadow is smaller.
The pale shade comes from the stage's own four colours in
`Pal_SStage_Emeralds` (sonic3k.asm:12723-12725).

## Sonic CD on a wide screen

The CD has 256 columns in its special stages. At 4:3 those sit between
two borders. On a wider screen the floor and scenery already filled the
sides, but a UFO could disappear a long way from the edge.

`DrawObject` (scddisasm/src/Special Stage/Sub.asm:849-1155) drops a piece
if its left edge is at or before −32, or at or beyond 320. Even before
that, the UFO inherits its shadow's old visibility flag
(`ObjUFO_ChkOnScreen`, scddisasm/src/Special Stage/Objects/UFO/Main.asm:356-373).
`ObjUFOShadow_Main` (scddisasm/src/Special Stage/Objects/Shadow/Main.asm:82-97)
passes on the last check after the UFO has drawn. By the next draw the
flag is two updates old. Keep signed positions before clipping and use
depth on the sides, where that flag can hide a UFO or briefly show one
that has flown behind us.

A tight turn in stage 2 takes one UFO from x = −47 to 21 to 71. Keeping
all 256 columns untouched made it blink out in the middle. On a wide
screen it now crosses the edge whole. Over 24,756 pictures from the
two recordings and the eight visits, those three frames of one update
were the only change inside the original columns with the usual HUD.
At 4:3 even those frames stay as they were.

The extra pieces follow the same draw order and copy as the others
without taking any of their slots. The title keeps travelling 32 dots
at a time even before the first sprite copy and after the text object
has gone.

### Which picture are we looking at?

The stage runs one update every three frames. `CdLookMeasurements`
compares each produced picture with the buffers that actually reach the
screen in both recordings. The sprites and Sonic's art appear four
frames after the update. The floor appears six frames after it and used
the pose from the preceding update, making the pose nine frames old.
See `CopySprites` and `ShowStageBuf1` (scddisasm/src/Special Stage/Main.asm:1013-1062).

`GenGfxTraceTbl` (scddisasm/src/Special Stage/Sub.asm:2399-2557) puts
the eye 64 map dots behind Sonic at one eighth of his Z. The horizon
is line 128. The two ends of a line are 255 dots apart, divided into
256 steps. `CdSpecialStageCamera` projects in both directions. Over
317,865 samples of the win, mapping the floor points back to the screen
missed by 0.09 dots RMS, at most 0.54. This excludes the three blank
rows, points off the map and 198 lines where the signed step overflowed
near the horizon during jumps.

`Set3DSpritePos` (scddisasm/src/Special Stage/Sub.asm:2348-2393) uses
Sonic's new position with the yaw from the start of the update. A shadow
uses the new height. The UFO still has the old height less 40 map dots
because `ObjUFO` (scddisasm/src/Special Stage/Objects/UFO/Main.asm:148-163)
writes Z after projecting. Using those poses, the camera missed the
UFOs by 1.23 dots RMS and by less than two dots on all six hits. Using
the latest pose instead missed by up to 24 dots, and using the pose of
the floor on screen at the first sprite copy missed by up to 28. The
difference is larger on a tight turn in the pilot's run of stage 2.
Using the floor on screen misses by up to 102 dots there. Following
the program's order of reads keeps the largest miss below 4.5 dots.

## Sonic CD in 3D

The choice of clock matters most on a turn. Show the pose of update n
when the original first shows its sprites, four frames after that update.
The next update has already happened. We know where a UFO will change
course or get hit, when Sonic will hit the rail, and which way the stage
will turn. The information needed to draw between the two poses is there
without waiting another frame.

`CdLookHost` reads the mappings at `DrawObject` before clipping and the
finished poses on the second wait. `CdLookMotion` gives the shared clock
all three waits, including the ones between copies. The game disc sets
the rate at 50 Hz in Europe and 60 Hz in Japan and the USA. A recording
can override that rate for its session. Choosing music from another
disc leaves it alone. The camera and Modern effects use the time those
frames take. The countdown on screen still ticks every 20 stage updates
on all three discs (`UpdateTimer`, scddisasm/src/Special Stage/Sub.asm:1724-1727).
A picture on a copy starts the interpolation. The next two come a third
and two thirds of the way along it. A faster screen sees more steps.
The clock follows the average when two updates arrive together. A
rewind resets the clock and restores the poses at that point in play.
Even on Original, `CdLookPose.History` keeps the two sides of the last
sprite copy and the next update in progress. It records the numbers
in place. Only a smooth display needs to unpack the drawings. On the
first switch while paused the 3D sizes keep the pieces and Sonic tiles
already copied to the screen. Modern builds the scene from the same
poses. The live objects may have moved a whole UFO width farther on.

Move the eye and the flying UFOs in map coordinates. Interpolate the
disc's rounding error multiplied by depth and divide by the new depth.
That keeps the original anchors on the copy and lets a UFO fly out of
sight before it crosses behind the eye. Connecting two screen positions
would send it flying back across the screen in stage 4. Measure the
painted width and height of each distance drawing separately and scale
about the anchor. The drawings, hits, items and effects change on their
own copy. The counters still read the program's current tiles.

The disc starts a stage on a white screen. One update runs behind it. Then
`FadeFromWhite` (scddisasm/src/Special Stage/Main.asm:2493-2525) takes out
the red, the green and the blue in turn, in eight steps each. The engine used
to lay the fade of its own levels over that. The stage stayed white for eight
pictures too long and came in through pink and purple, where the disc goes
through light blue and blue. Two native recordings of stage 8 settled it: the
third picture is white with one step less red. Now only the disc's own fade
runs (`SpecialStageOwnFade`). The first three pictures are wholly white, so the
display that the player chose opens there and fades in with the stage. 3D takes
its colours from the stage's palette anyway. Modern paints in the colours that
the fade is heading for, and `romFade` takes out the three lights at the end.
Original has to wait for the first sprite copy and the first finished floor.
The smooth displays know the pose after that first update, so Sonic, the
track and the saucers are there at once. Original shows the saucers from
frame 33 on, when the disc's draw delay has run out. The title slides in from
beyond the edge.

Both planes follow the same clock as the floor. Take the completed
line scroll from the three sections of the turn. For a row scroll,
`CopyHScrollSects` (scddisasm/src/Special Stage/Main.asm:1528-1537)
has applied two of three identical steps. Add half that distance to
get the end of the turn. Keep the fractions and interpolate through
the wrap at 512 columns. Each band keeps its plane priority.

### What a floor pixel covers

`CdLookMap` supplies stamp numbers, direction, type and colour numbers
for the four hazard and three fan steps. `CdPlainLook` packs the distinct
oriented stamps into an atlas. A texel of the lookup map names all four
drawings at a join. Changing a fan changes those entries. A change of
palette paints the atlas again before filtering. The blank dots stay
transparent all the way down to the last mip level.

* Close up, one ray through the pixel locates a dot. In L and M fetch its
  exact colour and keep it when scaling to the window. To decide when to
  start averaging, take the longer of the two steps on the map in dots
  per pixel. Its reciprocal gives pixels per dot. As this falls from 0.6
  to 0.4, grow the filter from zero to the full pixel. At 0.5 it covers
  half a pixel across the road and about 0.71 along it. This keeps a
  rail distinct while averaging the markings that pass under the eye.
  H filters the full pixel even when drawing at a reduced resolution.
  Eight mirrored dots around each stamp keep its neighbours out of the filter.
* Farther away, the two derivatives of that ray give the length and width
  of the patch on the floor. Split a long patch along the ray. At a
  corner use one patch covering up to four stamps. The busiest pixel
  takes one map lookup, four atlas samples and one sample for the
  transition to the distant floor.
* From eight dots per texel, the mip levels come from a 512 × 512 picture
  of the whole map. H uses three samples along the ray. L and M use four,
  spreading them out as the ray grows from 16 to 24 dots per pixel.
  One square that long picked up colours from the other side of a rail.
  Bilinear samples also reach beyond their patch, so L and M select a
  finer mip by ¾ of a level on the stamps and ½ on the whole map.
  They blend between the two over levels 2.5 to 3. At the join the
  four samples still coincide, so a single read serves for all four.

The floor has 224 or 448 lines in 3D (L) and (M). At full size 3D (H)
draws straight to the screen, with no multisampling. The sky and sprites
keep the screen's resolution.

## Sonic CD in Modern

The disc supplies the plan and colours of all eight courses and the
footprints of their machines. Only the picture has height. Sonic still
hits a bumper when a corner eight dots from his centre enters its cell.
He drops into the water at the same place and loses the same time.

| Stage | Ground | Rough or green | Water | What to look for |
| --- | --- | --- | --- | --- |
| 1 | Khaki concrete | Thick turf inside a yellow kerb | Light blue | Light plays on the bottom. Grates, drains and slotted covers sink into the road |
| 2 | Grey concrete | Shallow beds of gravel | Deep blue | Blue channels with rollers. A channel keeps its depth through the join between two stamps |
| 3 | Blue-grey concrete | Short grass with a thin yellow edge | Deep blue with points of light | A fine black line belongs to the kerb. A patch of black beside it is deep water |
| 4 | Peach sandstone | Lawn mown in checks | Blue | Two steel ladder tracks lie flush with the stone. Their rungs pass under Sonic while the long rails stay sharp |
| 5 | Grey deck with engraved circuits | Rusty pipes and housings | Black | Lamps keep their places on the water as the reflections turn. The rim of the landing pad runs across four stamps |
| 6 | Lavender granite | Green and gold paving | Wine purple | The green blocks have brass studs. To tell a dark chip from a shadow, compare the same stone in sunlight |
| 7 | Blue-green granite and steel plates | Bright grass and a red-and-white kerb | Crimson | The platforms stand on steel feet. The white joints between the tiles on the pool floor bend a little as the water moves |
| 8 | Khaki concrete | Thick turf | Light blue | The secret course uses the first course's materials on a map of its own. Its empty border has the type of a rail but no rail on it |

`CdCourse` reads a machine's direction as the game does for a booster.
Paint and fittings follow the art instead. Mirror X before turning a
stamp or one bank of a channel will have its warning stripes on the
wrong side. The two-by-two launchers and fans have one centre apiece.

`CdCourseAtlas` groups four stamps at a time. The middle of that square
covers the join. Its sixteen dots of margin on each side give the
graphics chip room to measure distances to each material and smooth a
curve along its tangent. Paint and relief have separate indices so that
a change of stripe needn't duplicate a shoreline. The fullest atlas is on
stage 4, with 1,513 of 1,536 tiles in use. Each tile is 32 dots square
with a dot of gutter on each side. At 1,088 by 1,632 texels it takes
6.77 MiB. The temporary masks go away once the outlines are ready.

The drawing order keeps the most expensive work off hidden pixels.

1. Reflect nearby rails, star bumpers and UFOs at half size. Draw the solid
   objects into the main picture from near to far. Distant rails lose
   their bolts and clamps and eventually blend into the mipmapped course.
   A lamp reduced to a single bright pixel used to blink on alternate
   pictures as it crossed the horizon.
2. In the remaining ground pixels, follow the line of sight from the
   raised kerb to the road and down the quay to the pool. At a grazing
   angle six steps can end just short of the kerb. Intersect the last
   segment if its ends are on opposite sides. Otherwise a smooth curve
   grows teeth. The fittings cut holes into the road with lit walls.
3. Draw the backdrop behind the course. The shared Modern scene handles
   the runner, rings, cut stone, glints, glow and lettering. Sonic has
   priority over a UFO he hits. A machine in front of him can still
   hide his feet. Each saucer has its own centre of perspective so a
   round saucer stays round at the edge of a wide screen. Its depth
   still decides whether a rail hides it.

At speed a chip in the concrete can travel forty pixels in one picture.
The surface texture uses the footprint swept in two fifths of a picture.
Its long and short axes supply the two gradients for mipmapping. Only
that texture requests anisotropic filtering, up to four samples on
desktop GL or two on ES where available. The broad stains, chips in
the paint and scuffs in both directions share a single sample. Lines
that guide the player stay sharp. In the distance two samples along
the road read the average of the finished materials. Each mip level
keeps the fraction of the ground covered by water. Far enough away,
that part of the pixel shows the same sea that lies beyond the map.
A clear dot in the pool reveals the painted band on the back plane.
On stage 7 that band runs from crimson through two pinks to white.

A machine reacts to the update that set Sonic's routine or bumper flag.
`CdMachineHit` records the contact before his forward move. Working back
from his current heading several updates later could make a neighbouring
spring recoil instead. Poses and rewind points share the immutable list
of unexpired contacts. The stage never reads it. `check scd` pauses on
each of the three waits after a rail hit, switches from Original for the
first time and rewinds from beyond the recoil. Each picture must agree
with one drawn by Modern throughout the run.

## Behind the course in Sonic CD's Modern

`CdModernSky` draws what stands above the horizon, and the sea that runs out to it.
The disc has two planes there, 512 dots wide and 128 lines high, and every line scrolls
for itself. We read them once, when the display opens, and as facts: which colour number
lies where, next to which, in what shape. The graphics card then paints each thing as what
it is, with up to six texels to a dot. So the files hold rules, materials and light, and
nothing of the disc's pictures. In some lines of stages 3, 4 and 7 the plane that is behind
everywhere else comes in front. The painters get both planes whole, and each thing keeps the
order that the disc gives it.

`CdSkyPlace` is the table of the places. A *plate* in it is a thing that is painted once.
Whatever reaches all the way round is a strip of one large texture. A thing that stands by
itself, such as a planet rising from the clouds, gets a texture of its own. A tile repeats in
both directions, and a map is only read by the plates after it. The place's own shader puts
them together in every picture. It moves each by the scroll of the lines that it was on, and
adds what moves or shines. A pixel takes one to five reads.

| Place | What the dots tell | What we make of it |
| --- | --- | --- |
| 1, space | Fifteen colours of the flowing light are heights, and the palette runs down them | `CdFlow` smooths them into one slope. The light that runs down it is spun of fine upright rays, as northern lights are. They lean with the disc's lines |
| | Outline of the crystals | A peak is a stone of that height. The stones are ours: twelve planes each, with a ray followed through them |
| | Ground of the planets | A ball in sunlight. Noise bends the borders of its land into coasts. Earth's pale blues are cloud, and wind draws their edges out. The moons' two tones are one slope with craters in it |
| 2, clouds | A cloud's colour falls from white to blue on the way down. Where it turns white again, a nearer one begins | Three banks, paler and bluer the farther away. `CdClouds` fills each with round heads from its outline down, large ones first. `cumulus.glsl` follows the light through them, and smaller bumps sit only on some. A bump grows out of a head and nowhere else, or scraps of cloud float beside the bank |
| | The giant's seven browns are steps on one scale | Belts with curled borders. Its radius comes from its top and its width at the horizon |
| 3, sea bed | Three silhouettes behind the base, with light between the lowest, and black rocks in front of it | `ridges.frag` gives them crests and gullies, and haze at their feet. Where the disc has light between the rocks, mist glows. Those in front catch the light of the water on their crests |
| | Blue half rounds in front are domes: their width, their top and their foot | `base.frag` builds them of glass, with struts, a lamp, and a house in three lit storeys with gardens on its decks |
| | Halls, tanks and pipes, in five steps from dark to light | Painted steel with rivets, and rust that runs down from the seams. Narrow upright ones are round |
| | Dots whose colours take turns | Strings of bubbles. They rise as fast as the colours run |
| | Light patches at the top | The surface from below. It lies flat on the map, as the sea does, so it turns with the camera. `ripples.frag` paints the light that waves gather |
| 4, islands | Browns, greens and blues in boulders, bushes and pools. Blue dots in narrow, high columns are falling water | `land.frag` takes the light on each boulder from the disc. The stone is ours: sandstone in thin layers, split into columns and blocks. Water falls in threads, each at its own speed, and ends in spray. Cloud is `cumulus.glsl` again |
| | White and grey dots beside each other are a town. A round body gets brighter towards its middle, so the next one begins where it gets brighter again | Round towers with courses of blocks and windows. The dots show the sun on the right, so it stands there for everything |
| | A ring above the town, a roof on columns, a cap between two masts | A clock with gold hands, a pavilion and two observatories, built from a few round slabs at the place and the size that the disc gives |
| | A blue strip whose colours run downwards, along the whole horizon | A curtain of falling water |
| 5, city | Two lines of three equal bright dots are a wall in full light. A bright dot by itself is a window | Walls of slabs, with a pane in each window and lamps on top |
| | The ribs stand as far apart in each line as a half ball is wide there | Steel boxes on that ball. They also go on where the disc's picture ends |
| 6, dream | Thirteen colours of the field form a ring, and the palette turns it | `CdFlow` lays the ring out as one height that can be read between the dots. The field hangs in folds like silk, with the light on its right. A stripe thinner than half a line runs into one colour with the next |
| | Each line of the field is moved by up to 16 dots against the one above it | That is a wave running up the picture, so we draw the wave |
| | Each square of 8 dots is a part of a building, such as a dome, a pier or a row of arches | `CdCastle` tells them apart by how many of their dots are dark, bright or empty. `castle.frag` builds them in dressed stone. The towers are round, and the arches are open |
| | Green half rounds on straight stems | Clipped hedges, with bumps of leaves in three sizes |
| 7, green night | In one line every tower runs from grey through black to lime, and its windows are brighter dots at the same columns | `CdTowers` measures each: its middle, its width, its roof and the light of every ring of windows. `towers.frag` rolls sheets of steel round it, which mirror the horizon on the right |
| | Two edges that run apart below a flat roof | A pyramid in tiers, with a stair up to its gate. Every fourth tier is fully lit, where the disc has its rows of lights |
| | Tanks, silos and pumps along the horizon. Each kind has a pair of dots in a colour and at a distance that no other has | `CdWorks` tells them by that pair, and builds each of a few round and flat pieces. Pipes on legs are left to `built.glsl` |
| | Rocks and bushes before the light | The ground of stage 4's islands (`ground.glsl`), with redder stone in deeper shade |
| | A round edge with clouds at its left and nothing else on it | A planet with its sun behind it, so only that edge has day |
| 8, the doctor | How wide the skull, a lens and the nose are in each line | `CdDoctor` lays ovals through them. `doctor.frag` makes one relief of them, in which the glasses and the nose throw shadows. He frowns, and his glasses mirror a horizon |
| | Brown to both sides of him, with two gaps at each end | A moustache in three parts a side. `moustache.frag` lays six layers of locks along them, and each lock shines for itself |
| | A bar with a star before it and two balls at each end | Gold, steel and enamel. `badge.frag` has the pieces, and the disc their sizes and places |
| | Six white stars with pale blue tips | Stars of light |

**What people have built** has one painter, `built.glsl`, for all places. A small map says
what each dot is, such as a wall, a window or the dark between two houses, and how much light
falls on it. Every surface then is the side of a body, with a lit edge and a dark one. A
stair of dots is a straight edge through the middle of its steps. What the place adds is its
own rule for the map, the colour of its walls, and what they are made of.

The sea is one shader for all of them. It lies flat on the map, so it turns with the camera,
and mirrors a picture of the sky with an eighth of the lines. Stage 7's crimson mirrors little,
because green on crimson turns brown.

**Noise in three directions** is dear when it is worked out on the spot: the three banks of
cloud took 15 ms of a fast graphics card. `billows.frag` therefore paints a block of round
bumps first, as 64 slices in one small texture. A read from it costs next to nothing, and the
banks take 4 ms.

**Time and motion.** The colours that cycle on the disc are worked out from the stage's time,
blended between two steps. No picture needs to know the one before. Stage 1's planets and
crystals, for example, turn at different speeds because the disc has them that way. Only
stage 2's middle bank is ours to place, and it goes at the mean speed of the two planes.

**On a wide screen** the picture starts again after 512 dots. At 32:9 that would show two
giants or two Earths at once. The one farther from the middle sinks behind the clouds, or
turns into a crescent, between 250 and 400 dots out. At 16:9 nothing of that is in the picture.
The doctor doesn't repeat. He stands in the middle, his strips are only as wide as he is, and
his sky runs on at both sides.

**Opening** has to be quick, because someone who always plays in Modern waits for it. What
takes long is the driver's compiler. It works on threads of its own, so all programs are
made before the first is used. A loop whose length it can see it writes out in full, and that
took 0.1 s for the city. `once()` in `cd/plate.glsl` hides the length. When the loops of the
clouds got it, they were ready in 10 ms instead of 44. It also writes out a
function wherever it is called, so a long one is called in one place, inside a loop. And it
may still be at work on a better version when a program has done its job. Who deletes the
program then waits for that, 40 ms in one case, so all of them stay until the display closes.
Every plate is painted in eight parts, and a game that goes on meanwhile waits for one of
them at most.

`look.sh check scd` compares a sky that has been on through a whole stage with one that another
thread has just opened.

## Try it

Choose **S2**, **S3K** or **Sonic CD Special Stage display** under
**Settings → Display → Picture**, or press H during a stage. `tools/special-stage-looks/look.sh film` films any part of a recorded stage as
one display or two side by side, also with another team or a mod's characters, and
`look.sh check` runs the checks above for Sonic 2. Use `look.sh check s3k` for Blue Spheres.

For Blue Spheres, give the tool a recorded stage from a run. This films the
same ticks twice, with the original 320 columns on the left and the wider
view on the right. Use `--size 1056x448` for 21:9 or `1600x448` for 32:9.
Add `--hud-edge` to move the counters out to the corners. With
`--display 3D_HIGH` the left picture is the wide Original and the
right picture shows the rolling ball at full resolution. Use
`--display MODERN` to compare it with the glass globe instead.

```bash
tools/special-stage-looks/look.sh build
tools/special-stage-looks/look.sh film \
  --recording src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/ss \
  --rows 165-644 --size 800x448 --out target/look-spheres
```

For Sonic CD use the player's disc and a recorded win or loss in the
first stage. Or give a stage number from 1 to 8. The disc plays its demos
of 1 and 6. Elsewhere a pilot steers towards the nearest UFO and jumps.
The left picture is the original 256 columns and the right one includes
the sides. With a 3D display the left picture is the wide original and
the right one is the smooth view of that run. `--fps 144` draws 144 pictures
per second from the same 60 Hz input. `check scd` measures both recordings
and all eight stages on desktop GL and OpenGL ES. It compares gameplay
in the recorded win at 320 columns with the same run at 800 switching
displays every 45 rows. It also times each choice at 3200 × 1440.
The separate switch benchmark runs at 60 Hz with a live clock so that
the host can spread work over several pictures. Each switch contributes
its slowest draw through the first picture in the requested display,
including the wait for the graphics chip.

For a close pass use `tour`. The first triple places Sonic at map X, Y
and a heading in 512ths of a turn after the title card. Each following
triple gives the X and Y to steer towards and the radius at which to
turn to the next point. After the start only pad input changes. Add
`30-82:32` to hold C from row 30 of the drive up to row 82, for example.
The film's own row numbers still count from entry to the stage.

```bash
tools/special-stage-looks/look.sh tour 2190,1672,128 2368,1664,20 2800,1690,20 2770,1500,20 \
  --scd-stage 1 --display MODERN --rows 328-531 --out target/look-cd-springs
tools/special-stage-looks/look.sh film \
  --recording src/test/resources/traces/scd/runs/special-won-full/001-special \
  --size 1280x720 --out target/look-cd-win
tools/special-stage-looks/look.sh film --scd-stage 8 --rows 1160-1699 \
  --hud-edge --draw-mode native --size 1600x448 --out target/look-cd-secret
tools/special-stage-looks/look.sh film --scd-stage 2 --rows 1650-2009 \
  --display 3D_HIGH --fps 144 --size 1056x672 --out target/look-cd-turn
tools/special-stage-looks/look.sh check scd
```

## The prototypes

Six looks were made separately by AI agents from one brief, with the same tools and the
same recordings. The key that says who made which was sealed before work began (SHA-256
`27e449f1395795a178c6867c5b405150e512b9df042e9d5bc46e21d450cdef43`) and opened after the
choices below: A and C are by Claude Opus 5.6, B and F by Gemini 4 Neon, D and E by
GPT-6.3 Astra.

The first plan was to compare them blind and pick one. After seeing them beside the
plain 3D track, the owner chose to keep the displays above, and to build one Modern
display from the best parts of all six:

| Part | Taken from |
| --- | --- |
| Track surface | A and D, see-through like F, with hoops set into the floor |
| Floor stripes and arrows | A, with E's arrows |
| Rails | A's tubes and C's glow, with brackets to hold them |
| Arches and lamps | A, C and D, and later the blue spheres' crystals |
| Background | A, without its jumps on hills |
| Counters and messages | A, redrawn as shapes that are sharp at any size |
| Sonic and Tails | Between A, B and F: crisp, but not in pixels |
| Rings | B |
| Bombs | C, in D's stronger colours |
| Picking up a ring | A's stars, faster, and C's halo, fainter |
| Far end of the pipe | A and F, in D's soft light |
| Emerald | A or C |

## Limits so far

- Java 25's own compiler can crash on a deeply nested loop. One in the wide
  original's code did it in about one start of five, until it became a method of
  its own. Test a new look with the compiler's `StressIGVN` and `RepeatCompilation`
  options.
- Every display of Sonic 2 and Blue Spheres holds 60 pictures a second on a Galaxy S21 Ultra
  at its full 3200x1440. Sonic CD's haven't been timed on a phone yet. On a PC its Modern
  takes the graphics card about as long as Sonic 2's.
  Of the 16.7 ms that allows, none takes more than 5 on the graphics chip. About one picture
  in a thousand stays for a second turn because Android lets the game wait for a processor
  (see the [results from that phone](../validation/performance/2026-12-26-android-performance.md#results-from-a-galaxy-s21-ultra)).
  Slower phones have only been tried by giving this one more work on its four small cores. With
  six times as much for each pixel, Modern's blue spheres went down to 566 lines and held 60.
- Competition's special stage has a renderer of its own for its split screen, and always
  shows the original pictures. Sonic 1's maze still has only the original display.
