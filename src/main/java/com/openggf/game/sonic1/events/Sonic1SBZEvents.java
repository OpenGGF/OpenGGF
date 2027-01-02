package com.openggf.game.sonic1.events;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.camera.CameraPresentationAccess;
import com.openggf.configuration.SimulationViewport;
import com.openggf.game.sonic1.objects.bosses.Sonic1FZBossInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1FalseFloorInstance;
import com.openggf.game.sonic1.objects.bosses.Sonic1ScrapEggmanInstance;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.scroll.Sonic1ZoneConstants;
import com.openggf.level.LevelFrameRuntimeAccess;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectSpawn;

/**
 * Scrap Brain Zone + Final Zone dynamic level events.
 * ROM: DLE_SBZ + DLE_FZ (DynamicLevelEvents.asm)
 *
 * Act 1 (DLE_SBZ1): Bottom boundary adjustments at three X thresholds.
 * Act 2 (DLE_SBZ2): 4-routine boss sequence with collapsing floor.
 * Act 3 (DLE_SBZ3): Zone transition to Final Zone (ROM: LZ act 3).
 * FZ   (DLE_FZ):    5-routine boss sequence with left boundary locking.
 *
 * Act 2 boss spawn + collapsing floor - DLE_SBZ lines 323-400 in s1disasm:
 *   Routine 2 spawns the collapsing floor object; routine 4 spawns Eggman.
 * Act 3 zone transition to FZ - DLE_SBZ3: implemented.
 *   Locks player, clears checkpoint, restarts into Final Zone.
 * FZ boss spawn: routine 2 spawns FZ boss (Object 0x85).
 *   Defeat sequence and ending handled by Sonic1FZBossInstance.
 *
 * SBZ and FZ are separate zones in our engine (zone 5 and zone 6), but
 * share this event handler. Since each zone triggers a fresh level load
 * (which calls init()), the inherited eventRoutine is safely reused for
 * both the SBZ2 and FZ state machines.
 */
class Sonic1SBZEvents extends Sonic1ZoneEvents {
    // Boss arena constants (from s1disasm Constants.asm)
    private static final int BOSS_SBZ2_X = 0x2050;
    private static final int BOSS_SBZ2_Y = 0x510;
    private static final int BOSS_FZ_X = 0x2450;
    private static final int BOSS_FZ_Y = 0x510;

    // Guard against re-triggering the SBZ3->FZ transition during fade
    private boolean fzTransitionRequested;

    Sonic1SBZEvents() {
    }

    @Override
    void init() {
        super.init();
        fzTransitionRequested = false;
    }

    boolean isFzTransitionRequested() { return fzTransitionRequested; }
    void setFzTransitionRequested(boolean v) { fzTransitionRequested = v; }

    @Override
    void update(int act) {
        retryPendingPlc();
        switch (act) {
            case 0 -> updateAct1();
            case 1 -> updateAct2();
            case 2 -> updateAct3();
        }
    }

    /**
     * Called from Sonic1LevelEventManager for zone 6 (Final Zone).
     * Uses the inherited eventRoutine for its 5-routine state machine,
     * which is safe because init() resets it on each level load.
     */
    void updateFZ() {
        retryPendingPlc();
        updateFinalZone();
    }

    // ---- SBZ Act 1 (DLE_SBZ1) ----

    /**
     * DLE_SBZ1: Three-zone bottom boundary progression.
     * Default 0x720, drops to 0x620 at X >= 0x1880, then 0x2A0 at X >= 0x2000.
     */
    private void updateAct1() {
        int camX = limitCameraX();

        // v_limitbtm1 = 0x720
        camera().setMaxYTarget((short) 0x720);
        if (camX < 0x1880) {
            return; // locret_7242
        }

        // v_limitbtm1 = 0x620
        camera().setMaxYTarget((short) 0x620);
        if (camX < 0x2000) {
            return; // locret_7242
        }

        // v_limitbtm1 = 0x2A0
        camera().setMaxYTarget((short) 0x2A0);
    }

    // ---- SBZ Act 2 (DLE_SBZ2) ----

    /**
     * DLE_SBZ2: 4-routine state machine for Act 2 boss sequence.
     * Dispatches to routines 0, 2, 4, 6 based on eventRoutine.
     */
    private void updateAct2() {
        switch (eventRoutine) {
            case 0 -> updateSBZ2Main();     // DLE_SBZ2main
            case 2 -> updateSBZ2Boss();     // DLE_SBZ2boss
            case 4 -> updateSBZ2Boss2();    // DLE_SBZ2boss2
            case 6 -> updateSBZ2End();      // DLE_SBZ2end
            case 8 -> closeBehindPartners();
        }
    }

    /**
     * DLE_SBZ2main (routine 0): Pre-boss boundary logic.
     * Bottom boundary starts at 0x800, drops to boss_sbz2_y (0x510) at X >= 0x1800.
     * Advances to routine 2 when X >= 0x1E00.
     */
    private void updateSBZ2Main() {
        int camX = limitCameraX();

        // v_limitbtm1 = 0x800
        camera().setMaxYTarget((short) 0x800);
        if (camX < 0x1800) {
            return; // locret_727A
        }

        // Only the bottom limit moves here. Keep the collapsing floor sequence on its own camera timing.
        camera().setMaxYTarget((short) BOSS_SBZ2_Y);
        if ((camera().getX() & 0xFFFF) < 0x1E00) {
            return; // locret_727A
        }

        // addq.b #2,(v_dle_routine).w
        eventRoutine += 2;
    }

    /**
     * DLE_SBZ2boss (routine 2): Collapsing floor trigger.
     * When camera X reaches boss_sbz2_x - 0x1A0 (0x1EB0), spawns the
     * collapsing floor object and advances to routine 4.
     */
    private void updateSBZ2Boss() {
        // DLE_SBZ2_Blocks (_inc/DynamicLevelEvents.asm:705-714) lays the floor
        // before Sonic can cross the gap. A hosted runway keeps its own trigger.
        int camX = camera().getX() & 0xFFFF;
        if (LevelFrameRuntimeAccess.enteringEncounter(levelManager())) {
            camX = LevelFrameRuntimeAccess.bossTriggerX(levelManager()) & 0xFFFF;
        } else if (LevelFrameRuntimeAccess.usesWideEventWindow(camera())) {
            // The signpost holds the original window until the results open the corridor.
            camX = Math.min(camera().getMaxX() & 0xFFFF, LevelFrameRuntimeAccess.eventTriggerX(camera()) & 0xFFFF);
        }

        // cmpi.w #boss_sbz2_x-$1A0,(v_screenposx).w = 0x1EB0
        if (camX < (BOSS_SBZ2_X - 0x1A0)) {
            return; // locret_7298
        }

        // ROM: Spawn collapsing floor object (FalseFloor / Object 0x83)
        LevelManager lm = levelManager();
        ObjectSpawn floorSpawn = new ObjectSpawn(
                BOSS_SBZ2_X + 0x30, BOSS_SBZ2_Y + 0xC0,
                Sonic1ObjectIds.FALSE_FLOOR, 0, 0, false, 0);
        lm.getObjectManager().addDynamicObject(
                new Sonic1FalseFloorInstance(floorSpawn));
        requestSonic1Plc(30);

        // addq.b #2,(v_dle_routine).w
        eventRoutine += 2;
    }

    /**
     * DLE_SBZ2boss2 (routine 4): Eggman spawn trigger.
     * When camera X reaches boss_sbz2_x - 0xF0 (0x1F60), spawns the boss
     * and sets f_lockscreen. Then falls through to lock left boundary.
     */
    private void updateSBZ2Boss2() {
        int camX = camera().getX() & 0xFFFF;

        // cmpi.w #boss_sbz2_x-$F0,(v_screenposx).w = 0x1F60
        if (camX >= (BOSS_SBZ2_X - 0xF0)) {
            // ROM: Spawn Eggman cutscene object (ScrapEggman / Object 0x82)
            LevelManager lm = levelManager();
            ObjectSpawn eggSpawn = new ObjectSpawn(
                    BOSS_SBZ2_X + 0x110, BOSS_SBZ2_Y + 0x94,
                    Sonic1ObjectIds.SCRAP_EGGMAN, 0, 0, false, 0);
            lm.getObjectManager().addDynamicObject(
                    new Sonic1ScrapEggmanInstance(eggSpawn));

            // addq.b #2,(v_dle_routine).w
            eventRoutine += 2;
            gameState().setCurrentBossId(Sonic1ObjectIds.SCRAP_EGGMAN);
        }

        // loc_72B0: ROM: f_lockscreen = 1 — gates the 64px right boundary extension in Sonic_LevelBound. Does NOT modify v_limitright2.

        // Fall through to loc_72C2: lock left boundary
        lockLeftBoundary();
    }

    /**
     * DLE_SBZ2end (routine 6): Post-boss state.
     * If camera X is past boss_sbz2_x, does nothing (rts).
     * Otherwise, locks left boundary.
     */
    private void updateSBZ2End() {
        // DLE_SBZ2_End / DLE_SBZ2_SetBoundary (_inc/DynamicLevelEvents.asm:737-745)
        // uses the left edge as a wall. In a wide view anchor that wall to the
        // bridge instead. The normal player boundary works at every height.
        if (CameraPresentationAccess.width(camera()) > SimulationViewport.NATIVE_WIDTH
                && levelManager().getObjectManager().activeObjectsOfType(Sonic1ScrapEggmanInstance.class)
                        .stream().anyMatch(Sonic1ScrapEggmanInstance::closesBridge)) {
            int left = Sonic1ScrapEggmanInstance.BRIDGE_LEFT;
            eventRoutine += 2; // Stop ratcheting this wall with the picture.
            closeBehindPartners();
            if (camera().getMinX() > left) camera().setMinX((short) left);
            NativeViewportFraming.shutEntrance(camera(), left, Math.min(left, camera().getX()));
            return;
        }

        int camX = camera().getX() & 0xFFFF;

        // cmpi.w #boss_sbz2_x,(v_screenposx).w
        if (camX >= BOSS_SBZ2_X) {
            return; // past boss X: don't lock left
        }

        // loc_72C2
        lockLeftBoundary();
    }

    private void closeBehindPartners() {
        int left = Sonic1ScrapEggmanInstance.BRIDGE_LEFT;
        // Sonic_LevelBound adds 16 to the left limit. Keep each late runner's
        // approach open until they clear the wall, then close it behind them.
        boolean waiting = false;
        for (var partner : participants(null)) {
            var cpu = partner.getCpuController();
            if (cpu == null) continue;
            boolean outside = partner.getCentreX() < left + 16;
            waiting |= outside;
            cpu.setLevelBounds(outside ? cpu.getMinXBound(camera().getMinX()) : left, null, null);
        }
        if (!waiting) eventRoutine += 2;
    }

    // ---- SBZ Act 3 (DLE_SBZ3) ----

    /**
     * DLE_SBZ3: Zone transition from SBZ3 (LZ-themed) to Final Zone.
     * When camera X >= 0xD00 and Sonic's Y position < 0x18 (reached top
     * of the level), triggers a zone transition to FZ.
     *
     * Note: ROM treats SBZ3 as LZ act 3 (id_SBZ << 8 + 2).
     */
    private void updateAct3() {
        // Guard: ROM sets f_restart which immediately restarts on the next
        // frame. Our transition is fade-coordinated (async), so we must
        // prevent re-requesting across the frames until the fade completes.
        if (fzTransitionRequested) {
            return;
        }

        // DLE_SBZ3 (_inc/DynamicLevelEvents.asm:271-275) tests the original
        // window while Sonic is above the spring. The wide left edge can stay below $D00.
        int camX = LevelFrameRuntimeAccess.eventTriggerX(camera()) & 0xFFFF;
        if (camX < 0xD00) {
            return; // locret_6F8C
        }

        // cmpi.w #$18,(v_player+obY).w - check if Sonic reached top of level
        short playerY = camera().getFocusedSprite().getCentreY();
        int playerYUnsigned = playerY & 0xFFFF;
        if (playerYUnsigned >= 0x18) {
            return; // locret_6F8C
        }

        fzTransitionRequested = true;

        // ROM: move.b #1,(f_playerctrl).w - lock player controls
        lockPlayersForTransition(camera().getFocusedSprite());

        // ROM: clr.b (v_lastlamp).w - checkpoint cleared by requestZoneAndAct
        // ROM: move.w #(id_SBZ<<8)+2,(v_zone).w - FZ is zone 6 act 0 in our engine
        // ROM: move.w #1,(f_restart).w - restart level
        // DLE_SBZ3 (_inc/DynamicLevelEvents.asm:271-283) is SBZ3's exit; an isolated act
        // completes here instead of restarting into FZ.
        LevelManager lm = levelManager();
        com.openggf.level.objects.NativeLevelExitInternalAccess.exitAct(
                lm.getObjectManager().getObjectServices(),
                () -> {
                    com.openggf.game.save.SessionSaveRequests.requestLevelExitSave(
                            Sonic1ZoneConstants.ZONE_FZ, 0);
                    lm.requestZoneAndAct(Sonic1ZoneConstants.ZONE_FZ, 0);
                });
    }

    // ---- Final Zone (DLE_FZ) ----

    /**
     * DLE_FZ: 5-routine state machine for Final Zone boss sequence.
     * Dispatches to routines 0, 2, 4, 6, 8 based on eventRoutine.
     * Routines 0, 2, 4, 8 all fall through to lock left boundary.
     */
    private void updateFinalZone() {
        switch (eventRoutine) {
            case 0 -> updateFZMain();       // DLE_FZmain
            case 2 -> updateFZBoss();       // DLE_FZboss
            case 4 -> updateFZEnd();        // DLE_FZend
            case 6 -> { /* locret_7322: rts - do nothing */ }
            case 8 -> updateFZEnd2();       // DLE_FZend2
        }
    }

    /**
     * DLE_FZmain (routine 0): Pre-boss art loading trigger.
     * When camera X reaches boss_fz_x - 0x308 (0x2148), loads boss
     * patterns and advances to routine 2. Always locks left boundary.
     */
    private void updateFZMain() {
        int camX = NativeViewportFraming.nativeX(camera()) & 0xFFFF;

        // DLE_FZ_Main through DLE_FZ_Arena (_inc/DynamicLevelEvents.asm:763-801)
        // leave a small range between the final ratchet and the act limit.
        NativeViewportFraming.approachArena(camera(), BOSS_FZ_X, camera().getMaxX());

        // cmpi.w #boss_fz_x-$308,(v_screenposx).w = 0x2148
        if (camX >= (BOSS_FZ_X - 0x308)) {
            // addq.b #2,(v_dle_routine).w
            eventRoutine += 2;
            requestSonic1Plc(31);
        }

        // loc_72F4: bra.s loc_72C2 - lock left boundary
        camera().setMinX(bossWallX());
    }

    /**
     * DLE_FZboss (routine 2): Boss spawn trigger.
     * When camera X reaches boss_fz_x - 0x150 (0x2300), spawns the FZ
     * boss and locks the camera(). Always locks left boundary.
     */
    private void updateFZBoss() {
        int camX = NativeViewportFraming.nativeX(camera()) & 0xFFFF;

        // cmpi.w #boss_fz_x-$150,(v_screenposx).w = 0x2300
        if (camX >= (BOSS_FZ_X - 0x150)) {
            // ROM: Spawn FZ boss (Object 0x85)
            LevelManager lm = levelManager();
            ObjectSpawn bossSpawn = new ObjectSpawn(
                    BOSS_FZ_X + 0x160, BOSS_FZ_Y + 0x80,
                    Sonic1ObjectIds.FZ_BOSS, 0, 0, false, 0);
            lm.getObjectManager().addDynamicObject(new Sonic1FZBossInstance(bossSpawn));
            gameState().setCurrentBossId(Sonic1ObjectIds.FZ_BOSS);

            // addq.b #2,(v_dle_routine).w
            eventRoutine += 2;

            // ROM: move.b #1,(f_lockscreen).w — prevents right boundary from
            // extending further, but does NOT cap it to current camera X.
            // The left boundary already creates a one-way rightward
            // scroll, and the level's natural right boundary constrains the camera().
        }

        // bra.s loc_72C2 - lock left boundary
        camera().setMinX(bossWallX());
    }

    /**
     * DLE_FZend (routine 4): Post-boss advancement.
     * When camera X passes boss_fz_x, advances to routine 6.
     * Always locks left boundary.
     */
    private void updateFZEnd() {
        int camX = NativeViewportFraming.nativeX(camera()) & 0xFFFF;

        // cmpi.w #boss_fz_x,(v_screenposx).w
        if (camX >= BOSS_FZ_X) {
            // addq.b #2,(v_dle_routine).w
            eventRoutine += 2;
        }

        // loc_7320: bra.s loc_72C2 - lock left boundary
        camera().setMinX(bossWallX());
    }

    /**
     * DLE_FZend2 (routine 8): Final state - lock left boundary.
     */
    private void updateFZEnd2() {
        // bra.s loc_72C2
        camera().setMinX(bossWallX());
    }

    // ---- Shared helpers ----

    /**
     * loc_72C2: Lock left camera boundary to current position.
     * Used by the SBZ2 cutscene. Final Zone reads the native boss camera.
     * ROM: move.w (v_screenposx).w,(v_limitleft2).w
     */
    private void lockLeftBoundary() {
        // A wide picture can start left of a shut entrance. Copying it there would open the act behind.
        if (LevelFrameRuntimeAccess.enteringEncounter(levelManager()) && camera().getX() < camera().getMinX()) return;
        camera().setMinX(camera().getX());
    }
}
