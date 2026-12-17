package com.openggf.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent.ZoneActState;
import com.openggf.trace.TraceFixtures;
import com.openggf.trace.TraceFrame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestTraceWindowAuditTool {
    @Test
    void presentationCannotStandInForGameplayEvenWhenEveryRowIsCounted(@TempDir Path copy) throws IOException {
        var summary = (ObjectNode) new ObjectMapper().readTree("""
                {"frames":3710,"attempts":[
                 {"lane":"presentation","complete":true,"errors":0,"compared":3710}]}
                """);
        Path traces = Path.of("src/test/resources/traces");
        Path run = traces.resolve("s2/runs/s2-sonic-tails-complete-emeralds");
        assertThrows(IOException.class, () -> new TraceWindowAuditTool.Window(3710)
                .verify(run.resolve("seg1_ehz1"), summary, true, false));
        // The return from the first special stage resumes gameplay.
        ObjectNode attempt = (ObjectNode) summary.at("/attempts/0");
        attempt.put("compared", 3377);
        assertThrows(IOException.class, () -> new TraceWindowAuditTool.Window(3377)
                .verify(run.resolve("seg2_ehz1"), summary.put("frames", 3377), true, false));
        attempt.put("compared", 812);
        Path maze = traces.resolve("s1/runs/s1-ghz-maze-roundtrip");
        Files.copy(maze.resolve("run_manifest.json"), copy.resolve("run_manifest.json"));
        for (String member : new String[]{"ghz1", "ghz2", "ss"}) {
            Files.createDirectory(copy.resolve(member));
            for (String file : new String[]{"metadata.json", "physics.csv.gz", "aux_state.jsonl.gz"}) {
                Files.copy(maze.resolve(member).resolve(file), copy.resolve(member).resolve(file));
            }
        }
        var window = new TraceWindowAuditTool.Window(812);
        Path bridge = copy.resolve("ghz2");
        assertDoesNotThrow(() -> window.verify(bridge, summary.put("frames", 812), true, false));
        Path level = bridge.resolve("metadata.json");
        String original = Files.readString(level);
        var destination = (ObjectNode) new ObjectMapper().readTree(original);
        Files.writeString(level, destination.put("bk2_frame_offset", 8050).toString());
        assertThrows(IOException.class, () -> window.verify(bridge, summary, true, false));
        Files.writeString(level, original);
        Path metadata = copy.resolve("ss/metadata.json");
        var stage = (ObjectNode) new ObjectMapper().readTree(metadata.toFile());
        Files.writeString(metadata, stage.put("bk2_frame_offset", 4956).toString());
        assertThrows(IOException.class, () -> window.verify(bridge, summary, true, false));
        Files.delete(metadata);
        assertThrows(IOException.class, () -> window.verify(bridge, summary, true, false));
    }

    @Test
    void demoLimitAndActualPayloadConstrainACleanLookingSweep(@TempDir Path root) throws IOException {
        var dir = Files.createDirectories(root.resolve("s1/demo"));
        Files.writeString(dir.resolve("metadata.json"), """
                {"trace_schema":5,"game":"s1","trace_type":"credits_demo",
                 "credits_demo_index":3,"trace_frame_count":512}
                """);
        var csv = dir.resolve("physics.csv");
        Files.writeString(csv, "frame\n" + "0\n".repeat(512));
        var sweep = new ObjectMapper().readTree("""
                {"sweep":"test","compared_frames":510,"fleet_inventory":{"total_frames":512},
                 "observations":[{"fixture":"s1/demo","frames":510,"status":"passed",
                   "attempts":[{"lane":"replay","compared":510,"complete":true,"errors":0}]}]}
                """);
        ObjectNode inventory = (ObjectNode) sweep.path("fleet_inventory");
        assertThrows(IOException.class, () -> TraceWindowAuditTool.audit(root, sweep));
        inventory.put("traces_root", root.getParent().toString());
        assertThrows(IOException.class, () -> TraceWindowAuditTool.audit(root, sweep));
        inventory.put("traces_root", root.toString());
        assertDoesNotThrow(() -> TraceWindowAuditTool.audit(root, sweep));

        ObjectNode row = (ObjectNode) sweep.at("/observations/0/attempts/0");
        row.put("compared", 509);
        assertThrows(IOException.class, () -> TraceWindowAuditTool.audit(root, sweep));
        row.put("compared", 512);
        assertThrows(IOException.class, () -> TraceWindowAuditTool.audit(root, sweep));
        row.put("compared", 510);
        Files.writeString(csv, "frame\n" + "0\n".repeat(510));
        assertThrows(IOException.class, () -> TraceWindowAuditTool.audit(root, sweep));
    }

    @Test
    void standaloneBonusIncludesTheLastUpdateAndContinuousPlayMustCoverTheReturn() throws IOException {
        Path dir = Path.of("src/test/resources/traces/s3k/runs/s3-knux-multibonus-ss/gumball");
        var window = TraceWindowAuditTool.gameplayWindow(dir, TraceData.load(dir), true);
        // The reload sample advances the level counter from $04FD to $04FE.
        // The next row holds it. Only the chain compares the two return updates.
        var summary = new ObjectMapper().readTree("""
                {"frames":1280,"attempts":[
                 {"lane":"chain","complete":true,"errors":0,"compared":1280},
                 {"lane":"replay","complete":true,"errors":0,"compared":1278}]}
                """);
        assertDoesNotThrow(() -> window.verify(dir, summary, true, false));
        ObjectNode standalone = (ObjectNode) summary.at("/attempts/1");
        standalone.put("compared", 1277);
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, false));
        standalone.put("compared", 1279);
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, false));
        standalone.put("compared", 1278);
        ((ObjectNode) summary.at("/attempts/0")).put("lane", "dynamic_art");
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, false));
    }

    @ParameterizedTest
    @CsvSource({
            // Raw frame, mode, level counter at departure, expected standalone updates.
            "1, 140, 0, 2",      // Word wrap on a real reload tick.
            "1, 140, 65535, 1",  // Hold.
            "1, 140, 1, 1",      // Counter jump.
            "2, 140, 0, 1",      // Missing physical row.
            "1, 4, 0, 1"         // Mode change without a level reload.
    })
    void onlyAContiguousReloadStepExtendsTheStandaloneWindow(int raw, int mode, int counter,
                                                             int expected) throws IOException {
        var trace = TraceFixtures.trace(TraceFixtures.metadata("s3k", 19, 0),
                List.of(TraceFrame.executionTestFrame(0, 20, 0xFFFF, 0),
                        TraceFrame.executionTestFrame(raw, 21, counter, 0)),
                Map.of(0, List.of(new ZoneActState(0, 19, 0, 0, 12)),
                        raw, List.of(new ZoneActState(raw, 0, 0, 0, mode))));
        assertEquals(expected, TraceWindowAuditTool.gameplayWindow(Path.of("bonus"), trace, true).standalone());
    }

    @Test
    void specialStageRequiresLiveSamplesAndDedicatedGameplay() throws IOException {
        var window = new TraceWindowAuditTool.Window(10);
        var summary = new ObjectMapper().readTree("""
                {"frames":10,"attempts":[
                 {"lane":"special","complete":true,"errors":0,"compared":10},
                 {"lane":"replay","complete":true,"errors":0,"compared":10}]}
                """);
        Path dir = Path.of("ss");
        assertDoesNotThrow(() -> window.verify(dir, summary, true, true));
        ((ObjectNode) summary.at("/attempts/0")).put("lane", "dynamic_art");
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, true));
        ((ObjectNode) summary.at("/attempts/1")).put("lane", "special");
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, true));
    }
}
