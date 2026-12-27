package com.openggf.game.sonic2.events;

import com.openggf.game.sonic2.OilSurfaceManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.objects.bosses.Sonic2OOZBossInstance;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Oil Ocean Zone events.
 * ROM: LevEvents_OOZ (s2.asm:20938-21035)
 * Also handles oil surface (Obj07) and oil slides (OilSlides routine).
 */
public class Sonic2OOZEvents extends Sonic2ZoneEvents {
    private static final int APPROACH_TRIGGER_X = 0x2668;
    private static final int ARENA_LOCK_X = 0x2880;
    private static final int ARENA_MAX_X = 0x28C0;
    private static final int ARENA_OIL_Y = 0x02D8;
    private static final int ARENA_MAX_Y_TARGET = 0x01E0;
    private static final int ARENA_MIN_Y = 0x01D8;
    private static final int SPAWN_DELAY = 0x5A;
    private static final int CURRENT_BOSS_ID_OOZ = 8;

    private final OilSurfaceManager oilManager = new OilSurfaceManager();

    public Sonic2OOZEvents() {
    }

    @Override
    public void init(int act) {
        super.init(act);
        oilManager.reset();
    }

    @Override
    public void updatePrePhysics(int act, int frameCounter) {
        // ROM OilSlides runs in NonWaterEffects, BEFORE RunObjects executes the
        // player object (docs/s2disasm/s2.asm:5301,5537-5642). Running it here
        // (pre-physics) lets the sliding status bit gate the same frame's player
        // friction/move and makes the OilSlides_Chunks lookup read the previous
        // frame's player position, exactly as the ROM does. Running it post-
        // physics applied oil friction one frame early (OOZ1 trace f563).
        //
        // ROM processes both Player 1 and Player 2 every frame; mirror that for
        // the camera-focused character and every registered sidekick.
        ObjectPlayerQuery playerQuery = playerQueryFromRuntime();
        for (PlayableEntity participant :
                playerQuery.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (participant instanceof AbstractPlayableSprite playable) {
                oilManager.updateSlides(playable);
            }
        }
    }

    /**
     * One Obj07_Main pass (s2.asm:50145-50214), run by the reserved-slot
     * {@code OilSurfaceObjectInstance} that Level_ChkWater installs at {@code Oil}
     * (s2.asm:4965-4967). That slot sits after the player objects and before
     * Dynamic_Object_RAM and Tails_Tails (s2.constants.asm), so Obj05 reads the
     * {@code anim} a landing here writes through Sonic_ResetOnFloor_Part2
     * (OOZ1 trace f346, OOZ2 f10684).
     */
    public void runOilSurface() {
        ObjectPlayerQuery playerQuery = playerQueryFromRuntime();
        for (PlayableEntity participant :
                playerQuery.playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS)) {
            if (participant instanceof AbstractPlayableSprite playable) {
                oilManager.updateSurface(playable);
            }
        }
        // Re-arm the per-frame slide cadence for the next frame's pre-physics pass.
        oilManager.endFrame();
    }

    @Override
    public void update(int act, int frameCounter) {
        retryPendingPlc();
        updateBossEvents(act);
    }

    private void updateBossEvents(int act) {
        if (act == 0) {
            return;
        }

        switch (eventRoutine) {
            case 0 -> {
                if (beginBossApproach(APPROACH_TRIGGER_X, ARENA_LOCK_X, ARENA_MAX_X)) {
                    short cameraX = bossWallX();
                    camera().setMinX(cameraX);
                    // ROM LevEvents_OOZ2_Routine1 writes (Oil+y_pos).w = $2D8
                    // when the boss approach starts (docs/s2disasm/s2.asm:21343-21349).
                    oilManager.setOilSurfaceY(ARENA_OIL_Y);
                    camera().setMaxYTarget((short) ARENA_MAX_Y_TARGET);
                    setSidekickBounds((int) cameraX, null, ARENA_MAX_Y_TARGET);
                    eventRoutine += 2;
                }
            }
            case 2 -> {
                // LevEvents_OOZ2_Routine2 (s2.asm:21356-21375).
                if (enterBossArena(ARENA_LOCK_X, ARENA_LOCK_X, ARENA_MAX_X)) {
                    setSidekickBounds(ARENA_LOCK_X, ARENA_MAX_X, ARENA_MAX_Y_TARGET);
                    eventRoutine += 2;
                    bossSpawnDelay = 0;
                    audio().fadeOutMusic();
                    gameState().setCurrentBossId(CURRENT_BOSS_ID_OOZ);
                    requestSonic2Plc(Sonic2Constants.PLC_OOZ_BOSS);
                    loadOOZBossPalette();
                }
            }
            case 4 -> {
                if (camera().getY() >= ARENA_MIN_Y) {
                    camera().setMinY((short) ARENA_MIN_Y);
                    setSidekickBounds(ARENA_LOCK_X, ARENA_MAX_X, ARENA_MIN_Y, ARENA_MAX_Y_TARGET);
                }
                bossSpawnDelay++;
                if (bossSpawnDelay >= SPAWN_DELAY) {
                    spawnOOZBoss();
                    eventRoutine += 2;
                    audio().playMusic(Sonic2Music.BOSS.id);
                }
            }
            case 6 -> {
                // LevEvents_OOZ2_Routine4 (s2.asm:21396-21402) reads the level flag
                // even if a seek replaced the original boss.
                if (gameState().isBossDefeatedFlag()) {
                    camera().setMinX(bossWallX());
                    syncSidekickBoundsToCamera();
                }
            }
            default -> {
            }
        }
    }

    private void spawnOOZBoss() {
        ObjectSpawn bossSpawn = new ObjectSpawn(
                0x2940, 0x02D0, Sonic2ObjectIds.OOZ_BOSS, 0, 0, false, 0);
        spawnObject(new Sonic2OOZBossInstance(bossSpawn));
    }

    protected void loadOOZBossPalette() {
        loadBossPalette(1, Sonic2Constants.PAL_OOZ_BOSS_ADDR);
    }

    public RewindSnapshottable<?> oilAdapter() {
        return oilManager.rewindAdapter(() -> playerQueryFromRuntime()
                .playersFor(ObjectPlayerParticipationPolicy.ALL_ENGINE_PLAYERS));
    }

    private ObjectPlayerQuery playerQueryFromRuntime() {
        AbstractPlayableSprite focusedPlayer = camera().getFocusedSprite();
        List<AbstractPlayableSprite> sidekicks = List.copyOf(spriteManager().getSidekicks());
        return new ObjectPlayerQuery(
                () -> focusedPlayer,
                () -> sidekicks);
    }
}
