package com.openggf.trace.replay;

import com.openggf.game.sonic3k.specialstage.S3kSpecialStageSelection;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.trace.TraceEvent;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.TraceMetadata;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Carried run state resolved from the committed S3K run manifests: every value
 * is a recorder observation or the ROM rule applied to one. ROM-free.
 */
class TestTraceSegmentCarriedStateResolution {

    private static final Path RUNS = Path.of("src/test/resources/traces/s3k/runs");
    private static final String SONIC_TAILS = "s3k-sonic-tails-complete-emeralds";
    private static final String TAILS = "s3k-tails-full-chain-all-emeralds";
    private static final String KNUCKLES = "s3k-knuckles-complete-superemeralds";

    private static TraceSegmentCarriedState resolve(String run, String dir) throws Exception {
        Path segment = TraceFixtureRoot.resolve(RUNS.resolve(run).resolve(dir));
        assumeTrue(Files.isDirectory(segment), "fixture not present: " + segment);
        TraceMetadata meta = TraceMetadata.load(segment.resolve("metadata.json"));
        return TraceSegmentCarriedStateImport.resolve(segment, meta);
    }

    @Test
    void cdMetadataCannotSupplyStandaloneCarriedState(@TempDir Path dir) throws Exception {
        Path metadata = dir.resolve("metadata.json");
        Files.writeString(metadata, """
                {"trace_schema":5,"game":"scd","zone":"ppz","act":1,"last_star_post_hit":7,
                 "level_entry_ram":{"camera_x_pos":123,"life_count":2}}
                """);
        var state = TraceSegmentCarriedStateImport.resolve(dir, TraceMetadata.load(metadata));
        assertNull(state.lastStarPostHit());
        assertNull(state.lifeCount());
        assertEquals(List.of("Sonic CD standalone carried state has no approved fields"), state.unresolved());
    }

    @Test
    void s2FamilyReturnResolvesEmeraldsAndTheRecordedReturnRings() throws Exception {
        for (String[] entry : new String[][] {
                {"kis2", "kis2-full-run-all-emeralds", "seg2_ehz1", "65"},
                {"s2", "s2-sonic-tails-complete-emeralds", "seg2_ehz1", "0"}}) {
            Path dir = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces",
                    entry[0], "runs", entry[1], entry[2]));
            TraceMetadata meta = TraceMetadata.load(dir.resolve("metadata.json"));
            var carried = TraceSegmentCarriedStateImport.resolve(dir, meta);
            assertEquals(Integer.parseInt(entry[3]), carried.ringCount(), entry[1]);
            assertEquals(1, carried.chaosEmeraldCount(), entry[1]);
        }
    }

    @Test
    void s2DeathRestartRequiresTheSameObservedStarPostAndTransition(@TempDir Path dir) throws Exception {
        Path run = Path.of("src/test/resources/traces/kis2/runs/kis2-full-run-all-emeralds");
        Path checkpoint = TraceFixtureRoot.resolve(run.resolve("seg14_arz2"));
        Path fresh = TraceFixtureRoot.resolve(run.resolve("seg27_scz1"));

        var resumed = TraceSegmentCarriedStateImport.resolve(checkpoint,
                TraceMetadata.load(checkpoint.resolve("metadata.json")));
        var restarted = TraceSegmentCarriedStateImport.resolve(fresh,
                TraceMetadata.load(fresh.resolve("metadata.json")));

        assertEquals(7, resumed.ringCount(), "Obj79 saved seven before the player died holding ten");
        assertNull(restarted.ringCount(), "start-table restart carries no rings");

        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var meta = mapper.readValue(checkpoint.resolve("metadata.json").toFile(),
                com.fasterxml.jackson.databind.node.ObjectNode.class);
        Path candidate = dir.resolve("metadata.json");
        for (int post : new int[] {0, 2, 0x81}) {
            meta.put("last_star_post_hit", post);
            mapper.writeValue(candidate.toFile(), meta);
            var mismatched = TraceSegmentCarriedStateImport.resolve(checkpoint, TraceMetadata.load(candidate));
            assertNull(mismatched.ringCount(), "mismatched checkpoint " + post);
        }
    }

    @Test
    void apparentActRequiresTheSelectedCheckpointBankAndLoadedDestination() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (String run : List.of("s3-knux-multibonus-ss", KNUCKLES, SONIC_TAILS, TAILS)) {
            Path dir = TraceFixtureRoot.resolve(RUNS.resolve(run).resolve("aiz_3"));
            Path file = dir.resolve("metadata.json");
            TraceMetadata meta = TraceMetadata.load(file);
            assertEquals(0, TraceSegmentCarriedStateImport.savedApparentAct(meta, 0, 1), run);
            assertNull(TraceSegmentCarriedStateImport.savedApparentAct(meta, 1, 1));
            assertNull(TraceSegmentCarriedStateImport.savedApparentAct(meta, 0, 0));

            var raw = mapper.readTree(file.toFile());
            String bank = meta.levelEntryRam().get("special_bonus_entry_flag") != 0 ? "saved2_" : "saved_";
            for (var change : java.util.Map.of("last_star_post_hit", 4, "zone_and_act", 0,
                    "apparent_zone_and_act", 0x100).entrySet()) {
                var candidate = raw.deepCopy();
                var ram = (com.fasterxml.jackson.databind.node.ObjectNode) candidate.get("level_entry_ram");
                String field = bank + change.getKey();
                ram.put(field, change.getValue());
                assertNull(TraceSegmentCarriedStateImport.savedApparentAct(
                        mapper.treeToValue(candidate, TraceMetadata.class), 0, 1), field);
                ram.remove(field);
                assertNull(TraceSegmentCarriedStateImport.savedApparentAct(
                        mapper.treeToValue(candidate, TraceMetadata.class), 0, 1),
                        "never fall back to the inactive bank for " + field);
            }
        }
    }

    private static int select(TraceSegmentCarriedState s) {
        return S3kSpecialStageSelection.selectStage(s.specialStageCursor(),
                s.superEmeraldStageSet(), s.emeraldStates(),
                s.chaosEmeraldCount(), s.superEmeraldCount());
    }

    @Test
    void returnSegmentCarriesTheManifestRingsAndChaosEmeralds() throws Exception {
        TraceSegmentCarriedState hcz4 = resolve(SONIC_TAILS, "hcz_4");
        assertEquals(180, hcz4.ringCount(), "ss_7 -> hcz_4 rings_after");
        assertEquals(7, hcz4.chaosEmeraldCount());
        assertEquals(List.of(1, 1, 1, 1, 1, 1, 1), hcz4.emeraldStates());
        assertEquals(0, hcz4.superEmeraldCount());
    }

    @Test
    void freshZoneSegmentCarriesEmeraldsButNoRings() throws Exception {
        TraceSegmentCarriedState mgz = resolve(SONIC_TAILS, "mgz");
        assertNull(mgz.ringCount(), "a fresh zone has no inbound ring record");
        assertEquals(7, mgz.chaosEmeraldCount(), "S+T MGZ 17383 giant ring sees seven");
    }

    @Test
    void nativeContinuationUsesTheRecordedBankWithoutImportingLiveCounters() throws Exception {
        // Re-recorded first PreLevel samples precede loc_62FE and the first
        // ScreenEvents bank consumption. These literal observations are independent
        // publication evidence, not expectations derived from this test's invocation.
        for (String run : List.of(SONIC_TAILS, TAILS)) {
            Path segment = TraceFixtureRoot.resolve(RUNS.resolve(run).resolve("hpz22"));
            TraceMetadata meta = TraceMetadata.load(segment.resolve("metadata.json"));
            int rings = run.equals(SONIC_TAILS) ? 233 : 127;
            int timer = run.equals(SONIC_TAILS) ? 202496 : 199453;
            long frames = run.equals(SONIC_TAILS) ? 12180 : 11489;
            assertEquals(255, meta.levelEntryRam().get("act3_flag"));
            assertEquals(rings, meta.levelEntryRam().get("act3_ring_count"));
            assertEquals(timer, meta.levelEntryRam().get("act3_timer"));
            TraceSegmentCarriedState state = TraceSegmentCarriedStateImport.resolve(segment, meta);
            assertNull(state.entryRestore(), run + ": no Saved/Saved2 branch");
            assertNull(state.ringCount(), run + ": do not write live counters before ScreenEvents");
            assertEquals(new TraceSegmentCarriedState.NativeContinuation(rings, frames),
                    state.nativeContinuation());
            assertNull(resolve(run, "hpz22_2").nativeContinuation(),
                    "same-destination checkpoint uses Saved, not Act3");
        }
        assertNull(resolve(SONIC_TAILS, "mgz").ringCount());
        assertNull(resolve(SONIC_TAILS, "mgz").nativeContinuation());
        assertNull(resolve(SONIC_TAILS, "hcz_4").nativeContinuation(),
                "Saved2 special-stage return keeps its own bank and camera/water restore");
        assertEquals(new TraceSegmentCarriedState.NativeContinuation(163, 19869),
                resolve(SONIC_TAILS, "dez23_8").nativeContinuation());
        assertEquals(new TraceSegmentCarriedState.NativeContinuation(86, 15015),
                resolve(TAILS, "dez23_8").nativeContinuation());
    }

    @Test
    void continuationRequiresTheCompleteObservedBankAndNonzeroByteFlag() {
        var unresolved = new java.util.ArrayList<String>();
        assertNull(TraceSegmentCarriedStateImport.recordedNativeContinuation(null, unresolved));
        assertFalse(unresolved.isEmpty());
        var ram = new java.util.HashMap<String, Integer>();
        ram.put("ring_count", 233); // live count cannot supply the bank
        ram.put("act3_flag", 255);
        ram.put("act3_ring_count", 37);
        assertNull(TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved));
        ram.put("act3_timer", 0x00032825); // exact bank: 3m40s37f, no Saved decrement
        var bank = TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved);
        assertEquals(37, bank.ringCount());
        assertEquals((3 * 60 + 40) * 60 + 37, bank.timerFrames());
        ram.put("act3_flag", 0);
        assertNull(TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved),
                "same destination with stale counters is still a fresh/Saved return");
        ram.put("act3_flag", 256);
        assertNull(TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved));
        ram.put("act3_flag", 255);
        ram.put("act3_ring_count", 65536);
        assertNull(TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved));
        ram.put("act3_ring_count", 0);
        for (int invalid : new int[] {0x00003C00, 0x0000003C, 0x000A0000, -1}) {
            ram.put("act3_timer", invalid);
            assertNull(TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved));
        }
        ram.put("act3_timer", 0x00093B3B);
        assertEquals(35999, TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved).timerFrames());
        ram.put("act3_timer", 0);
        assertEquals(new TraceSegmentCarriedState.NativeContinuation(0, 0),
                TraceSegmentCarriedStateImport.recordedNativeContinuation(ram, unresolved),
                "a complete observed zero bank remains distinct from absent input");
    }

    @Test
    void checkpointReturnToTheSameBossActStillImportsItsRecordedSavedBank() throws Exception {
        // Same destination as hpz22, but a real checkpoint return. Destination
        // identity cannot stand in for the recorder-observed restore branch.
        TraceSegmentCarriedState sonicTails = resolve(SONIC_TAILS, "hpz22_2");
        assertEquals("Saved", sonicTails.entryRestore().block());
        assertEquals(335, sonicTails.ringCount());
        assertEquals(1, sonicTails.entryRestore().checkpoint().index());
        TraceSegmentCarriedState tails = resolve(TAILS, "hpz22_2");
        assertEquals("Saved", tails.entryRestore().block());
        assertEquals(68, tails.ringCount());
        assertEquals(2, tails.entryRestore().checkpoint().index());
    }

    @Test
    void bonusStageCarriesTheRingsItWasEnteredWith() throws Exception {
        assertEquals(146, resolve(SONIC_TAILS, "gumball").ringCount(), "icz -> gumball rings_before");
    }

    @Test
    void failedChaosStageIsSkippedByTheNextSearch() throws Exception {
        // Tails ss_5 (cursor 4) failed; ss_6 and ss_7 cleared 5 and 6. The
        // ss_8 arm samples Current_special_stage 0, and loc_861A's search from
        // 0 finds stage 4, the one still missing.
        TraceSegmentCarriedState ss8 = resolve(TAILS, "ss_8");
        assertEquals(0, ss8.specialStageCursor());
        assertFalse(ss8.superEmeraldStageSet());
        assertEquals(List.of(1, 1, 1, 1, 0, 1, 1), ss8.emeraldStates());
        assertEquals(4, select(ss8));
    }

    @Test
    void pedestalStagesAreTheSuperSetAtThePedestalSubtype() throws Exception {
        TraceSegmentCarriedState first = resolve(SONIC_TAILS, "ss_8");
        assertTrue(first.superEmeraldStageSet());
        assertEquals(List.of(2, 2, 2, 2, 2, 2, 2), first.emeraldStates(),
                "the first shrine visit placed every Chaos Emerald");
        assertEquals(0, select(first));

        // S+T ss_13 is armed on pedestal 6 after Super stages 0-4 cleared.
        TraceSegmentCarriedState ss13 = resolve(SONIC_TAILS, "ss_13");
        assertEquals(List.of(3, 3, 3, 3, 3, 2, 2), ss13.emeraldStates());
        assertEquals(5, ss13.superEmeraldCount());
        assertEquals(6, select(ss13));

        TraceSegmentCarriedState tailsSs9 = resolve(TAILS, "ss_9");
        assertTrue(tailsSs9.superEmeraldStageSet());
        assertEquals(6, select(tailsSs9));

        TraceSegmentCarriedState knucklesSs14 = resolve(KNUCKLES, "ss_14");
        assertEquals(6, select(knucklesSs14));
        assertEquals(6, knucklesSs14.superEmeraldCount());
    }

    @Test
    void shrineEntryBeforeAnySuperStageHoldsUnplacedChaosEmeralds() throws Exception {
        TraceSegmentCarriedState dez23 = resolve(TAILS, "dez23");
        assertEquals(7, dez23.chaosEmeraldCount());
        assertEquals(List.of(1, 1, 1, 1, 1, 1, 1), dez23.emeraldStates());
        TraceSegmentCarriedState dez232 = resolve(TAILS, "dez23_2");
        assertEquals(List.of(2, 2, 2, 2, 2, 2, 3), dez232.emeraldStates(),
                "pedestal 6 (ss_9) cleared");
    }

    @Test
    void recordedSpecialRingArrayReplacesTheTouchDerivation() throws Exception {
        // S+T aiz_4 follows three giant-ring-ended AIZ segments. The recorded
        // Collected_special_ring_array is imported as is; every touch the
        // whole-segment signature finds (ring and flash in two slots on one
        // frame) sets a bit the recording also holds.
        TraceSegmentCarriedState aiz4 = resolve(SONIC_TAILS, "aiz_4");
        assertTrue(aiz4.consumedGiantRings().isEmpty(), "derivation unused when recorded");
        int recorded = aiz4.collectedSpecialRingArray();
        for (String dir : List.of("aiz", "aiz_2", "aiz_3")) {
            Path segment = TraceFixtureRoot.resolve(RUNS.resolve(SONIC_TAILS).resolve(dir));
            List<TraceSegmentCarriedState.ConsumedGiantRing> touches =
                    TraceSegmentCarriedStateImport.recordedGiantRingTouches(segment, dir);
            assertTrue(touches.stream().anyMatch(t -> (recorded & (1 << (t.subtype() & 0x1F))) != 0),
                    dir + " touch not in recorded array " + Integer.toBinaryString(recorded));
        }
        assertEquals(0, resolve(SONIC_TAILS, "mgz").collectedSpecialRingArray(),
                "a new zone starts with a cleared array");
    }

    @Test
    void starPostBonusReturnCarriesTheRecordedStarPostByte() throws Exception {
        // Recorded at the segment's load (metadata.last_star_post_hit): the
        // return re-enters on post 6, which loc_2D008 initialises as hit.
        assertEquals(6, resolve(TAILS, "lrz_3").lastStarPostHit());
        assertEquals(6, resolve(KNUCKLES, "lbz_2").lastStarPostHit());
        assertEquals(0, resolve(SONIC_TAILS, "mgz").lastStarPostHit(), "start-table entry");
    }
    @Test
    void recordedEntryRamAgreesWithEveryDerivedValue() throws Exception {
        // Each derived value the recorder now samples directly must match it:
        // a disagreement means the derivation or the recording is wrong.
        List<String> all = new java.util.ArrayList<>();
        int checked = 0;
        for (String run : List.of(SONIC_TAILS, TAILS, KNUCKLES,
                "s3-knux-multibonus-ss")) {
            Path runDir = TraceFixtureRoot.resolve(RUNS.resolve(run));
            if (!Files.isDirectory(runDir)) {
                continue;
            }
            try (var dirs = Files.list(runDir)) {
                for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                    Path metadata = dir.resolve("metadata.json");
                    if (!Files.exists(metadata)) {
                        continue;
                    }
                    TraceMetadata meta = TraceMetadata.load(metadata);
                    if (meta.levelEntryRam() == null) {
                        continue;
                    }
                    checked++;
                    TraceSegmentCarriedState state = TraceSegmentCarriedStateImport.resolve(dir, meta);
                    state.disagreements().forEach(d -> all.add(run + "/" + dir.getFileName() + ": " + d));
                }
            }
        }
        assumeTrue(checked > 0, "no fixture records level_entry_ram");
        assertEquals(List.of(), all);
    }

    @Test
    void starPostRestoreUsesTheRecordedSavedBlock() throws Exception {
        TraceSegmentCarriedState lrz3 = resolve(TAILS, "lrz_3");
        assertEquals("Saved", lrz3.entryRestore().block());
        assertEquals(304, lrz3.ringCount());
        assertEquals(6, lrz3.entryRestore().checkpoint().index());
        assertEquals(10814, lrz3.entryRestore().checkpoint().x());
        assertEquals(10644, lrz3.entryRestore().checkpoint().cameraX());
        // Saved_timer $00032815: 3:40, restored with Timer_frame 59 one second back.
        assertEquals((3 * 60 + 40) * 60 - 1, lrz3.entryRestore().timerFrames());
        TraceSegmentCarriedState hcz4 = resolve(SONIC_TAILS, "hcz_4");
        assertEquals("Saved2", hcz4.entryRestore().block(), "special-stage return");
        assertEquals(180, hcz4.ringCount());
        TraceSegmentCarriedState mgz = resolve(SONIC_TAILS, "mgz");
        assertNull(mgz.entryRestore(), "start-table entry restores nothing");
    }

    @Test
    void starPostBonusReturnKeepsTheMonitorsBrokenSinceTheActsClearingLoad() throws Exception {
        // lrz_2 returns from gumball_2 with Respawn_table_keep set and post 1
        // hit, so loc_63B4 keeps Object_respawn_table. lrz entered with the flag
        // set but no post, so its own load cleared the table: lrz alone
        // contributes, including both monitors beside the post.
        TraceSegmentCarriedState lrz2 = resolve(TAILS, "lrz_2");
        List<TraceSegmentCarriedState.BrokenMonitor> broken = lrz2.brokenMonitors();
        assertTrue(broken.stream().allMatch(b -> b.segmentDir().equals("lrz")), broken.toString());
        for (int[] at : new int[][] {{0x0B98, 0x0472}, {0x0BB4, 0x0472}, {0x08C8, 0x02EB}}) {
            assertTrue(broken.stream().anyMatch(b -> b.x() == at[0] && b.y() == at[1]),
                    Integer.toHexString(at[0]) + " missing from " + broken);
        }
        assertFalse(lrz2.unresolved().stream().anyMatch(n -> n.contains("no recorded load")),
                lrz2.unresolved().toString());
        assertTrue(resolve(TAILS, "lrz").brokenMonitors().isEmpty(),
                "keep set without a star post is cleared by loc_63B4");
    }

    @Test
    void keptRingStatusTableCarriesRingsConsumedSinceTheActsClearingLoad() throws Exception {
        // lrz_3 and lrz_2 both return from a star-post bonus stage with
        // Respawn_table_keep set and a post hit, so sub_EB1A skips the
        // Ring_status_table wipe (sonic3k.asm:18599-18609). lrz's own load
        // cleared it (no post). Ring 329 was attracted in lrz_2 at f9289; the
        // ROM never offers it again in lrz_3.
        TraceSegmentCarriedState lrz3 = resolve(TAILS, "lrz_3");
        List<TraceSegmentCarriedState.ConsumedLayoutRing> rings = lrz3.consumedLayoutRings();
        assertTrue(rings.stream().anyMatch(r -> r.segmentDir().equals("lrz_2") && r.index() == 329
                && r.x() == 0x2AE8 && r.y() == 0x07B0 && r.kind().equals("attract")),
                rings.toString());
        assertEquals(java.util.Set.of("lrz", "lrz_2"), rings.stream()
                .map(TraceSegmentCarriedState.ConsumedLayoutRing::segmentDir)
                .collect(java.util.stream.Collectors.toSet()));
        assertEquals(58 + 118, rings.size());
        assertFalse(lrz3.unresolved().stream().anyMatch(n -> n.contains("no recorded load")),
                lrz3.unresolved().toString());
        assertTrue(resolve(TAILS, "lrz_2").consumedLayoutRings().stream()
                .allMatch(r -> r.segmentDir().equals("lrz")));
        assertTrue(resolve(TAILS, "lrz").consumedLayoutRings().isEmpty(),
                "keep set without a star post is cleared before Load_Rings");
    }

    @Test
    void entryShieldIsReadFromThePlayerOneSlotRowWhateverTheMainCharacter() throws Exception {
        // Solo Tails enters lrz_3 holding the Lightning Shield ($21 on row 0).
        Path segment = TraceFixtureRoot.resolve(RUNS.resolve(TAILS).resolve("lrz_3"));
        assumeTrue(Files.isDirectory(segment), "fixture absent");
        var trace = com.openggf.trace.TraceData.load(segment);
        assertEquals("tails", trace.metadata().mainCharacter());
        assertEquals(0x20, TraceSegmentCarriedStateImport.recordedEntryShield(trace));
        assertEquals(0x20, TraceSegmentCarriedStateImport.resolve(trace).player1ShieldStatus());
    }

    @Test
    void playerOneShieldAcceptsBothLabelsAndNeverUsesTheSidekick() throws Exception {
        for (String run : List.of(TAILS, KNUCKLES)) {
            var meta = entryMetadata(run);
            assertEquals(0x20, entryShield(meta, interact("sonic", 0x21)));
            assertEquals(0x20, entryShield(meta, interact(meta.recordedMainCharacter(), 0x21)));
        }
        var pair = entryMetadata(SONIC_TAILS);
        assertNull(entryShield(pair, interact("tails", 0x41)));
        assertEquals(0, entryShield(pair, interact("sonic", 0), interact("tails", 0x41)));
    }

    private static TraceMetadata entryMetadata(String run) throws Exception {
        return TraceMetadata.load(TraceFixtureRoot.resolve(RUNS.resolve(run).resolve("aiz/metadata.json")));
    }

    private static TraceEvent.InteractState interact(String label, int secondary) {
        return new TraceEvent.InteractState(0, label, 0, 0, 0, secondary, 0);
    }

    private static Integer entryShield(TraceMetadata meta, TraceEvent... observations) {
        var trace = TraceFixtures.trace(meta, List.of(TraceFixtures.frameWithCounters(1, 1)),
                Map.of(0, List.of(observations)));
        return TraceSegmentCarriedStateImport.recordedEntryShield(trace);
    }

    @Test
    void seamlessActReloadStartsTheKeptRingTable() throws Exception {
        // Mega aiz_3 is AIZ2 entered from a star-post bonus with the table kept.
        // aiz_2 starts in AIZ1 and crosses into AIZ2 at f1629 (loc_4FD62 clears
        // Rings_manager_routine and Respawn_table_keep, sonic3k.asm:104776-104784),
        // so only its one ring taken after the switch is carried and the walk ends.
        List<TraceSegmentCarriedState.ConsumedLayoutRing> rings =
                resolve("s3-knux-multibonus-ss", "aiz_3").consumedLayoutRings();
        assertEquals(List.of(new TraceSegmentCarriedState.ConsumedLayoutRing(
                "aiz_2", 1, 0x03A8, 0x02D4, 1851, "attract")), rings);
    }

    @Test
    void theKeptShrineLoadDoesNotEndTheRingTable() throws Exception {
        // Knuckles fbz_2 returns from a special stage entered through the Hidden
        // Palace shrine ($1701), whose load keeps the table and consumes no ring.
        // The FBZ1 rings taken in fbz therefore survive into fbz_2.
        TraceSegmentCarriedState fbz2 = resolve(KNUCKLES, "fbz_2");
        assertEquals(169, fbz2.consumedLayoutRings().size());
        assertTrue(fbz2.consumedLayoutRings().stream().allMatch(r -> r.segmentDir().equals("fbz")));
        assertFalse(fbz2.unresolved().stream().anyMatch(n -> n.startsWith("Ring_status_table")
                        && n.contains("no recorded load")),
                fbz2.unresolved().toString());
    }

    @Test
    void ringConsumedEventsCarryIndexPositionAndKind(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("aux_state.jsonl"), String.join("\n",
                "{\"frame\":3,\"vfc\":4,\"event\":\"ring_consumed\",\"index\":12,"
                        + "\"x\":\"0x0100\",\"y\":\"0x0200\",\"kind\":\"touch\"}",
                row(4, 5, "0x02", 0x0100, 0x0200),
                "{\"frame\":5,\"vfc\":6,\"event\":\"ring_consumed\",\"index\":13,"
                        + "\"x\":\"0x0118\",\"y\":\"0x0200\",\"kind\":\"attract\"}") + "\n");
        assertEquals(List.of(
                new TraceSegmentCarriedState.ConsumedLayoutRing("seg", 12, 0x0100, 0x0200, 3, "touch"),
                new TraceSegmentCarriedState.ConsumedLayoutRing("seg", 13, 0x0118, 0x0200, 5, "attract")),
                TraceSegmentCarriedStateImport.recordedRingConsumptions(dir, "seg"));
    }

    @Test
    void reusedAuxObservationsKeepTheirSegmentAndManifestDefaultsSeparate(@TempDir Path dir) throws Exception {
        Path aux = dir.resolve("aux_state.jsonl.gz");
        String event = """
                {"frame":3,"event":"ring_consumed","index":12,"x":"0x0100","y":"0x0200","kind":"touch"}
                """;
        gzip(aux, event);
        var segment = new TraceRunManifest.Segment("one", "level", null, 0, 1, 5, 2, null, null);
        var revised = new TraceRunManifest.Segment("one", "level", null, 0, 1, 6, 1, null, null);
        assertEquals(List.of(new TraceSegmentCarriedStateImport.LevelActPhase(0, 5, 1)),
                TraceSegmentCarriedStateImport.recordedLevelActPhases(dir, segment));
        assertEquals(List.of(new TraceSegmentCarriedStateImport.LevelActPhase(0, 6, 0)),
                TraceSegmentCarriedStateImport.recordedLevelActPhases(dir, revised));
        assertEquals("two", TraceSegmentCarriedStateImport.recordedRingConsumptions(dir, "two")
                .getFirst().segmentDir());
        gzip(aux, event.replace("0x0100", "0x0300"));
        assertEquals(0x300, TraceSegmentCarriedStateImport.recordedRingConsumptions(dir, "one").getFirst().x());
        Files.writeString(dir.resolve("aux_state.jsonl"), "");
        assertTrue(TraceSegmentCarriedStateImport.recordedRingConsumptions(dir, "one").isEmpty());
    }

    @Test
    void aRecaptureCanKeepItsSizeAndTimestampButChangeItsCounters(@TempDir Path dir) throws Exception {
        Path physics = dir.resolve("physics.csv.gz");
        String csv = "vblank_counter,extra,gameplay_frame_counter\n 0100 ,x, 0001 \n0101,y,0002\n";
        gzip(physics, csv);
        var modified = Files.getLastModifiedTime(physics);
        long size = Files.size(physics);
        assertEquals(new TraceSegmentCarriedStateImport.LevelLoopCounter(1, 0x100, 0, 2, false),
                TraceSegmentCarriedStateImport.recordedLevelLoopCounter(dir));
        gzip(physics, csv.replace("0002", "0003"));
        Files.setLastModifiedTime(physics, modified);
        assertEquals(size, Files.size(physics));
        assertEquals(3, TraceSegmentCarriedStateImport.recordedLevelLoopCounter(dir).openEpochMax());
        gzip(physics, csv.replace("0002", "oops"));
        assertThrows(NumberFormatException.class, () -> TraceSegmentCarriedStateImport.recordedLevelLoopCounter(dir));
    }

    private static void gzip(Path file, String content) throws IOException {
        // Stored blocks keep equally long replacements the same size on any zlib version.
        class StoredGzip extends GZIPOutputStream {
            StoredGzip() throws IOException {
                super(Files.newOutputStream(file));
                def.setLevel(Deflater.NO_COMPRESSION);
            }
        }
        try (var out = new StoredGzip()) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void keptPlacementDestructionsUseTheOriginalPlacementEvenWhenTheEnemyMoved() throws Exception {
        var ssz = resolve(TAILS, "ssz_2");
        assertTrue(ssz.destroyedPlacements().contains(
                new TraceSegmentCarriedState.DestroyedPlacement("ssz", 0xA4, 0x2580, 0x0838, 22842, 23017)));
        assertTrue(resolve(KNUCKLES, "mhz_6").destroyedPlacements().contains(
                new TraceSegmentCarriedState.DestroyedPlacement("mhz_5", 0x90, 0x3870, 0x061C, 1001, 1332)));
        assertTrue(resolve(TAILS, "mhz_5").destroyedPlacements().contains(
                new TraceSegmentCarriedState.DestroyedPlacement("mhz_4", 0x90, 0x3870, 0x061C, 5429, 5739)));
        assertTrue(resolve(TAILS, "ssz").destroyedPlacements().isEmpty());
    }

    @Test
    void aKeptTableRequiresTheOriginalSlotThroughTheBreakOrFlight() throws Exception {
        assertTrue(resolve(TAILS, "aiz_2").destroyedPlacements().contains(
                new TraceSegmentCarriedState.DestroyedPlacement("aiz", 0x05, 0x1D00, 0x04A9, 920, 1255)));
        var lavaReefRock = new TraceSegmentCarriedState.DestroyedPlacement(
                "lrz_2", 0x05, 0x29B0, 0x0696, 8778, 8946);
        assertFalse(resolve(TAILS, "lrz_2").destroyedPlacements().contains(lavaReefRock));
        assertTrue(resolve(TAILS, "lrz_3").destroyedPlacements().contains(lavaReefRock));
        var garden = resolve(TAILS, "mgz_2").destroyedPlacements();
        assertTrue(garden.contains(
                new TraceSegmentCarriedState.DestroyedPlacement("mgz", 0x0D, 0x0DE0, 0x0CA8, 1999, 2210)));
        assertTrue(garden.contains(
                new TraceSegmentCarriedState.DestroyedPlacement("mgz", 0x9C, 0x0D88, 0x0CC4, 1999, 2201)));
        assertTrue(resolve(SONIC_TAILS, "aiz_3").destroyedPlacements().contains(
                new TraceSegmentCarriedState.DestroyedPlacement("aiz_2", 0x2A, 0x0450, 0x0410, 3635, 3757)));
        var sky = resolve(SONIC_TAILS, "hpz_2").destroyedPlacements();
        assertTrue(sky.contains(
                new TraceSegmentCarriedState.DestroyedPlacement("hpz", 0xA0, 0x1708, 0x0040, 7201, 7280)));
        assertTrue(sky.contains(
                new TraceSegmentCarriedState.DestroyedPlacement("hpz", 0xA0, 0x1540, 0x00C8, 7309, 7339)));
    }

    @Test
    void stillLiveDebrisReleasesItsOwnPlacementAtTheTableSweep(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("aux_state.jsonl"), """
                {"frame":1,"event":"object_appeared","slot":1,"object_type":"0x1FD08","x":100,"y":200}
                {"frame":1,"event":"object_appeared","slot":2,"object_type":"0x1FD08","x":150,"y":200}
                {"frame":2,"event":"object_appeared","slot":1,"object_type":"0x1FC24","x":94,"y":173}
                {"frame":2,"event":"object_appeared","slot":2,"object_type":"0x1FC24","x":144,"y":173}
                {"frame":2,"event":"object_appeared","slot":3,"object_type":"0x1FC24","x":106,"y":173}
                {"frame":3,"event":"object_removed","slot":2,"object_type":"0x1FC24"}
                {"frame":3,"event":"object_removed","slot":3,"object_type":"0x1FC24"}
                """);
        assertEquals(List.of(new TraceSegmentCarriedState.DestroyedPlacement("seg", 0x05, 150, 200, 1, 2)),
                TraceSegmentCarriedStateImport.recordedPlacementDestructions(dir, "seg"));
    }

    @Test
    void lavaReefNeedsTheOriginalRockAndItsOwnFragmentRemoval(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("aux_state.jsonl"), """
                {"frame":1,"event":"object_appeared","slot":4,"object_type":"0x1FD08","x":100,"y":200}
                {"frame":1,"event":"object_appeared","slot":5,"object_type":"0x21568","x":150,"y":200}
                {"frame":1,"event":"object_appeared","slot":6,"object_type":"0x1FD08","x":200,"y":200}
                {"frame":2,"event":"object_appeared","slot":4,"object_type":"0x1FC66","x":97,"y":213}
                {"frame":2,"event":"object_appeared","slot":5,"object_type":"0x1FC66","x":147,"y":213}
                {"frame":2,"event":"object_appeared","slot":6,"object_type":"0x1FC66","x":197,"y":213}
                {"frame":2,"event":"object_appeared","slot":7,"object_type":"0x1FC66","x":106,"y":213}
                {"frame":3,"event":"object_removed","slot":5,"object_type":"0x1FC66"}
                {"frame":3,"event":"object_removed","slot":6,"object_type":"0x1FC24"}
                {"frame":3,"event":"object_removed","slot":7,"object_type":"0x1FC66"}
                """);
        assertTrue(TraceSegmentCarriedStateImport.recordedPlacementDestructions(dir, "seg").isEmpty());
    }

    @Test
    void removalAloneAndUnrelatedDebrisDoNotConsumePlacements(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("aux_state.jsonl"), """
                {"frame":1,"event":"object_appeared","slot":1,"object_type":"0x1FD08","x":100,"y":200}
                {"frame":1,"event":"object_appeared","slot":2,"object_type":"0x21568","x":120,"y":200}
                {"frame":1,"event":"object_appeared","slot":3,"object_type":"0x85AD2","x":140,"y":200}
                {"frame":1,"event":"object_appeared","slot":4,"object_type":"0x91526","x":160,"y":200}
                {"frame":2,"event":"object_appeared","slot":1,"object_type":"0x2A5F8","x":99,"y":198}
                {"frame":2,"event":"object_removed","slot":2,"object_type":"0x21568"}
                {"frame":2,"event":"object_appeared","slot":3,"object_type":"0x9151E","x":140,"y":200}
                {"frame":2,"event":"object_removed","slot":4,"object_type":"0x91526"}
                {"frame":3,"event":"object_appeared","slot":2,"object_type":"0x21692","x":125,"y":195}
                {"frame":3,"event":"object_appeared","slot":3,"object_type":"0x91526","x":141,"y":198}
                {"frame":4,"event":"object_removed","slot":3,"object_type":"0x9159A"}
                """);
        assertTrue(TraceSegmentCarriedStateImport.recordedPlacementDestructions(dir, "seg").isEmpty());
    }

    @Test
    void aVacancyOrUnrelatedReplacementCannotEstablishABadnikDefeat(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("aux_state.jsonl"), """
                {"frame":1,"event":"object_appeared","slot":4,"object_type":"0x85AD2","x":100,"y":200}
                {"frame":1,"event":"object_appeared","slot":5,"object_type":"0x85AD2","x":100,"y":200}
                {"frame":1,"event":"object_appeared","slot":6,"object_type":"0x85AD2","x":100,"y":200}
                {"frame":1,"event":"object_appeared","slot":8,"object_type":"0x85AD2","x":100,"y":200}
                {"frame":2,"event":"object_appeared","slot":4,"object_type":"0x8E184","x":100,"y":200}
                {"frame":2,"event":"object_appeared","slot":5,"object_type":"0x8E184","x":100,"y":200}
                {"frame":2,"event":"object_appeared","slot":6,"object_type":"0x8E184","x":101,"y":200}
                {"frame":2,"event":"object_appeared","slot":8,"object_type":"0x8E184","x":100,"y":200}
                {"frame":2,"event":"object_appeared","slot":8,"object_type":"0x1E66E","x":100,"y":200}
                {"frame":3,"event":"object_removed","slot":4,"object_type":"0x8E184"}
                {"frame":3,"event":"object_appeared","slot":5,"object_type":"0x1F45E","x":100,"y":200}
                {"frame":3,"event":"object_appeared","slot":7,"object_type":"0x8E184","x":100,"y":200}
                {"frame":4,"event":"object_appeared","slot":4,"object_type":"0x1E66E","x":100,"y":200}
                {"frame":4,"event":"object_appeared","slot":5,"object_type":"0x1E66E","x":100,"y":200}
                {"frame":4,"event":"object_appeared","slot":6,"object_type":"0x1E66E","x":100,"y":200}
                {"frame":4,"event":"object_appeared","slot":7,"object_type":"0x1E66E","x":100,"y":200}
                """);
        assertTrue(TraceSegmentCarriedStateImport.recordedPlacementDestructions(dir, "seg").isEmpty());
    }

    @Test
    void aMonitorBreakIsTheSameSlotStepFromMainToBreakInPlace(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("aux_state.jsonl"), String.join("\n",
                // slot 5: Obj_MonitorMain then Obj_MonitorBreak at its position
                row(10, 5, "0x02", 0x0100, 0x0200), row(11, 5, "0x04", 0x0100, 0x0200),
                // slot 6: routine $04 without a prior $02 (an explosion spawned there)
                row(11, 6, "0x04", 0x0100, 0x0200),
                // slot 7: $02 then $04 after moving: not an in-place break
                row(10, 7, "0x02", 0x0300, 0x0200), row(11, 7, "0x04", 0x0301, 0x0200),
                // slot 8: $02, another routine, then $04: the step must be direct
                row(10, 8, "0x02", 0x0400, 0x0200), row(11, 8, "0x06", 0x0400, 0x0200),
                row(12, 8, "0x04", 0x0400, 0x0200)) + "\n");
        List<TraceSegmentCarriedState.BrokenMonitor> breaks =
                TraceSegmentCarriedStateImport.recordedMonitorBreaks(dir, "seg");
        assertEquals(List.of(new TraceSegmentCarriedState.BrokenMonitor("seg", 0x0100, 0x0200, 11)),
                breaks);
    }

    @Test
    void aizVineAngleCountsEveryPredecessorLevelLoopIteration() throws Exception {
        // ChangeRingFrame adds $180 once per LevelLoop iteration (sonic3k.asm:7942,
        // 9729) and no load clears the word. aiz, aiz_2 and aiz_3 each leave for a
        // special stage, so each contributes its last Level_frame_counter + 1:
        // 1366+1, 3885+1, 6250+1. The recorded vine chain in aiz_4 (anchor subtype
        // $06, segment x from PositionFromParent, sonic3k.asm:46955-46969) fits
        // this count exactly; aiz_2's subtype $C9 vine fits 1367.
        assertEquals(0, resolve(TAILS, "aiz").aizVineAngleWord());
        assertEquals((1367 * 0x180) & 0xFFFF, resolve(TAILS, "aiz_2").aizVineAngleWord());
        TraceSegmentCarriedState aiz4 = resolve(TAILS, "aiz_4");
        assertEquals(((1367 + 3886 + 6251) * 0x180) & 0xFFFF, aiz4.aizVineAngleWord(),
                aiz4.unresolved().toString());
        assertNull(resolve(TAILS, "ss_4").aizVineAngleWord(), "a special stage runs no LevelLoop");
    }

    @Test
    void anInLoopReloadSkipsChangeRingFrameOnItsLastIteration(@TempDir Path dir) throws Exception {
        // LevelLoop increments Level_frame_counter (sonic3k.asm:7921), leaves on
        // Restart_level_flag (sonic3k.asm:7926), and only then reaches the ring
        // and vine step (sonic3k.asm:7942); Level clears the counter (7570).
        // Listing-derived: no recorded vine witnesses it.
        Files.writeString(dir.resolve("physics.csv"), String.join("\n",
                "frame,gameplay_frame_counter,vblank_counter",
                "0000,0001,0100", "0001,0002,0101", "0002,0002,0102", "0003,0003,0103",
                "0004,0003,0104", "0005,0000,0105", "0006,0001,0106", "0007,0002,0107") + "\n");
        TraceSegmentCarriedStateImport.LevelLoopCounter counter =
                TraceSegmentCarriedStateImport.recordedLevelLoopCounter(dir);
        assertEquals(new TraceSegmentCarriedStateImport.LevelLoopCounter(1, 0x100, 2, 2, false), counter);
    }

    @Test
    void aLevelFrameCounterDropFromFfffIsReportedAsAPossibleWrap(@TempDir Path dir) throws Exception {
        // Level_frame_counter is a word (addq.w, sonic3k.asm:7921). A drop from
        // $FFFF is a wrap or a reload; the two look the same in the rows.
        Files.writeString(dir.resolve("physics.csv"), String.join("\n",
                "frame,gameplay_frame_counter,vblank_counter",
                "0000,FFFE,0100", "0001,FFFF,0101", "0002,0000,0102", "0003,0001,0103") + "\n");
        assertTrue(TraceSegmentCarriedStateImport.recordedLevelLoopCounter(dir).wrapped());
    }

    private static String row(int frame, int slot, String routine, int x, int y) {
        return String.format("{\"frame\":%d,\"event\":\"object_state\",\"slot\":%d,"
                + "\"object_code\":\"0x0001D566\",\"routine\":\"%s\",\"status\":\"0x00\","
                + "\"subtype\":\"0x00\",\"x\":\"0x%04X\",\"y\":\"0x%04X\"}",
                frame, slot, routine, x, y);
    }
}
