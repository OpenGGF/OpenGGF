# PAUSED 2026-12-07: DEZ cold route re-author (bugfix/ai-dez-cold-route-reauthor)

Base: origin/develop 8346050e53. No source/test changes yet. Scratch (kept, .keep):
$AGENT_SCRATCH/runtime/task-eVuwTXB8 (DezNativeProbe.java, lag/skip lists, cp.txt, full-*.csv).

## Findings
- Native inlet: the committed emerald run
  src/test/resources/traces/s3k/runs/s3k-sonic-tails-complete-emeralds/*.bk2 enters DEZ1
  (segment dir ssz, zone_id 11) at offset 468982 with all Super Emeralds, Sonic+Tails, 320px.
- Engine cold boot = GameplayCaptureSession Settings(320,sonic,tails,off,null,null,null,"3333333",
  showTitleCard=false,...), zone 11 act 0. Route row k = movie row 468981+k aligns exactly
  (title=1 or other offsets mismatch within 10 rows).
- Native lag rows (lag_counter rises) must be dropped from the engine route; list (movie rows):
  485431,486365,487653,488352,508807,509024-509027,509207,514209,524334-524337.
- With those skipped, the cold engine matches native x/y for 17685 rows (nearly all of DEZ1),
  then diverges at the DEZ1 miniboss (x=$3725): native hurts Sonic via the beam (loc_7EA3C /
  sub_7EB34, sonic3k.asm) on row 17685; engine hurts one frame later, then dies at 18324.
  Native beam enters loc_7EA3C on row 17684 (aux frame 17685). Unconfirmed whether the engine
  DezMinibossBeam state 3->4 transition or Refresh_ChildPosition order lags a frame.
  This is an ENGINE divergence: report it; do not fit a tape to it.

## Next actions
1. Rerun the beam dump (DezNativeProbe -Ddump=17676..17686, prints engine beam state/y and
   player flags) and compare with native aux slot 11 codes 7EA12->7EA3C. Decide: small engine
   fix (with focused test) or report to lead and author around the beam.
2. Continue the native-row route past DEZ1: find the next divergences through DEZ2 (act load
   ~row 18670 + lag rows), final (509032), DDZ (514214); cut the route at DDZ's ending request.
3. Write the route as dez-sonic-tails-cold-ddz-320.{script,bk2} replacement; native check with
   tools/traces/route_native_check.py (--movie emerald bk2, --prefix-rows 468981,
   --trace-offset 468982, tracechaser root = main checkout tools/tracechaser). Save a BizHawk
   savestate near row 468981 for reuse.
4. Switch the routine test case in TestDezIncomingFinalRouteCapture to the cold team route;
   try the same rows at 800px (else explain); retire dez2-through-ddz-{320,800}; refresh the
   exhaustive-audit cold tapes where practical; update s3k-dez-final-boss.md + route matrix;
   focused test + change-based smoke; open PR.
