package com.openggf.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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
    void standaloneBonusStopsAtDepartureAndContinuousPlayMustCoverTheReturn() throws IOException {
        var window = new TraceWindowAuditTool.Window(12, 9);
        var summary = new ObjectMapper().readTree("""
                {"frames":12,"attempts":[
                 {"lane":"chain","complete":true,"errors":0,"compared":12},
                 {"lane":"replay","complete":true,"errors":0,"compared":9}]}
                """);
        Path dir = Path.of("bonus");
        assertDoesNotThrow(() -> window.verify(dir, summary, true, false));
        ((ObjectNode) summary.at("/attempts/1")).put("compared", 8);
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, false));
        ((ObjectNode) summary.at("/attempts/1")).put("compared", 9);
        ((ObjectNode) summary.at("/attempts/0")).put("lane", "dynamic_art");
        assertThrows(IOException.class, () -> window.verify(dir, summary, true, false));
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
