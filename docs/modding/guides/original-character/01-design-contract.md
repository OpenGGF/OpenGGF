# Part 1, the design contract

*[MICA and TALON tutorial](README.md), part 1 of 9.*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| A one-page design plan for your character | Which archetype to pick, what the engine handles for you, and what you must draw | None, this part is a planning sheet |

Most of the time on a character mod goes into drawing, and most drawing headaches begin as design mistakes. A thin tail that vanishes at 40 pixels tall, or a name full of letters a game's font does not carry, can cost days to fix later. This part settles those choices on one page before you draw a single frame.

*(Want to see a working character running in Sonic 2 before you do any planning? Jump to [Part 2's Try it first](02-first-playable.md#try-it-first), run the checkpoint, and come right back here when you start designing your own character.)*

![MICA's approved model sheet showing her hero pose, spin-ball, homing dive and gold Gilded form, alongside a pixel inset and palette swatches.](../../../../examples/mica-and-talon/concept/mica.png)

## Steps

1. **Design a silhouette that reads at 40 pixels tall.** A Mega Drive player sprite is roughly 40 pixels high. Large heads, expressive eyes and one or two bold shapes survive at that size, while tiny belts and jewellery turn to mud. MICA's scales are drawn light-on-dark so they read as pangolin plates rather than Sonic's quills. If your character plays like Sonic, make sure they can also curl cleanly into a ball.
2. **Pick an archetype.** An **archetype** tells OpenGGF which stock character's campaign route, level triggers and animation vocabulary your character uses. See [the archetype table](#the-archetype-decides-the-route) below.
3. **Pick one signature action.** MICA adds one action, an airborne homing attack. TALON adds one, a divebomb (his flight comes built in with his archetype). Sticking to one action keeps the extra art and Java small and makes the character intuitive to play.
4. **Pick a short name the HUD fonts can spell.** Lives counters and act-clear screens spell your character's name using each game's own bitmap font. MICA and TALON were named partly because the games already carry most of their letters. Sonic 1's small HUD font lacks `M` and `A`, so MICA ships just those two extra letters. [Part 6](06-every-screen.md#2-names-and-letters) shows how supplementary letters work.
5. **Lock a 15-colour palette.** OpenGGF playable sheets use an **indexed palette** of 16 slots, where index `0` is always transparent and indices `1` to `15` are your character's visible colours. Every channel (red, green, blue) must sit on the Mega Drive's 8-step ladder, `0`, `36`, `73`, `109`, `146`, `182`, `219` or `255`. Open [`art/mica/sheet/palette.yaml`](../../../../examples/mica-and-talon/art/mica/sheet/palette.yaml) to see MICA's 15 colours. Plan your powered-form colours at the same time (MICA turns her jade plates gold) because [part 7](07-powered-forms.md) recolours those exact palette slots.
6. **Approve a model sheet.** Put together a turnaround and a few key poses (either drawn by hand or generated with an image model) and keep the winning images together. MICA and TALON were picked from four candidates, and their [character reference](../../../../examples/mica-and-talon/concept/README.md) records the brief, rejected designs and why they were cut. Every sprite in later chapters is checked against these model sheets.
7. **Write your contract down.** Fill out the table below for your own character so you have one clear reference while drawing and coding.

| Decision | MICA | TALON |
| --- | --- | --- |
| Stands in for | Sonic | Tails |
| Archetype | `SONIC_AND_TAILS` (solo runs use `SONIC_ALONE`) | `TAILS_ALONE` |
| Physics | `PhysicsProfile.SONIC_2_SONIC` | `PhysicsProfile.SONIC_2_TAILS` |
| Signature action | Homing attack (becomes Instagib when Hyper Gilded) | Divebomb (flight and carry come with the archetype) |
| Powered form | Gilded (jade plates shift to gold) | Solar (slate feathers shift to white-gold) |
| Default partner | TALON follows her | None |
| HUD name | `MICA` | `TALON` (S3K packs five letters into the 32-pixel cell) |

**How you know it worked.** You can state in plain terms which stock route your character plays, what their one signature action is, how their name fits each game's HUD, and which 15 Mega Drive colours belong in their palette.

## The archetype decides the route

An archetype is a real gameplay routing contract, not a cosmetic label. Levels, doors, bosses and cutscenes check it, so Sonic's route, Tails' route and Knuckles' route differ in start positions, open paths and cutscenes. Pick an archetype whose route your character can genuinely finish.

| Archetype | What you inherit | Best fit |
| --- | --- | --- |
| `SONIC_AND_TAILS` | Sonic's team route (solo launches automatically use `SONIC_ALONE`) | A runner who can pair with a sidekick |
| `SONIC_ALONE` | Sonic's solo route (cannot launch with a sidekick) | A runner who always plays solo |
| `TAILS_ALONE` | Tails' route, touch attacks, object geometry, rolling rules, respawn fly-in and shared flight model | A flyer or a sidekick |
| `KNUCKLES` | Knuckles' routes and breaking walls (you must declare glide) | A climber and glider |

Your archetype also selects which native animation scripts the game asks your sheet to play. A Sonic-archetype sheet answers Sonic's animation vocabulary, and a Tails-archetype sheet answers Tails'. [Part 4](04-full-sheet.md) covers this in detail.

## What the engine gives you, and what you draw

| The engine handles | You supply |
| --- | --- |
| Physics, collision, slopes, rings, shields, damage, death and rewind | A `CharacterPhysicsSpec` (a stock profile or your own tuning) |
| Native animation clocks, playback speeds and pose selectors | Drawings for each canonical animation |
| Every screen's timing, layout, sprite priority, shadows and fades | Drawings for whichever screen slots you choose to replace |
| Levels, objects, music and badniks | Nothing, they stay the game's own |
| Native archetype moves such as spindash, flight and carry | Your one custom action in Java |

The engine never auto-draws your character. Every frame the player sees is either one you supplied or the host game's own art wherever you left an optional slot empty.

<details>
<summary>Why stick to one action, and what an ability costs</summary>

Every custom action asks for a Java hook, directional animation frames, rewind state if it stores fields of its own, and testing. MICA's homing attack needed five directional dive animations (`HOMING_DIVE_FORWARD`, `_FORWARD_UP`, `_UP`, `_FORWARD_DOWN` and `_DOWN`) plus a target reticle. TALON's divebomb reuses that same engine-owned strike facility, so it only needed his own dive frames. Reusing engine facilities instead of inventing new mechanics kept TALON's code short. See the reference's [ability rules](../../characters.md#ability-and-super-form-rules).

</details>

<details>
<summary>The Mega Drive colour ladder and powered colours</summary>

The Mega Drive stores each RGB channel in 3 bits, allowing only eight brightness steps. Any colour off that ladder gets rounded when displayed, which can collapse two nearby shades into one flat colour. Plan your powered form's colours alongside your normal palette because a `SuperFormProfile` swaps entire 16-colour rows, meaning it can only recolour palette indices your normal sprites already assign to the right body parts. MICA puts her jade scales on indices `2` to `6` so Gilded can cycle just those five slots without tinting her face or gloves. See [part 7](07-powered-forms.md).

</details>

Next up is **[Part 2, a first playable](02-first-playable.md)**, where you run a real playable MICA in Sonic 2.
