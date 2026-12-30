package com.openggf.game.soniccd.audio;

import com.openggf.audio.MovementClip;
import com.openggf.audio.presentation.DecodedPcm;
import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsLoader;

import java.util.Map;
import java.util.Objects;

/**
 * SMPS loader over the Sonic CD FM sound-effect bank.
 *
 * <p>The bank is the byte range MDINIT copies into Z80 RAM at boot (Mega Drive Init/Main.asm
 * {@code Start}:46-59, {@code FMSFXDriver}:133-143), held by {@link CdFmSoundAssets}. The driver
 * has a song index but no songs ({@code SongIndex}, FM/Data.asm:11) and no DAC: all music is CD
 * audio or PCM on the sub CPU. The empty DAC table exists only because the shared catalogue
 * path admits SMPS programs with a sample table.
 */
public final class CdFmSmpsLoader implements SmpsLoader, MovementClip.SampledEffects {
    /** {@code FM_START} and the last index entry {@code FM_DF} (FM/_Sound IDs.inc:9-89). */
    public static final int FIRST_SFX = 0x90;
    public static final int LAST_SFX = 0xDF;

    private static final DacData NO_DAC = new DacData(Map.of(), Map.of());

    private final CdFmSoundAssets assets;
    private final byte[] bank;
    private final Map<Integer, DecodedPcm> samples;

    public CdFmSmpsLoader(CdFmSoundAssets assets) {
        this(assets, Map.of());
    }

    public static CdFmSmpsLoader forDonation(CdFmSoundAssets assets, SonicCdAudioProfile profile) {
        // FM_9C holds FM1 indefinitely. FM_91 needs two voices for the release.
        // Render both from the original bank once, before entering the level.
        // FM_AB is a key-off on that same slot, never a host sound request.
        var source = new CdFmSmpsLoader(assets);
        int rate = 48_000;
        String slot = profile.presentationGameId() + ":charge";
        short[] held = MovementClip.renderDonated(profile, source, 0x9C, rate, true);
        short[] release = MovementClip.renderDonated(profile, source, 0x91, rate, false);
        return new CdFmSmpsLoader(assets, Map.of(
                0x9C, new DecodedPcm(slot, 2, rate, held, slot, sustainStart(held, rate)),
                0x91, new DecodedPcm(slot + ":release", 2, rate, release, slot, 0),
                0xAB, new DecodedPcm(slot + ":stop", 2, rate, new short[0], slot, 0)));
    }

    // SonicCD_9C_Jump1 ties a steady note after the initial pitch sweep.
    // At one second the sweep has finished. Search the next 1024 frames for
    // the closest match to the final 128 stereo frames to avoid a click.
    private static int sustainStart(short[] stereo, int rate) {
        int end = stereo.length / 2;
        if (end <= rate + 1024) throw new IllegalArgumentException("Missing sustained charge");
        int best = rate;
        long minimum = Long.MAX_VALUE;
        for (int start = rate; start < rate + 1024; start++) {
            long error = 0;
            for (int i = 1; i <= 256; i++) {
                int delta = stereo[start * 2 - i] - stereo[end * 2 - i];
                error += (long) delta * delta;
            }
            if (error < minimum) {
                minimum = error;
                best = start;
            }
        }
        return best;
    }

    @Override
    public DecodedPcm sampleFor(int id) {
        return samples.get(id);
    }

    private CdFmSmpsLoader(CdFmSoundAssets assets, Map<Integer, DecodedPcm> samples) {
        this.samples = samples;
        this.assets = Objects.requireNonNull(assets, "assets");
        this.bank = assets.bank().copy();
    }

    @Override
    public AbstractSmpsData loadMusic(int musicId) {
        return null;
    }

    /**
     * {@code PlaySFX} reads {@code SFXIndex[id - FM_START]} (FM/_Driver.asm:803-810). IDs outside
     * the index have no program; the driver's own range check is {@code PlaySoundID}
     * (FM/_Driver.asm:774-783).
     */
    @Override
    public AbstractSmpsData loadSfx(int sfxId) {
        if (sfxId < FIRST_SFX || sfxId > LAST_SFX) {
            return null;
        }
        return new CdFmSfxData(bank, sfxId, assets.sfxHeaderAddress(sfxId), !samples.isEmpty());
    }

    @Override
    public AbstractSmpsData loadSfx(String sfxName) {
        return null;
    }

    @Override
    public DacData loadDacData() {
        return NO_DAC;
    }
}
