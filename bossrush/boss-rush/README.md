# Boss Rush

Open **Extras > Boss Rush** with a Sonic 2 ROM configured. Choose Sonic or Tails,
0–50 starting rings, 0–99 lives and what to do when you lose a life. The defaults
are Sonic, 3 rings, 3 lives, **Retry boss** and **Restock**. With **None**, the first death
ends the run. With lives enabled, the run ends when the last life is lost.

The eleven encounters play in game order, from Emerald Hill to Wing
Fortress, Silver Sonic and the Death Egg Robot. Keep running right after a
boss releases its arena. On each runway, the rest card shows the next encounter,
the latest split and supplies. Use left and right to browse earlier splits.
Up and down move between **Continue**, **Shield** and the ring grant.
**Continue** starts selected, so you can hold right and
press your mapped accept button to keep going. Run at full speed on the
flat ground. The next zone scrolls in from the right as soon as the old
arena is clear and the next act is ready. If the load takes longer,
the runway keeps going. Only the music crossfades.

Choose **Rest stop supplies** in setup. **Restock** offers one plain shield and
three rings at each stop. You can take each grant once before continuing.
**Shared stock** starts with ten rings and three plain shields for the whole
run. The card shows what's left. Each ring take claims up to three rings, and
you can take them again at the same stop while rings remain. A shield you're
already carrying stays equipped, and unavailable choices stay visible in grey.

Rings, shield and remaining lives carry into the next encounter. **Retry boss**
restores the encounter's arrival, entry supplies and the stock at that arrival.
Silver Sonic and the Death Egg Robot share the live corridor, with a
rest card and separate times. A retry starts at Silver Sonic, restores
the supplies you brought into the pair and leaves spent stock spent.
**Restart run** returns to Emerald Hill with the original supplies, the full
stock and the remaining lives.

Fight time runs from the arena trigger to the killing hit or death. The
approach, escape, runway, death animation, reload and fades are untimed.
Failed attempts stay in the run total. The fight HUD shows the current split
and its personal-best target. A killing hit locks in the split delta and the
run delta against the sum of personal-best splits through that encounter.
Those comparisons stay visible on the runway and on the next fight's HUD. The results
screen shows completed splits, the total, deaths, retries and ending supplies
after the Death Egg Robot or game over. Use Up and Down to turn pages,
then Left and Right to choose **Retry run** or **Back**.

Local records keep the fastest completed run and the fastest clear of each
boss independently. A game over can improve a split for a boss you defeated.
Records are grouped by character, starting rings, lives, life-loss rule,
rest-stop supply policy and game set. They use the mod's private save
directory, with one integer frame count per `best-*.txt` file.
The previous eight-fight records stay in place. The longer run has its
own records.

The catalogue uses the acts' native events and camera locks. For Aquatic Ruin,
the boss flag rises at the approach where the music fades, before the final
camera lock. Entrances use ROM centre coordinates, stock right-facing spawns
and the run policy that skips zone intros. Hill Top and Oil Ocean enter from a
ledge with room to jump right into the arena.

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
