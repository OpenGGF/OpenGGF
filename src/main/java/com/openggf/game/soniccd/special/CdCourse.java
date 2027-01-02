package com.openggf.game.soniccd.special;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.game.soniccd.special.CdStampFloor.MAP_STAMPS;
import static com.openggf.game.soniccd.special.CdStampFloor.STAMP_EDGE;

/**
 * What the disc's map depicts. The stamp types, including every machine's footprint,
 * come from the game. The fittings in the stone are identified by their artwork.
 */
final class CdCourse {
    // Also the fitting numbers in cd/fittings.glsl. Machines take the first seven.
    enum Part {
        STONE, RAIL, STAR, FAN, SPRING, DOOR, BOOSTER, LAUNCHER,
        GRATE, SLOTS, DRAIN, LID, HALF_GRATE, JOINT, QUAY, SLOT, STRIPES, ROLLERS, END, CHANNEL,
        NOTCH, CLAMP, RAM, VENT, RIM, TRUSS, GIRDER, BRACKET, LADDER, PLATE, FLUTE, TREAD, PAIR, WORKS, SHEET;

        boolean machine() { return this != STONE && ordinal() < GRATE.ordinal(); }

        int size() { return this == FAN || this == LAUNCHER ? 2 : 1; }
    }

    /** Track and rough ground share a palette. The ground selects the materials
     * in surfaces.frag and road.frag when the display opens. */
    enum Ground {
        CONCRETE(10, 18), GRAVEL(14, 18), LAWN(14, 23), SANDSTONE(14, 23), DECK(9, 23), GRANITE(12, 23), PLATFORM(10, 15);

        final int lamp, grate;

        Ground(int lamp, int grate) {
            this.lamp = lamp;
            this.grate = grate;
        }

        String variant() { return "STAGE_" + (ordinal() + 1); }
    }

    /** A quarter turn takes the artwork into the fitting's local coordinates. */
    record Cell(Part part, int turn, int profile) {
        Cell(Part part, int turn) { this(part, turn, 0); }
    }

    record Machine(Part part, int x, int y, int turn) {}

    private static final Cell PLAIN = new Cell(Part.STONE, 0);
    private final Cell[] fittings = new Cell[512];
    private final Cell[] cells = new Cell[MAP_STAMPS * MAP_STAMPS];
    final List<Machine> machines = new ArrayList<>();
    final CdLookMap.Cells map;
    final Ground ground;
    final CdSkyPlace place;

    CdCourse(CdLookMap art, int stage) {
        // Both animations will run in the mesh. Read a known step even on a mid-game switch.
        map = art.at(0, 0);
        // The secret stage uses the first course's concrete, lawn and
        // fittings on its own map, with its own palette and machines.
        ground = stage == 7 ? Ground.CONCRETE : Ground.values()[stage];
        var places = CdSkyPlace.values();
        place = stage < places.length ? places[stage] : null;
        fittings();
        for (int y = 0; y < MAP_STAMPS; y++) for (int x = 0; x < MAP_STAMPS; x++) {
            if (at(x, y) != null) continue;
            Cell cell = read(x, y);
            int size = cell.part.size();
            for (int j = y; j < y + size; j++) for (int i = x; i < x + size; i++) {
                cells[j * MAP_STAMPS + i] = cell;
            }
            if (cell.part.machine()) {
                int half = size * STAMP_EDGE / 2;
                machines.add(new Machine(cell.part, x * STAMP_EDGE + half, y * STAMP_EDGE + half, cell.turn));
            }
        }
    }

    Cell at(int x, int y) { return cells[y * MAP_STAMPS + x]; }

    // A clear dot in the floor reveals plane B. The first ink of the
    // background palette (32) is itself clear. Use the filled lower band.
    int poolInk() {
        return switch (ground) {
            case PLATFORM -> 40;
            case CONCRETE -> 28;
            default -> 32;
        };
    }

    private void fittings() {
        fit(Part.GRATE, 0, ground.grate);
        if (ground == Ground.LAWN || ground == Ground.SANDSTONE || ground == Ground.DECK) {
            fit(Part.NOTCH, 0, 21, 22);
            fit(ground == Ground.DECK ? Part.VENT : Part.RAM, 0, 33);
            fit(ground == Ground.DECK ? Part.RIM : Part.VENT, 0, 41);
        }
        if (ground == Ground.SANDSTONE || ground == Ground.DECK) {
            fit(Part.PLATE, 0, 38);
            fit(Part.FLUTE, 0, 49);
        }
        switch (ground) {
            case CONCRETE -> {
                fit(Part.SLOTS, 1, 55);
                fit(Part.DRAIN, 0, 20);
                fit(Part.LID, 0, 37);
                fit(Part.HALF_GRATE, 2, 39);
                fit(Part.JOINT, 1, 54);
                fit(Part.QUAY, 3, 47);
                fit(Part.SLOT, 0, 24);
                fit(Part.STRIPES, 1, 10);
            }
            case GRAVEL -> {
                fit(Part.ROLLERS, 0, 20);
                fit(Part.END, 0, 21);
                fit(Part.CHANNEL, 0, 22);
            }
            case LAWN -> {
                fit(Part.LID, 0, 31);
                fit(Part.CLAMP, 0, 32, 34);
                fit(Part.RAM, 0, 35);
                fit(Part.RIM, 3, 85, 88, 91);
                fit(Part.TRUSS, 0, 102);
                fit(Part.GIRDER, 0, 103, 104);
                fit(Part.BRACKET, 0, 40, 97, 105);
            }
            case SANDSTONE -> {
                fit(Part.LADDER, 0, 40);
                fit(Part.FLUTE, 2, 57);
                fit(Part.TREAD, 0, 48);
                fit(Part.TREAD, 2, 56);
            }
            case DECK -> {
                fit(Part.HALF_GRATE, 0, 11);
                fit(Part.PAIR, 0, 18, 19);
                fit(Part.LID, 0, 31);
                fit(Part.LADDER, 1, 40);
                fit(Part.FLUTE, 0, 48);
                // Each profile is a square of cd/works.glsl. Opposite
                // elbows and frames share a profile turned through 180°.
                works(0, 0, 36, 77);
                works(1, 0, 44);
                works(1, 2, 45);
                works(2, 0, 37, 84);
                works(3, 0, 46, 47, 78);
                works(4, 0, 52, 53);
                works(5, 0, 54, 61);
                works(6, 0, 60, 68);
                works(7, 0, 70);
                works(8, 0, 56, 57, 64);
                works(9, 0, 66);
                works(9, 2, 76);
                works(10, 0, 62);
                works(10, 2, 71);
                works(11, 0, 72, 73, 74, 75);
            }
            case GRANITE -> {
                fit(Part.STRIPES, 0, 18);
                fit(Part.RIM, 0, 19);
                fit(Part.STRIPES, 3, 20);
                fit(Part.PLATE, 0, 21);
                fit(Part.RAM, 0, 22);
                fit(Part.SLOTS, 1, 25);
                fit(Part.NOTCH, 0, 26, 27);
                fit(Part.LID, 0, 31);
                fit(Part.VENT, 0, 39);
                fit(Part.SHEET, 0, 83);
            }
            case PLATFORM -> {
                fit(Part.LID, 0, 17);
                fit(Part.STRIPES, 0, 18);
                fit(Part.RIM, 0, 19);
                fit(Part.STRIPES, 3, 20);
                fit(Part.STRIPES, 1, 21);
                fit(Part.RIM, 2, 22);
                fit(Part.STRIPES, 2, 23);
                fit(Part.SLOTS, 1, 24);
                fit(Part.CLAMP, 0, 25);
                fit(Part.FLUTE, 0, 26);
                fit(Part.RAM, 0, 27);
                fit(Part.LADDER, 0, 28);
                fit(Part.NOTCH, 0, 29, 30);
                fit(Part.TRUSS, 0, 31, 33, 98, 100);
                fit(Part.GIRDER, 0, 32, 99, 101);
                fit(Part.BRACKET, 0, 34);
                fit(Part.HALF_GRATE, 0, 42);
                fit(Part.PLATE, 0, 43);
                fit(Part.SHEET, 0, 53, 54, 55, 56, 94, 95, 97);
            }
        }
    }

    private void fit(Part part, int turn, int... stamps) {
        for (int stamp : stamps) fittings[stamp] = new Cell(part, turn);
    }

    private void works(int profile, int turn, int... stamps) {
        for (int stamp : stamps) fittings[stamp] = new Cell(Part.WORKS, turn, profile);
    }

    private Cell read(int x, int y) {
        // The blank border has entry $FFFF. Its type byte happens to
        // be 1 on the secret course, but there is no rail to draw.
        int stamp = CdStampFloor.artNumber(map.entry(x, y)) >> 2;
        if (stamp == 0) return PLAIN;
        int orientation = map.direction(x, y);
        // Inverse of the stamp's turn after mirroring. For arrows this gives
        // ObjSonic_BigBooster (scddisasm/src/Special Stage/Objects/Sonic/Main.asm:749-771).
        boolean flip = orientation >= 4;
        int turn = (flip ? -orientation : orientation) & 3;
        return switch (map.type(x, y)) {
            case 1 -> stamp == 1 ? new Cell(Part.STAR, 0) : new Cell(Part.RAIL, turn & 1);
            case 2 -> new Cell(Part.FAN, 0);
            case 5 -> new Cell(Part.SPRING, 0);
            case 6 -> new Cell(Part.DOOR, turn & 1);
            case 7 -> new Cell(Part.LAUNCHER, turn);
            case 8 -> new Cell(Part.BOOSTER, turn);
            default -> {
                Cell f = fittings[stamp];
                // A drain or stripe follows the art. CdStampGeometry.artNibble
                // mirrors X before applying the quarter turns.
                yield f == null ? PLAIN : new Cell(f.part, (orientation & 4) | ((orientation + f.turn) & 3), f.profile);
            }
        };
    }
}
