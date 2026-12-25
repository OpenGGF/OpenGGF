package com.openggf.game.sonic1.audio;

import com.openggf.audio.driver.SmpsChannelOwnershipProjection;
import com.openggf.audio.driver.SmpsChannelOwnershipProjection.Bus;
import com.openggf.audio.driver.SmpsChannelOwnershipProjection.PhysicalChannel;
import com.openggf.audio.driver.SmpsChannelOwnershipProjection.RoleOwnership;
import com.openggf.audio.session.SmpsChipWrite;
import com.openggf.audio.session.SmpsMusicActivation;
import com.openggf.audio.session.SmpsPhysicalPolicy;
import com.openggf.audio.session.SmpsSegaPcmTransport;
import com.openggf.audio.session.SmpsWriteProgram;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/** S1 host policy for shipped music-load and compatibility stop programs. */
public final class Sonic1SmpsCompatibilityPolicy
        implements SmpsPhysicalPolicy {
    public static final Sonic1SmpsCompatibilityPolicy INSTANCE =
            new Sonic1SmpsCompatibilityPolicy();

    private static final Identity IDENTITY =
            new Identity("sonic1-compatibility-v4");
    private static final SmpsWriteProgram ACTIVATE_MUSIC =
            initMusicPlaybackSilenceProgram();
    // FMDACInitBytes and PSGInitBytes (s1.sounddriver.asm:964-970).
    private static final int[] FM_DAC_INIT_BYTES = {6, 0, 1, 2, 4, 5, 6};
    private static final int[] PSG_INIT_BYTES = {0x80, 0xA0, 0xC0};

    // zWaitDACLoop enables the DAC for each accepted sample (sound/z80.asm).
    // zPlayPCMLoop returns to the wait loop with the DAC still enabled.
    private static final SmpsWriteProgram DAC_SAMPLE_START = new SmpsWriteProgram(
            List.of(new SmpsChipWrite.Ym2612(0, 0x2B, 0x80)));

    @Override
    public SmpsWriteProgram enableDacFromIdleLoop() {
        return DAC_SAMPLE_START;
    }

    private static final SmpsWriteProgram STOP_ALL = stopAllProgram();

    private static SmpsWriteProgram stopAllProgram() {
        // s1.sounddriver.asm:StopAllSound, shipped FixBugs=0. The fixed branch
        // changes RAM clearing only; both branches enable DAC and reset FM mode.
        List<SmpsChipWrite> writes = new ArrayList<>();
        writes.add(new SmpsChipWrite.Ym2612(0, 0x2B, 0x80));
        writes.add(new SmpsChipWrite.Ym2612(0, 0x27, 0));
        writes.addAll(ACTIVATE_MUSIC.writes());
        return new SmpsWriteProgram(writes);
    }

    private Sonic1SmpsCompatibilityPolicy() {
    }

    @Override
    public Optional<SmpsSegaPcmTransport> segaPcmTransport() {
        // S1 StopAllSound enables the DAC before the boot chant. Include that
        // prerequisite here while the host retains its compatibility boot.
        // zPlay_SegaPCM itself leaves the DAC enabled on returning to idle.
        // Verified REV01 Z80 bytes at 00C8: 06 0B (delay counter 11);
        // sound/z80.asm:zPlaySEGAPCMLoop costs 90 + 13*10 = 220 cycles.
        return Optional.of(SEGA_PCM);
    }

    private static final SmpsSegaPcmTransport SEGA_PCM = new SmpsSegaPcmTransport(
            DAC_SAMPLE_START,
            0, 0x2A,
            SmpsWriteProgram.EMPTY,
            16_000, 90);

    @Override
    public Identity identity() {
        return IDENTITY;
    }

    @Override
    public SmpsWriteProgram boot() {
        return STOP_ALL;
    }

    @Override
    public SmpsWriteProgram stopAll() {
        return STOP_ALL;
    }

    @Override
    public SmpsWriteProgram activateMusic(SmpsMusicActivation activation) {
        Objects.requireNonNull(activation, "activation");
        List<SmpsChipWrite> writes = new ArrayList<>(ACTIVATE_MUSIC.writes());
        // Sound_PlayBGM's .silencefm6 follows InitMusicPlayback. Seven FM/DAC
        // slots select FM6 instead; ordinary songs need FM6 stereo for DAC.
        if (activation.fmDacTrackCount() == 7) {
            writes.add(new SmpsChipWrite.Ym2612(0, 0x2B, 0));
        } else {
            writes.add(new SmpsChipWrite.Ym2612(0, 0x28, 6));
            for (int register : new int[] {0x42, 0x4A, 0x46, 0x4E}) {
                writes.add(new SmpsChipWrite.Ym2612(1, register, 0x7F));
            }
            writes.add(new SmpsChipWrite.Ym2612(1, 0xB6, 0xC0));
        }
        return new SmpsWriteProgram(writes);
    }

    @Override
    public SmpsWriteProgram finishMusicLoad(SmpsMusicActivation activation,
            Supplier<SmpsChannelOwnershipProjection> ownership) {
        // Sound_PlayBGM.sfxstoploop through .psgnoteoffloop (s1.sounddriver.asm:908-957)
        // marks live normal and special owners, then walks every FM and PSG slot.
        // InitMusicPlayback (s1.sounddriver.asm:1498-1542) leaves VoiceControl at
        // zero in undefined slots with FixBugs=0. The fixed branch seeds all slots.
        SmpsChannelOwnershipProjection admitted = ownership.get();
        List<SmpsChipWrite> writes = new ArrayList<>(9);
        for (int slot = 0; slot < FM_DAC_INIT_BYTES.length - 1; slot++) {
            if (!sfxOwns(admitted, Bus.FM, slot)) {
                // FMNoteOff (s1.sounddriver.asm:1684-1697) sends the slot byte.
                int headerIndex = slot + 1; // The header starts with the DAC slot.
                int voiceControl = headerIndex < activation.fmDacTrackCount()
                        ? FM_DAC_INIT_BYTES[headerIndex] : 0;
                writes.add(new SmpsChipWrite.Ym2612(0, 0x28, voiceControl));
            }
        }
        for (int slot = 0; slot < PSG_INIT_BYTES.length; slot++) {
            if (!sfxOwns(admitted, Bus.PSG, slot)) {
                int voiceControl = slot < activation.psgTrackCount()
                        ? PSG_INIT_BYTES[slot] : 0;
                // PSGNoteOff (s1.sounddriver.asm:1997-2016), FixBugs=0.
                // The fixed branch also mutes noise when PSG3 is keyed off.
                writes.add(new SmpsChipWrite.Psg(voiceControl | 0x1F));
            }
        }
        return new SmpsWriteProgram(writes);
    }

    private static boolean sfxOwns(SmpsChannelOwnershipProjection admitted, Bus bus, int slot) {
        return admitted.role(new PhysicalChannel(bus, slot))
                .map(RoleOwnership::sfxOccupied).orElse(false);
    }

    private static SmpsWriteProgram initMusicPlaybackSilenceProgram() {
        // Sound_PlayBGM calls InitMusicPlayback. With the shipped FixBugs=0,
        // that routine calls FMSilenceAll and PSGSilenceAll even when SFX own
        // channels. Logical SFX ownership remains in the session, matching the
        // ROM's separate track RAM while preventing the previous song hanging.
        List<SmpsChipWrite> writes = new ArrayList<>(34);
        for (int channel : new int[] {2, 6, 1, 5, 0, 4}) {
            writes.add(new SmpsChipWrite.Ym2612(0, 0x28, channel));
        }
        for (int channel = 0; channel < 3; channel++) {
            for (int operator = 0; operator < 4; operator++) {
                int register = 0x40 + channel + operator * 4;
                writes.add(new SmpsChipWrite.Ym2612(
                        0, register, 0x7F));
                writes.add(new SmpsChipWrite.Ym2612(
                        1, register, 0x7F));
            }
        }
        writes.add(new SmpsChipWrite.Psg(0x9F));
        writes.add(new SmpsChipWrite.Psg(0xBF));
        writes.add(new SmpsChipWrite.Psg(0xDF));
        writes.add(new SmpsChipWrite.Psg(0xFF));
        return new SmpsWriteProgram(writes);
    }
}
