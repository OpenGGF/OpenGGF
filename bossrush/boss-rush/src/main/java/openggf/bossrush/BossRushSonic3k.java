package openggf.bossrush;

import com.openggf.mods.run.RunHandle;
import openggf.bossrush.BossRushEncounter.Arrival;
import openggf.bossrush.BossRushEncounter.Departure;
import openggf.bossrush.BossRushEncounter.Tier;
import openggf.bossrush.BossRushSettings.Character;

import java.util.List;

/** Entry coordinates mark decoded, walkable terrain before the native arena event. */
final class BossRushSonic3k {
    private BossRushSonic3k() { }

    static List<BossRushEncounter> island(Character character) {
        boolean knuckles = character == Character.KNUCKLES;
        return List.of(
                // The fire transition has changed the map, not the act shown by the HUD.
                // AIZ2_KnuxResize2 (sonic3k.asm:39218-39240), AIZ2_SonicResize2 (sonic3k.asm:39107-39132).
                knuckles ? fight("AIZ1K", "Angel Island 1", 0, 1, 0, 0x0F50, 0x47A, 1,
                        out(0x10C0, 0x1180, 0x0D00, 0x1800, 0x500), Tier.MINI)
                        : fight("AIZ1", "Angel Island 1", 0, 1, 0, 0x0F60, 0x2FB, 1,
                        out(0x10C0, 0x1100, 0x0D00, 0x1800, 0x360), Tier.MINI),
                // Obj_AIZEndBoss (sonic3k.asm:138067-138112), after the ship loop.
                knuckles ? fight("AIZ2K", "Angel Island 2", 0, 1, 1, 0x40A0, 0x67A, 2,
                        out(0x4200, 0x4200, 0x3D00, 0x4800, 0x690), Tier.ZONE)
                        : fight("AIZ2", "Angel Island 2", 0, 1, 1, 0x4830, 0x1F9, 2,
                        out(0x4980, 0x4980, 0x4500, 0x4C80, 0x210, 128), Tier.ZONE),
                // Obj_HCZMiniboss (sonic3k.asm:139294-139337) admits the drop from the ledge.
                fight("HCZ1", "Hydrocity 1", 1, 0, 0, 0x3550, 0x3EC, 3,
                        out(0x3680, 0x3700, 0x3300, 0x3800, 0x700), Tier.MINI),
                // Obj_HCZEndBoss (sonic3k.asm:140848-140874) uses the upper room for Knuckles.
                knuckles ? fight("HCZ2K", "Hydrocity 2", 1, 1, 1, 0x44F0, 0x36C, 4,
                        out(0x4590, 0x4600, 0x4200, 0x4800, 0x380), Tier.ZONE)
                        : fight("HCZ2", "Hydrocity 2", 1, 1, 1, 0x3F10, 0x7EC, 4,
                        out(0x4050, 0x4100, 0x3C00, 0x4600, 0x800), Tier.ZONE),
                // Obj_MGZMiniboss (sonic3k.asm:184909-184940).
                fight("MGZ1", "Marble Garden 1", 2, 0, 0, 0x2C80, 0xEBC, 5,
                        out(0x2E00, 0x2E80, 0x2B00, 0x3000, 0xED0), Tier.MINI),
                // Obj_MGZEndBossKnux (sonic3k.asm:143063-143087), MGZ2_Resize (sonic3k.asm:39384-39458).
                knuckles ? fight("MGZ2K", "Marble Garden 2", 2, 1, 1, 0x3C00, 0x07C, 6,
                        out(0x3D78, 0x3E80, 0x3A00, 0x4000, 0xF0), Tier.ZONE)
                        : fight("MGZ2", "Marble Garden 2", 2, 1, 1, 0x3C00, 0x73C, 6,
                        out(0x3C80, 0x3C00, 0x3900, 0x4000, 0x750), Tier.ZONE),
                // Obj_CNZMiniboss (sonic3k.asm:144893-144917), Obj_CNZEndBoss (sonic3k.asm:145866-145897).
                fight("CNZ1", "Carnival Night 1", 3, 0, 0, 0x31B0, 0x22C, 7,
                        out(0x3260, 0x3280, 0x2E00, 0x3800, 0x300), Tier.MINI),
                fight("CNZ2", "Carnival Night 2", 3, 1, 1, 0x4780, 0x2EC, 8,
                        out(0x47E0, 0x4880, 0x4500, 0x4C00, 0x300), Tier.ZONE),
                // Obj_ICZMiniboss (sonic3k.asm:149714-149750), on the reloaded second map.
                knuckles ? fight("ICZ1K", "IceCap 1", 5, 1, 0, 0x690, 0x96E, 11,
                        out(0x6F0, 0x730, 0x300, 0xD00, 0x980), Tier.MINI)
                        : fight("ICZ1", "IceCap 1", 5, 1, 0, 0x630, 0x370, 11,
                        out(0x6F0, 0x730, 0x300, 0xD00, 0x380), Tier.MINI),
                // Obj_ICZEndBoss (sonic3k.asm:150646-150680).
                fight("ICZ2", "IceCap 2", 5, 1, 1, 0x43B0, 0x6B0, 12, 128,
                        out(0x4390, 0x44B0, 0x4100, 0x4900, 0x6C0), Tier.ZONE),
                // Obj_LBZMinibossBoxKnux (sonic3k.asm:192641-192674) dispatches two machines.
                // Obj_LBZMinibossBox (sonic3k.asm:192461-192487) dispatches one.
                knuckles ? fight("LBZ1K", "Launch Base 1", 6, 0, 0, 0x3C80, 0x96C, 13, 128,
                        out(0x3C80, 0x3DC0, 0x3900, 0x4300, 0xA00), Tier.MINI)
                        : fight("LBZ1", "Launch Base 1", 6, 0, 0, 0x3D80, 0x1EC, 13,
                        out(0x3EA0, 0x3DA0, 0x3B00, 0x4500, 0x200, 64), Tier.MINI),
                // Obj_LBZFinalBossKnux (sonic3k.asm:152572-152619) starts at the second machine.
                // Obj_LBZEndBoss (sonic3k.asm:153420-153453) carries Sonic and Tails there.
                knuckles ? fight("LBZ2K", "Launch Base 2", 6, 1, 1, 0x4330, 0x3CC, 14, 192, null, Tier.ZONE)
                        : fight("LBZ2", "Launch Base 2", 6, 1, 1, 0x38D0, 0x5EC, 14, null, Tier.ZONE),
                // Obj_LBZFinalBoss2 (sonic3k.asm:154305-154358) follows the Knuckles fight.
                // Obj_LBZFinalBoss1 (sonic3k.asm:152006-152036) ends the normal route.
                linked(knuckles ? "BIGARM" : "BEAM", knuckles ? "Big Arm" : "Beam Rocket", 6,
                        knuckles ? out(0x4300, 0x4380, 0x4000, 0x4D00, 0x3E0)
                                : out(0x4390, 0x44A0, 0x4000, 0x4D00, 0x720), Tier.ZONE));
    }

    static List<BossRushEncounter> battery() {
        return List.of(
                // Obj_FBZMiniboss (sonic3k.asm:146831-146856) owns the cage fight.
                fight("FBZ1", "Flying Battery 1", 4, 0, 0, 0x2D40, 0x5EC, 9,
                        out(0x2E60, 0x2E00, 0x2A00, 0x3400, 0x600, 128), Tier.MINI),
                // Obj_FBZ2Subboss (sonic3k.asm:148098-148126) leaves the live escape corridor.
                fight("FBZ2", "Laser", 4, 1, 1, 0x2910, 0x66C, 10, null, Tier.SPECIAL),
                // Obj_FBZEndBoss (sonic3k.asm:148766-148798).
                linked("HANG", "Flying Battery 2", 4, out(0x2F00, 0x2C00, 0x2800, 0x3600, 0x680), Tier.ZONE));
    }

    private static BossRushEncounter fight(String id, String name, int zone, int act, int apparentAct,
                                            int x, int y, int music, Departure exit, Tier tier) {
        return fight(id, name, zone, act, apparentAct, x, y, music, 0, exit, tier);
    }

    private static BossRushEncounter fight(String id, String name, int zone, int act, int apparentAct,
                                            int x, int y, int music, int leadIn, Departure exit, Tier tier) {
        return new BossRushEncounter(id, name, "s3k", zone, act, apparentAct,
                new Arrival(x, y, x - 160, music, leadIn), exit, tier);
    }

    private static BossRushEncounter linked(String id, String name, int zone, Departure exit, Tier tier) {
        return new BossRushEncounter(id, name, "s3k", zone, 1, 1, null, exit, tier);
    }

    private static Departure out(int lock, int source, int left, int right, int row) {
        return out(lock, source, left, right, row, 16);
    }

    private static Departure out(int lock, int source, int left, int right, int row, int width) {
        int wrap = Math.min(right - 320, lock + 384);
        return new Departure(lock, 0, new RunHandle.Runway(
                source, width, left, right, wrap, row), 128, true);
    }
}
