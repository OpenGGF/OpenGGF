package openggf.bossrush;

import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunSpec;
import com.openggf.mods.run.RunStep;

import java.util.List;

record BossRushEncounter(String id, int zone, int act, RunArea entry, Tier tier) {
    // Engine zone/act indices. Each approach starts facing right (the stock level-load facing).
    // HTZ and OOZ start on solid ground with room to jump across their approach gaps.
    // The native arena events own the camera throughout the run.
    static List<BossRushEncounter> sonic2() {
        return List.of(
                zone("EHZ", 0, 1, 0x2980, 0x042C),
                zone("CPZ", 1, 1, 0x2AA8, 0x04EC),
                zone("ARZ", 2, 1, 0x2898, 0x0463),
                zone("CNZ", 3, 1, 0x2918, 0x06EC),
                zone("HTZ", 4, 1, 0x2EC0, 0x0510),
                zone("MCZ", 5, 1, 0x2178, 0x066C),
                zone("OOZ", 6, 1, 0x28C0, 0x024C),
                zone("MTZ", 7, 2, 0x2B08, 0x04AC));
    }

    private static BossRushEncounter zone(String id, int zone, int act, int x, int y) {
        return new BossRushEncounter(id, zone, act, RunArea.entryAt(x, y), Tier.ZONE);
    }

    RunSpec spec(BossRushSettings.Character character) {
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        return new RunSpec("s2", zone, act, character.code, policy, entry);
    }

    boolean started(RunStep step) {
        return step.bossArenaActive();
    }

    boolean finished(RunStep step) {
        return step.bossDefeated();
    }

    enum Tier { ZONE }
}
