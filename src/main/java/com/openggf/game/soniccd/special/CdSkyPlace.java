package com.openggf.game.soniccd.special;

/** The eight backdrops: what each consists of, and how it is put together. */
enum CdSkyPlace {
    SPACE("cd/space.frag", 6, new float[] {0.50f, 0.74f, 1, 0.14f, 0.43f, 1}, new int[] {50, 200, 1},
            new Plate("cd/planets.frag", 16, 95), new Plate("cd/crystals.frag", 95, 128)),
    SKY("cd/sky2.frag", 5, new float[] {1, 1, 1, 0.06f, 0.24f, 0.93f}, new int[] {1, 200},
            new Plate("cd/clouds.frag", 50, 128), new Plate("cd/clouds.frag", 84, 128), new Plate("cd/clouds.frag", 88, 128),
            new Plate("cd/giant.frag", 60, 128, 128, 1)),
    DEEP(null, 6, null, null), ISLANDS(null, 6, null, null),
    CITY("cd/night.frag", 6, new float[] {0.02f, 0.06f, 0.10f, 0, 0, 0.02f}, new int[] {48, 255},
            new Plate("cd/cells5.frag", 0, 128), new Plate("cd/city.frag", 20, 128), new Plate("cd/skyline.frag", 84, 128, CdSkyPlace.DOTS, 2),
            new Plate("cd/rib.frag", 0, 128, 40, 1));

    /** The disc's picture is so many dots wide, and ends at this line. */
    static final int DOTS = 512, HORIZON = 128;

    /**
     * A thing that is painted once. What reaches all the way round goes into one large sheet, as a strip of it.
     *
     * @param from  the first of the disc's lines that it covers
     * @param wide  how many of its columns
     * @param far   how many of the disc's dots share the texels of one. Hazy things need fewer
     */
    record Plate(String shader, int from, int to, int wide, int far) {
        Plate(String shader, int from, int to) { this(shader, from, to, DOTS, 1); }

        /** It only says what each dot is, for the plates after it and for what moves. */
        boolean map() { return shader.startsWith("cd/cells"); }

        boolean strip() { return wide == DOTS && !map(); }
    }

    final String shader;
    /** Texels to a dot. */
    final int fine;
    /** The water's own colour at the horizon and close by. */
    final float[] sea;
    /** Up to four of the 256 numbers in a frame's scroll, for the shader's uMoved. */
    final int[] moved;
    final Plate[] plates;

    CdSkyPlace(String shader, int fine, float[] sea, int[] moved, Plate... plates) {
        this.shader = shader;
        this.fine = fine;
        this.sea = sea;
        this.moved = moved;
        this.plates = plates;
    }
}
