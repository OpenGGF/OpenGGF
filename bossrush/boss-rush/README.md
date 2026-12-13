# Boss Rush

Open **Extras > Boss Rush**. Use Left and Right on **Games** to pick
a single cartridge, a pair or all three. Only configured cartridges
appear. The longest available route starts selected. **Start run**
shows the number of fights for your character.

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

Choose 0–50 starting rings, 0–99 lives and what to do when you lose a
life. The defaults are Sonic, 3 rings, 3 lives, **Retry boss** and
**Restock**. With **None**, the first death ends the run. With lives
enabled, the run ends when the last life is lost.

Keep running right after a boss releases its arena. On each runway, the rest card shows the next encounter,
the latest split and supplies. Use left and right to browse earlier splits.
Up and down move between **Continue**, **Shield** and the ring grant.
**Continue** starts selected, so you can hold right and
press your mapped accept button to keep going. Run at full speed along
the bank. The next zone scrolls in from the right as soon as the old
arena is clear and the next act is ready. If the load takes longer,
the runway keeps going. Only the music crossfades.

Choose **Rest stop supplies** in setup. **Restock** offers a shield
and three rings at each stop. In Sonic 3 & Knuckles use Left and Right
on Shield to pick Fire, Lightning or Bubble. The other stops offer a
plain shield. You can take each grant once before continuing.
**Shared stock** starts with ten rings and three shields for the whole
run. The card shows what's left. Each ring take claims up to three rings, and
you can take them again at the same stop while rings remain. A shield you're
already carrying stays equipped, and unavailable choices stay visible in grey.

Rings, shield and remaining lives carry into the next encounter. **Retry boss**
restores the encounter's arrival, entry supplies and the stock at that arrival.
Silver Sonic and the Death Egg Robot share the live corridor, with a
rest card and separate times. A retry starts at Silver Sonic, restores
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

Fight time runs from the arena trigger to the killing hit or death. The
approach, escape, runway, death animation, reload and fades are untimed.
Failed attempts stay in the run total. The fight HUD shows the current split
and its personal-best target. A killing hit locks in the split delta and the
run delta against the sum of personal-best splits through that encounter.
Those comparisons stay visible on the runway and on the next fight's HUD. The results
screen shows completed splits, the total, deaths, retries and ending supplies
after the last encounter or game over. Use Up and Down to turn pages,
then Left and Right to choose **Retry run** or **Back**.

Local records keep the fastest completed run and the fastest clear of each
boss independently. A game over can improve a split for a boss you defeated.
Records are grouped by character, starting rings, lives, life-loss rule,
rest-stop supply policy, final carry and selected games. They use the mod's private save
directory, with one integer frame count per `best-*.txt` file.
The eleven-fight Sonic 2 route keeps its existing records with **All**.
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
capsule objects, including loose rings on the exit. It loops until you
choose Continue, clear the old arena and reach a running stride on the
ground with the destination ready. The next boss's own event locks the
camera and starts the split.

The [Boss Rush design](../../docs/architecture/designs/2026-12-06-boss-rush-design.md)
covers later transitions and modes. The
[gameplay run guide](../../docs/modding/guides/gameplay-runs.md) describes the
hosted run API used here.
