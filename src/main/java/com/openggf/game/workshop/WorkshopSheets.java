package com.openggf.game.workshop;

import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.PlayerHeadProfile;
import com.openggf.game.workshop.CharacterRecipe.Moves;

import static com.openggf.game.workshop.WorkshopFit.side;
import static com.openggf.game.workshop.WorkshopFit.View.*;

/** Reviewed anchor families on native, unmirrored mappings. A missing anchor
 * leaves the native pose alone, including balls, miniature and scripted forms. */
final class WorkshopSheets {
    private WorkshopSheets() {}

    static boolean accepts(SpriteArtSet art, PlayerHeadProfile profile, Moves moves) {
        if (profile == null) {
            // The disc's four stage sheets share the ordinary mappings below.
            return moves == Moves.SONIC && switch (PlayerHeadProfile.fingerprint(art)) {
                case "0ea24f4c5fcc4e790a3ca96d478e817ab215d12e9de05d5c0942e8ccab486237",
                     "b9af20e1b1e62e17471870b2a3eff175c7c02899d2f55d8c419880ab701a8439",
                     "bace971369774a5ab59dada8b66a4ff262d6f13422a7d24968eb862a74228f8e",
                     "e7ef37b8a6c2021fe60d2f5cd891e41849f99248e206efd881aad7669b0d25c1" -> true;
                default -> false;
            };
        }
        return switch (profile.id()) {
            case "s1", "s2", "s3k" -> moves == Moves.SONIC;
            case "s2-tails", "s3k-tails" -> moves == Moves.TAILS;
            case "s3k-knuckles" -> moves == Moves.KNUCKLES;
            default -> false;
        };
    }

    static WorkshopFit fit(PlayerHeadProfile profile, Moves moves, int frame) {
        if (profile == null) return disc(frame);
        return switch (profile.id()) {
            case "s1" -> first(frame);
            case "s2", "s2-tails" -> WorkshopFit.at(moves, frame);
            default -> third(frame, moves);
        };
    }

    private static WorkshopFit first(int f) {
        if (f >= 6 && f < 30) {
            int rise = (f - 6) % 3 == 1 ? 1 : 0;
            return switch ((f - 6) / 6) {
                case 0 -> side(2, -10 - rise, 0);
                case 1 -> side(-8, -8, -1);
                case 2 -> side(-10 - rise, -2, -2);
                default -> side(-9, 7, -3);
            };
        }
        if (f >= 30 && f < 46) return WorkshopFit.at(Moves.SONIC, 45 + f - 30);
        return switch (f) {
            case 1, 2, 3, 4, 5, 73 -> side(-1, -10, 0);
            case 55, 56 -> side(-2, -7, 0);
            case 57 -> side(0, -2, 0);
            case 58, 59 -> side(5, -11, 0);
            case 60, 63, 65, 66 -> side(8, -2, 0);
            case 61, 74, 77 -> new WorkshopFit(0, -6, 0, FRONT);
            case 64 -> side(-1, -9, -1);
            case 67, 68 -> side(4, -8, 0);
            case 69, 70, 71, 72 -> side(3, -6, 0);
            case 85, 86, 87 -> side(-3, -5, 0);
            default -> null;
        };
    }

    private static WorkshopFit disc(int f) {
        if (f >= 51 && f <= 90) return first(f - 45);
        return switch (f) {
            case 1, 2, 3, 4, 5, 6, 10, 17, 18, 19 -> side(-1, -10, 0);
            case 7, 8, 137, 138 -> side(7, -6, 0);
            case 20, 21, 22, 23, 24, 25, 26 -> side(1, -7, 0);
            case 27, 106 -> new WorkshopFit(0, -8, 0, FRONT);
            case 28 -> new WorkshopFit(-6, -8, 0, LEFT);
            case 29, 30, 31 -> new WorkshopFit(0, -10, 0, BACK);
            case 91, 92 -> side(-2, -7, 0);
            case 96 -> side(0, -2, 0);
            case 100, 101, 102, 103 -> side(3, -6, 0);
            case 109, 110, 131, 132 -> side(5, -10, 0);
            case 133, 134, 135, 136 -> side(-2, -9, -1);
            case 148, 149, 150, 151 -> side(10, -4, 0);
            case 152, 153, 154, 155 -> side(0, -11, -1);
            case 156, 157, 158, 159 -> side(-5, -9, -2);
            case 160, 161, 162, 163 -> side(-11, -1, -3);
            default -> null;
        };
    }

    private static WorkshopFit third(int f, Moves moves) {
        boolean fox = moves == Moves.TAILS;
        if (f >= 1 && f <= 32) {
            if (fox) return WorkshopFit.at(moves, f + 13);
            if (moves == Moves.KNUCKLES) return switch ((f - 1) / 8) {
                case 0 -> side(5, -8, 0);
                case 1 -> side(-4, -9, -1);
                case 2 -> side(-9, -5, -2);
                default -> side(-10, 4, -3);
            };
            return WorkshopFit.at(moves, f + 12);
        }
        if (f >= 33 && f <= 48) return WorkshopFit.at(Moves.SONIC, f + 12);
        if (fox && f >= 195 && f <= 202) return WorkshopFit.at(moves, 46 + (f - 195) / 2 * 6);
        if (fox && f >= 203 && f <= 208) return side(1, -6, 0);
        if (f >= 172 && f <= 179) return side(fox ? 1 : -1, fox ? -7 : -10, 0);
        return switch (f) {
            case 71, 72, 73, 74 -> side(3, -7, 0);
            case 85, 86, 87, 105, 106, 107 -> side(1, -8, 0);
            case 88, 99, 100, 104, 148, 149 -> new WorkshopFit(0, -7, 0, FRONT);
            case 89 -> new WorkshopFit(-5, -9, 0, LEFT);
            case 90, 91 -> new WorkshopFit(0, -9, 0, BACK);
            case 120, 127, 128, 129, 133 -> side(-2, -9, 0);
            case 144, 145, 146, 147 -> side(0, -8, 0);
            case 155, 156 -> side(0, -2, 0);
            case 157, 158, 159 -> side(5, -10, 0);
            case 160, 161, 162, 163 -> side(-3, -7, 0);
            default -> null;
        };
    }
}
