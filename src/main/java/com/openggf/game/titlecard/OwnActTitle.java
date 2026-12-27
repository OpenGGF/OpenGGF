package com.openggf.game.titlecard;

import com.openggf.game.ZoneRegistry;
import com.openggf.game.internal.NamedAct;

/**
 * What a title card says about an act that a creator made: its own name, and its number among the acts of its zone
 * that share the name. An act that is alone with its name has the number 0, which no card shows, as at the ROMs'
 * zones with a single act.
 */
public record OwnActTitle(String name, int number) {
    /** Returns null for an act of the game itself, whose card is the ROM's. */
    public static OwnActTitle of(ZoneRegistry zones, int zone, int act) {
        var acts = zones == null || zone < 0 || zone >= zones.getZoneCount() ? null : zones.getLevelDataForZone(zone);
        if (acts == null || act < 0 || act >= acts.size() || !(acts.get(act) instanceof NamedAct own)) return null;
        int before = 0, all = 0;
        for (int i = 0; i < acts.size(); i++) {
            if (!(acts.get(i) instanceof NamedAct other) || !other.actName().equals(own.actName())) continue;
            all++;
            if (i < act) before++;
        }
        return new OwnActTitle(own.actName(), all == 1 ? 0 : before + 1);
    }
}
