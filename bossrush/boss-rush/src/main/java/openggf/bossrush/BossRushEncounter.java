package openggf.bossrush;

import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;

import java.util.List;

record BossRushEncounter(String id, String name, String gameId, int zone, int act, int apparentAct, Arrival arrival,
                         Departure departure, Tier tier, int minimumRings) {
    BossRushEncounter(String id, String name, String gameId, int zone, int act, int apparentAct,
                      Arrival arrival, Departure departure, Tier tier) {
        this(id, name, gameId, zone, act, apparentAct, arrival, departure, tier, 0);
    }

    // S2's foreground layout columns are 128 px wide and the native viewport is 320 px.
    static final int REPEAT_WIDTH = 0x80;
    private static final int NATIVE_SCREEN_WIDTH = 320;
    private static final int MAX_VIEWPORT_WIDTH = 800;
    // Sonic_Boundary clamps the player's centre to Camera_Max_X_pos + $128 during the fight.
    private static final int LOCKED_RIGHT_WALL = 0x128;

    // A runway uses the complete bank under the signpost or capsule
    // wherever the stage has one. The row locates its surface, including
    // shallow verges. Leave the ground cover and both collision paths intact.
    // The native triggers are DLE_* in _inc/DynamicLevelEvents.asm. These are
    // approach positions on the outgoing side of each camera threshold.
    static List<BossRushEncounter> sonic1() {
        return List.of(
                // DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-190).
                first("GHZ", "Green Hill", 0, 2, new Arrival(0x29F0, 0x3AC, 0x2950, 0x81),
                        strip(0x2960, 0x2B00, 0x2900, 0x3000, 0x2B00).floor(0x3C0).extendFrom(0x2B00), Tier.ZONE),
                // DLE_MZ3_Boss (_inc/DynamicLevelEvents.asm:445-471).
                first("MZ", "Marble", 1, 2, new Arrival(0x16A0, 0x287, 0x1600, 0x83),
                        // Keep the grassy slope at $1A00. The flat bank at $1900
                        // joins its far edge without cutting off the raised grass.
                        new Departure(0x1800, 0x18E0,
                                new RunHandle.Runway(0x1900, 256, 0x1700, 0x1C00, 0x1A00, 0x2C0),
                                256, false).extendFrom(0x1B00), Tier.ZONE),
                // DLE_SYZ3_Main (_inc/DynamicLevelEvents.asm:603-635) installs the floor before the ship.
                first("SYZ", "Spring Yard", 2, 2, new Arrival(0x2BC0, 0x54D, 0x2B20, 0x85, 256),
                        strip(0x2C00, 0x2E00, 0x2B00, 0x3100, 0x2E00).floor(0x560), Tier.ZONE),
                // DLE_LZ3 (_inc/DynamicLevelEvents.asm:225-264). The chase starts below the shaft.
                first("LZ", "Labyrinth", 3, 2, new Arrival(0x1D18, 0x5EC, 0x1C78, 0x82),
                        resolved(0x1E20, 0x2000, 0x1D00, 0x2300, 0x2000, 256).floor(0x100), Tier.SPECIAL),
                // DLE_SLZ3_Main (_inc/DynamicLevelEvents.asm:513-542).
                // The map ends at $2300, so the widest picture's repeat needs the room at $1E00 too.
                first("SLZ", "Star Light", 4, 2, new Arrival(0x1FF0, 0x2CC, 0x1F50, 0x84, 256),
                        // The map ends at $2300. Keep a whole $100 repeat before the widest wrap.
                        strip(0x2000, 0x2000, 0x1E00, 0x2300, 0x2180).floor(0x2E0), Tier.ZONE),
                // Got_SBZ2_Boundary (_incObj/3A Got Through Card.asm:269-276) has opened the corridor.
                first("SBZ", "Scrap Brain", 5, 1, new Arrival(0x1FA0, 0x5AC, 0x1F00, 0x8D),
                        resolved(0x2050, 0x2100, 0x1F00, 0x2700, 0x2200, 256).floor(0x5C0), Tier.SPECIAL),
                // DLE_FZ_Main (_inc/DynamicLevelEvents.asm:763-796).
                first("FZ", "Final Zone", 6, 0, new Arrival(0x2320, 0x5AC, 0x2280, 0x8D),
                        resolved(0x2460, 0x2100, 0x2300, 0x2A00, 0x2600, 256).floor(0x5C0), Tier.FINAL));
    }

    private static BossRushEncounter first(String id, String name, int zone, int act, Arrival arrival,
                                            Departure departure, Tier tier) {
        return new BossRushEncounter(id, name, "s1", zone, act, act, arrival, departure, tier);
    }

    // Engine zone/act indices. Each approach starts facing right (the stock level-load facing).
    // HTZ and OOZ start on solid ground with room to jump across their approach gaps.
    // The native arena events own the camera throughout the run.
    static List<BossRushEncounter> sonic2() {
        return List.of(
                zone("EHZ", "Emerald Hill", 0, 1, new Arrival(0x28A0, 0x042D, 0x2800, 0x81),
                        exit(0x28F0, 0x2940, 0x2B00, 0x440).extendFrom(0x2B00)),
                zone("CPZ", "Chemical Plant", 1, 1, new Arrival(0x2AA8, 0x04EC, 0x2A08, 0x8C, 256),
                        exit(0x2A20, 0x2A20, 0x2C80, 0x500).extendFrom(0x2B00)),
                zone("ARZ", "Aquatic Ruin", 2, 1, new Arrival(0x2898, 0x0463, 0x27F8, 0x86),
                        exit(0x2A40, 0x2A40, 0x2B80, 0x4D0).extendFrom(0x2B80)),
                // Past $2A00, LevEvents_CNZ2_Routine4 (s2.asm:21593-21602)
                // raises the camera bottom to $5D0. If the escape takes the
                // runner that far, repeat the bank under the capsule at $2BB8.
                // The bowl at $700 is now below the death plane ($5D0 + $E0).
                zone("CNZ", "Casino Night", 3, 1, new Arrival(0x2918, 0x06EC, 0x2878, 0x83, 256),
                        exit(0x2860, 0x28E0, 0x2900, 0x700).upperDeck(0x2B80, REPEAT_WIDTH, 0x680)),
                // The first grass bank after the lava is $3080/$0504.
                // The capsule is up a slope past the scroll change in
                // LevEvents_HTZ2_Routine9 (s2.asm:21293-21309).
                // A hurt runner can reach the same X below the bank. Let them
                // jump out before replacing the terrain under the camera.
                zone("HTZ", "Hill Top", 4, 1, new Arrival(0x2EC0, 0x0510, 0x2E20, 0x94),
                        exit(0x2EE0, 0x2F5E, 0x3080, 0x500, new ExitBank(0x3090, 0x504)).extendFrom(0x3100)),
                zone("MCZ", "Mystic Cave", 5, 1, new Arrival(0x2178, 0x066C, 0x20D8, 0x84, 256),
                        exit(0x20F0, 0x20F0, 0x2280, 0x680)),
                zone("OOZ", "Oil Ocean", 6, 1, new Arrival(0x28C0, 0x024C, 0x2820, 0x8F, 128),
                        exit(0x2880, 0x28C0, 0x2A80, 0x260)),
                zone("MTZ", "Metropolis", 7, 2, new Arrival(0x2B08, 0x04AC, 0x2A68, 0x82, 256),
                        exit(0x2AB0, 0x2AB0, 0x2C80, 0x4C0)),
                // LevEvents_WFZ_Routine5 (s2.asm:20681-20692) queues the case art.
                zone("WFZ", "Wing Fortress", 9, 0, new Arrival(0x2B10, 0x4EC, 0x2A70, 0x90, 128),
                        resolved(0x2AE0, 0x2B00, 0x2980, 0x3100, 0x2C80, 128).floor(0x500)),
                // LevEvents_DEZ_Routine1 and LevEvents_DEZ_Routine3 (s2.asm:21698-21731).
                zone("DEZ1", "Silver Sonic", 10, 0, new Arrival(0x0170, 0x12C, 0xD0, 0x87),
                        exit(0x224, 0x224, 0x0180, 0x180)),
                new BossRushEncounter("DEZ2", "Death Egg Robot", "s2", 10, 0, 0,
                        null, // The live corridor is the only entrance.
                        resolved(0x740, 0x700, 0x600, 0xD00, 0x900, 128).floor(0x180), Tier.FINAL));
    }

    private static BossRushEncounter zone(String id, String name, int zone, int act, Arrival arrival, Departure departure) {
        return new BossRushEncounter(id, name, "s2", zone, act, act, arrival, departure, Tier.ZONE);
    }

    private static Departure exit(int arenaMin, int arenaMax, int sourceX, int row) {
        return exit(arenaMin, arenaMax, sourceX, row, new ExitBank(0));
    }

    private static Departure exit(int arenaMin, int arenaMax, int sourceX, int row, ExitBank bank) {
        int left = Math.floorDiv(arenaMin, REPEAT_WIDTH) * REPEAT_WIDTH;
        int wrapCameraX = arenaMax + 2 * REPEAT_WIDTH;
        int right = Math.ceilDiv(wrapCameraX + MAX_VIEWPORT_WIDTH, REPEAT_WIDTH) * REPEAT_WIDTH;
        return new Departure(arenaMax, bank, new RunHandle.Runway(sourceX, REPEAT_WIDTH, left, right, wrapCameraX, row),
                REPEAT_WIDTH, false, null);
    }

    private static Departure strip(int end, int sourceX, int left, int right, int wrap) {
        return new Departure(end, 0, new RunHandle.Runway(sourceX, 256, left, right, wrap), 256, false);
    }

    static Departure resolved(int end, int sourceX, int left, int right, int wrap, int repeat) {
        return new Departure(end, 0, new RunHandle.Runway(sourceX, repeat, left, right, wrap), repeat, true);
    }

    boolean linked() {
        return arrival == null;
    }

    /** Each linked exit borrows one complete block from this act. */
    void openRestArea(RunHandle handle) {
        if (!linked()) {
            handle.openRunwayStop();
            return;
        }
        switch (id) {
            // loc_39BA4 (s2.asm:78063-78065) and LevEvents_DEZ_Routine3 (s2.asm:21720-21726).
            case "DEZ2" -> handle.openLinkedStop(0x300, 0x180);
            // loc_74086 (sonic3k.asm:154138-154141) releases the lower deck.
            case "BEAM" -> handle.openLinkedStop(0x3800, 0x660);
            // loc_73070 (sonic3k.asm:152619-152624) uses the upper deck.
            case "BIGARM" -> handle.openLinkedStop(0x4380, 0x3E0);
            // loc_70870 (sonic3k.asm:148974-148982) places the capsule over $680.
            // Reuse its deck height in the adjacent repeated $10 bank. The
            // $6A0 laser corridor puts priority tiles in front of the boxes.
            case "HANG" -> handle.openLinkedStop(0x2400, 0x680);
            // loc_58D6E (sonic3k.asm:118081-118100) and loc_7BBE0 (sonic3k.asm:165015-165033).
            case "SUPER" -> handle.openLinkedStop(0x200, 0x4C0);
            // DEZ3_BGDrawArray (sonic3k.asm:120409-120422) draws the walking deck.
            case "CHASE" -> handle.openLinkedStop(0x100, 0xE0);
            default -> throw new IllegalStateException("Missing stop bank before " + name);
        }
    }

    private void requireEntrance() {
        if (linked()) throw new IllegalStateException(name + " requires the preceding fight");
    }

    RunSpec spec(BossRushSettings.Character character) {
        return spec(character, false);
    }

    RunSpec spec(BossRushSettings.Character character, boolean hardBosses) {
        requireEntrance();
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        if (hardBosses) policy = policy.withHardBosses();
        var entry = RunArea.entryAt(arrival.x(), arrival.y(), apparentAct);
        return new RunSpec(gameId, zone, act, character.code, policy, entry);
    }

    boolean started(RunStep step) {
        return step.bossArenaActive();
    }

    boolean finished(RunStep step) {
        return step.bossDefeated();
    }

    RunHandle.Encounter destination() {
        requireEntrance();
        return new RunHandle.Encounter(zone, act, arrival.x(), arrival.y(), arrival.musicId());
    }

    RunHandle.Destination target() {
        return new RunHandle.Destination(gameId, destination(), apparentAct, arrival.leadIn());
    }

    // The reference camera is for a player running right in the 320-pixel viewport.
    // A staged entrance can sit inside the eventual arena. Repeat complete banks
    // before it so even the leftmost wide view clears the previous zone and post.
    // Keep the floor marker, native gates and retry position at the listed entrance.
    record Arrival(int x, int y, int cameraX, int musicId, int leadIn) {
        Arrival(int x, int y, int cameraX, int musicId) {
            this(x, y, cameraX, musicId, 0);
        }
    }

    record ExitBank(int x, int surfaceY, int extensionX) {
        ExitBank(int x, int surfaceY) { this(x, surfaceY, -1); }

        ExitBank(int x) {
            this(x, Integer.MAX_VALUE);
        }

        boolean reached(RunStep step) {
            return step.player().centreX() >= x && step.player().centreY() < surfaceY;
        }
    }

    record Departure(int lockedCameraMaxX, ExitBank bank, RunHandle.Runway runway,
                     int repeatWidth, boolean onResolution, RunHandle.Runway upperDeck) {
        Departure(int lock, int minX, RunHandle.Runway strip, int period, boolean immediate) {
            this(lock, new ExitBank(minX), strip, period, immediate, null);
        }

        Departure upperDeck(int sourceX, int width, int floorY) {
            return new Departure(lockedCameraMaxX, bank, runway, repeatWidth, onResolution,
                    new RunHandle.Runway(sourceX, width, runway.left(), runway.right(), runway.wrapCameraX(), floorY));
        }

        Departure(int lockedCameraMaxX, int minPlayerX, int repeatWidth, RunHandle.Runway runway) {
            this(lockedCameraMaxX, minPlayerX, runway, repeatWidth, false);
        }

        Departure extendFrom(int x) {
            return new Departure(lockedCameraMaxX, new ExitBank(bank.x(), bank.surfaceY(), x),
                    runway, repeatWidth, onResolution, upperDeck);
        }

        Departure floor(int y) {
            return new Departure(lockedCameraMaxX, bank, new RunHandle.Runway(runway.sourceX(),
                    runway.sourceWidth(), runway.left(), runway.right(), runway.wrapCameraX(), y), repeatWidth, onResolution, upperDeck);
        }

        RunHandle.Runway forView(RunHandle.Viewport view) {
            var strip = upperDeck != null && !lowerFloorVisible(view) ? upperDeck : runway;
            int wrap = Math.min(strip.wrapCameraX(), strip.right() - view.width());
            return new RunHandle.Runway(strip.sourceX(), strip.sourceWidth(), strip.left(), strip.right(), wrap, strip.floorY());
        }

        private boolean lowerFloorVisible(RunHandle.Viewport view) {
            return view.top() + view.height() >= runway.floorY() + 8;
        }

        boolean released(RunStep step, RunHandle.Viewport view) {
            if (onResolution) return true;
            // On a two-tier exit, wait for a usable floor before testing the
            // native escape bounds. A jump can briefly hide both surfaces.
            if (upperDeck != null && !lowerFloorVisible(view)
                    && (step.player().centreY() >= upperDeck.floorY() || upperDeck.floorY() - view.top() < 48)) {
                return false;
            }
            // Current_Boss_ID remains set until level load. During escape the boss
            // widens the native bounds. The viewport can scroll past its old limit,
            // or the player can pass the old wall even in a wider presentation.
            int playerX = step.player().centreX();
            return bank.reached(step)
                    && (view.left() > lockedCameraMaxX || playerX > lockedCameraMaxX + LOCKED_RIGHT_WALL);
        }

        int arenaRight() {
            return lockedCameraMaxX + NATIVE_SCREEN_WIDTH;
        }
    }

    enum Tier { MINI, ZONE, FINAL, SPECIAL }
}
