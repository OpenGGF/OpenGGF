package com.openggf.audio;

import com.openggf.data.Rom;

import java.util.Objects;

/** Engine-only native request ingress without extending the creator audio API. */
public final class AudioManagerInternalAccess {
    private AudioManagerInternalAccess() { }

    public static void playStockSfx(AudioManager manager, GameSound cue, int nativeId) {
        manager.playStockSfx(Objects.requireNonNull(cue, "cue"), nativeId);
    }

    /** The authored sound, if any, for one sprite event in the current act. */
    public static StreamedMusicPort.SfxRef creationSound(AudioManager manager, String id, CreationSoundPort.Moment moment) {
        return manager == null ? null : manager.creationSound(id, moment);
    }

    /** Whether a scene may admit a creator clip now (not during rewind replay or a held restore). */
    public static boolean admitsSceneSfx(AudioManager manager) {
        return Objects.requireNonNull(manager, "manager").admitsSceneSfx();
    }

    /** The decoded PCM of a declared creator clip, for a scene player that mixes it itself. */
    public static java.util.Optional<StreamedMusicPort.SfxPcm> namespacedSfxPcm(
            AudioManager manager, StreamedMusicPort.SfxRef sfx) {
        return Objects.requireNonNull(manager, "manager").namespacedSfxPcm(sfx);
    }

    /** The player's SFX volume as a gain, for clips mixed after the main mix. */
    public static float sceneSfxVolume(AudioManager manager) {
        return Objects.requireNonNull(manager, "manager").sceneSfxVolume();
    }

    /** A private request queue and default no-device output, with real native dispatch. */
    public static AudioManager createDeviceFreePresentation() {
        return AudioManager.createDeviceFreePresentation();
    }

    /** Prepare an act's movement cues before stepping, without claiming a scene slot. */
    public static RemoteMovementAudio.Request prepareMovementAudio(
            AudioManager manager, java.util.function.Supplier<?> mainPlayer) {
        return manager.prepareMovementAudio(mainPlayer);
    }

    /** A performer-specific cue has already passed the lobby's main-player check. */
    public static void playObservedAbilitySound(AudioManager manager, GameSound sound) {
        manager.playObservedAbilitySound(sound);
    }

    public static String speakerDiagnostics(AudioManager manager) {
        return manager.speakerDiagnostics();
    }

    /** Window-thread service between semantic ticks, without a synthesis/history/command clock. */
    public static void serviceDevice(AudioManager manager) {
        Objects.requireNonNull(manager, "manager").servicePresentationDevice();
    }

    /** Lets the live loop present sound on a second thread while it draws. Off by default. */
    public static void setPresentationThread(AudioManager manager, boolean enabled) {
        Objects.requireNonNull(manager, "manager").setPresentationThread(enabled);
    }

    /** The live scheduler can identify a forward frame without touching the running producer. */
    public static boolean forwardPresentationInProgress(AudioManager manager) {
        return Objects.requireNonNull(manager, "manager").forwardPresentationInProgress();
    }

    /** Ends the overlap with the presentation thread before an update may touch sound. */
    public static void takePresentationBack(AudioManager manager) {
        Objects.requireNonNull(manager, "manager").takePresentationBack();
    }

    /** Whether live output can follow the service clock without long-term speaker drift. */
    public static boolean speakerRateRegulated(AudioManager manager) {
        return Objects.requireNonNull(manager, "manager").isSpeakerRateRegulated();
    }

    /** One explicit replay/capture driver owns packet duration until teardown. */
    public static OfflineServiceCadence offlineServiceCadence(AudioManager manager, int hz) {
        return new OfflineServiceCadence(Objects.requireNonNull(manager), hz);
    }

    public static final class OfflineServiceCadence implements AutoCloseable {
        private AudioManager manager;
        private final Thread thread = Thread.currentThread();
        private OfflineServiceCadence(AudioManager manager, int hz) {
            manager.beginOfflineServiceCadence(this, hz);
            this.manager = manager;
        }
        @Override public void close() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("offline cadence belongs to its driver thread");
            if (manager == null) return;
            manager.endOfflineServiceCadence(this);
            manager = null;
        }
    }

    /** Installs one selected world source without decoding either transient cross-pair. */
    public static void installMatchedSource(
            AudioManager manager, Rom rom, GameAudioProfile profile, AudioRules rules) {
        Objects.requireNonNull(manager, "manager").installMatchedSource(rom, profile, rules);
    }

    /** Capture before a cartridge change. Run afterwards to keep the outgoing effects playable. */
    public static Runnable keepDepartingEffects(AudioManager manager) {
        return manager.keepDepartingEffects();
    }

    public static void playDepartingEffect(AudioManager manager, int sfxId) {
        manager.playDepartingEffect(sfxId);
    }

    /** Captures output configuration on the presentation thread. Only the returned build runs off-thread. */
    public static DriverPreparation prepareHandoff(AudioManager manager, int blendTicks) {
        return manager.prepareHandoff(blendTicks);
    }

    @FunctionalInterface
    public interface DriverPreparation {
        /** Build on the worker. Bind the returned service on the presentation thread before publication. */
        java.util.function.Supplier<PreparedDriver> build(com.openggf.audio.smps.SmpsLoader loader,
                             GameAudioProfile profile, AudioRules rules, int musicId);
    }

    public interface PreparedDriver extends AutoCloseable {
        /** A stale plan returns false before changing the output. Rebuild on the running track. */
        boolean tryInstall(Runnable installSource);

        /** Retire the private graph on the owner thread. A published graph belongs to the live output. */
        @Override void close();
    }

    /** Submits a ring award through its native owner, retaining ordinary music as the default. */
    public static void playRingExtraLife(AudioManager manager) {
        GameAudioProfile profile = Objects.requireNonNull(manager, "manager").getAudioProfile();
        if (profile instanceof RingExtraLifeRequestOwner owner) owner.playRingExtraLife(manager);
        else if (profile != null) manager.playMusic(profile.getExtraLifeMusicId());
    }

    /** Substitute a donor cue without bypassing the native sound mailbox. */
    public static void playDonorForNativeRequest(AudioManager manager, int nativeId, String donorGameId, int donorId) {
        manager.playDonorForNativeRequest(nativeId, donorGameId, donorId);
    }

    public static void playSecondaryNativeRequest(AudioManager manager, int nativeId) {
        Objects.requireNonNull(manager, "manager").playSecondaryNativeRequest(nativeId);
    }
}
