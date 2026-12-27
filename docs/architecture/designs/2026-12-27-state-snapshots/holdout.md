# Stage 1 decision after two rounds

**Stop and take this back to Farrell. Do not merge.** The four examples used to
develop the prototype matched for [8,437 rows through the next acts](round-2.md).
Of 16 new stops, six matched, three failed during write or read, and seven opened
and then went wrong. One of those seven crashed on the thirteenth step. A successful
read is too weak a signal to offer Resume. Checkpoints remain a backup only.

## What happened

Engine `1986a88e57`, Java 25, EGL, one process at a time. We chose difficult scenes,
so the fractions below describe this set only. We scouted events with buttons and
stock launches, froze the round 2 codec and applied no repairs. Each writer kept
playing. A fresh process opened the cut act and played just the suffix. The first
picture is +0. Width is 320 unless marked 400. No audio request mismatch occurred
in any completed comparison row. A match covers the [observed channels](../../../../tools/snapshots/README.md)
and stated window only.

**Loud** means an exception before play resumed. A shipping host could refuse the
file there. The lab has no recovery UI. **Quiet** means open succeeded. We count a
subsequent crash in that group because an open-time fallback would miss it.

| Game and stop | Verdict | First difference and duration | Evidence and likely cause |
| --- | --- | --- | --- |
| S1 Labyrinth, air 5, countdown music on | Match | 181 rows | Still underwater with air 2 at the end |
| S1 Scrap Brain, spin platform, 400 | Match | 181 rows | Rider contact through the subsequent fall and death |
| S1 Green Hill, borrowed Tails off screen | Match | 181 rows | Partner starts 71 pixels left of the view and comes back |
| S1 Green Hill, close twice | Match | 361 rows, three JVMs | Open at 720, play 180 steps, save again at 900, reopen through 1,080 |
| S2 Sky Chase, standing on the moving Tornado | Loud, read | Before +0 | Missing renderer for a resident player art bank. PlayerBankDmaQueue.restoreBank passed null to PlayerResidentBanks.restore |
| S2 Metropolis, shield active, 400 | Match | 181 rows | Shield and partner active, 14 objects at the cut |
| S2 Wing Fortress | Loud, read | Before +0 | Same missing bank binding after the opening flight |
| S2 Emerald Hill, title card | Quiet, gameplay | +0 through +240, all 241 pictures and motion rows | Cold loop stayed in LEVEL while the writer was in TITLE_CARD. Title data alone did not select the loop phase. Actors and camera split at +1, rings at +108 |
| S2 Emerald Hill, results | Quiet, picture only | +1 through +11, 11 of 661 | Results tiles at x218–247, y113–139 disappeared. At +1 the same pattern 0x10010 held data in the writer and zeros in the reader. The results renderer uses base 0x10000. The pictures then matched through the next act |
| S3&K Marble Garden, partner below view, 400 | Match | 181 rows | Partner at screen y268 at the cut |
| S3&K Launch Base, fire shield | Loud, write | Before publication | EffectsRewindState.surfaceSplashRenderer led through a graphics command to a live LevelManager callback. No value representation |
| S3&K Doomsday, Super Sonic | Quiet, gameplay state | +0 through +180, all 181 roster rows, picture only +0 | The flight controller retired Tails. The cold roster still had him. SpriteManager restores retirements from its own prior history. Leader motion and Super form agreed |
| S3&K Angel Island, invincibility running | Quiet, picture only in observed channels | +0 through +240, all 241 | Even without sprites 38,400 pixels differed at +0. Comparing the underlying level found 652 different chunks and 871 different patterns. AizIntroTerrainSwap replaces terrain after the intro. The codec assumed the cold arrays matched. This could also affect collision beyond the sample |
| S3&K Angel Island, boss 145 mid-fight | Quiet, picture only | +0 only, 1 of 241 | 1,855 different pixels. Hiding sprites removed the difference. All 223 published tiles agreed on position, layer, palette and effective sample, but some were rebound to different IDs. The first sprite draw is implicated. The exact failing binding remains unresolved |
| CD Metallic Madness, 400 | Quiet, picture only | First +4, last +180, 148 of 181 | MmzPaletteCycle slots 3–5 started at timer 45, step 11 versus 3, 1. The palette digest split at +4 with 234 different pixels. This repeats the PPZ omission in another zone |
| CD Palmtree Panic, warp timer 218 | Quiet, crash | +0 through +12 matched. No +13 row | The loop requested the title exit while a native blocking fade was already active. The fade and its continuation were out of step. The precise lost handoff is unproved |

The runner samples completed step boundaries. It did not test player menu eligibility
or the effect of entering the pause menu. Title and warp are deliberate stress cases.
Removing both still leaves eight failures in fourteen. No replay data supplied positions,
clocks or progress. The short windows here supplement the original four full transitions.

The trusted writer catalogue grew for newly observed stock types, just as in the spike.
The second close initially met an unlisted Motobug. After including the second writer's
type list, that same file read and matched. This is a separate coverage problem for
any handwritten allowlist. The codec, constructors and owner rules stayed fixed.
The committed catalogue includes both stops. SHA checks covered the nine original
sources throughout. The later formatting pass produced byte-identical classes with
debug metadata omitted.

## Which gaps are new, and how to catch them

Count once per missing owner or dependency, even if two cases hit it. **Seven new
gaps** are the splash renderer, resident player bank binding, retired roster, loop
mode, fade continuation, mutable terrain and results art. Metallic Madness adds an
eighth affected owner if counting implementations of the same palette problem.
The boss is an additional unresolved symptom, excluded from the count. These are
observations at the ownership boundary. They do not establish seven independent
code defects. Earlier counts were three in the spike, [two in round 1](round-1.md)
and [three in round 2](round-2.md).

The strongest prospective check is to have every rewind owner declare what survives
a process boundary. Make the build fail when a new field or owner lacks a disposition.
Allow values, resources rebuilt from identified content, references with an explicit
resolver, and derived state with a named rebuild step and invariant. A live service
or callback has no default disposition. Check the actual graph too, including generic
containers. A declaration can be wrong. These additional tests are necessary.

| Cluster | Check without playing that exact spot | Could the writer wait? |
| --- | --- | --- |
| Live renderer and missing bank | Reject renderer and callback fields in the schema. In a fresh session require all referenced bank keys to resolve before applying any state. Exercise each bank independently of its level. A type scan alone misses a valid key with no binding | No proven bound. A renderer may remain cached all act. Both flight-zone stops failed |
| Retired roster | Start a two-character test session, exercise the retirement owner and round-trip into a new two-character session. Assert exact membership, order and dependencies including absences | No. The missing retirement can span the encounter. The mismatch survived the full three seconds |
| Loop mode and pending fade | Require exactly one loop phase and an owned completion for every active transition. Generate tests for each phase, advance once and through completion. Reject pending closures absent a durable continuation | Potentially. The title ended about 42–62 ticks after the cut. Results reached the next act after 450 ticks. Warp reached the new era after 433. At 60 Hz these mean about 1, 7.5 and 7.2 seconds of advancing play. No proof the next frame is safe |
| Terrain, results art and the unresolved sprite draw | Compare content digests for every borrowed array, dirty page and referenced tile against the cold source. Unit-test each overlay and renderer with empty caches. Read back the very first picture as well. The boss shows why matching published tile samples alone is insufficient | No general bound. Next terrain reload was 2,084 ticks away, about 35 seconds. Results recovered after 11 bad pictures and boss after one. Neither proves a save taken one tick later works |
| Zone palette clocks | Enumerate all animated palette providers. Require a state adapter or a tested pure function of the level clock. Step every implementation across a colour change from nonzero phase in fresh owners | No. Equal colours on one frame can hide clocks that diverge again |

A pause must freeze play. Waiting for an already submitted render job is reasonable.
Advancing seven seconds after the player pressed pause changes the spot and cannot
help when Android stops the process. A gate can refuse an unsafe capture and retain
the previous good file. It cannot deliver this promise for all these scenes.

For ongoing protection, run a rotating set of independent recorded prefixes with
fresh JVMs, widths, partners, transitions and repeated closes. Compare the first
picture, every following step, ordered sound requests and the next load. Compare
owner digests as well as the player. Prove that removing one piece per owner family
trips the guard and that changing each observed channel fails the comparator. Keep
unseen stops for each decision. Coverage still depends on observing a bad interaction
or expressing its invariant. No schema knows that an unregistered manager exists.

## Decision and cost to continue

**For continuing**, the four original routes now agree across
processes, the files are small and a second close can work. Four of the seven quiet
failures only changed pictures in these windows. Two loud failures share one binding.
A proper resource and phase contract would address several owners at once.

**For stopping**, six successes required a stock-only lab, and even a valid file,
a matching first picture and twelve more clean steps preceded a crash. Rewind can
depend on history the cold process never had. The registry alone cannot prove the
absence of that dependency. A checkpoint cannot warn about a silently wrong return.

**Engineering judgement, one experienced maintainer.** Budget 4–6 engineer-weeks for
a fresh feasibility gate covering schema checks, cold reconstruction and transition
ownership. Allow another 6–10 for owner conversion and recorded coverage across
games and teams, then 4–8 for phone budgets, storage failure drills, save isolation,
migration and release integration. That is roughly 14–24 engineer-weeks to attempt a
shippable version, with low confidence and a decision after the first slice. It excludes
mod support and any promise that a long tail of zone-specific omissions will converge.
The remaining risk is silent drift when new features add state outside the contract.

This branch stops at diagnosis. No third repair round, migration result, deliberate
channel corruptions, Android build or device run. [PC costs and limits](round-2.md)
and the [reproduction commands](../../../../tools/snapshots/README.md) accompany the evidence.
