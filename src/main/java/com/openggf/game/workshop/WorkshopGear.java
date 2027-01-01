package com.openggf.game.workshop;

import com.openggf.game.workshop.CharacterRecipe.Slot;

/** Original indexed drawings. Dots leave the layer below visible. Matrices are centred
 * on the helmet, facing right. The game renderer handles both final mirror axes. */
final class WorkshopGear {
    private WorkshopGear() {}

    private static final String[] LYNX = {
            ".11..........11..",
            ".1511......1151..",
            ".15651111115651..",
            ".15c45555554c41..",
            "..1c34666543c1...",
            "..1334555443311..",
            ".123331111111111.",
            ".1231199888999911",
            ".1219667111667111",
            ".1211665111655111",
            ".1221553111533111",
            "1222311111111111.",
            ".123344566611671.",
            "..1223356671171..",
            "....1223377771...",
            "......1111111...."
    };
    private static final String[] ROOK = {
            "......111111.....",
            "..11115556651....",
            "...135544551.....",
            "11135444443311...",
            ".13554433333221..",
            "..13431111111111.",
            "1113319988889911.",
            ".122199111111111.",
            "..1211111e6611e1.",
            ".12211911ee111e1.",
            "12231111111111111",
            ".133317766eeeeee1",
            "..12218766fffe11.",
            "....121887ff11...",
            ".....1218811.....",
            ".......111......."
    };
    private static final String[] FRONT = {
            "..1199999999911..",
            ".191111111111191.",
            ".111665111566111.",
            ".111655111556111.",
            ".111533111335111.",
            "..1111111111111..",
            "...17666166671...",
            "....177717771....",
            "......11111......"
    };
    private static final String[] BACK = {
            "..1444555554441..",
            ".134455555554431.",
            ".133444444444331.",
            ".123333333333321.",
            ".122333333333221.",
            ".122211111112221.",
            "..1221988891221..",
            "...12111111121...",
            ".....1111111....."
    };

    static int pixel(CharacterRecipe recipe, WorkshopFit fit, int x, int y, int below) {
        int dx = x - fit.x(), dy = y - fit.y();
        int turn = fit.turn() & 7;
        int u = dx * COS[turn] + dy * SIN[turn], v = dy * COS[turn] - dx * SIN[turn];
        boolean tails = recipe.moves() == CharacterRecipe.Moves.TAILS;
        int unit = tails ? 14 : 16;
        u = Math.floorDiv(u + unit / 2, unit);
        v = Math.floorDiv(v + unit / 2, unit);
        if (fit.view() == WorkshopFit.View.LEFT) u = -u;
        String helmet = recipe.equipped(Slot.HEAD);
        if (helmet != null && u >= -8 && u <= 8 && v >= -8 && v < 8) {
            var art = helmet.equals("lynx") ? LYNX : ROOK;
            char c = art[v + 8].charAt(u + 8);
            if (v >= -1 && fit.view() == WorkshopFit.View.FRONT) c = FRONT[v + 1].charAt(u + 8);
            if (v >= -1 && fit.view() == WorkshopFit.View.BACK) c = BACK[v + 1].charAt(u + 8);
            if (c != '.') {
                int ink = Character.digit(c, 16);
                return tails ? switch (ink) {
                    case 2 -> 9;
                    case 3 -> 11;
                    case 4 -> 15;
                    case 5 -> 14;
                    case 14 -> 12;
                    case 15 -> 13;
                    default -> ink;
                } : ink;
            }
        }
        if (tails && below > 0 && below != 12 && below != 13 && fit.view() != WorkshopFit.View.BACK) {
            // The fox has a very short white bib. A continuous wrap and lapels
            // straddle its fur boundary, below the visor and above the feet.
            int mid = dx * COS[turn] + dy * SIN[turn] + fit.x() * COS[turn] + fit.y() * SIN[turn];
            int col = Math.floorDiv(mid + 8, 16);
            if (v >= 7 && v <= 10 && Math.abs(col) <= 6 && recipe.equipped(Slot.NECK) != null) {
                if (v == 10 || col == -6) return 13;
                return v == 8 && col >= -2 && col <= 3 ? 6 : 12;
            }
            if (v >= 9 && v <= 16 && Math.abs(col) <= 4 && recipe.equipped(Slot.BODY) != null) {
                if (v == 16 || col == -4) return 1;
                if (col == 1) return 6;
                return v == 14 ? 12 : col < 1 ? 9 : 8;
            }
        }
        if (tails) return below;
        // These are fitted garments. Their weave is laid into the exposed chest and
        // shoulder, so a foreground glove, a raised shoe or a hole stays in front.
        if (below <= 1 || below == 12 || below == 13) return below;
        if (fit.view() == WorkshopFit.View.LEFT) u = -u;
        int chest = u + Math.clamp((fit.x() * COS[turn] + fit.y() * SIN[turn]) / 16, -7, 7);
        int down = v - Math.clamp(-(fit.y() * COS[turn] - fit.x() * SIN[turn]) / 16, 7, 11);
        if (recipe.equipped(Slot.NECK) != null && v >= 7 && down <= 1 && Math.abs(chest) <= 6
                && (below > 9 || below < 6)) {
            if (down == 1 || chest < -4) return 13;
            if (down == 0 && chest >= 0 && chest < 4) return 14;
            return 12;
        }
        if (recipe.equipped(Slot.BODY) != null && down >= 0 && down <= 6
                && Math.abs(chest) <= 4 && (below == 10 || below == 11)) {
            // Short jacket, white zip and a contrasting cuff.
            if (down == 6 || chest == -4) return 1;
            if (chest == 2) return 6;
            if (down == 4) return 12;
            return below == 6 || below == 10 ? 8 : 9;
        }
        return below;
    }

    private static final int[] COS = {16, 11, 0, -11, -16, -11, 0, 11};
    private static final int[] SIN = {0, 11, 16, 11, 0, -11, -16, -11};
}
