# S2 Casino Night act 2: partial Sonic and Tails matrix

[Recorded level setup, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
Both native player dispatches contribute to the sprite table at setup. Stock
replay now checks interrupt service across sprite assembly and the first
animated-art call. The lock-on campaign follows its own setup sequence.

Canonical `CASINO_NIGHT_2`, engine zone3/act1; native zone `$0C`, act1.
This is bounded evidence under the [level standard](../../../guide/contributing/level-test-standard.md),
not an act-completion, viewport, donor or whole-campaign certificate.

| Obligation | Contract and executable evidence | Qualified inlet / remaining gap |
| --- | --- | --- |
| OBJECT / touch | `TestTouchResponseManager.offscreenSonic2CrawlHurtPhaseStillTouchesSidekick` keeps a real Crawl resident in the touch list outside the camera, selects its native `$97` hurt phase and requires sidekick knockback dispatch. Original profile fails; corrected profile passes. `TestCrawlBadnikInstance` retains special-property, actor, attack and overlap policies. | Synthetic local geometry independent of movie/frame; native S2 rules. Other badnik profiles are not changed or certified. |
| ROUTE / recorded oracle | `TestS2CompleteEmeraldRunChain.ehz1ToDeathEggAcrossEverySpecialStage` uses the original complete-emeralds BK2. The December sweep passed the Tails contact on row 2390, the former vertical speed difference on row 7849 and the exit. | The default Sonic and Tails recording covers this route. Other teams and viewport settings remain separate. |
| ENTRY / local control | `TestS2Cnz2LevelSelectTraceReplay` remains passing at the ERROR gate, with its unchanged recorded slot-machine warning scope. | Level-select route only; not equivalent to complete-chain entry. |
| REWIND / LIFE | No new persistent state: the correction changes Crawl's immutable touch profile and matching compatibility accessor only. Existing broader touch/registry checks remain in the focused selection. | No new CNZ2 death/checkpoint/whole-world before/active/after route certificate; those inherited obligations remain open. |
| EVENT / CAMERA / LOAD / BOSS / exit | The original touch control kept the other segments unchanged. The December checks passed all 34 stock transfer windows, including the level advance after Casino Night. | The complete run covers the recorded entrance and exit. It leaves other approaches untested. |
| PRESENT / width / donor / team | Native touch has no render-visibility predicate; the local discriminator deliberately places actor/object outside the camera. | No new native pixel/audio evidence, width-preset product, alternate donors/characters/teams or competition qualification. |

## Native owner and qualification, 2026-11-05

`Touch_Loop` (s2.asm:85209-85224) tests `collision_flags` and iterates without
checking render flags. Crawl's non-rolling special contact selects `$97` in
`loc_3D36C` (s2.asm:82572-82584). The engine's Crawl-specific profile incorrectly
required render visibility. Only that requirement changes; shared touch code,
player movement, CPU, collision boxes, art clocks and fixture data are unchanged.
There is no alternate FixBugs branch at this native visibility test.

Original row2390 observations agree on Tails `$074F/$0470` beside Crawl
`$075A/$0470`, while camera X is `$07B9`. Native Tails enters hurt with
`-$0200/-$0400`; the old engine keeps `$02DF/0`. The new runtime reproduces the
native hurt and all comparisons remain error-free until7849.

One uninstrumented and one comparison-only observed candidate run reproduce all
24 complete report payloads exactly. The inherited candidate's complete CNZ2
report equals the delivered baseline, allowing its existing actual row stream
to be reused. On the same13045 rows, raw ERRORs fall276895 to188220;58260 added
value tuples and146935 removed tuples. No addition occurs on2390 baseline-clean
rows. First added tuple7851 is already-wrong `dynamic_art.edges`, after remaining
physics divergence7849. At7851 both runs have Y `$01EC` versus ROM `$01D5` and
Y speed0 versus `-$09E8`; the corrected sidekick position now agrees.

Dynamic-art field sets vary on3193 rows as real edge/request arrays change;
these are preserved coverage differences, not assumed before observations.
Shared expected values are identical and no recorded row is dropped. Full raw
fields, first-added snapshots, source/fixture controls and rejected test-fixture
attempts are retained in the dated task artifact. Temporary logging is restored;
full combined-profile and shared-smoke qualification remain lead-owned.


## Crawl pause and enemy handoff follow-up, 2026-11-06

The [bounded handoff audit](../../audits/2026-11-06-s2-crawl-enemy-handoff.md)
records the matched `0d8ffdcd6` baseline, executed contact probes and exact raw
row gate. `TestCrawlBadnikInstance` now covers the pause timer's zero pass,
uncurled Super Sonic's special-to-enemy flag selection, and accepted rolling /
non-rolling enemy callbacks. No new persistent object fields are introduced;
existing generic rewind ownership and inherited lifecycle/width/donor/team gaps
remain unchanged.

The complete S+T chain now matches CNZ2 through row10360, then diverges on
Tails X at10361 (`$21AE/$21B0` ROM/engine). Raw errors fall188220 to49194.
The CNZ2 exit is observed and the continuous run reaches HTZ2 segment23, where
its next missing level-advance boundary is at moviecursor155218. Newly reached
HTZ1/HTZ2 and their art gaps lack a matched pre-fix suffix and are not certified.
Both existing ARZ2/CNZ2 level-select controls retain their passing outcomes.
The original row7849 frontier in the table above is the historical before state.

## Diagonal launcher capture and release follow-up, 2026-11-07

The [native ordering audit](../../audits/2026-11-07-s2-diagonal-launcher-capture.md)
records the independently reproduced CURRENT `8afbc8b7c` control, executed Obj85
capture/decompression ordering and four discriminating two-player regressions.
The diagonal spring now resolves each player's solid/capture checkpoint before
its aggregate release decision, preserving a fresh P2's held-input veto and the
native compression used for launch. The vertical variant and shared collision
controller are unchanged; no persistent state is added.

The continuous chain's CNZ2 segment is green on all13,045 actual compared rows:
49,194 raw ERRORs are removed, zero are added, shared expected values are unchanged
and row coverage is preserved. Conditional dynamic-art field sets remain explicit
coverage differences. ARZ2's6,409 actual rows and both level-select controls are
unchanged. The chain still stops at HTZ2 segment23/movie155218 with ten failing
axes, including inherited physical and art-gap failures; no whole-route, pixel,
donor/team or viewport certification is implied. Existing launcher graph rewind
and focused collision/retail/source checks pass259 cases without skips. The
previous row10361 paragraph is the historical before state for this correction.

## Launcher overlap on the vertical route (16 December 2026)

`TestCasinoNightLauncherRendering` drops Sonic from Y `$03D0` onto the
Act 2 launcher at `($1A30,$0428)` at 320 pixels. It follows compression,
a full hold and release. Y reaches `$041A` and launch velocity is
`-$1800`. The test draws the head, coil, both and neither at the same
game state. Wherever both parts change the background to different
colours, the head wins. It requires such pixels on the way down and
back up. A second render must leave the picture unchanged.

Depths 15, 16, 24 and 32 cover the coil's mapping switch and fixed
anchor. The two diagonal coil mappings have identical pieces on REV01.
This check covers their table entries only. A diagonal playthrough,
other widths, teams, rewind during compression and a full-scene
comparison against native output remain separate checks.
