package com.openggf;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import com.openggf.version.AppVersion;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;

import static com.openggf.configuration.SonicConfiguration.*;

/** Strictly enumerated game/settings facts. No launch, file, profile or manifest display strings. */
final class ReportScene {
    private ReportScene() {}

    // A mod can supply a zone name, so never print an arbitrary registry value.
    private static final java.util.Set<String> STOCK_ZONES = java.util.Set.of(
            "ANGEL ISLAND", "AQUATIC RUIN", "AZURE LAKE", "BALLOON PARK",
            "CARNIVAL NIGHT", "CASINO NIGHT", "CHEMICAL PLANT", "CHROME GADGET",
            "COLLISION CHAOS", "DEATH EGG", "DESERT PALACE", "EMERALD HILL",
            "ENDING", "ENDLESS MINE", "FINAL", "FLYING BATTERY",
            "GLOWING SPHERES", "GREEN HILL", "GUMBALL", "HILL TOP",
            "HYDROCITY", "ICECAP", "LABYRINTH", "LAUNCH BASE",
            "LAVA REEF", "MARBLE", "MARBLE GARDEN", "METALLIC MADNESS",
            "METROPOLIS", "MUSHROOM HILL", "MYSTIC CAVE", "OIL OCEAN",
            "PALMTREE PANIC", "QUARTZ QUADRANT", "SANDOPOLIS", "SCRAP BRAIN",
            "SKY CHASE", "SKY SANCTUARY", "SLOT MACHINE", "SPRING YARD",
            "STAR LIGHT", "STARDUST SPEEDWAY", "THE DOOMSDAY", "TIDAL TEMPEST",
            "WACKY WORKBENCH", "WING FORTRESS");

    private static final Map<String, String> MODS = Map.ofEntries(
        Map.entry("act-practice", "Act Practice"),
        Map.entry("eggmans-sky", "Eggman's Sky"),
        Map.entry("emerald-remix", "Emerald Remix"),
        Map.entry("example-mutators", "Mutator Lab"),
        Map.entry("flappy-tails", "Flappy Tails"),
        Map.entry("hardened-s3k", "Post Two Ambush"),
        Map.entry("hello-scene", "Hello Scene"),
        Map.entry("infinite-sonic", "Infinite Sonic"),
        Map.entry("mica-and-talon", "MICA and TALON"),
        Map.entry("putt-putt-paradise", "Putt Putt Paradise"),
        Map.entry("robotnik-tower-defense", "Robotnik Tower Defence"),
        Map.entry("second-strike", "Second Strike"),
        Map.entry("sitar-hero", "Sitar Hero"),
        Map.entry("slay-the-robotnik", "Slay the Robotnik"),
        Map.entry("sonic-survivors", "Sonic Survivors"),
        Map.entry("sonic3k-chaos-mode", "Sonic3K Chaos Mode"),
        Map.entry("stageplay-demo", "OpenGGF Stageplay Demo"),
        Map.entry("starfall-frontier", "Starfall Frontier"),
        Map.entry("starpost-valley", "Starpost Valley"),
        Map.entry("super-sonic-bros", "Super Sonic Bros."),
        Map.entry("three-islands", "Three Islands"),
        Map.entry("tractor-factor", "Tractor Factor"),
        Map.entry("typing-of-the-hedgehog", "Typing of the Hedgehog"),
        Map.entry("will-it-run", "Will It Run?"),
        Map.entry("time-attack", "Time Attack"),
        Map.entry("boss-rush", "Boss Rush"));

    static String describe(GameId game, String name, int zone, int act, int width, int height, int displayW, int displayH,
                           SonicConfigurationService config, String enabled) {
        String cap = config.getString(FPS);
        if (!cap.matches("[0-9]{1,4}")) cap = "Auto";
        String commit = AppVersion.engineBuild().commit();
        return game.name() + ", " + (name != null && STOCK_ZONES.contains(name) ? name : "zone") + " [" + zone + "]" + ", act " + (act + 1) + ", "
                + characters(config.getString(MAIN_CHARACTER_CODE), config.getString(SIDEKICK_CHARACTER_CODE))
                + ", " + width + "x" + height + " to " + displayW + "x" + displayH + ".\n"
                + "Mods " + mods(enabled) + ".\n"
                + "Build revision " + (commit != null && commit.matches("[a-fA-F0-9]{7,40}") ? commit : "unknown")
                + ", scaling " + ("INTEGER".equalsIgnoreCase(config.getString(DISPLAY_SCALING)) ? "integer" : "fit")
                + ", cap " + cap + ", shader " + !"OFF".equalsIgnoreCase(config.getString(DISPLAY_SHADER_SELECTION))
                + ", interpolation " + config.getBoolean(DISPLAY_INTERPOLATION)
                + ", rewind " + config.getBoolean(LIVE_REWIND_ENABLED)
                + ", sound " + config.getBoolean(AUDIO_ENABLED)
                + ", FM " + ("fast".equalsIgnoreCase(config.getString(AUDIO_FM_CORE)) ? "fast" : "accurate");
    }

    static String characters(String main, String others) {
        var list = new StringJoiner(" + ");
        for (String code : (main + "," + others).toLowerCase(Locale.ROOT).split("[,+;]")) {
            if (code.isBlank() || code.strip().equals("none")) continue;
            list.add(switch (code.strip()) {
                case "sonic" -> "Sonic";
                case "tails" -> "Tails";
                case "knuckles" -> "Knuckles";
                default -> "other";
            });
            if (list.length() > 64) break;
        }
        return list.toString();
    }

    static String mods(String summary) {
        if ("none".equals(summary)) return "none";
        int other = 0;
        var names = new StringJoiner(", ");
        for (String descriptor : summary.split(", ")) {
            String name = MODS.get(descriptor.split(" ", 2)[0]);
            if (name != null) names.add(name);
            else other++;
        }
        if (other > 0) names.add("other mods: " + other);
        return names.toString();
    }
}
