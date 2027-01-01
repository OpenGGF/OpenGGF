package com.openggf.game.workshop;

/** Centres and eighth-turns on the unflipped, fingerprinted S2 sheets. Each row follows a
 * mapping family. Explicit turnaround views prevent the visor from appearing on the back. */
record WorkshopFit(int x, int y, int turn, View view) {
    enum View { RIGHT, LEFT, FRONT, BACK }

    static WorkshopFit at(CharacterRecipe.Moves moves, int index) {
        return moves == CharacterRecipe.Moves.TAILS ? fox(index) : runner(index);
    }

    private static WorkshopFit side(int x, int y, int turn) {
        return new WorkshopFit(x, y, turn, View.RIGHT);
    }

    private static WorkshopFit runner(int f) {
        // Powered walking uses two copies of the same stride geometry.
        if (f >= 117 && f <= 180) f = 13 + (f - 117) % 32;
        if (f >= 13 && f <= 44) {
            int rise = switch ((f - 13) % 4) { case 0 -> 1; case 2 -> -1; default -> 0; };
            if (f <= 20) return side(2, -11 - rise, 0);
            if (f <= 28) return side(-9 - rise, -9 - rise, -1);
            if (f <= 36) return side(-11 - rise, -2, -2);
            return side(-9 - rise, 8 + rise, -3);
        }
        if (f >= 45 && f <= 60) return switch ((f - 45) / 4) {
            case 0 -> side(7, -7, 0);
            case 1 -> side(-3, -9, -1);
            case 2 -> side(-8, -7, -2);
            default -> side(-10, 2, -3);
        };
        return switch (f) {
            case 1, 2, 3, 4, 5, 6, 11, 12, 95, 114, 115, 116 -> side(-1, -10, 0);
            case 7 -> side(-2, 0, 0);
            case 8, 9 -> side(-9, 5, 0);
            case 10 -> side(-1, -6, 0);
            case 72, 73, 74, 75 -> side(2, -7, 0);
            case 76 -> side(2, -2, 0);
            case 77 -> side(6, 6, 0);
            case 78, 79 -> side(-4, -2, 0);
            case 80, 81 -> new WorkshopFit(-3, -6, 0, View.LEFT);
            case 82, 83 -> new WorkshopFit(2, -3, 1, View.BACK);
            case 84, 89 -> side(7, -3, 0);
            case 85, 92, 93 -> new WorkshopFit(-1, f == 85 ? -3 : -12, 0, View.FRONT);
            case 86 -> new WorkshopFit(-8, -3, 0, View.LEFT);
            case 87, 88 -> new WorkshopFit(f == 87 ? -7 : 6, -3, 0, View.BACK);
            case 90, 91 -> side(0, f == 90 ? -9 : -13, -1);
            case 96 -> side(-3, -6, 0);
            case 97, 98, 99 -> new WorkshopFit(-3, 0, 98 - f, View.BACK);
            case 100, 101, 102, 103 -> side(-3, f == 103 ? 4 : 9, -4);
            case 104 -> side(1, 1, -3);
            case 105, 106 -> side(-2, -7, 0);
            case 107, 108 -> side(0, -8, 0);
            case 109 -> new WorkshopFit(1, -4, 0, View.LEFT);
            case 110 -> new WorkshopFit(-4, -12, 0, View.LEFT);
            case 112, 113 -> side(-2, -12, 0);
            case 181, 185 -> side(10, -5, 0);
            case 182, 186 -> side(0, -12, -1);
            case 183, 187 -> side(-7, -10, -2);
            case 184, 188 -> side(-11, -2, -3);
            case 189, 190, 191, 192 -> side(-3, -9, 0);
            case 193 -> side(7, -1, 0);
            case 194, 195, 196 -> side(-5, -13, 0);
            case 197, 198, 199 -> side(-4, -12, 0);
            case 200, 201, 202, 203 -> side(7, -8, 0);
            case 204, 205, 206 -> side(3, -8, 0);
            case 207 -> side(-2, -8, 0);
            case 208, 209 -> new WorkshopFit(0, -8, 0, View.FRONT);
            case 210, 211, 212 -> side(4, -8, 0);
            case 213 -> new WorkshopFit(0, -8, 0, View.LEFT);
            default -> null; // no exposed head, including the monochrome flash and burnt silhouette
        };
    }

    private static WorkshopFit fox(int f) {
        if (f >= 14 && f <= 45) {
            int rise = (f - 14) % 4 == 0 ? 2 : 0;
            int sway = switch ((f - 14) % 4) { case 0 -> -3; case 2 -> 4; default -> 0; };
            if (f <= 21) return side(sway, -8 - rise, 0);
            if (f <= 29) return side(-6 - rise + sway / 2, -6 - rise - sway / 2, -1);
            if (f <= 37) return side(-8 - rise, -sway, -2);
            return side(-6 - rise - sway / 2, 6 + rise - sway / 2, -3);
        }
        if (f >= 46 && f <= 69) return switch ((f - 46) / 6) {
            case 0 -> side(6, -7, 0);
            case 1 -> side(-1, -9, -1);
            case 2 -> side(-8, -6, -2);
            default -> side(-9, 1, -3);
        };
        return switch (f) {
            case 1, 2, 3, 4 -> side(1, -7, 0);
            case 5, 6, 7, 8 -> new WorkshopFit(0, -7, 0, View.FRONT);
            case 89, 90 -> side(-3, -11, -1);
            case 91 -> side(5, 3, 0);
            case 92, 93, 107 -> new WorkshopFit(0, -5, 0, View.FRONT);
            case 94, 95 -> side(5, -4, 0);
            case 99, 100, 101, 102 -> side(6, -5, 0);
            case 103, 104, 105, 106 -> side(-3, -6, 0);
            case 108, 109 -> new WorkshopFit(-6, -2, 0, View.LEFT);
            case 110, 115 -> side(5, -3, 0);
            case 111 -> new WorkshopFit(0, -3, 0, View.FRONT);
            case 112 -> new WorkshopFit(-5, -3, 0, View.LEFT);
            case 113, 114 -> new WorkshopFit(f == 113 ? -5 : 5, -5, 0, View.BACK);
            case 116 -> side(6, -8, -1);
            case 117, 118, 119 -> new WorkshopFit(-1, -6, 0, View.BACK);
            case 120 -> new WorkshopFit(-1, 1, 2, View.BACK);
            case 121, 122, 123, 124 -> side(1, 5, 4);
            case 125, 126 -> side(-1, 3, 3);
            case 127, 128 -> new WorkshopFit(-1, -4, 0, View.BACK);
            case 133, 134 -> side(0, -9, 0);
            default -> null;
        };
    }
}
