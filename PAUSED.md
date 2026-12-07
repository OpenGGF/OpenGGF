# PAUSED 2026-12-07: MHZ authored-route re-authoring (WIP, do not merge)

Paused on a lead instruction (Claude usage is used up; work resumes 10 Dec). No tapes, tests or source have changed yet.
The probe scripts are in `wip-mhz-reauthor/`. Remove that directory before the PR.

## Scratch (protected by .keep): $AGENT_SCRATCH/runtime/task-mn9Ltvsu
- `*.inputs` / `*.bk2`: the old develop tapes; `old-*.log` holds their native verdicts.
- `old2-*-track.csv.gz`: old-engine tracks recorded at 66099e6953, where all three old incoming tapes
  reach FBZ. The `old-*` tracks from b330088983 (before #603) never reach MHZ2, so they are useless.
- `fresh320-track.csv.gz`: current-engine track of the qualified mhz1-sonic-fresh-320. It equals native row for row.
- `cand-sonic-inc-track.csv.gz` with `cand-sonic-incoming-14952.log`: engine and native agree on all 29,747 rows,
  MHZ2 included, so the engine is a faithful proxy at 320 px.
- Old-engine checkout: `.worktrees/ai-mhz-old-engine`, detached at 66099e6953 plus a copied RouteTrackRecorder.
  Delete it when the work is done.

## Native verdicts (BizHawk 2.11 gpgx, Data Select inlet, v637-MhzNative harness): all five fail on the ROM, so all five are re-authored
- mhz1-tails-cold-complete-320 (Tails test) and mhz2-tails-incoming-320 (Act2 [2]): dead at input 1396.
- mhz2-team-incoming-320 (Act2 [3]): dead at input 25848. #637 qualified the MHZ1 prefix separately.
- mhz2-sonic-incoming-320 (Act2 [1]) and mhz1-sonic-cold-complete-800 (Wide, replayed at 320): stuck at the pulley/swing bars, never reach the boss.

## Findings
- Sonic incoming: the qualified fresh-320 prefix enters MHZ2 at 14424; the first honoured input is 14952 (old run: 9149).
  The old run ended Act 1 pinned at the arena wall: X 17344, which gives Act 2 X 448. Native gives 449 when Right is held
  from 14000 to 14424, then neutral.
  The native closed Act 2 bound holds Sonic until about input 15096, while the old engine released him at once (#637 note).
  Splicing old[9153:] at 15094 drifts more than 8 px by 15110.
- Wide: at 800 px the engine diverges from the 320 path at row 1243 (widescreen object loading). RouteRepairTool following
  fresh320-track at 800 stopped with BUDGET_EXHAUSTED at row 2320. Splicing old-wide rows to the fresh swing-bar or pulley
  rows does not synchronise.

## Next actions
1. Sonic incoming: build the composite movie fresh[0:14000] + R*425 + neutral + old[9153:] at about 15094-15098. Build the
   reference with native_track.py (prefix from a native DATA log) plus compose_track.py (old2 track rows from 9153).
   Run RouteRepairTool from about 15094 (`--exact` if needed), then confirm on native and at FBZ load.
2. Team incoming: use the qualified mhz1-team-cold-complete-320 rows to the Act 2 release (entry X 449 matches old2 26015),
   then old team MHZ2 rows aligned to the bound opening, then the same repair. Shift the frame-indexed team spots in
   TestS3kMhzAct2AuthoredRoute by the prefix delta.
3. Tails MHZ1: RouteRepairTool on the old tape with old2-mhz1-tails track from about 1300, past the native 1396 death.
   Tails incoming = repaired MHZ1 + old Tails MHZ2 rows, repaired the same way. Shift the Tails frame spots (29301/31751).
4. Wide 800: plan with StageplayRoutePlanner goals (ProbeMhzSoloSonicRoute pattern in .worktrees/ai-mhz-solo-sonic-route)
   from an old-wide prefix. 800 px cannot run on native; the native evidence is the old tape's 320 failure.
   Move the incoming-results frame (9340) to the new results window.
5. Verify every tape on native and in the focused tests (pass on head, fail on base), run change-based smoke
   with --headless-gl surfaceless-egl --guards, then open the PR against develop.
