package openggf.bossrush;

import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;

import java.util.List;

record BossRushEncounter(String id, String name, String gameId, int zone, int act, int apparentAct,
                         Arrival arrival, Departure departure, Tier tier) {
    // S2's foreground layout columns are 128 px wide and the native viewport is 320 px.
    static final int REPEAT_WIDTH = 0x80;
    private static final int NATIVE_SCREEN_WIDTH = 320;
    private static final int MAX_VIEWPORT_WIDTH = 800;
    // Sonic_Boundary clamps the player's centre to Camera_Max_X_pos + $128 during the fight.
    private static final int LOCKED_RIGHT_WALL = 0x128;
    private static final int HTZ_EXIT_BANK_X = 0x3090;

    // Engine zone/act indices. Each approach starts facing right (the stock level-load facing).
    // HTZ and OOZ start on solid ground with room to jump across their approach gaps.
    // The native arena events own the camera throughout the run.
    static List<BossRushEncounter> sonic2() {
        return List.of(
                zone("EHZ", "Emerald Hill", 0, 1, new Arrival(0x2980, 0x042C, 0x28E0, 0x81),
                        exit(0x28F0, 0x2940, 0x2900)),
                zone("CPZ", "Chemical Plant", 1, 1, new Arrival(0x2AA8, 0x04EC, 0x2A08, 0x8C),
                        exit(0x2A20, 0x2A20, 0x2AD0)),
                zone("ARZ", "Aquatic Ruin", 2, 1, new Arrival(0x2898, 0x0463, 0x27F8, 0x86),
                        exit(0x2A40, 0x2A40, 0x2AC0)),
                zone("CNZ", "Casino Night", 3, 1, new Arrival(0x2918, 0x06EC, 0x2878, 0x83),
                        exit(0x2860, 0x28E0, 0x2970)),
                // Stitch once the player reaches the right bank of the lava trench. The
                // $0504 grass surface suits the native arena's $0478-$0480 camera bounds.
                zone("HTZ", "Hill Top", 4, 1, new Arrival(0x2EC0, 0x0510, 0x2E20, 0x94),
                        exit(0x2EE0, 0x2F5E, HTZ_EXIT_BANK_X, HTZ_EXIT_BANK_X)),
                zone("MCZ", "Mystic Cave", 5, 1, new Arrival(0x2178, 0x066C, 0x20D8, 0x84),
                        exit(0x20F0, 0x20F0, 0x21C0)),
                zone("OOZ", "Oil Ocean", 6, 1, new Arrival(0x28C0, 0x024C, 0x2820, 0x8F),
                        exit(0x2880, 0x28C0, 0x2980)),
                zone("MTZ", "Metropolis", 7, 2, new Arrival(0x2B08, 0x04AC, 0x2A68, 0x82), null));
    }

    private static BossRushEncounter zone(String id, String name, int zone, int act, Arrival arrival, Departure departure) {
        return new BossRushEncounter(id, name, BossRushSettings.GAME_SET, zone, act, act, arrival, departure, Tier.ZONE);
    }

    private static Departure exit(int arenaMin, int arenaMax, int sourceX) {
        return exit(arenaMin, arenaMax, sourceX, 0);
    }

    private static Departure exit(int arenaMin, int arenaMax, int sourceX, int minPlayerX) {
        int left = Math.floorDiv(arenaMin, REPEAT_WIDTH) * REPEAT_WIDTH;
        int wrapCameraX = arenaMax + 2 * REPEAT_WIDTH;
        int right = Math.ceilDiv(wrapCameraX + MAX_VIEWPORT_WIDTH, REPEAT_WIDTH) * REPEAT_WIDTH;
        return new Departure(arenaMax, minPlayerX, REPEAT_WIDTH, new RunHandle.Runway(sourceX, 16, left, right, wrapCameraX));
    }

    RunSpec spec(BossRushSettings.Character character) {
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        return new RunSpec(gameId, zone, act, character.code, policy, RunArea.entryAt(arrival.x(), arrival.y()));
    }

    boolean started(RunStep step) {
        return step.bossArenaActive();
    }

    boolean finished(RunStep step) {
        return step.bossDefeated();
    }

    RunHandle.Destination target() {
        return new RunHandle.Destination(gameId, destination(), apparentAct);
    }

    RunHandle.Encounter destination() {
        return new RunHandle.Encounter(zone, act, arrival.x(), arrival.y(), arrival.musicId());
    }

    // The reference camera is for a player running right in the 320-pixel viewport.
    // The actual install translates the source camera by the same offset as the player.
    record Arrival(int x, int y, int cameraX, int musicId) { }

    record Departure(int lockedCameraMaxX, int minPlayerX, int repeatWidth, RunHandle.Runway runway) {
        boolean released(RunStep step, RunHandle.Viewport view) {
            // Current_Boss_ID remains set until level load. During escape the boss
            // widens the native bounds. The viewport can scroll past its old limit,
            // or the player can pass the old wall even in a wider presentation.
            int playerX = step.player().centreX();
            return playerX >= minPlayerX
                    && (view.left() > lockedCameraMaxX || playerX > lockedCameraMaxX + LOCKED_RIGHT_WALL);
        }

        int arenaRight() {
            return lockedCameraMaxX + NATIVE_SCREEN_WIDTH;
        }
    }

    enum Tier { ZONE }
}
