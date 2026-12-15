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
        assertDoesNotThrow(() -> window.verify("bonus", summary, true, false));
        ((ObjectNode) summary.at("/attempts/1")).put("compared", 8);
        assertThrows(IOException.class, () -> window.verify("bonus", summary, true, false));
        ((ObjectNode) summary.at("/attempts/1")).put("compared", 9);
        ((ObjectNode) summary.at("/attempts/0")).put("lane", "dynamic_art");
        assertThrows(IOException.class, () -> window.verify("bonus", summary, true, false));
    }

    @Test
    void specialStageRequiresLiveSamplesAndDedicatedGameplay() throws IOException {
        var window = new TraceWindowAuditTool.Window(10);
        var summary = new ObjectMapper().readTree("""
                {"frames":10,"attempts":[
                 {"lane":"special","complete":true,"errors":0,"compared":10},
                 {"lane":"replay","complete":true,"errors":0,"compared":10}]}
                """);
        assertDoesNotThrow(() -> window.verify("ss", summary, true, true));
        ((ObjectNode) summary.at("/attempts/0")).put("lane", "dynamic_art");
        assertThrows(IOException.class, () -> window.verify("ss", summary, true, true));
        ((ObjectNode) summary.at("/attempts/1")).put("lane", "special");
        assertThrows(IOException.class, () -> window.verify("ss", summary, true, true));
    }
}
