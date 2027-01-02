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
        NOTCH, CLAMP, RAM, VENT, RIM, TRUSS, GIRDER, BRACKET, LADDER, PLATE, FLUTE, TREAD;

        boolean machine() { return this != STONE && ordinal() < GRATE.ordinal(); }

        int size() { return this == FAN || this == LAUNCHER ? 2 : 1; }
    }

    /** Track and rough ground share a palette. The ground selects the materials
     * in surfaces.frag and road.frag when the display opens. */
    enum Ground {
        CONCRETE(10, 18), GRAVEL(14, 18), LAWN(14, 23), SANDSTONE(14, 23);

        final int lamp, grate;

        Ground(int lamp, int grate) {
            this.lamp = lamp;
            this.grate = grate;
        }

        String variant() { return "STAGE_" + (ordinal() + 1); }
    }

    /** A quarter turn takes the artwork into the fitting's local coordinates. */
    private record Fitting(Part part, int turn) {}

    record Cell(Part part, int turn) {}
    record Machine(Part part, int x, int y, int turn) {}

    private static final Cell PLAIN = new Cell(Part.STONE, 0);
    private final Fitting[] fittings = new Fitting[512];
    private final Cell[] cells = new Cell[MAP_STAMPS * MAP_STAMPS];
    final List<Machine> machines = new ArrayList<>();
    final CdLookMap.Cells map;
    final Ground ground;
    final CdSkyPlace place;

    CdCourse(CdLookMap art, int stage) {
        // Both animations will run in the mesh. Read a known step even on a mid-game switch.
        map = art.at(0, 0);
        var courses = Ground.values();
        ground = stage < courses.length ? courses[stage] : Ground.CONCRETE;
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

    private void fittings() {
        fit(Part.GRATE, 0, ground.grate);
        if (ground == Ground.LAWN || ground == Ground.SANDSTONE) {
            fit(Part.NOTCH, 0, 21, 22);
            fit(Part.RAM, 0, 33);
            fit(Part.VENT, 0, 41);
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
                fit(Part.PLATE, 0, 38);
                fit(Part.FLUTE, 0, 49);
                fit(Part.FLUTE, 2, 57);
                fit(Part.TREAD, 0, 48);
                fit(Part.TREAD, 2, 56);
            }
        }
    }

    private void fit(Part part, int turn, int... stamps) {
        for (int stamp : stamps) fittings[stamp] = new Fitting(part, turn);
    }

    private Cell read(int x, int y) {
        int stamp = map.entry(x, y) >> 2 & 511, orientation = map.direction(x, y);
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
                Fitting f = fittings[stamp];
                // A drain or stripe follows the art. CdStampGeometry.artNibble
                // mirrors X before applying the quarter turns.
                yield f == null ? PLAIN : new Cell(f.part, (orientation & 4) | ((orientation + f.turn) & 3));
            }
        };
    }
}
