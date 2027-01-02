package com.openggf.game.soniccd.special;

/** The eight backdrops: what each consists of, and how it is put together. */
enum CdSkyPlace {
    SPACE("cd/space.frag", 6, new float[] {0.50f, 0.74f, 1, 0.14f, 0.43f, 1, 0.75f, 22, 0}, new int[] {50, 200, 1},
            strip("cd/planets.frag", 0, 95, 1), strip("cd/crystals.frag", 95, 128, 1)),
    SKY("cd/sky2.frag", 5, new float[] {1, 1, 1, 0.06f, 0.24f, 0.93f, 0.75f, 22, 0}, new int[] {1, 200},
            map("modern/billows.frag", 528, 528),
            strip("cd/clouds.frag", 50, 128, 1), strip("cd/clouds.frag", 84, 128, 1), strip("cd/clouds.frag", 88, 128, 1),
            single("cd/giant.frag", 60, 128, 128)),
    DEEP("cd/deep.frag", 6, new float[] {0, 0.02f, 0.30f, 0, 0.03f, 1, 0.75f, 22, 0}, new int[] {121, 151, 191, 200, 240},
            map("cd/cells3.frag", CdSkyPlace.DOTS, CdSkyPlace.HORIZON), tile("modern/ripples.frag", 256),
            strip("cd/ridges.frag", 46, 72, 2), strip("cd/ridges.frag", 69, 83, 2), strip("cd/ridges.frag", 78, 112, 2),
            strip("cd/base.frag", 86, 128, 1), strip("cd/ridges.frag", 110, 128, 1)),
    ISLANDS("cd/islands.frag", 5, new float[] {0.04f, 0.20f, 1, 0, 0.14f, 1, 0.75f, 22, 0}, new int[] {101, 120, 200},
            map("modern/billows.frag", 528, 528), map("cd/dots4.frag", CdSkyPlace.DOTS, 2 * CdSkyPlace.HORIZON), map("cd/cells4.frag", CdSkyPlace.DOTS, 2 * CdSkyPlace.HORIZON),
            strip("cd/land.frag", 24, 112, 1), strip("cd/clouds.frag", 84, 118, 1), strip("cd/land.frag", CdSkyPlace.BACK + 86, CdSkyPlace.BACK + 128, 1),
            single("cd/land.frag", CdSkyPlace.BACK + 24, CdSkyPlace.BACK + 72, 208)),
    CITY("cd/night.frag", 6, new float[] {0.02f, 0.06f, 0.10f, 0, 0, 0.02f, 0.75f, 22, 0}, new int[] {48, 255},
            map("cd/cells5.frag", CdSkyPlace.DOTS, CdSkyPlace.HORIZON), strip("cd/city.frag", 20, 128, 1), strip("cd/skyline.frag", 84, 128, 2),
            single("cd/rib.frag", 0, 128, 40)),
    DREAM("cd/dream.frag", 6, new float[] {1, 0.71f, 1, 0.43f, 0, 0.29f, 0.75f, 22, 0}, new int[] {200}, map("modern/billows.frag", 528, 528), strip("cd/castle.frag", 80, 128, 1)),
    DUSK("cd/dusk.frag", 5, new float[] {1.08f, 0.50f, 1.15f, 1.08f, 0, 0.31f, 0.05f, 16, 7}, new int[] {81, 80, 192, 240},
            map("modern/billows.frag", 528, 528), map("cd/cells7.frag", CdSkyPlace.DOTS, 2 * CdSkyPlace.HORIZON),
            strip("cd/towers.frag", 24, 112, 1), strip("cd/wild.frag", CdSkyPlace.BACK + 80, CdSkyPlace.BACK + 128, 1), strip("cd/works.frag", 111, 128, 1),
            single("cd/overhead.frag", 0, 78, 256)),
    DOCTOR("cd/dawn.frag", 6, new float[] {0.50f, 0.74f, 1, 0.14f, 0.43f, 1, 0.75f, 22, 0}, new int[] {1},
            part("cd/doctor.frag", 62, 128), part("cd/moustache.frag", 92, 128), part("cd/badge.frag", 20, 57));

    /** The disc's picture is so many dots wide, and ends at this line. The farther plane's lines come right after the nearer one's. */
    static final int DOTS = 512, HORIZON = 128, BACK = 128;

    /**
     * How a plate is kept. What reaches all the way round is a strip of one large sheet. A thing that stands by itself has
     * a texture of its own, and so has a tile, which repeats in both directions. No one sees a map: the plates after it
     * read it, and what moves reads the last one.
     */
    enum Kind { STRIP, SINGLE, TILE, MAP }

    /**
     * A thing that is painted once.
     *
     * @param from  the first of the disc's lines that it covers
     * @param wide  how many of its columns
     * @param far   how many of the disc's dots share the texels of one. Hazy things need fewer
     */
    record Plate(Kind kind, String shader, int from, int to, int wide, int far) {
        /** The first line of the plane that it is taken from. */
        int plane() { return from / BACK * BACK; }
    }

    private static Plate strip(String shader, int from, int to, int far) { return new Plate(Kind.STRIP, shader, from, to, DOTS, far); }

    /** Of a picture that stands in the middle and doesn't go round. */
    private static Plate part(String shader, int from, int to) { return new Plate(Kind.STRIP, shader, from, to, 208, 1); }

    private static Plate single(String shader, int from, int to, int wide) { return new Plate(Kind.SINGLE, shader, from, to, wide, 1); }

    private static Plate tile(String shader, int size) { return new Plate(Kind.TILE, shader, 0, size, size, 1); }

    private static Plate map(String shader, int wide, int high) { return new Plate(Kind.MAP, shader, 0, high, wide, 1); }

    final String shader;
    /** Texels to a dot. */
    final int fine;
    /** The water's colour far out and close by, how much of the sky it throws back, after how many lines it has the nearer colour, and how many are lost in the light at the horizon. */
    final float[] sea;
    /** Up to eight of the 256 numbers in a frame's scroll, for the shader's uMoved. */
    final int[] moved;
    final Plate[] plates;

    CdSkyPlace(String shader, int fine, float[] sea, int[] moved, Plate... plates) {
        this.shader = shader;
        this.fine = fine;
        this.sea = sea;
        this.moved = moved;
        this.plates = plates;
    }

    /** From one line to another the disc has the plane in front that lies behind everywhere else. */
    int[] swapped() {
        return switch (this) {
            case DEEP -> new int[] {112, 128};
            case ISLANDS -> new int[] {88, 128};
            case DUSK -> new int[] {80, 112};
            default -> new int[2];
        };
    }
}
