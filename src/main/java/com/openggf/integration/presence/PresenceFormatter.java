package com.openggf.integration.presence;

import com.openggf.game.StageVisit;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Builds the Rich Presence text the player's friends see, in the player's UI language. Every phrase is
 * a complete catalog message; game, zone and character names are proper names passed through exactly,
 * and the timer is the game's own display time.
 */
public final class PresenceFormatter {
    /** Joins the state's independent parts (place, timer); a separator, not wording. */
    private static final String PART_SEPARATOR = " - ";

    public PresencePayload format(PresenceSnapshot snapshot,
                                  boolean showTimer,
                                  boolean showZone) {
        if (snapshot == null || snapshot.mode() == PresenceMode.MENU) {
            if (snapshot == null || snapshot.screen() == null) {
                return new PresencePayload(UiMessages.text("menu.presence.in_menus"), null);
            }
            String menu = UiMessages.text("menu.presence.menu", Map.of("menu", snapshot.screen().code()));
            if (isBlank(snapshot.gameName())) {
                return new PresencePayload(details(menu), null);
            }
            return new PresencePayload(details(snapshot.gameName()), menu);
        }

        String gameName = isBlank(snapshot.gameName()) ? UiMessages.text("menu.presence.gameplay") : snapshot.gameName();
        List<String> stateParts = new ArrayList<>();
        String place = place(snapshot, showZone);
        if (place != null) stateParts.add(place);
        if (showTimer && !isBlank(snapshot.displayTime())) {
            stateParts.add(snapshot.displayTime());
        }
        return new PresencePayload(details(gameName), String.join(PART_SEPARATOR, stateParts));
    }

    private static String details(String place) {
        return UiMessages.text("menu.presence.details", Map.of("place", place));
    }

    /** Zone (or stage), act and team as one complete phrase, or whichever of them is known. */
    private static String place(PresenceSnapshot snapshot, boolean showZone) {
        // Stage names share the zone privacy setting.
        String where = snapshot.stage() != null ? stageName(snapshot.stage()) : snapshot.zoneName();
        boolean zone = showZone && !isBlank(where);
        boolean act = zone && snapshot.stage() == null && snapshot.actNumber() != null && snapshot.actNumber() > 0;
        boolean team = !isBlank(snapshot.teamName());
        if (!zone) return team ? snapshot.teamName() : null;
        if (act && team) return UiMessages.text("menu.presence.zone_act_team", Map.of("zone", where,
                "act", snapshot.actNumber(), "team", snapshot.teamName()));
        if (act) return UiMessages.text("menu.presence.zone_act", Map.of("zone", where,
                "act", snapshot.actNumber()));
        if (team) return UiMessages.text("menu.presence.zone_team", Map.of("zone", where,
                "team", snapshot.teamName()));
        return where;
    }

    /** One complete stage name; numbers and codes are the game's own, results and rewards are selects. */
    static String stageName(StageVisit stage) {
        String results = stage.results() ? "yes" : "no";
        return switch (stage.kind()) {
            case SPECIAL_STAGE -> stage.number() == null
                    ? UiMessages.text("menu.presence.stage.special_unnumbered", Map.of("results", results,
                            "emerald", stage.superEmerald() ? "super" : "chaos"))
                    : UiMessages.text("menu.presence.stage.special", Map.of("number", stage.number(),
                            "results", results, "emerald", stage.superEmerald() ? "super" : "chaos"));
            case COMPETITION_SPECIAL_STAGE -> UiMessages.text("menu.presence.stage.competition_special",
                    Map.of("number", String.valueOf(stage.number()), "results", results));
            case COMPETITION_SPECIAL_TOTAL -> UiMessages.text("menu.presence.stage.competition_total");
            case BLUE_SPHERES_LEVEL -> UiMessages.text("menu.presence.stage.blue_spheres_level",
                    Map.of("number", String.valueOf(stage.number()), "results", results));
            case BLUE_SPHERES_CODE -> UiMessages.text("menu.presence.stage.blue_spheres_code",
                    Map.of("number", String.valueOf(stage.number()), "results", results));
            case BONUS_STAGE -> UiMessages.text("menu.presence.stage.bonus",
                    Map.of("bonus", stage.bonus().name().toLowerCase(java.util.Locale.ROOT)));
        };
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
