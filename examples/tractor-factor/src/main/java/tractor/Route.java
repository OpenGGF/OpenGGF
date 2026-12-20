package tractor;

import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.run.RunSpec;

import java.util.ArrayList;
import java.util.List;

/** Public hosted zone and act indices. Only stock Sonic entrances belong in the tour. */
final class Route {
    enum Game {
        ONE("s1", "S1"), TWO("s2", "S2"), THREE("s3k", "S3&K"), CD("scd", "CD");

        final String code, shortName;
        Game(String code, String shortName) {
            this.code = code;
            this.shortName = shortName;
        }
    }

    record Field(Game game, int zone, int act, String area, String entry) {
        Field(Game game, int zone, int act, String area) { this(game, zone, act, area, ""); }
        String name() { return entry.isEmpty() ? area : area + " " + entry; }
        boolean sameZone(Field other) { return game == other.game && area.equals(other.area); }
        boolean sameAct(Field other) {
            return sameZone(other) && (game == Game.CD ? act / 4 == other.act / 4 : act == other.act);
        }
        boolean tourStart() { return game != Game.CD || act == 0 || act == 4 || act == 9; }
        RunSpec spec() {
            return new RunSpec(game.code, zone, act, "sonic",
                    GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros());
        }
    }

    enum Mode {
        TOUR("World tour"), ALL_DATES("Every time period"), SINGLE("One act");
        final String label;
        Mode(String label) { this.label = label; }
    }

    static List<Field> fields(List<String> available) {
        var result = new ArrayList<Field>();
        if (available.contains(Game.ONE.code)) {
            String[] zones = {"Green Hill", "Marble", "Spring Yard", "Labyrinth", "Star Light", "Scrap Brain"};
            for (int z = 0; z < zones.length; z++) numbered(result, Game.ONE, z, zones[z], 3);
            result.add(new Field(Game.ONE, 6, 0, "Final Zone"));
        }
        if (available.contains(Game.TWO.code)) {
            String[] zones = {"Emerald Hill", "Chemical Plant", "Aquatic Ruin", "Casino Night",
                    "Hill Top", "Mystic Cave", "Oil Ocean", "Metropolis", "Sky Chase", "Wing Fortress", "Death Egg"};
            for (int z = 0; z < zones.length; z++) numbered(result, Game.TWO, z, zones[z], z < 7 ? 2 : z == 7 ? 3 : 1);
        }
        if (available.contains(Game.THREE.code)) {
            String[] zones = {"Angel Island", "Hydrocity", "Marble Garden", "Carnival Night",
                    "Flying Battery", "IceCap", "Launch Base", "Mushroom Hill", "Sandopolis", "Lava Reef"};
            // Flying Battery follows Mushroom Hill on the locked-on Sonic route.
            for (int z : new int[]{0, 1, 2, 3, 5, 6, 7, 4, 8, 9}) numbered(result, Game.THREE, z, zones[z], 2);
            result.add(new Field(Game.THREE, 22, 0, "Lava Reef boss"));
            result.add(new Field(Game.THREE, 22, 1, "Hidden Palace"));
            result.add(new Field(Game.THREE, 10, 0, "Sky Sanctuary"));
            numbered(result, Game.THREE, 11, "Death Egg", 2);
            result.add(new Field(Game.THREE, 23, 0, "Death Egg boss"));
            result.add(new Field(Game.THREE, 12, 0, "The Doomsday"));
        }
        if (available.contains(Game.CD.code)) {
            String[] rounds = {"Palmtree Panic", "Collision Chaos", "Tidal Tempest", "Quartz Quadrant",
                    "Wacky Workbench", "Stardust Speedway", "Metallic Madness"};
            String[] periods = {"Present", "Past", "Good future", "Bad future"};
            for (int z = 0; z < rounds.length; z++) {
                for (int a = 0; a < 10; a++) {
                    // Act 3 has just the two futures. All periods are selectable as starting points.
                    result.add(new Field(Game.CD, z, a, rounds[z], (1 + a / 4) + " / "
                            + periods[a < 8 ? a % 4 : a - 6]));
                }
            }
        }
        return List.copyOf(result);
    }

    private static void numbered(List<Field> out, Game game, int zone, String name, int count) {
        for (int a = 0; a < count; a++) out.add(new Field(game, zone, a, name, count == 1 ? "" : "" + (a + 1)));
    }
}
