package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.SmpsDriverSnapshot;
import com.openggf.audio.rewind.SmpsSequencerSnapshot;
import com.openggf.audio.session.SmpsChipWrite;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2AudioRules;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Device-free S2 REV01 music, SFX and 1-up observation for the December 2026 release check.
 * Compiled by run.py outside the test tree. The only stimulus is a list of measured
 * (service, request, mailbox) triples. Reference writes and RAM stay with check.py.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestSongTailEffectsProbe {
    private final AudioManager audio = AudioManagerInternalAccess.createDeviceFreePresentation();
    private final List<SmpsChipWrite> writes = new ArrayList<>();

    @BeforeEach
    void install() throws IOException {
        var profile = new Sonic2AudioProfile();
        AudioManagerInternalAccess.installMatchedSource(audio, GameServices.rom().getRom(),
                profile, Sonic2AudioRules.RULES);
        audio.setSoundMap(profile.getSoundMap());
        audio.setChipWriteObserver(new ChipWriteObserver() {
            @Override public void onYm2612Write(int port, int reg, int value) {
                if (port != 0 || reg != 0x2A) writes.add(new SmpsChipWrite.Ym2612(port, reg, value));
            }

            @Override public void onPsgWrite(int value) {
                writes.add(new SmpsChipWrite.Psg(value));
            }
        });
    }

    @AfterEach
    void close() {
        audio.destroy();
    }

    @ParameterizedTest
    @ValueSource(strings = {"noeffects", "afterrestore", "all"})
    void capture(String mode) throws IOException {
        Path dir = Path.of(System.getProperty("song.dir"));
        var commands = new HashMap<Integer, int[]>();
        for (String line : Files.readAllLines(dir.resolve("commands.csv"))) {
            int[] input = Arrays.stream(line.split(",", -1)).mapToInt(Integer::parseInt).toArray();
            assertEquals(3, input.length);
            assertNull(commands.put(input[0], input));
        }
        try (var file = new PrintWriter(Files.newBufferedWriter(dir.resolve(mode + ".log")));
             var extra = new PrintWriter(Files.newBufferedWriter(dir.resolve(mode + ".events")))) {
            int submitted = 0;
            // The first dispatch starts a compressed load. Record every call until
            // production activates the song. Only then do active track observations start.
            for (int tick = 1; tick < 3484; tick++) {
                int[] cmd = commands.get(tick == 1 ? 0 : tick);
                if (cmd != null && (mode.equals("all") || cmd[1] == Sonic2Music.EMERALD_HILL.nativeId
                        || cmd[1] == Sonic2Music.EXTRA_LIFE.nativeId
                        || (mode.equals("afterrestore") && tick >= 3085))) {
                    switch (cmd[2]) {
                        case 0 -> assertTrue(audio.playSfx(cmd[1]));
                        case 1 -> AudioManagerInternalAccess.playSecondaryNativeRequest(audio, cmd[1]);
                        case 4 -> audio.playMusicMailboxNativeRequest(cmd[1]);
                        default -> fail("Unrepresented SFX slot");
                    }
                    extra.println("input " + cmd[0] + "," + cmd[1] + "," + cmd[2]);
                    submitted++;
                }
                step();
                if (tick == 1) {
                    int advances = 1;
                    while (music(audio.shadowSmpsDriverSnapshotForTesting()) == null) {
                        assertTrue(advances < 60, "music never activated");
                        extra.print("opening " + advances++);
                        writeGroup(extra);
                        step();
                    }
                }
                var snap = audio.shadowSmpsDriverSnapshotForTesting();
                var song = music(snap);
                assertNotNull(song);
                file.print(tick + " " + snap.sequencers().getFirst().source().id() + " "
                        + song.tempoAccumulator() + " " + song.fade().steps() + " " + song.fade().delayCounter()
                        + " " + song.fade().active() + " " + song.tracks().getFirst().dacMuted());
                for (var tr : song.tracks()) {
                    file.print(" " + tr.pos() + "," + tr.duration() + "," + tr.volumeOffset() + "," + tr.envPos()
                            + "," + tr.envValue() + "," + (tr.envHold() ? 1 : 0) + "," + (tr.envAtRest() ? 1 : 0)
                            + "," + (tr.resting() ? 1 : 0) + "," + tr.fill() + "," + tr.fillCounter()
                            + "," + (tr.tieNext() ? 1 : 0));
                }
                writeGroup(file);
            }
            if (mode.equals("all")) assertEquals(commands.size(), submitted);
            assertFalse(extra.checkError() || file.checkError(), "incomplete observation");
        }
    }

    private void writeGroup(PrintWriter file) {
        file.print("|");
        for (var w : writes) {
            switch (w) {
                case SmpsChipWrite.Ym2612 ym ->
                        file.printf(Locale.ROOT, " %d:%02x:%02x", ym.port(), ym.register(), ym.value());
                case SmpsChipWrite.Psg psg -> file.printf(Locale.ROOT, " p%02x", psg.value());
            }
        }
        file.println();
    }

    private static SmpsSequencerSnapshot music(SmpsDriverSnapshot driver) {
        return driver.sequencers().stream().filter(entry -> !entry.sfx())
                .map(SmpsDriverSnapshot.SequencerEntry::snapshot).findFirst().orElse(null);
    }

    private void step() {
        writes.clear();
        audio.presentFrame(PresentationMode.FORWARD);
    }
}
