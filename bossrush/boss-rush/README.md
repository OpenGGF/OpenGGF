# Boss Rush

Start the **Boss Rush** card on the games shelf, or open **Extras > Boss Rush**. Use Left and Right on **Games** to pick
a single cartridge, a pair, all three, or **Custom**. Only configured cartridges
appear. The longest available route starts selected. **Start run**
shows the number of fights for your character.

Choose **Custom** on **Games** and press confirm (or choose **Start run**
when no custom route is saved yet) to open the **Custom Route** picker.
Browse all installed encounters for your runner on the left and press
confirm to add or remove them. Switch to the route list on the right to
reorder bosses (press confirm to grab, Up and Down to move, confirm to
place or Back to cancel), press Right to focus a row's remove button, or
select **Start run** at the bottom of the route. Linked native pairs stay
together as one entry, and final bosses without a post-fight runway (such
as The Doomsday and Knuckles' Super Mecha Sonic) stay pinned to the end of
the route with their native entry rules intact. Your last custom route is
saved per character in Boss Rush's private storage.

| Cartridge | Runner | Fights | Last encounter |
| --- | --- | ---: | --- |
| Sonic 1 | Sonic | 7 | Final Zone |
| Sonic 2 | Sonic or Tails | 11 | Death Egg Robot |
| Sonic 3 & Knuckles | Sonic | 31 | The Doomsday |
| Sonic 3 & Knuckles | Tails | 30 | Death Egg chase |
| Sonic 3 & Knuckles | Knuckles | 23 | Super Mecha Sonic |

The run follows the order above. Choose a runner who can play every
selected game. If you change games and your runner cannot play the
new route, the selection returns to Sonic. All three give Sonic a
49-fight run, with a single clock and life count.

## Difficulty

Choose **Normal** (the default) or **Hard** after selecting a runner.
Both work with any available game selection and **Custom**. Going back
to Normal in setup restores the ring, life and supply choices you made
before you switched. Hard times have their own records.

**Hard** gives you three lives for the whole route. You retry the current
fight when you die. A linked pair restarts from its first fight, even if
you died in the second one. Your third death ends the run. There are no
shields, monitors, pit stops or ordinary rings. In **The Doomsday** Sonic
gets exactly 50 fuel rings each time he starts. Collect more to keep
flying. Fuel cannot earn a life.

Watch for changes as each fight progresses. The Emerald Hill drill car
can pause on its last pass. At Star Light, a dip marks the next seesaw
and you can still send the bomb back. In fights where you have to lure
the boss or evade an attack, the last approach or volley can change too.

## Normal setup

Choose 0–50 starting rings, 0–99 lives and what to do when you lose a
life. The defaults are Sonic, 3 rings, 3 lives, **Retry boss**,
**Every 3rd boss** pit stops and **Restock**. With **None**, the first death ends the run. With lives
enabled, the run ends when the last life is lost.

**Pit stops** chooses how often a supply stop appears: **Every boss**,
**Every 2nd boss**, **Every 3rd boss** (default) or **Off**. For any
setting other than **Off**, a pit stop also always appears right before
the final boss; it never appears after the final boss, and the
before-final stop never doubles up with a cadence stop. When no pit
stop is due, keep running right from the outgoing runway straight into
the next arena.

When a pit stop appears, run or roll under both platforms to skip it. For supplies, jump up from
either side and land on a monitor or roll into it. The sign points
to the next fight and shows your last split and any shared stock left.
Keep going past the sign. If the next act is still loading, the runway
keeps going. Only the music crossfades.

The clock stays paused throughout the stop. You can browse the full
list of splits on the results screen.

Choose **Rest stop supplies** in setup. **Restock** offers three
rings and a shield at each stop. In Sonic 3 & Knuckles, break
the Fire, Lightning or Bubble monitor to pick one. The other stops
offer a plain shield. A shield you already have stays equipped.

**Shared stock** gives you ten rings and three shields for the
whole run. Each ring monitor grants up to three rings. Move clear
and finish your roll or jump to let the box refill while stock lasts. Only supplies you can use appear in the stop.

Rings, shield and remaining lives carry into the next encounter. **Retry boss**
restores the encounter's arrival, entry supplies and the stock at that arrival.
Silver Sonic and the Death Egg Robot share the same corridor.
You get a stop between them and a separate time for each fight. A retry starts at Silver Sonic, restores
the supplies you brought into the pair and leaves spent stock spent.
The same retry rule applies to the linked fights at Launch Base,
Flying Battery, Sky Sanctuary and the end of Death Egg.
**Restart run** returns to the first encounter of the selected route
with the original supplies, the full stock and the remaining lives.

**Carry into Final Boss** applies once, on the way into the last fight
or linked pair of the run. **All** keeps rings and shield. You can also
choose **Rings**, **Shield** or **None**. Stops in the final pair only
offer items the rule allows. Retrying restores the filtered supplies.
Sonic begins The Doomsday with at least 50 rings. If he already has
more, he keeps them.

## Timing and records

Fight time runs from the arena trigger to the killing hit or death. The
approach, escape, runway, death animation, reload and fades are untimed.
Failed attempts stay in the run total. The cartridge HUD shows score,
run time to hundredths, rings and remaining lives. When the barrier
moves left, each column changes to the incoming game's HUD as the
barrier passes it. The paused clock stays readable through the change.

Check the signpost for the last split. Results show your completed
splits, personal-best comparisons, total, deaths, retries and ending supplies
after the last encounter or game over. Use Up and Down to turn pages,
then Left and Right to choose **Retry run** or **Back**.

Local records keep the fastest completed run and the fastest clear of each
boss independently. A game over can improve a split for a boss you defeated.
Hard records follow the runner and route. Normal records are grouped by
character, starting rings, lives, life-loss rule,
pit-stop cadence, rest-stop supply policy, final carry and selected games. Custom routes
are keyed by their exact ordered encounter list so they never mix with
full-game records or differently ordered custom routes. They use the mod's private save
directory, with one integer frame count per `best-*.txt` file.
The eleven-fight Sonic 2 route keeps its existing records with **Every boss** and **All**.
The previous eight-fight records stay in place.

The catalogue uses the acts' native events and camera locks. For Aquatic Ruin,
the boss flag rises at the approach where the music fades, before the final
camera lock. Entrances use ROM centre coordinates, stock right-facing spawns
and the run policy that skips zone intros. Hill Top and Oil Ocean enter from a
ledge with room to jump right into the arena. At Hill Top, jump
from the middle island onto the grass after the boss leaves.
Running through the lava below the bank does not open the runway.

The runway repeats the level's own terrain. Where the signpost or
capsule sits on a continuous bank, the repeat includes its grass,
trees, railings and small changes of height. An arena on a moving
platform keeps the deck above its scrolling background.

Opening the runway starts preparation of the next act. Sonic 2 keeps its boss ID
set until a load, so the mod watches for the viewport or player to pass the
old arena limit. The expanded native camera bounds make that movement
possible during the boss's escape. The runway retires the outgoing arena and
capsule objects as soon as it opens, including loose rings on the exit. The
room's terrain, objects and rings stay in the picture until they have scrolled
away, but they can't hurt, block or be collected. Run out of the stop and clear the old arena. The track repeats until you reach a running stride on
the ground with the destination ready. The next boss's own event locks the
camera and starts the split.

The [Boss Rush design](../../docs/architecture/designs/2026-12-06-boss-rush-design.md)
covers later transitions and modes. The
[gameplay run guide](../../docs/modding/guides/gameplay-runs.md) describes the
hosted run API used here.

## Translations

Boss Rush loads its player-visible setup menus, custom route picker, rest-stop
notices and results labels from `src/main/resources/i18n/` (`source/boss-rush.arb`
and `locales/<tag>.arb` for all 19 OpenGGF languages). ROM sprite lettering on
the tally card stays native ROM art. Check the catalog with:

```bash
python3 tools/i18n/catalogs.py --root bossrush/boss-rush/src/main/resources/i18n check --runtime
```

See the [translation guide](../../docs/guide/contributing/translations.md#translate-a-mod).
