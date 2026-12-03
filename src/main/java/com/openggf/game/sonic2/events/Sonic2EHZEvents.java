package com.openggf.game.sonic2.events;

import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.constants.Sonic2ObjectIds;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.level.objects.ObjectSpawn;

/**
 * Emerald Hill Zone events.
 * ROM: LevEvents_EHZ (s2.asm:20357-20503)
 *
 * Act 1: No dynamic events
 * Act 2: Boss arena boundary changes when reaching end of level
 */
public class Sonic2EHZEvents extends Sonic2ZoneEvents {
    @Override
    public void update(int act, int frameCounter) {
        retryPendingPlc();
        if (act == 0) {
            // Act 1: No dynamic events (ROM: LevEvents_EHZ1 just returns)
            return;
        }

        // Act 2: Boss arena setup
        // ROM: LevEvents_EHZ2 (s2.asm:20363-20503)
        switch (eventRoutine) {
            case 0 -> {
                // Routine 0 (s2.asm:20377-20388): Wait for camera X >= $2780
                if (camera().getX() >= 0x2780) {
                    // ROM: Set minX to current camera X (immediate, prevents backtracking)
                    camera().setMinX(camera().getX());
                    // ROM: Set maxY TARGET to $390 (will ease down to boss arena height)
                    camera().setMaxYTarget((short) 0x390);
                    setSidekickBounds((int) camera().getX(), null, 0x390);
                    eventRoutine += 2;
                }
            }
            case 2 -> {
                // Routine 1 (s2.asm:20396-20411): Wait for camera X >= $28F0
                if (camera().getX() >= 0x28F0) {
                    // ROM: Lock X boundaries immediately for boss arena (not eased)
                    camera().setMinX((short) 0x28F0);
                    camera().setMaxX((short) 0x2940);
                    setSidekickBounds(0x28F0, 0x2940, null);
                    // Mark boss fight active when camera locks (enables tight boundary)
                    gameState().setCurrentBossId(Sonic2ObjectIds.EHZ_BOSS);
                    eventRoutine += 2;
                    bossSpawnDelay = 0;
                    // ROM: Start music fade-out (s2.asm:20404)
                    // Fade runs during the 90-frame spawn delay
                    audio().fadeOutMusic();
                    requestSonic2Plc(Sonic2Constants.PLC_EHZ_BOSS);
                }
            }
            case 4 -> {
                // Routine 2 (s2.asm:20414-20435): Lock floor and spawn boss
                // ROM: Set minY when camera Y reaches $388 (immediate, not eased)
                if (camera().getY() >= 0x388) {
                    camera().setMinY((short) 0x388);
                }
                // ROM: Increment delay every frame, spawn boss at $5A (90) frames
                bossSpawnDelay++;
                if (bossSpawnDelay >= 0x5A) {
                    spawnEHZBoss();
                    eventRoutine += 2;
                    // Start boss music
                    audio().playMusic(Sonic2Music.BOSS.id);
                }
            }
            case 6 -> {
                // LevEvents_EHZ2_Routine4 (s2.asm:20470-20477) follows
                // forward scroll through the rest of the act, including
                // after the boss object has left the screen.
                if (gameState().isBossDefeatedFlag()) {
                    short cameraX = camera().getX();
                    camera().setMinX(cameraX);
                    setSidekickBounds((int) cameraX, (int) camera().getMaxX(), null);
                }
            }
            default -> {
                // No more routines
            }
        }
    }

    /**
     * Spawns the EHZ Act 2 boss.
     * ROM: Creates Object 0x56 at coordinates (0x29D0, 0x0426) with subtype 0x81
     */
    private void spawnEHZBoss() {
        ObjectSpawn bossSpawn = new ObjectSpawn(
                0x29D0, 0x0426, Sonic2ObjectIds.EHZ_BOSS, 0x81, 0, false, 0);
        var objects = levelManager().getObjectManager();
        if (objects != null) {
            // Obj56_Init (s2.asm:63372-63441) allocates its components after
            // the already-occupied body slot.
            objects.createDynamicObjectWithReservedSlot(() -> new Sonic2EHZBossInstance(bossSpawn));
        }
    }
}
