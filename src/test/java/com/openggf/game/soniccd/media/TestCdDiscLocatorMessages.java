package com.openggf.game.soniccd.media;

import com.openggf.data.cd.ChdDiscImage;
import com.openggf.data.cd.SyntheticChd;
import com.openggf.data.cd.chd.ChdFormatException;
import com.openggf.game.internal.HostedGameMedia.MediaKind;
import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdReleaseVariant;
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
