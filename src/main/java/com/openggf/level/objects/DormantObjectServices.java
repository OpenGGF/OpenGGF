package com.openggf.level.objects;

import com.openggf.audio.AudioManager;
import com.openggf.audio.GameSound;
import com.openggf.camera.Camera;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.SpecialStageEntryRequest;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.resources.NativeFadeLifecycle;
import com.openggf.game.save.SaveReason;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.graphics.FadeManager;
import com.openggf.level.BigRingReturnState;
import com.openggf.level.resources.KosinskiModuleQueue;

/**
 * Services for the detached copies in a single margin bake. Keep local camera and game
 * state writes off the live session. One-way requests have no receiver and an object
 * that needs a production queue cannot supply a dormant pose. Rewind still brackets
 * player, RNG, level-event and other shared state used by contact and animation code.
 */
final class DormantObjectServices extends DefaultObjectServices {
    private final DefaultObjectServices live;
    private final GameStateManager state;

    DormantObjectServices(DefaultObjectServices source, Camera camera, GameStateManager state) {
        super(source, camera, source.collisionSystem());
        live = source;
        this.state = state;
    }

    // The retained pose draws through the actual viewport once the bake has finished.
    @Override public Camera camera() {
        return ObjectConstructionContext.isProbeConstruction() ? super.camera() : live.camera();
    }

    @Override public GameStateManager gameState() {
        return ObjectConstructionContext.isProbeConstruction() ? state : live.gameState();
    }

    @Override public AudioManager audioManager() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }
    @Override public HardwareTimingService hardwareTiming() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }
    @Override public RuntimeArtCoordinator runtimeArtCoordinator() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }
    @Override public NativeFadeLifecycle nativeFadeLifecycle() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }
    @Override public KosinskiModuleQueue kosinskiModuleQueue() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }
    @Override public ZoneLayoutMutationPipeline zoneLayoutMutationPipeline() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }
    @Override public FadeManager fadeManager() { throw new ObjectConstructionContext.LiveSubmissionRequired(); }

    @Override public boolean playSfx(com.openggf.audio.StreamedMusicPort.SfxRef sound) { return false; }
    @Override public boolean playMusic(com.openggf.audio.GameMusic music) { return false; }
    @Override public void playMusicMailboxNativeRequest(int id) { }
    @Override public void requestActExit(com.openggf.game.ActExit reason, java.util.Map<String, String> state) { }
    @Override public void requestZoneAndAct(int zone, int act, boolean deactivateLevelNow, int musicId) { }
    @Override public void playSfx(int soundId) { }
    @Override public void playSfx(GameSound sound) { }
    @Override public void playStockSfx(GameSound cue, int nativeId) { }
    @Override public void playMusic(int musicId) { }
    @Override public void fadeOutMusic() { }
    @Override public void spawnLostRings(PlayableEntity player, int frameCounter) { }
    @Override public void spawnLostRingsAfterCurrentFrame(PlayableEntity player, int frameCounter) { }
    @Override public void spawnLostRingsWithDeferredOwner(PlayableEntity player, int frameCounter) { }
    @Override public void advanceToNextLevel() { }
    @Override public void requestCreditsTransition() { }
    @Override public void requestHostReturn() { }
    @Override public void requestSpecialStageEntry() { }
    @Override public void requestSpecialStageEntry(SpecialStageEntryRequest request) { }
    @Override public void requestSanctuaryExit() { }
    @Override public void invalidateForegroundTilemap() { }
    @Override public void updatePalette(int paletteIndex, byte[] paletteData) { }
    @Override public void advanceZoneActOnly() { }
    @Override public void setApparentAct(int act) { }
    @Override public void advanceToSpecialStageEntryRoutine() { }
    @Override public void requestBonusStageEntry(BonusStageType type) { }
    @Override public void requestBonusStageExit() { }
    @Override public void addBonusStageRings(int count) { }
    @Override public void setBonusStageShield(com.openggf.game.ShieldType type) { }
    @Override public void requestZoneAndAct(int zone, int act) { }
    @Override public void requestZoneAndAct(int zone, int act, boolean deactivateLevelNow) { }
    @Override public void requestSeamlessTransition(com.openggf.level.SeamlessLevelTransitionRequest request) { }
    @Override public void saveBigRingReturn(BigRingReturnState state) { }
    @Override public void clearLastStarPostHit() { }
    @Override public void requestSessionSave(SaveReason reason) { }
}
