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

    /** Cartridge order. Linked continuations must stay beside their parent. */
    static List<BossRushEncounter> route(Character character) {
        return java.util.stream.Stream.of(island(character), hill(), battery(), desert(),
                heights(character), ending(character)).flatMap(List::stream).toList();
    }

    private static List<BossRushEncounter> island(Character character) {
        boolean knuckles = character == Character.KNUCKLES;
        return List.of(
                // The fire transition has changed the map, not the act shown by the HUD.
                // AIZ2_KnuxResize2 (sonic3k.asm:39218-39240), AIZ2_SonicResize2 (sonic3k.asm:39107-39132).
                knuckles ? fight("AIZ1K", "Angel Island 1", 0, 1, 0, 0x0F50, 0x47A, 1,
                        out(0x10C0, 0x1180, 0x0D00, 0x1800, 0x510), Tier.MINI)
                        : fight("AIZ1", "Angel Island 1", 0, 1, 0, 0x0F60, 0x2FB, 1,
                        out(0x10C0, 0x1100, 0x0D00, 0x1800, 0x360), Tier.MINI),
                // Obj_AIZEndBoss (sonic3k.asm:138067-138112), after the ship loop.
                knuckles ? fight("AIZ2K", "Angel Island 2", 0, 1, 1, 0x40A0, 0x67A, 2,
                        out(0x4200, 0x4200, 0x3D00, 0x4800, 0x690), Tier.ZONE)
                        : fight("AIZ2", "Angel Island 2", 0, 1, 1, 0x4830, 0x1F9, 2,
                        out(0x4980, 0x4980, 0x4500, 0x4C80, 0x210), Tier.ZONE),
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
                        out(0x3D78, 0x3D80, 0x3A00, 0x4000, 0x0F0), Tier.ZONE)
                        : fight("MGZ2", "Marble Garden 2", 2, 1, 1, 0x3C00, 0x73C, 6,
                        out(0x3C80, 0x3E80, 0x3900, 0x4000, 0x750), Tier.ZONE),
                // Obj_CNZMiniboss (sonic3k.asm:144893-144917), Obj_CNZEndBoss (sonic3k.asm:145866-145897).
                // CNZ1 column $3180 (blk $F6, chunk $2C2) is invisible collision over Plane B's
                // CNZ1_BossLevelScroll tunnel (sonic3k.asm:107767-107781); enter on the visible
                // native corridor at $3160 (blk $39) so the join has real floor art and clears
                // the $31E0 wide lock without a lead-in. CNZ2's gate at $4760 (word_6E476,
                // sonic3k.asm:145862-145864) can close with the wide camera still easing in, so
                // extend its entrance by one native bank.
                fight("CNZ1", "Carnival Night 1", 3, 0, 0, 0x3160, 0x22C, 7,
                        out(0x3260, 0x3400, 0x2E00, 0x3800, 0x300), Tier.MINI),
                fight("CNZ2", "Carnival Night 2", 3, 1, 1, 0x4780, 0x2EC, 8, 128,
                        out(0x47E0, 0x4880, 0x4500, 0x4C00, 0x300), Tier.ZONE),
                // Obj_ICZMiniboss (sonic3k.asm:149714-149750), on the reloaded second map.
                knuckles ? fight("ICZ1K", "IceCap 1", 5, 1, 0, 0x690, 0x96E, 11,
                        out(0x6F0, 0x800, 0x300, 0xD00, 0x980), Tier.MINI)
                        : fight("ICZ1", "IceCap 1", 5, 1, 0, 0x630, 0x370, 11,
                        out(0x6F0, 0x700, 0x300, 0xD00, 0x380), Tier.MINI),
                // Obj_ICZEndBoss (sonic3k.asm:150646-150680).
                fight("ICZ2", "IceCap 2", 5, 1, 1, 0x43B0, 0x6B0, 12, 128,
                        out(0x4390, 0x4500, 0x4100, 0x4900, 0x6C0), Tier.ZONE),
                // Obj_LBZMinibossBoxKnux (sonic3k.asm:192641-192674) dispatches two machines.
                // Obj_LBZMinibossBox (sonic3k.asm:192461-192487) dispatches one.
                // word_8CF70 (sonic3k.asm:192636-192638) puts the left wall $C0
                // pixels behind the marker. Two banks clear the whole room.
                knuckles ? fight("LBZ1K", "Launch Base 1", 6, 0, 0, 0x3C80, 0x96C, 13, 256,
                        out(0x3C80, 0x3E00, 0x3900, 0x4300, 0xA00), Tier.MINI)
                        : fight("LBZ1", "Launch Base 1", 6, 0, 0, 0x3D80, 0x1EC, 13,
                        out(0x3EA0, 0x3E00, 0x3B00, 0x4500, 0x200), Tier.MINI),
                // Obj_LBZFinalBossKnux (sonic3k.asm:152572-152619) starts at the second machine.
                // Obj_LBZEndBoss (sonic3k.asm:153420-153453) carries Sonic and Tails there.
                knuckles ? fight("LBZ2K", "Launch Base 2", 6, 1, 1, 0x4330, 0x3CC, 14, 192, null, Tier.ZONE)
                        : fight("LBZ2", "Launch Base 2", 6, 1, 1, 0x38D0, 0x5EC, 14, null, Tier.ZONE),
                // Obj_LBZFinalBoss2 (sonic3k.asm:154305-154358) follows the Knuckles fight.
                // Obj_LBZFinalBoss1 (sonic3k.asm:152006-152036) ends the normal route.
                // The Knuckles arena at $4300 keeps its own $50 deck
                // through the handoff at loc_73070 (sonic3k.asm:152619-152624).
                linked(knuckles ? "BIGARM" : "BEAM", knuckles ? "Big Arm" : "Beam Rocket", 6,
                        knuckles ? out(0x4300, 0x4380, 0x4000, 0x4D00, 0x3E0)
                                : out(0x4390, 0x4400, 0x4000, 0x4D00, 0x720), Tier.ZONE));
    }

    private static List<BossRushEncounter> battery() {
        return List.of(
                // Obj_FBZMiniboss (sonic3k.asm:146831-146856) owns the cage fight.
                fight("FBZ1", "Flying Battery 1", 4, 0, 0, 0x2D40, 0x5EC, 9,
                        out(0x2E60, 0x2E00, 0x2A00, 0x3400, 0x600), Tier.MINI),
                // Obj_FBZ2Subboss (sonic3k.asm:148098-148126) leaves the live escape corridor.
                fight("FBZ2", "Laser", 4, 1, 1, 0x2910, 0x66C, 10, null, Tier.SPECIAL),
                // Obj_FBZEndBoss (sonic3k.asm:148766-148798).
                linked("HANG", "Flying Battery 2", 4, out(0x2F00, 0x2400, 0x2800, 0x3600, 0x680), Tier.ZONE));
    }

    private static List<BossRushEncounter> hill() {
        return List.of(
                // loc_75220 (sonic3k.asm:155704-155717), Obj_MHZEndBoss (sonic3k.asm:156969-156980).
                fight("MHZ1", "Mushroom Hill 1", 7, 0, 0, 0x4210, 0x7AC, 15,
                        out(0x4298, 0x4200, 0x3F00, 0x4600, 0x7C0), Tier.MINI),
                fight("MHZ2", "Mushroom Hill 2", 7, 1, 1, 0x3AE0, 0x2EC, 16,
                        // The walk-off controller at the origin retires with its parent.
                        out(0x4280, 0x4080, 0, 0x4800, 0x340), Tier.ZONE));
    }

    private static List<BossRushEncounter> desert() {
        return List.of(
                // loc_76A42 (sonic3k.asm:157892-157899), loc_776EA (sonic3k.asm:158899-158908).
                fight("SOZ1", "Sandopolis 1", 8, 0, 0, 0x4260, 0x9EC, 17,
                        out(0x4310, 0x1480, 0x3E00, 0x4500, 0xA00), Tier.MINI),
                fight("SOZ2", "Sandopolis 2", 8, 1, 1, 0x5010, 0x72C, 18,
                        out(0x5280, 0x5100, 0x4B00, 0x5A00, 0x740), Tier.ZONE),
                // Obj_LRZMiniboss (sonic3k.asm:160077-160085).
                fight("LRZ1", "Lava Reef 1", 9, 0, 0, 0x2AD0, 0x7B4, 19,
                        // The map ends at $2E00. Act 2's own rocks, lava and crystal cave follow, and the cave repeats.
                        new Departure(0x2C00, 0, new RunHandle.Runway(0x2C00, 128, 0x2000, 0x2E00, 0x2200),
                                128, true), Tier.MINI));
    }

    private static List<BossRushEncounter> heights(Character character) {
        // loc_45B94 (sonic3k.asm:91560-91572) sends Knuckles to the second Sky Sanctuary.
        if (character == Character.KNUCKLES) return List.of(
                // Obj_KnuxFinalBossCrane (sonic3k.asm:166246-166265) brings Mecha Sonic.
                // Keep the native floor from $C0. A repeated lead-in would
                // erase the slow foreground sky sampled by loc_58D6E
                // (sonic3k.asm:118081-118100).
                fight("SSZK", "Mecha Sonic", 10, 1, 1, 0xC0, 0x4AC, 21, null, Tier.ZONE),
                // loc_7BBE0 (sonic3k.asm:165015-165033) restores its collision after the walk.
                linked("SUPER", "Super Mecha Sonic", 10, null, Tier.FINAL));
        return List.of(
                // loc_63C14 (sonic3k.asm:131250-131258) enters the separate boss map.
                // loc_59A9A (sonic3k.asm:119365-119388) opens at the checkpoint before the descent.
                fight("LRZ3", "Lava Reef 2", 22, 0, 0, 0x980, 0x36C, 25, 128,
                        // loc_799E0 (sonic3k.asm:161847-161876) opens the camera to the crystal corridor. The
                        // cooled lava ends one step below it at $D00, and its last column repeats from $E00.
                        new Departure(0xA00, new BossRushEncounter.ExitBank(0xD10, 0x600, 0xE00),
                                new RunHandle.Runway(0xE00, 128, 0xA00, 0x1000, 0xB80), 128, false, null), Tier.ZONE),
                // loc_63D1A (sonic3k.asm:131334-131339) owns the Knuckles encounter.
                fight("HPZ", "Hidden Palace", 22, 1, 1, 0xF30, 0x42C, 20,
                        out(0x10E0, 0x1100, 0xC00, 0x1A00, 0x440), Tier.SPECIAL),
                // sub_575EA (sonic3k.asm:116244-116388) locks the three rooms at different heights.
                // Start the GHZ replica's join at $100 (leadIn 112) so the entire post clears the
                // wide viewport before the $160 camera lock engages.
                fight("SSZG", "Sky Sanctuary 1", 10, 0, 0, 0x170, 0x86C, 21, 112,
                        out(0x160, 0x200, 0, 0x900, 0x880), Tier.MINI),
                fight("SSZM", "Sky Sanctuary 2", 10, 0, 0, 0x1670, 0x42C, 21, 192,
                        out(0x1660, 0x1680, 0x1200, 0x1B00, 0x440), Tier.MINI),
                fight("SSZE", "Mecha Sonic", 10, 0, 0, 0x19C0, 0x66C, 21, 192,
                        out(0x19A0, 0x1A00, 0x1500, 0x1B00, 0x680), Tier.ZONE),
                // Obj_DEZMiniboss (sonic3k.asm:167755-167772), Obj_DEZEndBoss (sonic3k.asm:169639-169660).
                fight("SKDEZ1", "Death Egg 1", 11, 0, 0, 0x34D0, 0x2EC, 22,
                        out(0x36C0, 0x3680, 0x3200, 0x3D00, 0x340), Tier.MINI),
                fight("SKDEZ2", "Death Egg 2", 11, 1, 1, 0x3480, 0x32C, 23, 224,
                        out(0x34E0, 0x3480, 0x3000, 0x3800, 0x340).upperDeck(0x3300, 128, 0x270), Tier.ZONE));
    }

    private static List<BossRushEncounter> ending(Character character) {
        if (character == Character.KNUCKLES) return List.of();
        // loc_7FE74 (sonic3k.asm:171113-171124) walks to the giant.
        // loc_8011E (sonic3k.asm:171379-171391) then releases the escape ship.
        var giant = fight("GIANT", "Giant Eggman Robo", 23, 0, 0, 0x30, 0xCD, 23, null, Tier.FINAL);
        var chase = new BossRushEncounter("CHASE", "Death Egg Chase", "s3k", 23, 0, 0, null,
                        out(0x780, 0x100, 0, 0xA00, 0xE0), Tier.SPECIAL);
        if (character != Character.SONIC) return List.of(giant, chase);
        // Leave a flight lane before object B6 at $53F0. The run grants a
        // floor at entry instead of loc_8160A's addition (sonic3k.asm:173380-173389).
        var flight = new BossRushEncounter("DDZ", "The Doomsday", "s3k", 12, 0, 0,
                new Arrival(0x5140, 0xEC, 0x50A0, 26), null, Tier.FINAL, 50);
        return List.of(giant, chase, flight);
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
        int wrap = Math.min(right - 320, lock + 384);
        return new Departure(lock, 0, new RunHandle.Runway(
                source, 128, left, right, wrap, row), 128, true);
    }
}
