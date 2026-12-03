package flappytails;

import java.util.List;

/**
 * One stop on the tour: a Sonic 3 &amp; Knuckles act whose pictures the engine can draw
 * ({@code SceneRomArt.hasZonePictures}), its music, and how hard its stretch of the course is.
 *
 * @param zone        the game's zone id (0 Angel Island, 1 Hydrocity, 6 Launch Base, 10 Sky Sanctuary)
 * @param act         0 for act 1, 1 for act 2
 * @param name        the zone's name, for menus and records
 * @param music       the sound driver's music id ({@code mus_AIZ1} and so on in the disassembly)
 * @param backdropTop the backdrop row shown at the top of the screen: where its sky meets its scenery
 * @param speed       how far the course scrolls each frame, in 1/256 pixel
 * @param gap         the opening between each pair of pillars, in pixels
 * @param badniks     whether this stretch sends badniks through the gaps
 * @param pillar      where to cut the pillar, or null for the act's flattest floor. Angel Island's
 *                    flattest floors run inside hollow trees, whose dark walls would come along
 *                    above the grass, so its two acts name a stretch with open sky behind it
 * @param ground      where to cut the ground strip: chosen by eye to leave out waterfalls and machinery
 */
record Zone(int zone, int act, String name, int music, int backdropTop, int speed, int gap, boolean badniks,
            Cut pillar, Cut ground) {
    /**
     * A piece of the act's floor: stage {@code stage} of {@code SceneRomArt.levelStages(zone, act,
     * length, 96, 8)}, columns {@code from} to {@code to} of it.
     */
    record Cut(int length, int stage, int from, int to) { }

    /** Gates per zone: passing ten pillars takes you to the next zone. */
    static final int GATES = 10;
    /** Zones in one lap of the tour. */
    static final int TOUR_LENGTH = 5;

    /**
     * The five acts the engine can picture, in tour order. This cold factory supplies an owner
     * {@link Tour}; runtime lookups reuse that immutable instance rather than static collections.
     */
    static List<Zone> tour() {
        return List.of(
                new Zone(0, 0, "ANGEL ISLAND", 0x01, 220, 0x200, 100, false,
                        new Cut(128, 18, 64, 112), new Cut(128, 21, 0, 128)),
                new Zone(0, 1, "ANGEL ISLAND", 0x02, 320, 0x220, 96, false,
                        new Cut(128, 9, 64, 112), new Cut(400, 1, 0, 400)),
                new Zone(1, 0, "HYDROCITY", 0x03, 64, 0x240, 92, true, null, new Cut(400, 5, 0, 360)),
                new Zone(6, 0, "LAUNCH BASE", 0x0D, 8, 0x260, 88, true, null, new Cut(400, 1, 0, 400)),
                new Zone(10, 0, "SKY SANCTUARY", 0x15, 520, 0x280, 84, true, null, new Cut(400, 4, 0, 380)));
    }

    /** Immutable definitions owned by one scene/run, including every distinct later-lap variant. */
    static final class Tour {
        private final List<Zone> zones = Zone.tour();
        private final List<List<Zone>> laps;
        Tour() {
            // forLap caps speed after four laps and gaps at 72; beyond this bound every value is identical.
            int lastLap = zones.stream().mapToInt(zone -> Math.max(4, (zone.gap() - 72 + 3) / 4)).max().orElse(4);
            var prepared = new java.util.ArrayList<List<Zone>>();
            for (int lap = 0; lap <= lastLap; lap++) {
                final int variant = lap;
                prepared.add(zones.stream().map(zone -> zone.forLap(variant)).toList());
            }
            laps = List.copyOf(prepared);
        }
        List<Zone> zones() { return zones; }
        Zone at(int gates) {
            int lap = Math.max(0, Math.min(Zone.lap(gates), laps.size() - 1));
            return laps.get(lap).get(tourIndex(gates));
        }
    }

    /** The zone for a gate count, looping the tour; later laps keep the last zone's pace and tighten. */
    static Zone at(int gates) {
        return tour().get(tourIndex(gates));
    }

    /** Which tour stop gate {@code gates} belongs to. */
    static int tourIndex(int gates) {
        return Math.floorMod(gates / GATES, TOUR_LENGTH);
    }

    /** Laps completed before {@code gates}: each lap is the whole tour. */
    static int lap(int gates) {
        return gates / (GATES * TOUR_LENGTH);
    }

    /** This zone made harder for a later lap: faster and narrower, within what flight can still clear. */
    Zone forLap(int lap) {
        if (lap <= 0) return this;
        return new Zone(zone, act, name, music, backdropTop, speed + 0x20 * Math.min(lap, 4),
                Math.max(72, gap - 4 * lap), badniks, pillar, ground);
    }

    String act1Or2() { return act == 0 ? "1" : "2"; }
}
