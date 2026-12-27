# Tractor Factor

**Six upgrades. One inspector. Zero road tax.**

Drive Sonic's tractor through the stock acts, collect rings and keep an eye on
the right-hand gauge. At five rings Tails flies in with a spanner. At 75 a
winged farm animal is orbiting the cab. Knuckles has some concerns.

When the signpost stops spinning, the tractor gets the portrait.
Sonic was only driving.

## Play

Use a JVM build and mod from the same checkout. With Java 25, from
the repository root run

```bash
python3 examples/build_example.py tractor-factor --run
```

For a package, omit `--run`. The output is
`target/examples/tractor-factor/tractor-factor.jar`. Follow the
[mod installation guide](../../docs/modding/installing-mods.md) to enable
it in a matching JVM build. The all-mods edition also includes the mod.
Open **Extras → Tractor Factor** on the master title.

Configure at least one supported game in OpenGGF. The shed lists the zones
from every available game together. The small badge by a zone names its
source. No game selection or second copy of a level is required.

| In the shed | What changes |
|---|---|
| Zone | Cycle through the combined list, including boss entrances. |
| Act | Pick the act and, on CD, the time period. |
| Route | World tour, Every time period (with CD) or One act. |
| Parts | Let Tails pick on the fly or pause to fit each part yourself. |

Up and Down pick a row. Left and Right change it. Enter, A, C or Start
confirms. Escape or B goes back. In a level, drive, jump, roll and use
the abilities of the original game. Build up speed before a loop. The
tyres follow the surface, and the driver keeps Sonic's normal collision
box. A full loop in either direction earns a **Crop Circle** bonus of one
ring per tractor level.

IceCap puts the tractor on the snowboard run. The Doomsday gives Sonic
50 rings for the flight, which puts Tails on a very tight schedule. Super
Sonic drives in gold. Spinning after an asteroid hit earns no loop bonus.

**Start**, **P** or **Escape** opens the pause menu. Restart an act, skip a
stop on a tour or go back to the shed. A skipped stop earns no clear.
Returning to a tour offers the last saved stop or a fresh start. Each
combination of installed games and tour length keeps its own bookmark in
the mod's storage. One act leaves those bookmarks alone. The game saves
are untouched.

## The big irresponsible button

Hold **X** on the keyboard or **RT/R2** on a controller to fire the nitro.
On Android hold the picture clear of the controls. With a mouse, hold
the left button over the level.
The key beside **NITRO** changes if X is already bound to jump, Start or
rewind. The plough works straight out of the shed. No corn drill required.

- Drive straight through badniks and walls you can break by rolling.
  Boost in a rolling jump to punch through a badnik without bouncing.
  Finish charging a spin dash or a Super Peel Out before boosting.
- **Only a firing jet breaks spikes.** Let go and the tractor keeps rolling,
  but the next row has right of way. A shield or a very fast roll won't
  smash it. A block under a spike still stops you.
- A full tank gives 1½ seconds of thrust. Coasting fills it in 4½ seconds.
  Each ring you pick up adds three frames of thrust. You keep the ring.
  Bonus rings from the tractor don't count. When the gauge says **LIFT**,
  release the button before firing again.

Bosses, solid scenery and other traps keep their usual rules. Scripted
rides take the keys back until you can steer again. Each attempt starts
with a full tank.

## Tails' parts catalogue

| Rings collected this attempt | Harvest | Protection |
|---:|---|---|
| 5 | Corn drill | Hay blender |
| 12 | Jet kettle | Bee booster |
| 22 | Disco biscuit | Emergency duck |
| 34 | Jam cannon | Muck spreader |
| 50 | Windmill | Helicopter hen |
| 75 | Orbital cow | Flying pig |

Each harvest part adds five rings on fitting, then one per ten collected.
Each protection part grants a basic shield or banks a spare until the
current shield goes away. A spare never replaces a native elemental shield.
Six choices make 64 complete tractors.

The gauge counts increases in held rings. A spill keeps progress, recovered
rings count and the tractor's own bonus rings buy nothing. A big haul queues
every visit. Tails tightens the bolts, gives a thumbs-up and flies off.
If the tally ends while he is working, he finishes in the yard. Knuckles
then conducts a safety inspection using exactly one punch. The next act
starts at level one. Death and retry also start with a fresh tractor.

## Route and limits

| Supplied media | World tour | Selectable starts |
|---|---:|---:|
| Sonic 1 | 19 | 19 |
| Sonic 2 | 20 | 20 |
| Sonic 3 & Knuckles, locked on | 27 | 27 |
| Sonic CD, USA | 21 | 70 |
| All four | 87 | 136 |

A tour starts where you choose and wraps once. World tour takes each CD
act once, keeping the chosen period for the starting act and using the
present for later acts 1 and 2 and the bad future for act 3. Every time
period visits all ten starts per CD round. Each stop stays in its chosen
period, so the time posts sit this one out.

The [hosted runs](../../docs/modding/guides/gameplay-runs.md) use solo Sonic,
fast restarts and direct act entry. Special stages, bonus stages, live rewind
and editor entry are off. Each stop inherits the engine's current support
for its original level, including scripted sequences. The list measures
launchable starts. Use Skip act if a route is blocked.

Sonic's poses come from the current game. Tails uses the supplied Sonic 3
& Knuckles or Sonic 2 art. Knuckles uses Sonic 3 & Knuckles. When those
sheets are absent, the crew wear original farm outfits with goggles and a
hard hat. The tractor, yard, lettering, attachments, barn dance and sound
effects are generated in code. The package contains no game images, level
data or recorded game audio.

## Translating the shed

The shed, the gauge and the inspector's excuses come in all 19 OpenGGF languages
and follow the language chosen in Settings. The words live in the
[English catalogue](src/main/resources/i18n/source/tractor-factor.arb) and
`src/main/resources/i18n/locales/<tag>.arb`. Follow
[Translate a mod](../../docs/guide/contributing/translations.md#translate-a-mod)
to change them or add a language.

Check the menus at 320 pixels wide. `WorkshopTextTest` measures the tight spots:
a row label in the shed has 58 pixels and a part 132. The gauge grows with its
words. Letters the compact capitals lack come from OpenGGF's menu lettering. The
title logo is hand drawn and stays in English. Changing the labels leaves the tour
order and bookmarks intact.
