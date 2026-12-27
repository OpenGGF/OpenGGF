package com.openggf.game.crash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestModFaultReports {
    private static final ModFaultReports.Mod SLAY = new ModFaultReports.Mod("slay-the-robotnik", "Slay the Robotnik", "1.4.0");

    private static List<CrashReport.Field> facts() {
        return List.of(new CrashReport.Field("Game", "s3k"), new CrashReport.Field("Zone index", "1"));
    }

    private static RuntimeException modFailure() {
        var failure = new IllegalStateException("boss phase");
        failure.setStackTrace(new StackTraceElement[] {
                new StackTraceElement("slaytherobotnik.FlameMobileFight", "tick", "FlameMobileFight.java", 88),
                new StackTraceElement("com.openggf.level.objects.ObjectManager", "update", "ObjectManager.java", 10) });
        return failure;
    }

    @Test
    void aModFaultSavesOneReportNamingTheModAndQueuesItsNotice(@TempDir Path folder) throws Exception {
        try (var ignored = ModFaultReports.install(folder, TestModFaultReports::facts)) {
            assertTrue(ModFaultReports.report(SLAY, "callback", "ObjectManager.update(ObjectManager.java:10)", modFailure()));
            assertFalse(ModFaultReports.report(SLAY, "callback", null, modFailure()),
                    "the same mod is reported once per session");

            var notice = ModFaultReports.takeNotice().orElseThrow();
            assertEquals("Slay the Robotnik", notice.modName());
            assertTrue(ModFaultReports.takeNotice().isEmpty(), "the notice is shown once");
            Path file = notice.report().orElseThrow();
            assertEquals(folder.toAbsolutePath().normalize(), file.getParent());
            String text = Files.readString(file);
            assertTrue(text.contains("Failed mod: slay-the-robotnik 1.4.0"), text);
            assertTrue(text.contains("Callback: ObjectManager.update(ObjectManager.java:10)"), text);
            assertTrue(text.contains("Mod code: slaytherobotnik.FlameMobileFight.tick(FlameMobileFight.java:88)"), text);
            assertTrue(text.contains("Game: s3k"), text);
            assertTrue(text.contains("Zone index: 1"), text);
            assertTrue(text.contains("IllegalStateException: boss phase"), text);
        }
    }

    @Test
    void reportsStopAtTheProcessBudget(@TempDir Path folder) throws Exception {
        try (var ignored = ModFaultReports.install(folder, List::of)) {
            for (int i = 0; i < ModFaultReports.MAX_REPORTS_PER_PROCESS; i++) {
                assertTrue(ModFaultReports.report(new ModFaultReports.Mod("mod-" + i, null, null), "callback", null, modFailure()));
            }
            assertFalse(ModFaultReports.report(new ModFaultReports.Mod("one-too-many", null, null), "callback", null, modFailure()));
            try (var files = Files.list(folder)) {
                assertEquals(ModFaultReports.MAX_REPORTS_PER_PROCESS, files.count());
            }
        }
    }

    @Test
    void anUnwritableFolderStillTellsThePlayer(@TempDir Path folder) throws Exception {
        Path blocked = folder.resolve("not-a-folder");
        Files.writeString(blocked, "file in the way");
        try (var ignored = ModFaultReports.install(blocked, List::of)) {
            assertTrue(ModFaultReports.report(SLAY, "callback", null, modFailure()));
            var notice = ModFaultReports.takeNotice().orElseThrow();
            assertTrue(notice.reportLocation().isEmpty());
        }
    }

    @Test
    void withoutAnInstalledWindowNothingIsWritten() {
        assertFalse(ModFaultReports.report(SLAY, "callback", null, modFailure()));
        assertTrue(ModFaultReports.takeNotice().isEmpty());
    }
}
