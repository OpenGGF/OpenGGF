package com.openggf.game.soniccd.media;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.internal.HostedGameMedia.MediaKind;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.i18n.UiMessages;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Disc findings are complete catalog sentences with the file name and read error kept exact. */
@org.junit.jupiter.api.parallel.Isolated
class TestCdDiscLocatorMessages {
    @TempDir Path dir;

    @Test void relativeDiscPathAndScanUseTheActiveConfigDirectory() throws Exception {
        Path cue = SyntheticProgramDisc.write(dir.resolve("games/usa"), CdReleaseVariant.USA);
        var config = SonicConfigurationService.createStandalone(dir);
        config.setConfigValue(SonicConfiguration.ROMS_DIRECTORY, "games");
        config.setConfigValue(SonicConfiguration.SONIC_CD_DISC, dir.relativize(cue).toString());

        String root = System.clearProperty(CdHostedMedia.MEDIA_ROOT_PROPERTY);
        String disc = System.clearProperty(CdHostedMedia.DISC_PATH_PROPERTY);
        try {
            assertEquals(cue, CdDiscLocator.locate(config).disc().orElseThrow());
            config.setConfigValue(SonicConfiguration.SONIC_CD_DISC, "");
            assertEquals(cue, CdDiscLocator.locate(config).disc().orElseThrow());
        } finally {
            if (root != null) System.setProperty(CdHostedMedia.MEDIA_ROOT_PROPERTY, root);
            if (disc != null) System.setProperty(CdHostedMedia.DISC_PATH_PROPERTY, disc);
        }
    }

    @BeforeEach @AfterEach void english() { UiMessages.selectLanguage("en"); }

    @Test
    void anotherReleaseIsNamedAndTheSupportedReleaseFollows() throws Exception {
        Path europe = SyntheticProgramDisc.write(dir.resolve("eu"), CdReleaseVariant.EUROPE);
        var inspection = CdDiscLocator.inspect(europe);
        assertEquals(MediaKind.OTHER_RELEASE, inspection.kind());
        assertEquals(europe.getFileName() + " is the Europe release. OpenGGF plays the USA release of Sonic CD.",
                inspection.detail());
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
}
