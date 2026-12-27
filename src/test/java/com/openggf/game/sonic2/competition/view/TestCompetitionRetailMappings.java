package com.openggf.game.sonic2.competition.view;

import com.openggf.data.RetailRomRevision;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.sonic2.objects.CollapsingPlatformObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TestCompetitionRetailMappings {
    @Test
    void mysticCaveTranslatesTheFrameTableOnceBeforeReadingFragments() throws Exception {
        var path = Path.of(System.getProperty("sonic2.rev00.rom.path", "s2-r0.gen"));
        assumeTrue(Files.isRegularFile(path), "Missing Sonic 2 REV00");
        try (var rom = new Rom()) {
            assertTrue(rom.open(path.toString()));
            assertEquals(RetailRomRevision.S2_REV00, RetailRomRevision.detect(rom));
            var services = new TestObjectServices().withRomReader(RomByteReader.fromRom(rom))
                    .withIsolatedObjectManager();
            var objects = services.objectManager();
            var platform = ObjectConstructionContext.construct(services, () ->
                    new CollapsingPlatformObjectInstance(new ObjectSpawn(100, 80, 0x1F, 0, 0, false, 0), "platform"));
            objects.addDynamicObjectAtSlot(platform, 40);
            var intact = Sonic2CompetitionObjectDisplay.admissions(objects, null).getFirst();
            var collapse = CollapsingPlatformObjectInstance.class.getDeclaredMethod("collapse");
            collapse.setAccessible(true);
            collapse.invoke(platform);
            var broken = Sonic2CompetitionObjectDisplay.admissions(objects, null).stream()
                    .filter(admission -> admission.slot() == 40).findFirst().orElseThrow();
            // Obj1F_CreateFragments (s2.asm:23868-23912) skips the frame's piece count.
            assertAll(() -> assertEquals(0x11132, intact.occupant().mapping().address()),
                    () -> assertEquals(0x1115A, broken.occupant().mapping().address()));
        }
    }
}
