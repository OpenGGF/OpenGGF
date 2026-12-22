package sitarhero.audio;

import com.openggf.mods.scene.SceneAudio;

/**
 * The crowd's cheers: one declared clip per star rank, played over the song with
 * {@code playSfx(String)}. The host mixes them into the live song player, freezes them with
 * pause and ends them when the song stops, so a retry or quit leaves nothing ringing.
 */
public final class CrowdAudio {
    /**
     * The clip each rank plays, one to five stars, in order. Re-order this line to re-order the crowd: the
     * manifest declares every clip at every rank's level ({@code crowd-r<rank>-<clip>}), so the
     * level stays with the rank.
     */
    static final String CLIPS_BY_RANK = "dpcm-s1-kick dpcm-s2-clap generated-arcade native-victory generated-grandstand";
    /** Two cheers never start closer than this; each clip runs three seconds. */
    static final int SPACING_SECONDS = 3;

    private final SceneAudio audio;
    private final int sampleRate;
    private final boolean enabled;
    private long lastCheer = Long.MIN_VALUE;

    /** {@code enabled} is the player's Crowd setting; off, the stars still show but nothing plays. */
    public CrowdAudio(SceneAudio audio, int sampleRate, boolean enabled) {
        if (sampleRate <= 0) throw new IllegalArgumentException("sampleRate");
        this.audio = audio; this.sampleRate = sampleRate; this.enabled = enabled;
    }

    /** The declared clip id for a rank from 1 to 5. */
    public static String clip(int rank) {
        String[] clips = CLIPS_BY_RANK.split(" ");
        if (rank < 1 || rank > clips.length) throw new IllegalArgumentException("rank");
        return "crowd-r" + rank + "-" + clips[rank - 1];
    }

    /**
     * Cheers for {@code rank} at song sample {@code at}, unless the crowd is off or silent (rank 0
     * or less), or another cheer started within {@link #SPACING_SECONDS}. Returns whether one played.
     */
    public boolean cheer(int rank, long at) {
        if (!enabled || audio == null || rank < 1) return false;
        if (lastCheer != Long.MIN_VALUE && at - lastCheer < (long) sampleRate * SPACING_SECONDS) return false;
        if (!audio.playSfx(clip(Math.min(rank, 5)))) return false;
        lastCheer = at;
        return true;
    }

    /** Star Power switching on cheers for the current rank, or three stars before the first rating. */
    public boolean starPower(int currentRank, long at) {
        return cheer(currentRank < 0 ? STAR_POWER_FIRST_RANK : currentRank, at);
    }

    /** The rank Star Power cheers at before the crowd's first rating. */
    public static final int STAR_POWER_FIRST_RANK = 3;

    public boolean enabled() { return enabled; }

}
