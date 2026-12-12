# Boss Rush

Open **Extras > Boss Rush** with a Sonic 2 ROM configured. Choose Sonic or Tails,
0–50 starting rings, 0–99 lives and what to do when you lose a life. The defaults
are Sonic, 3 rings, 3 lives and **Retry boss**. With **None**, the first death
ends the run. With lives enabled, the run ends when the last life is lost.

The eight zone bosses play in game order, with a fade after each killing hit.
Rings and a basic shield carry to the next boss. **Retry boss** restores the
supplies you brought to that encounter. **Restart run** goes back to Emerald
Hill with the original supplies and the remaining lives.

The native HUD shows total fight time. Each attempt counts from the arena
trigger to the killing hit or death. Failed attempts stay in the total. The
approach, death animation, reload and fades are untimed. The mod records one
split per completed encounter, using the successful attempt's time.

The catalogue uses the acts' native events and camera locks. For Aquatic Ruin,
the boss flag rises at the approach where the music fades, before the final
camera lock. Entrances use ROM centre coordinates, stock right-facing spawns
and the run policy that skips zone intros. Hill Top and Oil Ocean enter from a
ledge with room to jump right into the arena.

The [Boss Rush design](../../docs/architecture/designs/2026-12-06-boss-rush-design.md)
covers later transitions and modes. The
[gameplay run guide](../../docs/modding/guides/gameplay-runs.md) describes the
hosted run API used here.
