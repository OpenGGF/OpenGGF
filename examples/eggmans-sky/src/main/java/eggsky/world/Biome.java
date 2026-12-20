package eggsky.world;

import com.openggf.mods.ModMessages;
import java.util.Map;

/**
 * A stock act a planet's terrain is remixed from, with the climate it implies.
 *
 * @param game     "s1", "s2" or "s3k"
 * @param zone     public zone id in that game
 * @param act      zero-based act
 * @param titleKey message suffix for {@code biome.<titleKey>}
 * @param title    the biome's descriptive fallback name ("Frozen", "Volcanic"...)
 * @param climate  one of the {@code CLIMATE_} constants
 * @param weather  one of the {@code WEATHER_} constants (the planet's storms)
 * @param music    S3K music id played on the surface
 * @param flora    one of the {@code FLORA_} constants (procedural plant style)
 * @param lush     0-3: how much flora and fauna the planet carries
 * @param plainSky draw a procedural sky instead of the act's background (whose detached art is
 *                 incomplete)
 */
public record Biome(String game, int zone, int act, String titleKey, String title, int climate, int weather, int music,
        int flora, int lush, boolean plainSky) {
    public Biome(String game, int zone, int act, String title, int climate, int weather, int music, int flora,
            int lush, boolean plainSky) {
        this(game, zone, act, title.toLowerCase(java.util.Locale.ROOT).replace(' ', '_'), title, climate, weather,
                music, flora, lush, plainSky);
    }
    public static final int CLIMATE_TEMPERATE = 0;
    public static final int CLIMATE_LUSH = 1;
    public static final int CLIMATE_HOT = 2;
    public static final int CLIMATE_COLD = 3;
    public static final int CLIMATE_TOXIC = 4;
    public static final int CLIMATE_RADIOACTIVE = 5;
    public static final int CLIMATE_EXOTIC = 6;
    public static final int CLIMATE_BARREN = 7;
    public static final int CLIMATE_DEAD = 8;

    public static final int WEATHER_NONE = 0;
    public static final int WEATHER_RAIN = 1;
    public static final int WEATHER_SNOW = 2;
    public static final int WEATHER_EMBERS = 3;
    public static final int WEATHER_SAND = 4;
    public static final int WEATHER_SPORES = 5;
    public static final int WEATHER_ACID = 6;
    public static final int WEATHER_ASH = 7;
    public static final int WEATHER_SPARKS = 8;

    public static final int FLORA_JUNGLE = 0;
    public static final int FLORA_FUNGAL = 1;
    public static final int FLORA_CRYSTAL = 2;
    public static final int FLORA_DESERT = 3;
    public static final int FLORA_FROST = 4;
    public static final int FLORA_TECH = 5;
    public static final int FLORA_CORAL = 6;
    public static final int FLORA_EMBER = 7;

    public String title(ModMessages m) {
        return m == null ? title : m.text("biome." + titleKey);
    }

    /** "Frozen Glacial" style summary without repeating a word ("Scorched Scorched Jungle"). */
    public String describe(String climate) {
        return title.toLowerCase().contains(climate.toLowerCase()) ? title : climate + " " + title;
    }

    public String describe(ModMessages m, String climateKey, String climateLabel) {
        String t = title(m);
        if (titleKey.equals(climateKey)
                || (titleKey.equals("scorched_jungle") && climateKey.equals("hot"))
                || (titleKey.equals("frozen") && climateKey.equals("cold"))
                || (titleKey.equals("paradise") && climateKey.equals("paradise"))) {
            return t;
        }
        return m == null ? climateLabel + " " + t
                : m.text("planet.summary", Map.of("climate", climateLabel, "biome", t));
    }

    public String key() {
        return game + "-" + zone + "-" + act;
    }

    /** Whether the climate drains hazard protection. */
    public boolean hazardous() {
        return climate == CLIMATE_HOT || climate == CLIMATE_COLD || climate == CLIMATE_TOXIC
                || climate == CLIMATE_RADIOACTIVE;
    }

    public static String climateKey(int climate) {
        return switch (climate) {
            case CLIMATE_LUSH -> "lush";
            case CLIMATE_HOT -> "hot";
            case CLIMATE_COLD -> "cold";
            case CLIMATE_TOXIC -> "toxic";
            case CLIMATE_RADIOACTIVE -> "radioactive";
            case CLIMATE_EXOTIC -> "exotic";
            case CLIMATE_BARREN -> "barren";
            case CLIMATE_DEAD -> "dead";
            default -> "temperate";
        };
    }

    public static String climateName(int climate) {
        return switch (climate) {
            case CLIMATE_LUSH -> "Lush";
            case CLIMATE_HOT -> "Scorched";
            case CLIMATE_COLD -> "Frozen";
            case CLIMATE_TOXIC -> "Toxic";
            case CLIMATE_RADIOACTIVE -> "Irradiated";
            case CLIMATE_EXOTIC -> "Exotic";
            case CLIMATE_BARREN -> "Barren";
            case CLIMATE_DEAD -> "Dead";
            default -> "Temperate";
        };
    }

    public static String climateName(ModMessages m, int climate) {
        return m == null ? climateName(climate) : m.text("climate." + climateKey(climate));
    }

    /** The hazard the climate threatens, for the HUD. */
    public static String hazardName(int climate) {
        return switch (climate) {
            case CLIMATE_HOT -> "HEAT";
            case CLIMATE_COLD -> "COLD";
            case CLIMATE_TOXIC -> "TOXIN";
            case CLIMATE_RADIOACTIVE -> "RADIATION";
            default -> "";
        };
    }

    public static String hazardName(ModMessages m, int climate) {
        String key = switch (climate) {
            case CLIMATE_HOT -> "hazard.hot";
            case CLIMATE_COLD -> "hazard.cold";
            case CLIMATE_TOXIC -> "hazard.toxic";
            case CLIMATE_RADIOACTIVE -> "hazard.radioactive";
            default -> null;
        };
        if (key == null) return "";
        return m == null ? hazardName(climate) : m.text(key);
    }

    public static String hazardShortName(ModMessages m, int climate) {
        String key = switch (climate) {
            case CLIMATE_HOT -> "hazard.short.hot";
            case CLIMATE_COLD -> "hazard.short.cold";
            case CLIMATE_TOXIC -> "hazard.short.toxic";
            case CLIMATE_RADIOACTIVE -> "hazard.short.radioactive";
            default -> null;
        };
        if (key == null) return "";
        return m == null ? hazardName(climate) : m.text(key);
    }

    public static String weatherKey(int weather) {
        return switch (weather) {
            case WEATHER_RAIN -> "rain";
            case WEATHER_SNOW -> "snow";
            case WEATHER_EMBERS -> "embers";
            case WEATHER_SAND -> "sand";
            case WEATHER_SPORES -> "spores";
            case WEATHER_ACID -> "acid";
            case WEATHER_ASH -> "ash";
            case WEATHER_SPARKS -> "sparks";
            default -> "none";
        };
    }

    public static String weatherName(int weather) {
        return switch (weather) {
            case WEATHER_RAIN -> "Rainstorms";
            case WEATHER_SNOW -> "Blizzards";
            case WEATHER_EMBERS -> "Firestorms";
            case WEATHER_SAND -> "Sandstorms";
            case WEATHER_SPORES -> "Spore clouds";
            case WEATHER_ACID -> "Acid rain";
            case WEATHER_ASH -> "Ash storms";
            case WEATHER_SPARKS -> "Electrical storms";
            default -> "Calm";
        };
    }

    public static String weatherName(ModMessages m, int weather) {
        return m == null ? weatherName(weather) : m.text("weather." + weatherKey(weather));
    }
}
