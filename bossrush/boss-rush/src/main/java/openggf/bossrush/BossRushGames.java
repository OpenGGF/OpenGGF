package openggf.bossrush;

import openggf.bossrush.BossRushSettings.Character;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Cartridge order is part of the ruleset. Offer the longest installed run first. */
enum BossRushGames {
    ALL("Sonic 1 + 2 + 3&K", "s123"),
    FIRST_TWO("Sonic 1 + 2", "s12"),
    FIRST_LAST("Sonic 1 + 3&K", "s13"),
    LAST_TWO("Sonic 2 + 3&K", "s23"),
    SONIC_1("Sonic 1", "s1"),
    SONIC_2("Sonic 2", "s2"),
    SONIC_3K("Sonic 3 & Knuckles", "s3k");

    final String label;
    final String code;

    BossRushGames(String label, String code) {
        this.label = label;
        this.code = code;
    }

    private List<String> games() {
        return switch (this) {
            case ALL -> List.of("s1", "s2", "s3k");
            case FIRST_TWO -> List.of("s1", "s2");
            case FIRST_LAST -> List.of("s1", "s3k");
            case LAST_TWO -> List.of("s2", "s3k");
            case SONIC_1, SONIC_2, SONIC_3K -> List.of(code);
        };
    }

    static List<BossRushGames> available(List<String> installed) {
        return Arrays.stream(values()).filter(scope -> installed.containsAll(scope.games())).toList();
    }

    List<Character> characters() {
        var games = games();
        if (games.contains("s1")) return List.of(Character.SONIC);
        if (games.contains("s2")) return List.of(Character.SONIC, Character.TAILS);
        return List.of(Character.values());
    }

    List<BossRushEncounter> route(Character character) {
        if (!characters().contains(character)) throw new IllegalArgumentException("Unsupported runner for " + label);
        var games = games();
        var fights = new ArrayList<BossRushEncounter>();
        if (games.contains("s1")) fights.addAll(BossRushEncounter.sonic1());
        if (games.contains("s2")) fights.addAll(BossRushEncounter.sonic2());
        if (games.contains("s3k")) fights.addAll(BossRushSonic3k.route(character));
        return List.copyOf(fights);
    }
}
