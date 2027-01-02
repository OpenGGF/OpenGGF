package com.openggf.game.soniccd.special;

import static com.openggf.game.soniccd.special.CdCourse.Part;
import static com.openggf.game.soniccd.special.CdSpecialStageSonic.*;

/**
 * A short list of contacts for the picture only, soonest to expire first.
 * Immutable so a frame or a rewind keyframe can keep its own view. No stage
 * object keeps or reads it. No allocations except on a fresh contact.
 */
record CdMachineHit(int update, int until, Part part, int x, int y, CdMachineHit next) {
    static CdMachineHit observe(CdSpecialStage stage, CdMachineHit hits) {
        int now = stage.updates();
        while (hits != null && now >= hits.until) hits = hits.next;
        var s = stage.sonic();
        // ObjSonic_StampCollide (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:582-617) tries the four
        // corners for a bumper first, and then whatever lies under the centre. One update can touch both.
        boolean bumped = (s.flags & FLAG_BUMP) != 0;
        if (bumped) hits = insert(hits, now, now + 16, Part.RAIL, s.x >> 16, s.y >> 16);
        Part part;
        int lifetime;
        if (s.routine == BUMPED && s.stampCenter == 8 && s.bumpTime == 8) {
            // ObjSonic_SmallBooster (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:811-867)
            // shares its routine with the bumpers, but for half as long.
            part = Part.BOOSTER;
            lifetime = 16;
        } else if (s.routine == BOOSTED && s.bumpTime == 20) {
            // ObjSonic_BigBooster (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:749-806).
            part = Part.LAUNCHER;
            lifetime = 20;
        } else if (s.routine == FLOAT && s.spriteYVel == -0x40000) {
            // ObjSonic_Fan (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:621-634).
            part = Part.FAN;
            lifetime = 16;
        } else if (s.routine == JUMP && s.spriteYVel == -0x100000) {
            // ObjSonic_Spring (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:674-687).
            part = Part.SPRING;
            lifetime = 20;
        } else return hits;

        // ObjSonic (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:75-90)
        // tests the stamp BEFORE moving. Only a bumper cancels that move.
        int x = s.x, y = s.y;
        if (!bumped) {
            short[] sine = stage.sineTable();
            int angle = ((s.yaw >> 16) + 0x180) & 511;
            x -= CdSpecialMath.muls(CdSpecialMath.cosine(sine, angle), s.speed);
            y -= CdSpecialMath.muls(CdSpecialMath.sine(sine, angle), s.speed);
        }
        return insert(hits, now, now + lifetime, part, x >> 16, y >> 16);
    }

    private static CdMachineHit insert(CdMachineHit h, int now, int end, Part part, int x, int y) {
        if (h == null || end < h.until) return new CdMachineHit(now, end, part, x, y, h);
        return new CdMachineHit(h.update, h.until, h.part, h.x, h.y, insert(h.next, now, end, part, x, y));
    }

    CdCourse.Machine which(CdCourse course) {
        // ObjSonic_GetStamps (scddisasm/src/Special Stage/Sub.asm:1407-1446)
        // tests four corners eight dots away for bumpers, the centre for everything else.
        int limit = 16 * part.size() + (part == Part.RAIL ? 8 : 0);
        CdCourse.Machine best = null;
        int distance = Integer.MAX_VALUE;
        for (var m : course.machines) {
            if (m.part() != part && !(part == Part.RAIL && m.part() == Part.STAR)) continue;
            int dx = x - m.x(), dy = y - m.y();
            if (dx < -limit || dy < -limit || dx >= limit || dy >= limit) continue;
            int d = dx * dx + dy * dy;
            if (d < distance) {
                best = m;
                distance = d;
            }
        }
        return best;
    }
}
