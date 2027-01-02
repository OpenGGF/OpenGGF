package com.openggf.game.soniccd.media;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.cd.ChdDiscImage;
import com.openggf.data.cd.SyntheticChd;
import com.openggf.data.cd.chd.ChdFormatException;
import com.openggf.game.internal.HostedGameMedia.MediaKind;
import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Disc findings are complete catalog sentences with the file name and read error kept exact. */
class TestCdDiscLocatorMessages {
    @TempDir Path dir;

    @BeforeEach @AfterEach void english() { UiMessages.selectLanguage("en"); }

    @Test
    void everyRegionalHeaderIsDiscoverableButNoHeaderAloneAuthorisesPlay() throws Exception {
        for (var variant : CdReleaseVariant.values()) {
            Path cue = SyntheticProgramDisc.write(dir.resolve(variant.name()), variant);
            assertEquals(MediaKind.READY, CdDiscLocator.inspect(cue).kind(), variant.name());
            try (var ignored = CdTestMedia.withoutDiscProperties()) {
                var config = SonicConfigurationService.createStandalone(dir);
                config.setSessionOverride(SonicConfiguration.SONIC_CD_DISC, cue.toString());
                var media = new CdHostedMedia();
                assertTrue(media.probe(config).available());
                var failure = assertThrows(IOException.class, () -> media.openConfiguredMedia(config));
                assertTrue(failure.getMessage().contains(cue.getFileName().toString()), failure::getMessage);
                assertTrue(failure.getMessage().contains("35 tracks"), failure::getMessage);
            }
        }
    }

    @Test
    void folderSearchKeepsAnExistingUsaChoiceAndAnExplicitPathAlwaysWins() throws Exception {
        try (var ignored = CdTestMedia.withoutDiscProperties()) {
            var config = SonicConfigurationService.createStandalone(dir);
            config.setSessionOverride(SonicConfiguration.ROMS_DIRECTORY, dir.toString());
            Path japan = SyntheticProgramDisc.write(dir.resolve("a"), CdReleaseVariant.JAPAN);
            assertEquals(japan, CdDiscLocator.locate(config).disc().orElseThrow());
            Path usa = SyntheticProgramDisc.write(dir.resolve("z"), CdReleaseVariant.USA);
            assertEquals(usa, CdDiscLocator.locate(config).disc().orElseThrow());
            Path europe = SyntheticProgramDisc.write(dir.resolve("e"), CdReleaseVariant.EUROPE);
            Path duplicate = SyntheticProgramDisc.write(dir.resolve("other"), CdReleaseVariant.JAPAN);
            assertEquals(java.util.List.of(usa, japan, europe, duplicate),
                    CdDiscLocator.locate(config).images().stream().map(CdDiscLocator.Image::path).toList());
            config.setSessionOverride(SonicConfiguration.SONIC_CD_DISC, japan.toString());
            assertEquals(japan, CdDiscLocator.locate(config).disc().orElseThrow());
            assertEquals(java.util.List.of("GAME", "EUROPE", "JAPAN", "USA"),
                    new CdHostedMedia().soundtrackChoices(config::getString));
            Files.delete(japan.resolveSibling("audio12.bin"));
            assertFalse(CdDiscLocator.locate(config).found());
        }
    }

    @Test
    void anUnreadableImageKeepsItsExactReadError() throws Exception {
        Path cue = SyntheticProgramDisc.write(dir.resolve("broken"), CdReleaseVariant.USA);
        Files.delete(cue.resolveSibling("audio12.bin"));
        var probe = CdDiscLocator.probe(cue);
        var unreadable = assertInstanceOf(CdDiscLocator.Problem.Unreadable.class, probe.problem());
        var inspection = CdDiscLocator.inspect(cue);
        assertEquals(MediaKind.UNREADABLE, inspection.kind());
        assertEquals(cue.getFileName() + ": the disc image could not be read (" + unreadable.reason() + ").",
                inspection.detail());
    }

    @Test
    void aReservedFlacMethodNamesTheSelectedImageAndHunkAndNeverPassesTheCheck() throws Exception {
        Path fixture = Path.of("src/test/resources/cd/chd/mixed-cdfl.chd");
        try (var clean = ChdDiscImage.open(fixture)) {
            assertTrue(clean.verifyDataSha1());
        }
        byte[] bytes = Files.readAllBytes(fixture);
        int firstHunk = SyntheticChd.firstHunkOffset(bytes);
        // This generated fixture starts with an 8-byte FLAC header and a fixed order-0 subframe.
        assertEquals(0x10, bytes[firstHunk + 8]);
        bytes[firstHunk + 9] |= (byte) 0x80; // Residual method 00 -> reserved 10.
        Path image = Files.write(dir.resolve("bad.chd"), bytes);
        Path record = dir.resolve("check.json");
        String reason = "CHD hunk 0 (cdfl): FLAC reserved residual coding method";
        String message = "bad.chd: the disc image could not be read (" + reason + ").";
        assertEquals(message, CdDiscLocator.inspect(image).detail());
        for (var check : java.util.List.of(Optional.<Path>empty(), Optional.of(record))) {
            IOException failure = assertThrows(IOException.class,
                    () -> CdHostedMedia.openForPlayer(image, check, MediaCheckProgress.NONE));
            assertEquals(message, failure.getMessage());
            assertInstanceOf(ChdFormatException.class, failure.getCause());
            assertEquals("FLAC reserved residual coding method", failure.getCause().getCause().getMessage());
            assertFalse(Files.exists(record));
        }
    }
}
