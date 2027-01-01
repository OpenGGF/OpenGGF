package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.game.*;
import com.openggf.game.internal.FixedBonusStageDestinations;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.graphics.FadeManager;
import com.openggf.level.LevelManager;
import com.openggf.level.WaterSystem;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.io.IOException;
import java.util.logging.Logger;

/** The loop-lifetime host visit; provider runtime and persistent respawn capture retain their owners. */
final class GameLoopBonusStageSession {
    interface Host {
        LevelManager level();
        SpriteManager sprites();
        Camera camera();
        WaterSystem water();
        FadeManager fade();
        GameStateManager gameState();
        GameModule module();
        GameMode currentMode();
        GameplayRunPolicy runPolicy();
        GameplayModeContext publishedGameplayContext();
        GameplayModeContext resolvedGameplayContext();
        String mainCharacterCode();
        AbstractPlayableSprite mainPlayable();
        TitleCardProvider titleCard();
        GameMode enterBonusTitleCardAfterLevelLoadBoundary();
        GameMode changeMode(GameMode mode);
        void titleDestination(PostTitleCardDestination destination);
        void lockTitleControls(boolean locked);
        void notifyModeChanged(GameMode oldMode);
    }

    static final int STATUS_FIRE_SHIELD_BIT = 4;
    static final int STATUS_LIGHTNING_SHIELD_BIT = 5;
    static final int STATUS_BUBBLE_SHIELD_BIT = 6;
    static final int SAVED_SHIELD_MASK = (1 << STATUS_FIRE_SHIELD_BIT)
            | (1 << STATUS_LIGHTNING_SHIELD_BIT) | (1 << STATUS_BUBBLE_SHIELD_BIT);
    private static final Logger LOGGER = Logger.getLogger(GameLoopBonusStageSession.class.getName());
    private final Host host;
    private final AudioManager audioManager;
    private final BonusStageTransitionCoordinator bonusStageTransitionCoordinator = new BonusStageTransitionCoordinator();
    private boolean bonusStageTransitionPending;
    private BonusStageProvider activeBonusStageProvider;
    // Activation high-water survives the reload while Last_star_post_hit is zeroed.
    private int pendingBonusReturnStarPostMark = -1;
    // A one-shot obligation owed to this provider, independently of active provider publication.
    private BonusStageProvider deferredBonusProvider;
    private ShieldType pendingBonusStageShieldRestore;

    GameLoopBonusStageSession(Host host, AudioManager audioManager) {
        this.host = host;
        this.audioManager = audioManager;
    }

    BonusStageProvider provider() { return activeBonusStageProvider; }
    boolean isTransitionPending() { return bonusStageTransitionPending; }
    void retireForSessionReset() {
        if (activeBonusStageProvider != null) activeBonusStageProvider.onExit();
        if (deferredBonusProvider != null && deferredBonusProvider != activeBonusStageProvider) {
            deferredBonusProvider.onExit();
        }
        bonusStageTransitionPending = false;
        activeBonusStageProvider = null;
        deferredBonusProvider = null;
        pendingBonusReturnStarPostMark = -1;
        pendingBonusStageShieldRestore = null;
    }

    void handleBonusStageDebugKey(BonusStageType type) {
        if (host.currentMode() == GameMode.LEVEL) {
            enterBonusStage(type);
        } else if (host.currentMode() == GameMode.BONUS_STAGE && activeBonusStageProvider != null) {
            activeBonusStageProvider.requestExit();
        }
    }

    /**
     * Enters a bonus stage from level mode.
     * Captures current state, fades to black, loads the bonus zone.
     */
    void enterBonusStage(BonusStageType type) {
        BonusStageProvider provider = admittedBonusStageProvider(type);
        if (provider == null) {
            return;
        }

        var sprite = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(host.sprites(), host.mainCharacterCode());
        AbstractPlayableSprite playable = sprite instanceof AbstractPlayableSprite candidate
                ? candidate
                : null;
        var capture = bonusStageTransitionCoordinator.captureEntry(
                host.level(),
                host.camera(),
                host.water(),
                playable,
                host.module().getLevelEventProvider(),
                BonusStageShieldRestoration.encodeSavedShieldStatus(playable));
        BonusStageState savedState = capture.savedState();
        pendingBonusReturnStarPostMark = capture.pendingStarPostActivationMark();

        beginBonusEntryFade(provider, type, savedState);
    }

    private void beginBonusEntryFade(BonusStageProvider provider, BonusStageType type,
                                     BonusStageState savedState) {
        // The level can consume its request before the playback observer
        // sees this step. Publish the admitted type while it still owns the row.
        TraceSessionLauncher.observeRunBonusEntryIfActive(type);
        // Fade out music
        audioManager.fadeOutMusic();

        bonusStageTransitionPending = true;
        // Level/loc_5FF6 enters Pal_FadeToBlack before the loc_62CC title loop.
        // Keep its completion iteration fade-owned when the callback installs
        // TITLE_CARD, just as on bonus return; newly queued title work must not
        // acquire the VBlank that completed the fade.
        GameLoopPlcLifecycle.startToBlack(host.resolvedGameplayContext(), host.fade(),
                () -> doEnterBonusStage(provider, type, savedState));
        FixedBonusStageDestinations.prepareEntry(host.level(), provider, type);

        LOGGER.info("Starting fade-to-black for Bonus Stage " + type);
    }

    /** The bonus provider when an entry request may start, otherwise null. */
    private BonusStageProvider admittedBonusStageProvider(BonusStageType type) {
        if (host.currentMode() != GameMode.LEVEL || !host.runPolicy().bonusStageEntry()) {
            return null;
        }

        BonusStageProvider provider = host.module().getBonusStageProvider();
        if (!provider.hasBonusStages()) {
            LOGGER.fine("Current game module has no bonus stages; ignoring entry request");
            return null;
        }

        if (type == null || type == BonusStageType.NONE) {
            LOGGER.fine("Bonus stage entry ignored: NONE type");
            return null;
        }

        if (host.fade().isActive()) {
            LOGGER.fine("Bonus stage entry ignored: fade already in progress");
            return null;
        }
        return provider;
    }

    /**
     * Actually enters the bonus stage after the fade-to-black completes.
     * Loads the bonus zone, then shows the "BONUS STAGE" title card.
     * Preparation runs under the title card; the provider assembly callback is
     * deferred to {@link #applyDeferredBonusStageSetup()} at title release.
     */
    void doEnterBonusStage(BonusStageProvider provider, BonusStageType type,
                           BonusStageState savedState) {
        bonusStageTransitionPending = false;
        pendingBonusStageShieldRestore = null;

        // Register provider on the active gameplay mode so objects can access it via GameServices.bonusStage().
        activeBonusStageProvider = provider;
        var gameplayMode = host.publishedGameplayContext();
        if (gameplayMode != null) {
            gameplayMode.setActiveBonusStageProvider(provider);
        }

        provider.onEnter(type, savedState);

        if (gameplayMode != null) {
            gameplayMode.registerBonusStageAdapter(provider);
        }

        // Load the bonus zone through the normal level loading path
        int zoneId = provider.getZoneId(type);
        int zone = (zoneId >> 8) & 0xFF;
        int act = zoneId & 0xFF;

        BonusStageTitleBoundary source = BonusStageTitleBoundary.capture(host);
        try {
            // Suppress auto-music: bonus music plays later in applyDeferredBonusStageSetup
            host.level().setSuppressNextMusicChange(true);
            host.level().loadZoneAndAct(zone, act);
            // Consume the default title card request — we'll show the bonus card instead
            host.level().consumeTitleCardRequest();
        } catch (IOException e) {
            com.openggf.level.DeferredLevelLoadException.rethrowCallbackAbort(e);
            provider.onExit();
            activeBonusStageProvider = null;
            if (gameplayMode != null) {
                gameplayMode.setActiveBonusStageProvider(null);
                gameplayMode.deregisterBonusStageAdapter();
            }
            throw new java.io.UncheckedIOException("Bonus stage load failed", e);
        }
        GameMode oldMode = host.enterBonusTitleCardAfterLevelLoadBoundary();

        com.openggf.level.NativeLevelLoadAccess.afterPlayerAssembly(host.level(),
                () -> prepareBonusStageForTitleCard(type, savedState));

        // Defer bonus-stage-specific setup to exitTitleCard() when the title card completes
        deferredBonusProvider = provider;

        com.openggf.level.NativeLevelLoadAccess.afterTitlePrefix(host.level(),
                () -> initializeBonusTitle(provider, type, zoneId, oldMode, source));
    }

    private void initializeBonusTitle(BonusStageProvider provider, BonusStageType type, int zoneId, GameMode oldMode, BonusStageTitleBoundary source) {
        // Initialize the bonus title card
        TitleCardProvider tcp = host.titleCard();
        source.holdDestinationPlayers(host, tcp);
        if (tcp != null) {
            tcp.initializeBonus();
        }

        // Play bonus stage music at title card start (ROM: Restore_LevelMusic during title card)
        int musicId = provider.getMusicId(type);
        if (musicId >= 0) {
            audioManager.playMusic(musicId);
        }

        // Enter TITLE_CARD mode — exitTitleCard will transition to BONUS_STAGE
        host.lockTitleControls(true);

        // Cancel the FadeManager overlay — the stage fades in through its own
        // Level/loc_64DC Animate_Palette fade. The FadeManager was in HOLD_BLACK from
        // the fade-to-black; clearing it lets the title card's own black rect and
        // text render without being covered by the fade overlay.
        host.fade().cancel();

        host.notifyModeChanged(oldMode);

        LOGGER.info("Entered bonus title card for " + type + " (zone 0x"
                + Integer.toHexString(zoneId) + ")");
    }

    /**
     * Forces ordinary bonus player sprites to VDP high priority, unless the
     * coordinator owns player priority through its presentation policy.
     * This only restores the tile-priority bit; it does not rewrite the player's
     * display bucket, which remains governed by the normal priority model.
     */
    void forcePlayerHighPriorityInBonusStage() {
        com.openggf.game.internal.BonusStageFrameLifecycle.restorePlayerPriority(activeBonusStageProvider, host.sprites());
    }

    void prepareBonusStageForTitleCard(BonusStageType type, BonusStageState savedState) {
        if (host.level().getLevelGamestate() != null) {
            host.level().getLevelGamestate().pauseTimer();
            if (savedState != null) {
                host.level().getLevelGamestate().setRings(savedState.savedRingCount());
            }
        }
        host.level().setBonusStageHudLayout(true);
        if (savedState != null) {
            BonusStageShieldRestoration.restoreOnEntry(activeBonusStageProvider,
                    host.mainPlayable(), savedState.savedStatusSecondary());
        }
        restorePlayableStateForBonusTitleCard();
        forcePlayerHighPriorityInBonusStage();
        refreshPlayableSpriteArtCaches();
        ensureBonusStageBootstrapObjectPresent(type);
    }

    void ensureBonusStageBootstrapObjectPresent(BonusStageType type) {
        BonusStageBootstrapInstaller.ensurePresent(
                activeBonusStageProvider, type, host.level().getObjectManager());
    }

    void restorePlayableStateForBonusTitleCard() {
        for (var sprite : host.sprites().getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable) {
                playable.setHidden(false);
                playable.setObjectControlled(false);
            }
        }
    }

    void refreshPlayableSpriteArtCaches() {
        for (var sprite : host.sprites().getAllSprites()) {
            if (sprite instanceof AbstractPlayableSprite playable
                    && playable.getSpriteRenderer() != null) {
                playable.getSpriteRenderer().invalidateDplcCache();
            }
        }
    }

    /**
     * Exits the current bonus stage. Fades to black, restores previous zone.
     */
    void exitBonusStage() {
        if (host.currentMode() != GameMode.BONUS_STAGE || activeBonusStageProvider == null) {
            return;
        }

        BonusStageProvider provider = activeBonusStageProvider;
        BonusStageState savedState = provider.getSavedState();

        audioManager.fadeOutMusic();

        bonusStageTransitionPending = true;
        if (shouldStartBonusStageExitFade(provider)) {
            // Restart_level_flag re-enters Level:, whose Pal_FadeToBlack holds the
            // frozen stage for 22 V-ints ($15 + dbf) and services the Nemesis queue
            // on each (sonic3k.asm:7928, 7536-7556, 5074-5083): the death-restart fade.
            GameLoopPlcLifecycle.startToBlack(host.resolvedGameplayContext(), host.fade(),
                    () -> doExitBonusStage(provider, savedState));
            FixedBonusStageDestinations.prepareReturn(host.level(), provider, savedState);
            LOGGER.info("Starting fade-to-black to exit Bonus Stage");
        } else {
            doExitBonusStage(provider, savedState);
            LOGGER.info("Exiting Bonus Stage using provider-completed fade-to-black");
        }
    }

    static boolean shouldStartBonusStageExitFade(BonusStageProvider provider) {
        return provider == null || !provider.hasCompletedExitFadeToBlack();
    }

    /**
     * Actually exits the bonus stage after the fade-to-black completes.
     */
    void doExitBonusStage(BonusStageProvider provider, BonusStageState savedState) {
        bonusStageTransitionPending = false;

        // ROM: on bonus-stage exit the live HUD Ring_count is copied straight into
        // Saved_ring_count (loc_61076: move.w (Ring_count).w,(Saved_ring_count).w,
        // sonic3k.asm:127814; the pachinko/slots exits do the same at 96683/99001),
        // and the returning level reload then restores Ring_count from
        // Saved_ring_count. So the count carried back is the interior's LIVE ring
        // total at exit, NOT the entry snapshot plus a bookkeeping reward. This
        // matters where a machine's per-item ring award differs between the HUD
        // Ring_count and the Saved_ring_count it also bumps: the gumball ring ball
        // adds +10 to the HUD but +20 to Saved_ring_count (loc_6114E, :127899), and
        // that transient +20 is discarded here by the Ring_count->Saved_ring_count
        // copy. Capture the live HUD ring total now, before onExit()/loadZoneAndAct
        // reset it, and restore it on return below (replacing the former
        // savedRingCount + rewards.rings() reconstruction, which double-counted the
        // gumball ball as +20 and returned 79 rings where the ROM returns 69).
        int interiorExitRingCount =
                bonusStageTransitionCoordinator.captureInteriorExitRingCount(host.level(), savedState);

        // Capture rewards BEFORE onExit() in case it resets counters.
        BonusStageProvider.BonusStageRewards rewards = provider.getRewards();
        BonusStageType directType = savedState == null ? provider.getActiveType() : BonusStageType.NONE;
        unpublishBonusStage(provider);
        if (savedState == null) {
            resumeWithoutBonusCheckpoint(provider, directType);
            return;
        }

        // Restore previous zone
        int zone = (savedState.savedZoneAndAct() >> 8) & 0xFF;
        int act = savedState.savedZoneAndAct() & 0xFF;
        BonusStageTitleBoundary source = BonusStageTitleBoundary.capture(host);

        try {
            // Arm Level_FromSavedGame and suppress auto-music before preparing the
            // captured respawn table; each write keeps its live manager lookup.
            bonusStageTransitionCoordinator.prepareReturnLoad(host::level, savedState);
            // Publish the return cause immediately before the synchronous load.
            TraceSessionLauncher.markNextRunBonusReturnLoad(zone, act);
            loadBonusReturn(zone, act, savedState);
        } catch (IOException e) {
            throw new RuntimeException("Failed to reload level after bonus stage", e);
        } finally {
            // The return bank remains owned by the attempted assembly through
            // Get_LevelSizeStart/ScreenInit, including a held display prefix.
            var cleanupLevel = host.level();
            com.openggf.level.NativeLevelLoadAccess.afterAttempt(cleanupLevel, cleanupLevel::clearBonusStageReturn);
        }

        int returnStarPostMark = pendingBonusReturnStarPostMark;
        pendingBonusReturnStarPostMark = -1;
        com.openggf.level.NativeLevelLoadAccess.afterPlayerAssembly(host.level(), () -> {
            var sprite = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(host.sprites(), host.mainCharacterCode());
            AbstractPlayableSprite playable = sprite instanceof AbstractPlayableSprite candidate ? candidate : null;
            ShieldType shieldToRestore = playable != null
                    ? BonusStageShieldRestoration.resolveShieldToRestore(rewards, savedState.savedStatusSecondary()) : null;
            if (playable != null) pendingBonusStageShieldRestore = shieldToRestore;
            bonusStageTransitionCoordinator.restoreReturnState(
                    host.level(), host.camera(), host.water(), playable,
                    host.module().getLevelEventProvider(), savedState,
                    returnStarPostMark, interiorExitRingCount, shieldToRestore,
                    rewards, host.gameState()::addLife);
        });

        // Enter TITLE_CARD mode — exitTitleCard will transition to LEVEL
        host.titleDestination(PostTitleCardDestination.LEVEL);
        GameMode oldMode = host.changeMode(GameMode.TITLE_CARD);
        host.lockTitleControls(true);

        com.openggf.level.NativeLevelLoadAccess.afterTitlePrefix(host.level(),
                () -> initializeReturnTitle(savedState, source, oldMode));
        LOGGER.info("Exiting bonus stage, entering zone title card for zone " + zone + " act " + act);
    }

    private void unpublishBonusStage(BonusStageProvider provider) {
        provider.onExit();
        activeBonusStageProvider = null;
        host.level().setBonusStageHudLayout(false);
        var gameplayMode = host.publishedGameplayContext();
        if (gameplayMode != null) {
            gameplayMode.setActiveBonusStageProvider(null);
            gameplayMode.deregisterBonusStageAdapter();
        }
    }

    private void resumeWithoutBonusCheckpoint(BonusStageProvider provider, BonusStageType directType) {
        // loc_4A024 (sonic3k.asm:96716-96733) and loc_4BC6A (sonic3k.asm:99035-99049)
        // reload the saved word, which a direct menu launch set to the bonus act itself.
        if (directType != null && directType != BonusStageType.NONE) {
            doEnterBonusStage(provider, directType, null);
            return;
        }
        LOGGER.warning("No saved state for bonus stage exit — returning to zone 0,0");
        try {
            host.level().loadZoneAndAct(0, 0);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load fallback level", e);
        }
        host.changeMode(GameMode.LEVEL);
        host.fade().startFadeFromBlack(null);
    }

    private void loadBonusReturn(int zone, int act, BonusStageState savedState) throws IOException {
        host.level().loadZoneAndAct(zone, act);
        // loc_6034 / loc_2D2C2 restore Saved2_apparent_zone_and_act
        // (sonic3k.asm:7580-7582,61835-61838). The caller-owned title holds
        // this load before ScreenInit; retain the saved apparent act there.
        host.level().setApparentAct(savedState.savedApparentZoneAndAct() & 0xFF);
        // The caller initializes the return title after its actual prefix is ready.
        host.level().consumeTitleCardRequest();
    }

    private void initializeReturnTitle(BonusStageState savedState, BonusStageTitleBoundary source, GameMode oldMode) {
        TitleCardProvider tcp = prepareReturnTitleCard(savedState, source);
        // Play zone music (ROM: Restore_LevelMusic during title card wait)
        host.level().playCurrentLevelMusic();

        // The reload re-enters Level: the zone card appears over black at full colour.
        GameLoopPlcLifecycle.revealLevelRoutineEntry(host.resolvedGameplayContext(), host.fade(), tcp);

        host.notifyModeChanged(oldMode);
    }

    private TitleCardProvider prepareReturnTitleCard(BonusStageState savedState, BonusStageTitleBoundary source) {
        // Level/loc_62B6 spawns Obj_TitleCard on this reload for every zone but $1701
        // or Act3_flag (sonic3k.asm:7762-7767); the recorded gumball exit shows it.
        int apparentZone = (savedState.savedApparentZoneAndAct() >> 8) & 0xFF;
        int apparentAct = savedState.savedApparentZoneAndAct() & 0xFF;
        TitleCardProvider tcp = host.titleCard();
        source.holdDestinationPlayers(host, tcp);
        if (tcp != null) {
            tcp.initialize(apparentZone, apparentAct);
        }
        return tcp;
    }

    void applyPendingBonusStageShieldRestore(AbstractPlayableSprite playable) {
        if (pendingBonusStageShieldRestore == null || playable == null) {
            return;
        }
        ShieldType shieldType = pendingBonusStageShieldRestore;
        pendingBonusStageShieldRestore = null;
        playable.giveShield(shieldType);
    }

    void setPendingShield(ShieldType shieldType) {
        pendingBonusStageShieldRestore = shieldType;
    }

    boolean hasPendingShield() {
        return pendingBonusStageShieldRestore != null;
    }

    /**
     * Applies bonus stage setup that was deferred until the title card completed.
     * Mirrors the setup previously done inline in doEnterBonusStage.
     */
    void applyDeferredBonusStageSetup() {
        BonusStageProvider provider = deferredBonusProvider;

        // Clear deferred state
        deferredBonusProvider = null;

        if (provider == null) {
            LOGGER.warning("No deferred bonus stage provider — skipping setup");
            return;
        }

        provider.onDeferredSetupComplete();

        // Music already started in doEnterBonusStage (at title card init).
        // Background fade is handled by the title card's own per-channel rect fade
        // during DISPLAY (synchronized with the 22-frame hold, matching ROM).
    }

}
