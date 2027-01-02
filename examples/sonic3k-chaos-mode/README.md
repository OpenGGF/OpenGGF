# Sonic3K Chaos Mode

A code mod over native Sonic 3 & Knuckles. It has 105 stable effect identities backed by 27 parameterized, dormant mutator definitions. Pool selection is separate from persistent definition enable flags: the captured scheduler activates only the selected effect for a bounded lease.

The S3K ROM is required and supplies runtime game art and audio. The jar contains Java code and its manifest. Native Sonic, Tails and Knuckles launches use the stock intro, followed by an explicit **Start Chaos** or **Play normally** choice; both retain native data select, save slots, team selection and progression. Chaos capabilities are unavailable with cross-game features enabled. Launching this patch is not a claim that every effect has a qualified target in every act.

## Build and launch

From a Java 25 checkout:

```sh
python3 examples/sonic3k-chaos-mode/build.py
python3 examples/sonic3k-chaos-mode/build.py --run
```

The build writes `target/sonic3k-chaos-mode/sonic3k-chaos-mode.jar`. Install that jar through the Mod Hub and grant its code trust, or use the development launcher above. The launcher uses its own settings root under `target/sonic3k-chaos-mode/player-settings`; pass `--save-root /absolute/path` to retain a different development settings directory. No ROM is copied or bundled.

## Controls and settings

The title and pause menus share a two-list catalogue: **Available** and **Selected**. Left/Right cycles between the settings strip and the two lists, Up/Down navigates, and confirm adds or removes the highlighted effect. The settings strip changes interval, duration, MAX ACTIVE (how many effects may run at once), category filter and search; with no filter it can add or remove every effect, and with a filter or search it adds or removes only the effects shown. Escape/back returns from configuration. Each list shows a position counter, scroll bar and a severity colour per entry (green ordinary, amber disruptive, red major). The detail card shows the highlighted effect's category, severity, admitted duration, a short player-facing description and any reason it is unavailable here. Button hints follow the active keyboard or controller.

On a touchscreen or with a mouse, tap or click a menu row to choose it. In **Configure Chaos**, use the left and right arrows to change Interval, Duration, Max active and Filter. Drag either list up or down or use the mouse wheel to scroll. Tap an effect to move it to the other list. Tap **Search** to type, then tap **Done** or anywhere in the menu to finish typing. Tap **Done** again to go back. Start or resume play to save your changes.

During play a thin bar along the top of the screen fills towards the next effect and flashes for its last three seconds, or the last third of intervals under nine seconds. The Chaos panel lists active effects with their remaining time; with four or five running it packs its rows so it still ends above the player. Larger letters leave room for four rows in Chinese, Japanese and Korean and three in Arabic, Urdu, Hindi, Bengali and Thai; the heading then counts the older effects left out. A new effect announces itself with the native Starpost cue and a short card (name and summary) that opens over the Chaos panel, above the player and clear of the native score, time and rings; native challenge prompts show their progress, and completed or failed effects leave a named receipt. Imaginary Chat appears as a labelled simulated chat box. The HUD waits for a gameplay visit, so it does not appear over native save selection.

During play, Start or the configured pause key opens the Chaos menu before the host pause toggle. Resume applies saved settings. Pause Chaos clears owned active effects and freezes selection; Clear active effects, Restart act and Return to hub use the existing host flow. Leaving with unsaved storage does not proceed. Settings are written synchronously to this mod's owner-local `settings.txt`, with a backup; incompatible or unrecoverable corrupt bytes are preserved until an explicit **Reset defaults**. A valid backup can recover a corrupt primary.

Defaults are a 30-second interval, 1× duration, MAX ACTIVE 2 and 95 selected effects. INTERVAL steps through 1, 2, 3 and 5 seconds, then 10 to 120 seconds in five-second steps; MAX ACTIVE is 1 to 5. A short interval only fills free slots: a new effect is drawn at most once per interval, and no draw happens while MAX ACTIVE effects are running. The five optional sidegames and five high-risk context effects start unselected. A fresh act/respawn has five seconds of grace before the normal interval. An empty pool is valid and consumes no selection RNG.

Severity tickets are 90% ordinary, 9% disruptive and 1% major. Missing tiers fall downward only; a pool containing only major effects does not turn them into common effects. Major draws have a three-minute cooldown. Recent effects are avoided when another eligible entry exists. At most MAX ACTIVE effects overlap. Whatever MAX ACTIVE allows, at most one nonvisual effect and one lease per family run at once, so a stack of five is mostly visual effects. Runtime target, placement, route and art qualifications can reject an entry or explain that it is unavailable.

## Timing, rewind and sidegames

Selection and timed leases use logical active presentations, independently of native gameplay tick pacing. Paused/setup/stage/transition/rewind phases do not draw effects. Zero-duration actions wait for native acknowledgement, including at presentations where slow pacing executes no native tick. Head pulses and Time Moves With Sonic replace options on the existing lease without renewing its identity or expiry.

Shield, ring, speed-shoes and invincibility grants become native actions once consumed. Clearing the Chaos lease prevents further actions; completed grants follow the native inventory and timer rules, including any longer stock timer already active. Those timers use native ticks.

The captured run includes RNG, draw deadline, cooldown, recent history, admitted effect configuration, active identities, terminal-result history, chat state and minigame state. Native completion earns five seconds of respite once, including a result reported on the final tick before lease expiry. Failed actions leave a readable notice after acknowledgement. Retained results do not renew rewards or notices every frame. Restoring a snapshot hydrates state; it never reruns a policy factory or grants an action/reward again. Loads and world closure revoke owned leases. Saved preferences are an explicit external publication and are not rolled back by gameplay rewind. `DecisionSource` currently uses local captured randomness; future remote decisions require a captured outcome journal and are not automatically enabled.

Ring Pong, Ring Snake, Monitor Stack, Shield Beat and Badnik Defence implement bounded paddle, Snake, falling-block, rhythm and lane-defence games. Each board is framed with its title, score, a draining timer and its controls; Monitor Stack colours each piece and shows where it will land, and Badnik Defence shows the springs left to launch. The frame widens when a language needs longer lines. A finished game leaves a receipt with its score and breather. Their composite lease acquires a host-owned gameplay hold. Directions control the paddle/board; A/B/C select rhythm/defence lanes, and A hard-drops a stack piece. Start or Escape cancels immediately. Held presentations advance only the game, paused presentations advance neither clock, and the lease has a maximum 20-second deadline. Three successful Ring Pong returns submit one host-bounded five-ring reward. Score also buys at most 30 seconds of Chaos respite. Cancellation awards nothing and resumes the native act. These are optional captured sidegames, not external stream integration.

## Effect families and qualifications

| Family | Catalogue numbers |
|---|---|
| Head / stealth | 1–2 / 3 |
| Sprite / scene / HUD presentation | 4, 10, 37–40 / 5–9, 97–99 / 31–36 |
| Dry / signed gravity | 11–12 / 23–24 |
| Player motion / input control / pacing | 13–15, 22, 72–73, 83, 91 / 18–19, 71, 90 / 16–17, 56 |
| Hurt scatter / defeat rebound / springs | 20 / 21 / 48–49 |
| Object fields / ring economy | 41–47 / 50, 62, 75, 100 |
| Native encounters / enemy rules | 51–52, 54–55, 60–61, 64, 70, 80, 87–88 / 53, 57–58, 65, 77, 86, 89 |
| Power-ups / transport / relocation | 63, 67–69 / 78–79, 81 / 25–30 |
| Challenges / projectile rules / local fluid | 59, 66, 76, 92–93 / 74, 84–85 / 82 |
| Audio / simulated chat / Pong / other sidegames | 94–95 / 96 / 101 / 102–105 |

Dry gravity applies to dry native Sonic. Head scaling uses reviewed native head masks, with player/team scope. Ring Confetti only qualifies with more than 32 carried rings and makes full inventory hurt scatter recoverable; hurt still loses the full carried inventory. Sleepy Springs weakens qualified downward launches; upward/horizontal routes retain their native minimum unless the host has a reviewed weaker route contract. Team swap needs an eligible sidekick. Spawned solids, rescue platforms, vines, carry, checkpoint moves and local fluid require host-owned safe geometry and bounded native lifetimes. Bosses, anchored enemy graphs and mandatory route actions remain subject to native qualifications.

Too Many Sonics retains up to 24 bright frozen native poses, sampled every three active presentations. Each pose keeps its admitted body/appendage art, flips and priority; it cannot reveal a suppressed player or change collision.

It's Raining Rings showers the full viewport from its top edge, with a slight diagonal fall, native bounce and a separate 48-ring budget. Leaky Pockets drops two real rings per native second behind the player's movement. Dropped rings wait 24 native ticks before collection and remain recoverable for up to five native seconds, including after the effect ends. Spending happens only when the ring is admitted, and the last carried ring is preserved. These are actual ring inventory changes; expiry does not restore spent rings.

Chaos-spawned Carnival Night bumpers and Sandopolis ghosts use their ROM donor palettes in private owner-scoped banks. The host act's palette remains owned by its native consumers. Rewind captures native palette bits and object identity, then resolves private GPU residency at drawing time.

Wrong-Zone Scenery samples the prepared Act 1 backgrounds of AIZ, HCZ, LBZ and DEZ, excluding the current zone. The public scenery policy admits indices 0–13 for host qualification; the other donor indices currently have no prepared background and are not sampled by this mod.

Jukebox Surprise has a timed source capped at three active presentation seconds and an independent 180-native-tick limit (three nominal seconds at 60 Hz). Native tick pacing affects that nominal duration; earlier native music intent, warnings or source expiry can end the override. Native priority owns admission and restoration.

The focused example tests check actual scheduler decisions and expiry, replay, rejected saves, callback pacing, option replacement, bounded game mechanics and package registration. Preparing all 105 catalogue entries is API/schema coverage; it does not certify their native consumers, ROM assets or every route context. Those require the host's separate behavior and rendering checks. Sidegames require the injected native ROM art decoder. Their ring, monitor, badnik, spring, character and shield motifs are cached from verified S3K ROM tables and drawn through the injected pixel canvas; missing or rejected art makes them unavailable, without substitute game artwork. The real-ROM art check covers actual decoded motif pixels and board movement without a desktop display.

## Translations

Chaos Mode's menus, 105 effect names and descriptions, HUD labels, simulated chat, sidegame chrome and results, and 27 mutator family declarations (`mutator.<id>...`) live in `src/main/resources/i18n/` (`source/sonic3k-chaos-mode.arb` and `locales/<tag>.arb` for all 19 OpenGGF languages) and follow OpenGGF's Settings language live. `CompactFont` draws English capitals, `NameFont` other Latin, Cyrillic and East Asian letters, and the host the joined or stacked letters of Arabic, Urdu, Hindi, Bengali and Thai, which get taller rows. Cards for native challenges repeat the host's own English status. Check the catalog with:

```bash
python3 tools/i18n/catalogs.py --root examples/sonic3k-chaos-mode/src/main/resources/i18n check --runtime
```

See the [translation guide](../../docs/guide/contributing/translations.md#translate-a-mod).
