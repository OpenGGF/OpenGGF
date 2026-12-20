package tractor;

import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.ModMessages;
import com.openggf.mods.run.RunSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Public hosted zone and act indices. Only stock Sonic entrances belong in the tour. */
final class Route {
    enum Game {
        ONE("s1"), TWO("s2"), THREE("s3k"), CD("scd");

        final String code;
        Game(String code) { this.code = code; }
    }

    record Field(Game game, int zone, int act, String area, boolean numbered) {
        Field(Game game, int zone, int act, String area) { this(game, zone, act, area, false); }

        String entry(ModMessages messages) {
            if (!numbered) return messages.text("act.single");
            if (game != Game.CD) return Integer.toString(act + 1);
            // Act 3 has just the two futures.
            String period = messages.text(switch (act) {
                case 0, 4 -> "period.present";
                case 1, 5 -> "period.past";
                case 2, 6, 8 -> "period.good_future";
                case 3, 7, 9 -> "period.bad_future";
                default -> throw new IllegalStateException("Unknown disc act");
            });
            return messages.text("act.period", Map.of("number", 1 + act / 4, "period", period));
        }

        String name(ModMessages messages) {
            String title = messages.text(area);
            return numbered ? messages.text("act.field", Map.of("zone", title, "act", entry(messages))) : title;
        }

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
        TOUR("route.tour"), ALL_DATES("route.all_dates"), SINGLE("route.single");
        final String labelKey;
        Mode(String key) { this.labelKey = key; }
    }

    static List<Field> fields(List<String> available) {
        var result = new ArrayList<Field>();
        if (available.contains(Game.ONE.code)) {
            String[] zones = {"zone.green_hill", "zone.marble", "zone.spring_yard", "zone.labyrinth",
                    "zone.star_light", "zone.scrap_brain"};
            for (int z = 0; z < zones.length; z++) numbered(result, Game.ONE, z, zones[z], 3);
            result.add(new Field(Game.ONE, 6, 0, "zone.final_zone"));
        }
        if (available.contains(Game.TWO.code)) {
            String[] zones = {"zone.emerald_hill", "zone.chemical_plant", "zone.aquatic_ruin",
                    "zone.casino_night", "zone.hill_top", "zone.mystic_cave", "zone.oil_ocean",
                    "zone.metropolis", "zone.sky_chase", "zone.wing_fortress", "zone.death_egg"};
            for (int z = 0; z < zones.length; z++) numbered(result, Game.TWO, z, zones[z], z < 7 ? 2 : z == 7 ? 3 : 1);
        }
        if (available.contains(Game.THREE.code)) {
            String[] zones = {"zone.angel_island", "zone.hydrocity", "zone.marble_garden",
                    "zone.carnival_night", "zone.flying_battery", "zone.icecap", "zone.launch_base",
                    "zone.mushroom_hill", "zone.sandopolis", "zone.lava_reef"};
            // Flying Battery follows Mushroom Hill on the locked-on Sonic route.
            for (int z : new int[]{0, 1, 2, 3, 5, 6, 7, 4, 8, 9}) numbered(result, Game.THREE, z, zones[z], 2);
            result.add(new Field(Game.THREE, 22, 0, "zone.lava_reef_boss"));
            result.add(new Field(Game.THREE, 22, 1, "zone.hidden_palace"));
            result.add(new Field(Game.THREE, 10, 0, "zone.sky_sanctuary"));
            numbered(result, Game.THREE, 11, "zone.death_egg", 2);
            result.add(new Field(Game.THREE, 23, 0, "zone.death_egg_boss"));
            result.add(new Field(Game.THREE, 12, 0, "zone.the_doomsday"));
        }
        if (available.contains(Game.CD.code)) {
            String[] rounds = {"zone.palmtree_panic", "zone.collision_chaos", "zone.tidal_tempest",
                    "zone.quartz_quadrant", "zone.wacky_workbench", "zone.stardust_speedway",
                    "zone.metallic_madness"};
            for (int z = 0; z < rounds.length; z++) {
                for (int a = 0; a < 10; a++) {
                    result.add(new Field(Game.CD, z, a, rounds[z], true));
                }
            }
        }
        return List.copyOf(result);
    }

    private static void numbered(List<Field> out, Game game, int zone, String name, int count) {
        for (int a = 0; a < count; a++) out.add(new Field(game, zone, a, name, count > 1));
    }
}
