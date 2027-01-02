package com.openggf.game.soniccd;

import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.soniccd.timetravel.CdTimeZone;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.internal.PowerUpMusic;
import com.openggf.game.internal.StagePaletteWait;
import com.openggf.game.soniccd.audio.CdSoundRequests;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.game.soniccd.objects.boss.wwz.WwzBossRam;
import com.openggf.game.soniccd.objects.common.CdFixedObjects;
import com.openggf.game.soniccd.zones.CdZoneFragment;
import com.openggf.level.LevelSpritePresentation;

import java.util.OptionalInt;

/**
 * Level events: {@code RunLevelEvents} (Level/_Events.asm) through {@link CdStageEvents} at
 * the disc's camera update point, and the V-INT time-warp timer.
 */
final class CdLevelEventProvider implements LevelEventProvider,
        PowerUpMusic {
    @Override
    public boolean keepBossMusic(AbstractPlayableSprite player) {
        var level = player.currentLevelManagerIfAvailable();
        return level != null && level.getCurrentLevel() instanceof CdLevel cd && cd.flags().bossTrackPlaying;
    }

    @Override
    public OptionalInt afterInvincibility(AbstractPlayableSprite player, int levelMusic, boolean bossActive) {
        // PlayerUpdatePowerups checks speed_shoes and boss_music. SubCpuCommand
        // sets the latter on $67 only. The final boss issues $68 instead.
        var level = player.currentLevelManagerIfAvailable();
        if (level == null || !(level.getCurrentLevel() instanceof CdLevel cd)) {
            // An authored level may have a playlist instead of a numbered disc track.
            return PowerUpMusic.super.afterInvincibility(player, levelMusic, bossActive);
        }
        var flags = cd.flags();
        boolean borrowed = flags.borrowedRevert;
        flags.borrowedRevert = false;
        if (borrowed) return OptionalInt.empty();
        return resumeStageMusic(player, levelMusic);
    }

    @Override
    public void afterSpeedShoes(AbstractPlayableSprite player) {
        var level = player.currentLevelManagerIfAvailable();
        if (level == null) return;
        if (level.getCurrentLevel() instanceof CdLevel cd && cd.flags().stageRestoredDuringShoes) {
            cd.flags().stageRestoredDuringShoes = anySpeedShoes(player);
            return;
        }
        resumeStageMusic(player, level.getCurrentLevelMusicId())
                .ifPresent(music -> player.currentAudioManager().playMusic(music));
    }

    static boolean anySpeedShoes(AbstractPlayableSprite player) {
        if (player.hasSpeedShoes()) return true;
        var sprites = player.currentSpriteManagerOrNull();
        if (sprites != null) {
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                if (!member.getDead() && member.hasSpeedShoes()) return true;
            }
        }
        return false;
    }

    // ObjSonic_Display (Level/_Objects/Sonic/Main.asm:397-438). Both timers
    // have the same music tail. In a team the stage has only one soundtrack.
    private OptionalInt resumeStageMusic(AbstractPlayableSprite player, int levelMusic) {
        var level = player.currentLevelManagerIfAvailable();
        if (levelMusic < 0 || level == null || !(level.getCurrentLevel() instanceof CdLevel cd)
                || cd.flags().bossMusic || timeTravel.get().warping() || player.getDead()) return OptionalInt.empty();
        var state = player.currentGameStateOrNull();
        if (state != null && (state.isActCompletionSignalActive() || state.isEndOfLevelActive())) return OptionalInt.empty();
        var sprites = player.currentSpriteManagerOrNull();
        if (ownsPowerUpMusic(player)) return OptionalInt.empty();
        if (sprites != null) {
            var leader = sprites.getMainPlayable();
            if (leader != null && leader.getDead()) return OptionalInt.empty();
            for (var member : SpriteManagerInternalAccess.teamOrder(sprites)) {
                if (member != player && !member.getDead() && ownsPowerUpMusic(member)) return OptionalInt.empty();
            }
        }
        if (timeTravel.get().timeZone() == CdTimeZone.PAST) {
            player.currentAudioManager().playMusic(CdCommand.FADECDA.id());
        }
        return OptionalInt.of(levelMusic);
    }

    // A borrowed form plays through the donor mixer. Its own revert restores the CD track.
    private static boolean ownsPowerUpMusic(AbstractPlayableSprite player) {
        return player.hasSpeedShoes() || player.getInvincibleFrames() > 0 || player.isSuperSonic();
    }

    private final java.util.function.Supplier<com.openggf.game.soniccd.timetravel.CdTimeTravel> timeTravel;

    CdLevelEventProvider(java.util.function.Supplier<com.openggf.game.soniccd.timetravel.CdTimeTravel> timeTravel) {
        this.timeTravel = timeTravel;
    }

    @Override public void initLevel(int zone, int act) { }
    @Override public void update() {
        // LevelScroll (Palmtree Panic/Scroll (Act 1 Present).asm:188-196).
        // The Japanese and European programs scroll both axes before testing the new position.
        runLevelEvents(false);
    }

    /**
     * V-INT precedes the frame's object pass: VInt_Finish (Level/Main.asm:704-709) calls RunBoredTimer
     * (Level/Main.asm:985-993) and RunTimeWarp (Level/Main.asm:971-978).
     */
    @Override public void updatePrePhysics() {
        runBoredTimer();
        runTimeWarp();
        var level = GameServices.levelOrNull();
        var parallax = GameServices.parallaxOrNull();
        if (parallax != null && level != null && level.getCurrentLevel() instanceof CdLevel cd
                && parallax.getHandler(SonicCdZoneRegistry.zoneIndex(cd.payload())) instanceof CdZoneFragment.StageDraw draw) {
            draw.beforeObjects();
        }
        if (level != null && ObjectArtOverlayProvider.owner(GameServices.module().getObjectArtProvider()) instanceof
                com.openggf.game.soniccd.objects.art.CdObjectArtProvider art) {
            var boss = art.zoneArt(WwzBossRam.class);
            if (boss != null && boss.willStartPaletteWait(level)) {
                LevelSpritePresentation.retainForPaletteWait(level, GameServices.sprites());
            }
        }
    }

    @Override public void updateAtLevelLoopTail() {
        var level = GameServices.levelOrNull();
        if (level != null && StagePaletteWait.pending(level) == null) {
            CdFixedObjects.publishHudCounters(level.getObjectManager());
            chooseArtSection();
        }
    }

    /**
     * {@code UpdateSectionArt}, after the main loop's scroll and DrawObjects (Level/Main.asm:417-428). The level start
     * runs it in {@link CdFirstMainLoopIteration}.
     */
    static void chooseArtSection() {
        if (ObjectArtOverlayProvider.owner(GameServices.module().getObjectArtProvider()) instanceof
                com.openggf.game.soniccd.objects.art.CdObjectArtProvider art) {
            art.chooseSection(GameServices.camera().getX());
        }
    }

    /**
     * A lag frame still takes V-INT: the stage's lag routine (Tidal Tempest's {@code VBlankLag} moves the water,
     * r4/main.asm:994-1022), then VInt_Finish (Level/Main.asm:704-709), which advances the time-warp timer.
     */
    @Override public void advanceVblankOnlyState() {
        runLagVBlankWater();
        runBoredTimer();
        runTimeWarp();
    }

    /** {@code RunBoredTimer}: the boredom timer counts every unpaused V-INT, lag V-INTs included. */
    private static void runBoredTimer() {
        var camera = com.openggf.game.GameServices.cameraOrNull();
        var player = camera == null ? null : camera.getFocusedSprite();
        var stage = com.openggf.game.soniccd.player.CdPlayerStage.of(player);
        if (stage != null) stage.boredom().vIntTick();
    }

    /**
     * {@code ObjSonic_LevelBound .Bottom}: a giving-up player past the bottom boundary takes the death routine
     * directly ({@code move.b #6,oRoutine(a0)}) instead of {@code KillPlayer}, so its speeds, animation and
     * sound stay as the give-up left them (Level/_Objects/Sonic/Main.asm:1704-1707).
     */
    @Override
    public boolean interceptPitDeath(com.openggf.sprites.playable.AbstractPlayableSprite player) {
        if (!com.openggf.game.soniccd.player.CdBoredom.givingUp(player)) return false;
        player.setDead(true);
        return true;
    }

    /** The lag V-INT's water call, VBlankLag (r4/main.asm:994-1022; the jsr at :1010), in the zones whose program has it. */
    private static void runLagVBlankWater() {
        var levels = com.openggf.game.GameServices.levelOrNull();
        if (levels == null || !(levels.getCurrentLevel() instanceof CdLevel level)) {
            return;
        }
        if (com.openggf.game.soniccd.zones.CdZones.fragment(level.payload().stage().zone()).lagVBlankUpdatesWater()) {
            levels.advanceDynamicWaterLevel();
        }
    }

    /**
     * After the object pass, in the main loop's order: the {@code levelRestart} test
     * ({@code Level_MainLoop}, Level/Main.asm:405-408), which is the program flow's stage exit for a ready
     * time warp and the time owner's sub-CPU audio commands; then {@code RunLevelEvents}, which the USA
     * {@code LevelScroll} runs before its camera scroll (Palmtree Panic/Scroll (Act 1 Present).asm:189-192).
     */
    @Override
    public void updateAfterObjectsBeforeCamera() {
        var module = GameServices.module();
        var levels = GameServices.levelOrNull();
        var sprites = GameServices.spritesOrNull();
        var player = sprites == null ? null : sprites.getMainPlayable();
        // ObjSonic_Restart (Level/_Objects/Sonic/Main.asm:2453-2463) sets levelRestart and releases FM loops.
        // This sees the expired countdown before the host consumes the reload request.
        if (levels != null && levels.isRespawnRequestedForRewind()
                && player != null && player.isInDeathRestartRoutine() && player.getDeathCountdown() == 0) {
            CdSoundRequests.releaseHeldFmEffects(module);
        }
        com.openggf.game.soniccd.program.CdStageExit.afterObjectPass(module, levels, GameServices.gameStateOrNull(),
                id -> com.openggf.game.GameServices.audio().playMusic(id));
        runLevelEvents(true);
    }

    /**
     * {@code LevelScroll}'s {@code RunLevelEvents} (Palmtree Panic/Scroll (Act 1 Present).asm:177-196):
     * nothing while {@code scrollLock} is set, else the zone's routine (act 3's boss start and arena, objects/boss),
     * then the bottom-boundary handling every stage shares (Level/_Events.asm:7-53). The frame runs it after the
     * object pass; {@link CdFirstMainLoopIteration} runs it in the load's two {@code LevelScroll} calls.
     */
    static void runLevelEvents(boolean beforeCamera) {
        var camera = com.openggf.game.GameServices.cameraOrNull();
        var levels = com.openggf.game.GameServices.levelOrNull();
        if (camera == null || levels == null
                || !(levels.getCurrentLevel() instanceof CdLevel level)) {
            return;
        }
        if (beforeCamera != (level.variant() == CdReleaseVariant.USA)) return;
        runLevelEvents(level, camera, levels);
    }

    static void runLevelEvents(CdLevel level, com.openggf.camera.Camera camera, com.openggf.level.LevelManager levels) {
        if (level.flags().scrollLock) return;
        com.openggf.game.soniccd.objects.boss.CdBossLevelEvents.run(level, camera, camera.getFocusedSprite(),
                levels.getObjectManager());
        var timer = levels.getLevelGamestate();
        CdStageEvents.run(level.payload(), camera, camera.getFocusedSprite(), timer != null && !timer.isTimerPaused());
    }

    private void runTimeWarp() {
        var tt = timeTravel.get();
        var camera = com.openggf.game.GameServices.cameraOrNull();
        var player = camera == null ? null : camera.getFocusedSprite();
        if (tt == null || tt.warpTimer() == 0) return;
        var driver = tt.driver(player);
        var levels = com.openggf.game.GameServices.levelOrNull();
        var party = levels == null ? null : com.openggf.game.coop.CoopRoster.from(levels.getWorldSession());
        if (party != null && party.returning(driver)) {
            if (!tt.warping()) tt.stopTimeWarp();
            driver = null;
        }
        tt.vIntTick(driver != null && com.openggf.game.soniccd.timetravel.CdTimeWarp.charging(driver));
        if (party != null && tt.warping()) tt.finishPartyWarp();
    }
    void resetState() { }
}
