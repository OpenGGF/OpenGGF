# OpenGGF — Development Timeline

*A captioned gallery of the engine clawing its way toward accuracy: a prologue reaching back
to a 2015 build, then the main run from Dec 2025 → Dec 2026. James and Farrell sent each other
the early clips as they went along. Later on we kept test recordings and made a fair few
films. Where the footage comes from a different build, we've said so.
[The AI Journey](ai-journey.md) has the longer story. This page is just the receipts,
in order, bugs and all.*

> The GIFs are silent. Use the MP3 links for sound and click the film thumbnails to
> watch on YouTube. In pairs, the first clip is before the fix and the second is after.

---

## The prologue — the hand-built years, and the first ROM tiles

*Long before the AI-era run below, two clips survive from the hand-built years — separated by
nearly a decade. The first is an ancient build; the second is the moment the project first
reached into a real ROM. (Both also appear in [The AI Journey](ai-journey.md)'s hall of shame.)*

**v0.05 (build 2015-04-09; clip captured 2024)** — Sonic is a white box that *"sits under the
terrain."* This is **James's original hand-coded physics** — the human half of the build, a
decade before any agent touched it.

![Sonic as a white box sinking under the terrain, v0.05 build from 2015](../assets/ai-journey/2024-10-under-terrain.gif)

**2024-10** — *"oh shiiiiit."* Still the white box, now standing on **real Emerald Hill tiles
decompressed straight from the ROM** — the moment the first ChatGPT-assisted Kosinski work paid off.

![White-box Sonic on Emerald Hill tiles decompressed from the ROM, Oct 2024](../assets/ai-journey/2024-10-rom-loading.gif)

---

## Sound &amp; the first objects (Alpha V0.06, Dec 2025 – Jan 2026)

**2025-12-12** — First build where the **FM tones sound close to right**. PSG is busted, the noise channel is missing, and the SMPS loops are broken in places.

<audio controls src="../assets/timeline/fm-tones-close.mp3"></audio>

> ▶ **[Listen (mp3)](../assets/timeline/fm-tones-close.mp3)**

**2025-12-12** — Right at the end: a **secret first demo of spindash**.

![secret-spindash](../assets/timeline/secret-spindash.gif)

**2025-12-18** — **PSG starts working** — but badly out of tune, and the noise channel is rough.

<audio controls src="../assets/timeline/psg-out-of-tune.mp3"></audio>

> ▶ **[Listen (mp3)](../assets/timeline/psg-out-of-tune.mp3)**

**2025-12-22** — Still detuned PSG, but **rings exist now** — one of the first objects (with the wrong gaps between them).

![first-rings](../assets/timeline/first-rings.gif)

**2026-01-02** — **First build with real Sonic sprites.** Collision is very wonky, no sprite priority yet — and Sonic falls through the terrain ten seconds in. *(whoops!)*

![first-sprites-fall](../assets/timeline/first-sprites-fall.gif)

**2026-01-05** — A crude spring with a **comically weak strength** to it — and spikes.

![flaccid-spring](../assets/timeline/flaccid-spring.gif)

**2026-01-06** — Rings looking better, but the **EHZ bridge goes very jittery.**

![jittery-bridge](../assets/timeline/jittery-bridge.gif)

---

## EHZ playable &amp; the special-stage struggle (0.1, Jan 2026)

**2026-01-10** — **First debug overlay, badniks and item monitors** — ending with Sonic falling through the EHZ bridge.

![first-debug-overlay](../assets/timeline/first-debug-overlay.gif)

**2026-01-10** — **First full run of EHZ Act 1**, with all the objects and rings in place. Many bugs, but the first time the stage was truly playable.

![first-ehz-run](../assets/timeline/first-ehz-run.gif)

**2026-01-11** — First attempt at **Sonic 2 special stages**: almost incomprehensible garbage tiles.

![special-garbage](../assets/timeline/special-garbage.gif)

**2026-01-11** — Special stage again — palette now correct, but decompression/mapping bugs leave the half-pipe **almost recognisable but incredibly blocky.**

![special-blocky](../assets/timeline/special-blocky.gif)

**2026-01-11** — Half-pipe visuals now semi-working, with **mirroring issues breaking left turns.**

![halfpipe-mirror](../assets/timeline/halfpipe-mirror.gif)

**2026-01-17** — **First full starpost-to-special-stage entry**, with the stage working with rings and Sonic sprites.

![starpost-to-special](../assets/timeline/starpost-to-special.gif)

**2026-01-18** — First Chemical Plant work — Sonic looping through the transport tubes. *"I want to get off Dr. Robotnik's wild ride."*

![cpz-wild-ride](../assets/timeline/cpz-wild-ride.gif)

---

## CPZ / ARZ / CNZ and the first bosses (0.2, Jan – Feb 2026)

**2026-01-20** — **Water physics in CPZ**, plus staircase blocks with broken physics.

![cpz-water](../assets/timeline/cpz-water.gif)

**2026-01-21** — Sonic in an **infinite loop breaking an ARZ pillar** that immediately respawns (with the wrong palette).

![arz-pillar-loop](../assets/timeline/arz-pillar-loop.gif)

**2026-01-22** — First sight of the **performance graph**, built to work out how efficient the engine actually is.

![perf-graph](../assets/timeline/perf-graph.gif)

**2026-01-23** — A demo of **Sonic's dust** when he brakes suddenly.

![brake-dust](../assets/timeline/brake-dust.gif)

**2026-01-26** — Early demo of the **CNZ slot machine**, 90% working.

![cnz-slot](../assets/timeline/cnz-slot.gif)

**2026-01-26** — **CNZ slope physics broken**, showcased by a vertical flipper.

![cnz-flipper](../assets/timeline/cnz-flipper.gif)

**2026-01-29** — First attempt at a **Sonic 2 boss**. Robotnik looks like he's been through a car crusher.

![boss-car-crusher](../assets/timeline/boss-car-crusher.gif)

**2026-01-29** — **First defeatable boss.** Robotnik's car wheels look a bit wobbly; the egg prison is a bit buggy.

![first-defeatable-boss](../assets/timeline/first-defeatable-boss.gif)

**2026-02-04** — First look at **debug overlay V2** — and Sonic has somehow learned to walk on the ceiling.

![ceiling-walk](../assets/timeline/ceiling-walk.gif)

---

## Sonic 3 &amp; Knuckles begins (0.3, Feb 2026)

**2026-02-08** — The **sound-test app**, written to start tackling the audio engine's longstanding issues — beginning with Sonic 1 vs Sonic 3 &amp; Knuckles audio-driver/profile differences. The human's diagnostic oracle for a subsystem that had none.

<audio controls src="../assets/timeline/sound-test-app.mp3"></audio>

> ▶ **[Listen (mp3)](../assets/timeline/sound-test-app.mp3)**

**2026-02-08** — **First attempt at Sonic 3 &amp; Knuckles support** — a very early prototype of loading S3K tiles.

![first-s3k](../assets/timeline/first-s3k.gif)

**2026-02-10** — First demo of **Sonic 1 special stage** support. The palette is weird.

![s1-special](../assets/timeline/s1-special.gif)

---

## AIZ, shields, and ROM donation (0.4, Feb 2026)

**2026-02-16** — One frame of the **AIZ intro coming together** — across a run of builds it went from a garbled mess to ~90% complete.

![aiz-intro-wip](../assets/timeline/aiz-intro-wip.gif)

**2026-02-17** — Early **S3K elemental-shield** prototypes.

![elemental-shields](../assets/timeline/elemental-shields.gif)

**2026-02-19** — The **AIZ swing-vine completely losing it.** Very funny.

![aiz-vine](../assets/timeline/aiz-vine.gif)

**2026-02-22** — First demo of **ROM donation**: Sonic &amp; Tails (S2 sprites) in Sonic 1's Labyrinth Zone. Underwater Tails' palette is a bit off, but it works.

![rom-donation](../assets/timeline/rom-donation.gif)

**2026-02-22** — Tails' palette fixed — and **spindash demonstrated in Sonic 1** too.

![donation-spindash](../assets/timeline/donation-spindash.gif)

---

## OpenGGF: the rename, Super Sonic everywhere, an army of Sonics (Feb – Apr 2026)

**2026-02-25** — First prototype carrying the **OpenGGF name** — and very early tech for S2's Super Sonic in Sonic 1 *(?!)*.

![openggf-name](../assets/timeline/openggf-name.gif)

**2026-02-25** — **Sonic 3 sprites donated into Sonic 1**, with S3 &amp; K Super Sonic — while layering sound profiles almost flawlessly (music and SFX from different audio drivers at once).

![s3-super-in-s1](../assets/timeline/s3-super-in-s1.gif)

**2026-02-27** — Buggy S2 Death Egg Egg-Robo defeat. The robo's body **refuses to leave Sonic's side**; Sonic 'escapes', dies anyway.

![death-egg-clingy](../assets/timeline/death-egg-clingy.gif)

**2026-03-13** — First demo of **seamless AIZ1 → AIZ2 transitions**, with the fire/flame curtain that took a week of someone's life to perfect.

![aiz-seamless](../assets/timeline/aiz-seamless.gif)

**2026-03-19** — A daft idea: **custom sidekicks identical to the main character.** Thus, Sonic &amp; Sonic in Sonic 2 was born.

![sonic-and-sonic](../assets/timeline/sonic-and-sonic.gif)

**2026-03-19** — Couldn't stop there — **more than one sidekick.** Sonic &amp; Sonic &amp; Sonic &amp; Sonic &amp; … (bugs since fixed).

![lots-of-sonics](../assets/timeline/lots-of-sonics.gif)

**2026-03-20** — **21 Sonics and 1 Tails**, in AIZ — and the performance monitor shows barely any hit.

![21-sonics](../assets/timeline/21-sonics.gif)

**2026-04-08** — **S3K Pachinko bonus stage** working, with Tails &amp; Knuckles as sidekicks.

![pachinko](../assets/timeline/pachinko.gif)

**2026-04-08** — **S3K slot-machine bonus stage** glitching out.

![slot-glitch](../assets/timeline/slot-glitch.gif)

---

## Getting out of Angel Island (Apr – May 2026)

*I stopped writing this in April. We did carry on working on the game. The gameplay GIFs
for April to August come from the 0.6 recordings on 27 and 28 August, apart from
Flappy Tails, which is from the December film.*

**2026-04-11** — [**0.5**](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.5.20260411). We could beat the Angel Island boss, let the animals out and go straight into **Hydrocity**. Here's Sonic getting spat back out of the water.

![Sonic takes a bubble shield through Hydrocity until a water jet fires him up a shaft](../assets/timeline/hydro.gif)

**2026-04-16** — **Marble Garden's swinging platforms** go in. Getting one to swing and getting Sonic to land on it in a ball turned out to be two separate jobs.

![Sonic and Tails jump between platforms hanging from strings of stone balls in Marble Garden](../assets/timeline/marble-garden.gif)

**2026-04-17** — **Carnival Night's barrel** goes in. You can all stop jumping on it now.

![Sonic bounces past a red and white barrel and loses his rings by the monitors in Carnival Night](../assets/timeline/carnival.gif)

**2026-04-27** — Give OpenGGF the same button presses as the original game in BizHawk and see how far it gets before something disagrees. On the 25th we were looking at **Tails' jump**. Two days and several thousand frames later we were still on Angel Island.

![The first mismatch in four Angel Island replay checks moved from frame 2,202 to 2,721, then 6,313 and 7,127](../assets/timeline/angel-replay.svg)

**2026-05-04** — We'd been recording the camera position as well. What happens if we actually **check it**? In Angel Island we'd already got the camera height wrong by six pixels on frame 289.

![Sonic jumps off the Tornado over the sea on the way to Angel Island](../assets/timeline/plane.gif)

**2026-05-08** — **Rewind** was for debugging. Now you can switch it on in the config, hold R and have another go yourself. *(Later build, from the December [rewind write-up](https://openggf.com/news/2026-12-04-how-rewind-works/).)*

![Rings fly back towards Sonic over the Emerald Hill bridge with 9.5 seconds left on the rewind meter](../assets/timeline/rewinding.png)

---

## Snowboarding, borrowing the Egg Mobile and putting the fish back (Jun – Aug 2026)

**2026-06-11** — We can **pick up rings on the snowboard** in IceCap. Handy, given where we've put the rings.

![Sonic snowboards downhill and collects a line of rings across the snow](../assets/timeline/snowboard.gif)

**2026-06-29** — The end of **Launch Base Act 2** goes into develop. Sonic's borrowed the Egg Mobile. Knuckles has an objection.

![Knuckles winds up to punch Sonic out of the Egg Mobile beside the Launch Base scaffolding](../assets/timeline/launch-base.gif)

**2026-06-29** — Our **Casino Night Act 1** replay in Sonic 2 makes it through. This is a different run in August. Keep an eye on Tails. Any of them.

![Sonic stands still as several Tails run up and down the sides of a Casino Night half-pipe](../assets/timeline/casino-replay.gif)

**2026-07-02** — Rewind now looks like somebody's got hold of the **tracking on the video recorder**. Half and double speed went in the following day.

![Tracking bands cross the picture as Sonic goes backwards through Angel Island and the clock counts down](../assets/timeline/rewind-vhs.gif)

**2026-07-11** — It's all very well putting Sonic back on the bridge. You do have to put **the fish** back in the right part of its jump as well. *(Masher, from the December rewind article.)*

![Masher jumps out of the waterfall and knocks the rings out of Sonic on the Emerald Hill bridge](../assets/timeline/masher.png)

**2026-07-15** — Our Flappy example mod gets the real **Tails from Sonic 3 &amp; Knuckles**. One button, two tails. *(From the December film.)*

![Tails flaps between grass-topped pillars collecting rings in Flappy Tails](../assets/timeline/flappy.gif)

**2026-07-20** — Back to **Pachinko**. Getting caught by a magnetic orb stopped you collecting rings. Including the ones you were orbiting straight through.

![Sonic swings round the glowing orbs in the bonus stage as his ring count goes up](../assets/timeline/stars.gif)

**2026-08-09** — Our first comparison of **Green Hill's music driver** failed on tick zero. By the end of the day [all 14,690 ticks matched](../architecture/research/audio/2026-08-09-s1-ghz-driver-parity-result.md). That's the commands going to the chips. We still had to listen to the result. *(Green Hill, recorded on the 27th. Inevitably, a silent GIF.)*

![Sonic rolls down the slope and round the Green Hill loop](../assets/timeline/green-loop.gif)

**2026-08-21** — We thought we'd got the order of collisions wrong in Launch Base. We'd actually woken up **one Flybot one frame early**. Here's what fixing it did to that replay.

| Launch Base | First disagreement | Total errors |
| --- | ---: | ---: |
| Before | Frame 411, vertical speed | 4,592 |
| After | Frame 23,533, horizontal speed | 4,585 |

**2026-08-28** — **Angel Island** in the 0.6 recordings. The island's on fire. Between the flames and the waterfall you can just about make out Sonic.

![Sonic and Tails emerge from behind a waterfall and cross the burning island](../assets/timeline/angel-fall.gif)

---

## 0.6, and the other half of Sonic 3 &amp; Knuckles (Sep 2026)

**2026-09-06** — We rewrote the **YM2612** part of the sound engine. We ran the same two replays with each FM core and [timed the audio](../architecture/validation/audio/2026-09-06-fast-fm-release.md). Here's the first comparison on that machine.

![Median audio time per frame fell from 0.936 to 0.170 milliseconds in Green Hill and from 0.881 to 0.179 in Angel Island](../assets/timeline/fm-time.svg)

**2026-09-11** — [**0.6**](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.6.20260911). Native downloads for Windows, Mac and Linux, as well as the Java version. Here's Sonic 1 in the 2 September recording.

![Sonic wags his finger on the Sonic 1 title screen as the water moves behind him](../assets/timeline/sonic-title.gif)

**2026-09-17** — [**0.6 again**](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.6.20260917). We'd left some files out of all three native downloads. The slight drawback was that Sonic 3 &amp; Knuckles crashed on startup. *(Blue Spheres running in the development build in August.)*

![Sonic and Tails turn blue spheres red on the curved chequerboard](../assets/timeline/blue-spheres.gif)

**2026-09-17** — **Hidden Palace**. Knuckles has worked out who's been pinching the emeralds. He's still hanging on.

![Knuckles clings to the Master Emerald while sparks fly from Robotnik's machine](../assets/timeline/knuckles-zapped.gif)

**2026-09-18** — **Lava Reef**, before and after. The whole corkscrew was already there in the level art. The bit that makes you go round it is invisible.

![Side by side, Sonic runs straight through the Lava Reef corkscrew and follows its twists with the new object](../assets/timeline/corkscrew.gif)

**2026-09-18** — **Sky Sanctuary** before and after we found the clouds. We'd been moving along the background with the camera. The game reads the same four columns the whole way up.

![Sonic and Knuckles beam in against an almost empty blue sky](../assets/timeline/clouds-before.gif)
![The same arrival with a bank of white clouds stretching across Sky Sanctuary](../assets/timeline/clouds-after.gif)

**2026-09-19** — Remember Sonic walking on the ceiling in February? **Death Egg Act 2**. This time he's supposed to. So's Tails.

![Gravity flips and both Sonic and Tails fall upwards and run along the ceiling](../assets/timeline/gravity.gif)

**2026-09-23** — **Mushroom Hill Act 1**, all the way from the start to Act 2 with Sonic on his own. Six hits to get past this chap.

![Sonic attacks the axe-wielding miniboss between the trees in Mushroom Hill](../assets/timeline/lumberjack.gif)

---

## What else can you do with a Sonic ROM? (Oct – early Nov 2026)

**2026-10-06** — **Slay the Robotnik**. We've made a card game. You can now spend energy to punch a badnik. *(Jumped straight into a fight for the demo. [How that came about](ai-journey.md#56-october-2026--slay-the-robotnik).)*

![A hand of cards including Punch and Guard beneath a fight in Angel Island](../assets/timeline/cards.gif)

**2026-10-07** — **Sonic Survivors**. We've walled off a bit of Casino Night and the badniks keep coming. The ring counter's up to four figures.

![Sonic bounces above a packed Casino Night arena as the ring count climbs past 2,200](../assets/timeline/ring-jackpot.gif)

**2026-10-13** — **Sonic 3 &amp; Knuckles has endings.** We were working on getting Sonic off the plane in February. Here he is getting back on.

![Sonic falls through the clouds and lands on the Tornado flown by Tails](../assets/timeline/catch.gif)

**2026-10-15** — The **level editor** loses its old interface. We've gone from trying to get the tiles out of the ROM to having a window where you can put them all in the wrong place yourself.

![The level editor with a strip of grass, flowers and a selection of terrain chunks below the level](../guide/creating/images/level-editor/world.png)

**2026-10-30** — We filled in **413 missing messages** in each full translation of the interface. Here's a very small sample of the game setup menu.

| | Character | Sidekick | Rewind |
| --- | --- | --- | --- |
| Deutsch | Charakter | Begleiter | Zurückspulen |
| Español | Personaje | Compañero | Rebobinar |
| Français | Personnage | Compagnon | Rembobinage |
| Italiano | Personaggio | Compagno | Riavvolgimento |

**2026-11-05** — **0.7.20261105**. All three characters can get to their own ending and credits in Sonic 3 &amp; Knuckles. [The GitHub release](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.7.20261105) went up on the 6th.

![Sonic 1, Sonic 2 and Sonic 3 & Knuckles running side by side in the 0.7 film](../assets/timeline/launch.png)

---

## Leave the controller alone (Nov 2026)

**2026-11-20** — **Sonic CD** playing its own demo in Palmtree Panic. We've got a fourth game, and this one wants a disc.

![Sonic runs past a Past sign and jumps towards a Future sign in Palmtree Panic](../assets/timeline/palmtree.gif)

**2026-11-21** — A separate test. Leave Sonic exactly where he is and see if **Amy** can find him.

![Amy runs down the slope and catches a stationary Sonic](../assets/timeline/amy.gif)

**2026-11-23** — Leave **Knuckles in Sonic 2** on the title screen. Before and after we got the demo playing. The first GIF really is running.

![Knuckles stays on the title screen](../assets/timeline/demo-before.gif)
![The idle game starts playing Emerald Hill as Knuckles](../assets/timeline/demo-after.gif)

**2026-11-27** — **Rewinding a special stage**. Back in January we couldn't even get this half-pipe to turn left.

![The Sonic 2 special stage runs backwards under VHS tracking lines as the rewind allowance ticks down](../assets/timeline/halfpipe-rewind.gif)

**2026-11-29** — **Angel Island's hollow tree**, before and after. Watch Tails. When Sonic changed pose the original game checked a different bit to see whether Player 2 was still standing on something. We've had to do that too.

![Sonic and Tails overlap as they tumble up the hollow tree](../assets/timeline/tree-before.gif)
![Tails spins up the inside of the tree on a separate path from Sonic](../assets/timeline/tree-after.gif)

---

## A film a day (Dec 2026)

**2026-12-03** — **Widescreen**. Same size Sonic, more Emerald Hill. The dotted lines in the second picture are where the screen used to end.

![Emerald Hill at 320 pixels across with black bars on either side](../assets/timeline/hill-320.png)
![At 400 pixels the hill continues past the dashed lines marking the old edges](../assets/timeline/hill-400.png)

**2026-12-05** — The army of Sonics from March has learnt a new trick. **One jump** works its way down the queue.

![A jump ripples along a line of Sonics, Tails and Knuckles in Angel Island](../assets/timeline/stampede.gif)

**2026-12-10** — **Stageplay**. Ask Sonic to walk to the other side of Green Hill and you discover a slight problem with the instructions. He can't *walk* round a loop.

[![Watch the Stageplay film. Sonic has rolled back to the bottom of the loop](../assets/timeline/take-four.png)](https://www.youtube.com/watch?v=uT_rbKQKhIQ)

**2026-12-13** — **Starpost Valley**. Spin dash to till the soil. Water it by hand.

![Sonic spin dashes across his vegetable patch beside the farmhouse](../assets/timeline/farm.gif)

**2026-12-17** — **Online Time Attack**. A new personal best at Green Hill! We came 206th. The other 255 places in this test were filled by clients replaying recorded runs, with the finish times set up for the film.

[![Watch the race. The HUD shows a new best and puts us 206th out of 256](../assets/timeline/ghosts.png)](https://www.youtube.com/watch?v=na5CuSnQz0c)

**2026-12-21** — **Android**. We were working on stalls getting into a level on the 4th. Here's Emerald Hill running on an Android 14 emulator, complete with the touch controls.

![The on-screen direction pad lights up as Sonic and Tails roll down the hill on Android](../assets/timeline/android.gif)

**2026-12-24** — **Eggman's Sky**. We've given Robotnik a whole galaxy to explore and he's still got Sonic after him.

[![Watch Eggman's Sky. Robotnik repels Sonic and Tails from his Egg Mobile](../assets/timeline/eggman.png)](https://www.youtube.com/watch?v=nWO4m-zYkiI)

**2026-12-25** — [**0.8 beta**](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20261225). Sonic 1, 2, 3 &amp; Knuckles and now Sonic CD. The Android beta's out too. Here's the last of the 25 films.

[![Watch the 0.8 release film. Four strips of gameplay, one for each game](../assets/timeline/four.png)](https://www.youtube.com/watch?v=kSGWFHe0zXA)

---

## People have downloaded it (26–30 Dec 2026)

**2026-12-26** — Remember all those sidekicks? [Two was enough](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20261226) to crash the title screen with **“Mod key must contain exactly one colon”**. *(Here's an earlier build coping with considerably more.)*

![A crowd of Sonics takes on Robotnik's drill car in Emerald Hill](../assets/timeline/crowd.png)

**2026-12-27** — **Sonic 2, two players**. In November we were comparing the split screen with the original in BizHawk. [Today we fixed leaving it](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20261227.1). Going back to the title screen could close the game.

![November comparison of Sonic and Tails racing in Emerald Hill, OpenGGF on the left and BizHawk on the right](../assets/timeline/two-player.gif)

**2026-12-28** — [**Mods → Discover**](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20261228.1). On Christmas Day the list was empty. The **Mod Marketplace** is open and you can get our mods from inside the game, including on Android. *(The desktop test on the 21st, browsing bundled mods.)*

![The Discover screen with Flappy Tails selected in the Arcade category](../assets/timeline/discover.png)

**2026-12-28** — [**Mica**](../../examples/mica-and-talon/README.md) could get through Green Hill on Android. It was getting *out* of Green Hill that was the problem. We fixed the hang after the signpost. *(Here she is earlier in the act.)*

![Mica rolled into a green ball over a ring monitor in Green Hill](../assets/timeline/mica.png)

**2026-12-29** — Wafi spotted that borrowing **Knuckles in Sonic 1** turned the red badniks pink. [Fixed in the second build of the day](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20261229.1). *(Knuckles on loan in the earlier donation film.)*

![Knuckles climbs onto a ledge in Green Hill next to a pink Crabmeat](../assets/timeline/climb.png)

**2026-12-30** — MILES found that if you held nitro against a wall in mid-air in **Tractor Factor**, you could go through the floor. Fixed on develop today. *(The tractor in Angel Island on the 21st. The report was in Casino Night.)*

![Sonic drives a tractor over a hill and past a palm tree in Angel Island](../assets/timeline/tractor.gif)

**2026-12-30** — One more from Pumpkin Sonic. We'd given **Tails** Sonic's height when you borrowed him in Sonic 1. His feet floated four pixels above the grass. Fixed today. *(From the 6 December film.)*

![Tails from Sonic 2 following Sonic across the grass in Green Hill](../assets/timeline/feet.png)

*We started this page with a white box sitting under the terrain. We've overshot a bit.*

---

*Back to [The AI Journey](ai-journey.md). For the live accuracy work, see
[`../status/trace-frontier-log.md`](../status/trace-frontier-log.md).*
