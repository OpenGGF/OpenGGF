package com.openggf.tests.trace;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.objects.IczMinibossPostBossPaletteController;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.trace.TraceData;
import com.openggf.trace.TraceEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Opt in with -Pfull-suite -Dtest=TestSlotOccupancyProbe. */
class TestSlotOccupancyProbe {
    @TempDir Path temporary;

    @Test
    void genericSnapshotAndDeferredJournalDescribeTheSameSlotTable() throws IOException {
        var mapper = new ObjectMapper();
        String json = """
                {"frame":17,"event":"slot_dump","vfc":13,"slots":[[40,"0xFEDCBA00"],[41,"0x00014A56"]]}
                """;
        var state = assertInstanceOf(TraceEvent.StateSnapshot.class, TraceEvent.parseJsonLine(json, mapper));
        var dump = SlotOccupancyProbe.RecordedDump.fromSnapshot(state, mapper);
        assertEquals(17, dump.frame());
        assertEquals(13, dump.vfc().intValue());
        assertEquals("0xFEDCBA00", dump.slots().get(0).get(1).textValue());
        assertEquals(SlotOccupancyProbe.RecordedDump.fromJournal(mapper.readTree(json)), dump);
    }

    @Test
    void repeatedAndLockOnEhzCapturesKeepDistinctSourcesAndPositiveRows() throws IOException {
        var stock = TraceData.load(Path.of("src/test/resources/traces/s2/ehz1_fullrun"));
        var lockOn = TraceData.load(Path.of("src/test/resources/traces/kis2/ehz1"));
        for (var trace : List.of(stock, lockOn, stock)) {
            try (var probe = SlotOccupancyProbe.open(trace, "SONIC_2_00", temporary, false)) {
                assertTrue(probe.comparedFrames().size() > 1);
            }
        }
        var reports = reports();
        assertEquals(3, reports.size());
        assertEquals(2, reports.stream().filter(text -> text.contains("/s2/ehz1_fullrun/")).count());
        assertEquals(1, reports.stream().filter(text -> text.contains("/kis2/ehz1/")).count());
        assertTrue(reports.stream().allMatch(text -> text.endsWith(
                "# compared frames: 0 / divergent frames: 0\n")));
    }

    @Test
    void usesAdjacentPhysicsForHeldIterationsAndCountsEmptyTablesAndUniqueVisits() throws IOException {
        // The dump on row 1 is followed by a held gameplay counter on row 2
        // without another dump. The empty table on row 3 is a genuine sample.
        var data = trace("s1", """
                {"frame":0,"vfc":1,"event":"slot_dump","slots":[[40,"0x25"]]}
                {"frame":1,"vfc":2,"event":"slot_dump","slots":[[40,"0x33"]]}
                {"frame":3,"vfc":3,"event":"slot_dump","slots":[]}
                {"frame":4,"vfc":4,"event":"slot_dump","slots":[[40,"0x26"]]}
                """);
        var manager = manager();
        manager.addDynamicObjectAtSlot(new Occupant(0x25), 40);
        try (var probe = open(data)) {
            assertEquals(Set.of(0, 3, 4), probe.comparedFrames());
            for (int row : List.of(0, 0, 1, 2, 3, 4)) probe.observe(row, manager);
            assertEquals(2, probe.divergentFrameCount());
        }
        String text = reports().getFirst();
        assertTrue(text.contains("dumps=4 held=1 no_physics=0 eligible=3"), text);
        assertTrue(text.contains("unobserved=0 repeated=1"), text);
        assertTrue(text.contains("f3 (1 slots): s40 rom=- eng=0x25"), text);
        assertTrue(text.contains("f4 (1 slots): s40 rom=0x26 eng=0x25"), text);
        assertTrue(text.contains("compared_ids=2 different_ids=1"), text);
    }

    @Test
    void preservesFullPointersWithoutInferringEitherByteMatchOrMismatch() throws IOException {
        var data = trace("s3k", """
                {"frame":0,"vfc":1,"event":"slot_dump","slots":[[3,"0x00004A56"],[40,"0x00014A56"],[41,"0x00024A56"]]}
                {"frame":3,"vfc":3,"event":"slot_dump","slots":[[40,"0x00014A56"],[41,"0x00024A56"],[42,"0xFEDCBA00"]]}
                """);
        var manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                null, null, new StubObjectServices());
        // The V5 dump sees fixed slot 3 but stops before the allocator's last slot, 93.
        manager.addDynamicObjectAtSlot(new Occupant(0x03), 93);
        manager.addDynamicObjectAtSlot(new Occupant(0x56), 40);
        manager.addDynamicObjectAtSlot(new Occupant(0x41), 41);
        try (var probe = open(data)) {
            probe.observe(0, manager);
            assertEquals(0, probe.divergentFrameCount());
            probe.observe(3, manager);
            assertEquals(1, probe.divergentFrameCount());
        }
        String text = reports().getFirst();
        assertTrue(text.contains("comparable physical slots from f0: 4..92"), text);
        assertTrue(text.contains("outside_rom=1 outside_engine=2"), text);
        assertTrue(text.contains("f3 (1 slots): s42 rom=0xFEDCBA00 eng=-"), text);
        assertTrue(text.contains("40=0x00014A56 41=0x00024A56"), text);
        assertTrue(text.contains("compared_ids=0 different_ids=0 occupancy_only=4"), text);
    }

    @Test
    void reservationsAreOccupiedWithoutCountingAsKnownIds() throws IOException {
        var manager = manager();
        int child = manager.allocateChildSlots(new Occupant(0x11).getSpawn(), 1)[0];
        assertTrue(manager.reserveDynamicSlot(50));
        var data = trace("s2", """
                {"frame":3,"vfc":3,"event":"slot_dump","slots":[[%d,"0x91"],[50,"0x20"]]}
                {"frame":4,"vfc":4,"event":"slot_dump","slots":[]}
                """.formatted(child));
        try (var probe = open(data)) {
            probe.observe(3, manager);
            assertEquals(0, probe.divergentFrameCount());
            probe.observe(4, manager);
            assertEquals(1, probe.divergentFrameCount());
        }
        String text = reports().getFirst();
        assertTrue(text.contains("compared_ids=0 different_ids=0 occupancy_only=2 reserved=2 unattributed=2"), text);
        assertTrue(text.contains("eng=RESERVED"), text);
        assertTrue(text.contains("eng=UNATTRIB"), text);
    }

    @Test
    void ambiguousPhysicalOwnerCannotPassAsAnEqualId() throws IOException {
        var data = trace("s2", """
                {"frame":0,"vfc":1,"event":"slot_dump","slots":[[40,"0x11"]]}
                """);
        var manager = manager();
        var other = new Occupant(0x11);
        manager.addDynamicObjectAtSlot(new Occupant(0x11), 40);
        manager.addDynamicObjectAtSlot(other, 41);
        other.setSlotIndex(40);
        try (var probe = open(data)) {
            var error = assertThrows(IllegalStateException.class, () -> probe.observe(0, manager));
            assertTrue(error.getMessage().contains("Multiple native SST dispatch owners"), error::getMessage);
        }
        assertTrue(reports().getFirst().contains("unobserved=1"));
    }

    @Test
    void fullReportKeepsAnUnplacedPaletteControllerWithoutReadingItsCoordinates() throws IOException {
        var data = trace("s3k", """
                {"frame":0,"vfc":1,"event":"slot_dump","slots":[]}
                """);
        var manager = manager();
        manager.addDynamicObjectAtSlot(new IczMinibossPostBossPaletteController(), 40);
        try (var probe = open(data)) {
            probe.observe(0, manager);
            assertEquals(1, probe.divergentFrameCount());
        }
        String text = reports().getFirst();
        assertTrue(text.contains("IczMinibossPostBossPaletteController @- spawn=-"), text);
        assertTrue(text.contains("engine_only=1"), text);
    }

    @Test
    void ringAuditKeepsEmptyAndOccupiedPassesBetweenDumps() throws IOException {
        var data = TraceData.load(Path.of("src/test/resources/traces/s2/ehz1_fullrun"));
        var manager = manager();
        var ringDir = temporary.resolve("rings");
        for (int visit = 0; visit < 2; visit++) {
            try (var probe = SlotOccupancyProbe.open(data, "test", temporary, false, ringDir)) {
                int row = 0;
                var dumps = probe.comparedFrames();
                while (dumps.contains(row) || dumps.contains(row + 1)) row++;
                assertTrue(row + 1 < data.frameCount());
                probe.observe(row, manager);
                var ring = LostRingObjectInstance.forTest(100, 80, -128, 255, 3, 256);
                manager.addDynamicObjectAtSlot(ring, 40);
                probe.observe(row + 1, manager);
                manager.removeDynamicObject(ring);
            }
        }
        try (var files = Files.list(ringDir)) {
            var outputs = files.toList();
            assertEquals(2, outputs.size());
            var rows = Files.readAllLines(outputs.getFirst());
            assertEquals(rows, Files.readAllLines(outputs.getLast()));
            assertEquals(4, rows.size());
            assertTrue(rows.get(1).endsWith(",,,,,,,,,"));
            assertTrue(rows.get(2).endsWith(",,,,,,,,,"));
            assertTrue(rows.get(3).endsWith(",40,100,80,-128,255,0,0,3,moving"), rows::toString);
        }
    }

    @Test
    void noSamplesAreReportedSeparatelyFromAgreement() throws IOException {
        assertNull(open(trace("s1", "")));
        String text = reports().getFirst();
        assertTrue(text.contains("rows=5 dumps=0"), text);
        assertTrue(text.contains("compared frames: 0"), text);
    }

    @Test
    void rejectsDumpFromWrongGameplayCounter() throws IOException {
        var data = trace("s2", """
                {"frame":3,"vfc":103,"event":"slot_dump","slots":[]}
                """);
        assertThrows(IllegalArgumentException.class, () -> open(data));
        assertTrue(reports().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[[40,\"0x111\"]]", "[[40,\"0x11\"],[40,\"0x12\"]]", "[[40,\"0x11\"],[41]]"
    })
    void refusesInvalidByteIdsAndPartialOrDuplicateEntries(String slots) throws IOException {
        var data = trace("s2", """
                {"frame":3,"vfc":3,"event":"slot_dump","slots":%s}
                """.formatted(slots));
        assertThrows(IllegalArgumentException.class, () -> open(data));
        assertTrue(reports().isEmpty());
    }

    private SlotOccupancyProbe open(TraceData data) {
        return SlotOccupancyProbe.open(data, "test", temporary, true);
    }

    private List<String> reports() throws IOException {
        try (var paths = Files.newDirectoryStream(temporary, "slot-occupancy-*.txt")) {
            var reports = new ArrayList<String>();
            for (Path path : paths) reports.add(Files.readString(path));
            return reports;
        }
    }

    private TraceData trace(String game, String journal) throws IOException {
        Files.writeString(temporary.resolve("metadata.json"), """
                {"game":"%s","zone":"test","act":1,"bk2_frame_offset":0,
                 "trace_frame_count":5,"trace_schema":5,"start_x":"0000","start_y":"0000"}
                """.formatted(game));
        StringBuilder physics = new StringBuilder();
        int row = 0;
        for (int counter : new int[] {1, 2, 2, 3, 4}) {
            physics.append("%04X,0,0,0,0,%04X,%04X,0,1".formatted(row, counter, row + 100))
                    .append(",0".repeat(33)).append('\n');
            row++;
        }
        Files.writeString(temporary.resolve("physics.csv"), physics);
        Files.writeString(temporary.resolve("aux_state.jsonl"), journal);
        return TraceData.load(temporary);
    }

    private static ObjectManager manager() {
        return new StubObjectServices().withIsolatedObjectManager().objectManager();
    }

    private static final class Occupant extends AbstractObjectInstance {
        Occupant(int id) {
            super(new ObjectSpawn(0, 0, id, 0, 0, false, 0), "slot");
        }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
