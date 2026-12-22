package com.openggf.game.soniccd.media;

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
class TestCdDiscLocatorMessages {
    @TempDir Path dir;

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
