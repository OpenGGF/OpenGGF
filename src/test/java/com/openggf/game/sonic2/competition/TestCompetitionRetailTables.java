package com.openggf.game.sonic2.competition;

import com.openggf.data.RetailRomRevision;
import com.openggf.data.Rom;
import com.openggf.game.sonic2.competition.specialstage.CompetitiveHalfpipeRomData;
import com.openggf.game.sonic2.competition.specialstage.CompetitiveHalfpipeTrack;
import com.openggf.game.sonic2.competition.view.Sonic2CompetitionArtResidency;
import com.openggf.game.sonic2.resources.Sonic2PlcService;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestCompetitionRetailTables {
    @Test
    void bothRetailRevisionsProduceTheSameScrollAndSignpostPatterns() throws Exception {
        var original = Path.of(System.getProperty("sonic2.rev00.rom.path", "s2-r0.gen"));
        var revised = Path.of(System.getProperty("sonic2.rom.path", "s2.gen"));
        assumeTrue(Files.isRegularFile(original) && Files.isRegularFile(revised), "Need both Sonic 2 ROMs");
        try (var rev00 = new Rom(); var rev01 = new Rom()) {
            assertTrue(rev00.open(original.toString()));
            assertTrue(rev01.open(revised.toString()));
            assertEquals(RetailRomRevision.S2_REV00, RetailRomRevision.detect(rev00));
            assertEquals(RetailRomRevision.S2_REV01, RetailRomRevision.detect(rev01));
            assertAll(() -> {
                var first = new CompetitiveHalfpipeTrack(new CompetitiveHalfpipeRomData(rev00));
                var second = new CompetitiveHalfpipeTrack(new CompetitiveHalfpipeRomData(rev01));
                for (int i = 0; i < 1500; i++) {
                    first.tick();
                    second.tick();
                    assertEquals(second.vScroll(), first.vScroll(), "tick " + i);
                }
            }, () -> {
                var first = new Sonic2CompetitionArtResidency(rev00, new Sonic2PlcService(rev00));
                var second = new Sonic2CompetitionArtResidency(rev01, new Sonic2PlcService(rev01));
                for (int frame = 0; frame < 4; frame++) {
                    first.loadSignpostFrame(frame);
                    second.loadSignpostFrame(frame);
                    assertEquals(second.capture().pending(), first.capture().pending(), "frame " + frame);
                    first.serviceDmaQueueVBlank();
                    second.serviceDmaQueueVBlank();
                }
            });
        }
    }
}
