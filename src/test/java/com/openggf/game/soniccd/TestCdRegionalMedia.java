package com.openggf.game.soniccd;

import com.openggf.game.soniccd.audio.CdFmSoundAssets;
import com.openggf.game.soniccd.audio.CdSubCpuAudio;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;
import com.openggf.game.soniccd.backupram.CdBackupRamAssets;
import com.openggf.game.soniccd.backupram.CdSaveRecord;
import com.openggf.game.soniccd.ending.CdEndings;
import com.openggf.game.soniccd.fmv.CdFmvAssets;
import com.openggf.game.soniccd.fmv.CdFmvScreen;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.media.CdHostedMedia;
import com.openggf.game.soniccd.media.CdR3PcmSource;
import com.openggf.game.soniccd.media.CdR4PcmSource;
import com.openggf.game.soniccd.media.CdSystemProgramSource;
import com.openggf.game.soniccd.media.CdTimeWarpPrograms;
import com.openggf.game.soniccd.objects.art.CdObjectArtProvider;
import com.openggf.game.soniccd.program.CdProgramData;
import com.openggf.game.soniccd.program.CdSceneCoordinator;
import com.openggf.game.soniccd.program.CdStageSelection;
import com.openggf.game.soniccd.scene.CdWarpAssets;
import com.openggf.game.soniccd.timeattack.CdTimeAttackProgram;
import com.openggf.game.soniccd.timeattack.CdTimeAttackScreen;
import com.openggf.game.soniccd.title.CdTitleAssets;
import com.openggf.game.soniccd.title.CdTitleProgram;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Real media only. A stage filename or the header alone cannot verify catalogue offsets. */
class TestCdRegionalMedia {
    private static final List<CdReleaseVariant> REGIONS = List.of(CdReleaseVariant.JAPAN, CdReleaseVariant.EUROPE);

    private static CdDiscDataSource open(CdReleaseVariant variant) throws IOException {
        return (CdDiscDataSource) new CdHostedMedia().openMedia(CdTestMedia.disc(variant));
    }

    @Test
    void regionalStagesAndDemosUseTheOpenedProgramEvenWithAnotherDiscOpen() throws Exception {
        CdTestMedia.mediaRoot();
        try (var usa = open(CdReleaseVariant.USA)) {
            CdHostedMedia.requireUsa(usa);
            var reference = new CdStageLoader(usa);
            var first = reference.readStage(CdStagePayload.R11A);
            for (var payload : List.of(CdStagePayload.R12B, CdStagePayload.R51A, CdStagePayload.R62A,
                    CdStagePayload.R82A)) {
                checkPlacements(reference.load(payload, SonicCdZoneRegistry.zoneIndex(payload), false), false);
            }
            byte[] initial = CdBackupRamAssets.initialRecord(usa);
            for (var region : REGIONS) {
                try (var disc = open(region)) {
                    assertEquals(region, disc.variant());
                    assertEquals(region, CdSystemProgramSource.fromPrograms(disc.assets()).source().variant());
                    assertEquals(region, CdR3PcmSource.fromPrograms(disc.assets()).source().variant());
                    assertEquals(region, CdR4PcmSource.fromPrograms(disc.assets()).source().variant());
                    assertEquals(region, CdWarpAssets.fromPrograms(CdTimeWarpPrograms.fromPrograms(disc.assets()))
                            .source().variant());
                    assertArrayEquals(initial, CdSaveRecord.decode(CdBackupRamAssets.initialRecord(disc)).encode());
                    checkTimeAttackAndAudio(disc, region);
                    var data = new CdProgramData(disc);
                    assertEquals(70, CdStageSelection.read(data).stream().flatMap(row -> row.stage().stream()).distinct().count());
                    var loader = new CdStageLoader(disc);
                    assertThrows(IOException.class, () -> loader.load(CdStagePayload.R11A, first, 0, false));
                    for (var payload : CdStagePayload.values()) {
                        var image = loader.readStage(payload);
                        int zone = SonicCdZoneRegistry.zoneIndex(payload);
                        var level = loader.load(payload, image, zone, false);
                        assertEquals(region, level.variant());
                        assertEquals(disc.identity(), level.nativeProjectSource().mediaIdentity());
                        assertFalse(level.getObjects().isEmpty(), payload.name());
                        checkPlacements(level, true);
                        assertNotNull(CdPlayerArt.load(image, image.entry()));
                        var objects = new CdObjectArtProvider(() -> level, () -> image);
                        objects.loadArtForZone(zone);
                        assertSame(image, objects.image());
                    }
                    for (var demo : CdStageDemo.values()) {
                        var image = loader.readDemo(demo);
                        assertNotNull(CdPlayerArt.load(image, image.entry()));
                        assertTrue(demo.entryInputReads(image) < CdStageDemo.INPUT_WORDS);
                        assertEquals(0x1000, image.slice(image.entry().demoInput(), CdStageDemo.INPUT_WORDS * 2).length);
                    }
                    assertEquals(CdReleaseVariant.USA, reference.load(CdStagePayload.R11A, first, 0, false).variant());
                }
            }
        }
    }

    // Check actual time-zone-filtered spawns. A valid but wrong object table can still load a level.
    private static void checkPlacements(CdLevel level, boolean japanOrEurope) {
        var spawns = level.getObjects();
        switch (level.payload()) {
            // The PPZ2 time mask includes Past outside the USA (r1/stage_object_maps_2.asm:115-119).
            case R12B -> assertEquals(japanOrEurope, spawns.stream()
                    .anyMatch(o -> o.objectId() == 0x3D && o.x() == 3904 && o.y() == 888));
            // QQZ1 uses a separate layout in the USA (R5 Legacy Shared.asm:163-169).
            case R51A -> assertEquals(japanOrEurope, spawns.stream()
                    .anyMatch(o -> o.objectId() == CdLevel.RING_OBJECT_ID && o.x() == 1424 && o.y() == 176
                            && o.subtype() == 0x43));
            // WWZ2 places two copies on the same row in Japan and Europe (r6/stage_object_maps_2.asm:213-218).
            case R62A -> assertEquals(japanOrEurope ? List.of(896, 896) : List.of(896, 1152), spawns.stream()
                    .filter(o -> o.objectId() == 0x21 && o.x() == 7936).map(o -> o.y()).toList());
            // All three retail stages take the ordinary StageObjectMaps branch (R8 Shared.asm:154-165).
            case R82A -> assertTrue(spawns.stream().anyMatch(o -> o.objectId() == 0x0A
                    && o.x() == 7695 && o.y() == 784 && o.subtype() == 0x0A));
            default -> { }
        }
    }

    private static void checkTimeAttackAndAudio(CdDiscDataSource disc, CdReleaseVariant region) throws IOException {
        var player = new SonicCdAudioProfile(() -> disc);
        assertEquals(region, CdFmSoundAssets.fromPrograms(disc.assets()).source().variant());
        assertEquals(region == CdReleaseVariant.EUROPE ? 53_203_424 : 53_693_175,
                player.getSequencerConfig().getServiceClockNumerator());
        if (region.pal()) {
            assertEquals(48_000.0 * 53_693_175 / 53_203_424,
                    player.smpsPhysicalPolicy().synthesisRate(48_000, 50, true).hz());
        } else {
            assertEquals(48_000.0 * 53_693_175 / (60 * 896_040),
                    player.smpsPhysicalPolicy().synthesisRate(48_000, 60, false).hz());
        }
        var menu = new CdTimeAttackScreen(new CdSceneCoordinator(() -> disc));
        try {
            menu.initialize();
            var program = menu.program();
            for (int n = 0; n < 120; n++) program.frame(0);
            assertTrue(program.screen().display(), "Time Attack must finish loading its regional graphics");
            assertEquals(List.of(CdTimeAttackProgram.AudioRequest.TIME_ATTACK_MUSIC), program.drainAudio());
        } finally {
            menu.reset();
        }
        var sound = player.subCpuAudio();
        sound.bindOutputRate(44_100);
        assertTrue(sound.submit(CdSubCpuAudio.commandId("SCMD_TMATKMUS")));
        assertEquals(27, sound.state().cdda().track());
        short[] output = new short[2 * 735];
        for (int n = 0; n < 60; n++) {
            sound.render(output, output.length / 2);
            for (var sample : output) if (sample != 0) return;
        }
        fail("No audio from the selected disc's Time Attack track");
    }

    @Test
    void regionalTitleOpeningAndBothEndingsRunThroughTheirOwnData() throws Exception {
        for (var region : REGIONS) {
            try (var disc = open(region)) {
                var data = new CdProgramData(disc);
                var title = new CdTitleProgram(new CdTitleAssets(data), 0);
                for (int n = 0; n < 1200 && !title.acceptsMenuInput(); n++) title.frame(0, 0);
                assertTrue(title.acceptsMenuInput());
                assertTrue(title.timer() > 0 && title.timer() <= 480);
                var video = new CdFmvAssets(data);
                var opening = CdFmvScreen.opening(video, disc.assets(), CdSubCpuAudio.ProgramPcm.detached());
                for (int n = 0; n < 7000 && !opening.done(); n++) opening.frame(0);
                assertTrue(opening.done());
                assertEquals(90, opening.streamer().banksTaken());
                for (boolean good : new boolean[] {false, true}) {
                    var ending = CdEndings.program(video, disc.assets(), good, CdSubCpuAudio.ProgramPcm.detached());
                    boolean credits = false;
                    for (int n = 0; n < 16000 && !ending.inImage(); n++) {
                        ending.frame(0);
                        credits |= ending.creditsActive();
                    }
                    assertTrue(credits);
                    assertTrue(ending.inImage());
                    assertEquals(good ? 222 : 220, ending.streamer().banksTaken());
                    for (int n = 0; n < 800; n++) ending.frame(0);
                    assertFalse(ending.done(), "the final screen waits for Start outside the USA release");
                    for (int n = 0; n < 90 && !ending.done(); n++) ending.frame(0x80);
                    assertTrue(ending.done());
                }
            }
        }
    }
}
