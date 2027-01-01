package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import com.openggf.net.chat.EnglishQuickChat;
import com.openggf.net.chat.QuickChatContent;
import com.openggf.net.protocol.QuickChatPhrase;
import openggf.timeattack.TimeAttackTrackCatalog;

import java.util.Map;

/** Localized presentation of semantic room quick-chat messages; the host owns their track context. */
public final class TimeAttackQuickChat {
    private TimeAttackQuickChat() { }

    public static String format(QuickChatContent message) {
        return format(message, null);
    }

    public static String format(QuickChatContent message, ModMessages messages) {
        QuickChatPhrase phrase = message.phrase();
        String zone = phrase == QuickChatPhrase.THIS_IS_ZONE
                ? zoneName(message.gameId(), message.zone(), message.act(), messages) : null;
        return text(phrase, zone, messages);
    }

    /** Localized text for a quick-chat phrase with its zone argument. */
    public static String text(QuickChatPhrase phrase, String zoneName, ModMessages messages) {
        if (messages == null) return EnglishQuickChat.text(phrase, zoneName);
        return switch (phrase) {
            case BRUTAL -> messages.text("quick_chat.phrase.brutal");
            case TOO_SLOW -> messages.text("quick_chat.phrase.too_slow");
            case KNOW_THE_WAY -> messages.text("quick_chat.phrase.know_the_way");
            case THIS_IS_THE_WAY -> messages.text("quick_chat.phrase.this_is_the_way");
            case THATS_NO_GOOD -> messages.text("quick_chat.phrase.thats_no_good");
            case THIS_IS_ZONE -> {
                String zone = zoneName == null || zoneName.isBlank()
                        ? messages.text("quick_chat.fallback_zone") : zoneName;
                yield messages.text("quick_chat.phrase.this_is_zone", Map.of("zone", zone));
            }
            case GOOD_LUCK -> messages.text("quick_chat.phrase.good_luck");
            case WELL_PLAYED -> messages.text("quick_chat.phrase.well_played");
        };
    }

    /** Short radial-wheel caption lines (1-2 short lines) for {@code phrase}. */
    public static String[] caption(QuickChatPhrase phrase, ModMessages messages) {
        if (messages == null) {
            return switch (phrase) {
                case BRUTAL -> new String[]{"BRUTAL!"};
                case TOO_SLOW -> new String[]{"TOO", "SLOW!"};
                case KNOW_THE_WAY -> new String[]{"KNOW THE", "WAY?"};
                case THIS_IS_THE_WAY -> new String[]{"THIS IS", "THE WAY"};
                case THATS_NO_GOOD -> new String[]{"NO", "GOOD!"};
                case THIS_IS_ZONE -> new String[]{"THIS IS", "ZONE!"};
                case GOOD_LUCK -> new String[]{"GOOD", "LUCK!"};
                case WELL_PLAYED -> new String[]{"WELL", "PLAYED!"};
            };
        }
        String id = switch (phrase) {
            case BRUTAL -> "quick_chat.caption.brutal";
            case TOO_SLOW -> "quick_chat.caption.too_slow";
            case KNOW_THE_WAY -> "quick_chat.caption.know_the_way";
            case THIS_IS_THE_WAY -> "quick_chat.caption.this_is_the_way";
            case THATS_NO_GOOD -> "quick_chat.caption.thats_no_good";
            case THIS_IS_ZONE -> "quick_chat.caption.this_is_zone";
            case GOOD_LUCK -> "quick_chat.caption.good_luck";
            case WELL_PLAYED -> "quick_chat.caption.well_played";
        };
        return messages.text(id).split("\n", -1);
    }

    static String zoneName(String game, int zone, int act) {
        return zoneName(game, zone, act, null);
    }

    static String zoneName(String game, int zone, int act, ModMessages messages) {
        String label = TimeAttackTrackCatalog.eligible(game, zone, act)
                .map(TimeAttackTrackCatalog.Track::label).orElseGet(() ->
                        TimeAttackTrackCatalog.eligibleFor(game).stream().filter(track -> track.zone() == zone)
                                .map(TimeAttackTrackCatalog.Track::label).findFirst().orElse(""));
        if (label.isEmpty()) return messages == null ? "the zone" : messages.text("quick_chat.fallback_zone");
        // Catalogue labels end in the act number, or BOSS for a separately loaded boss act.
        String name = label.replaceFirst(" (?:[0-9]+|BOSS)$", "");
        StringBuilder title = new StringBuilder();
        for (String word : name.toLowerCase(java.util.Locale.ROOT).split(" ")) {
            if (!title.isEmpty()) title.append(' ');
            if (!word.isEmpty()) title.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return title.toString();
    }
}
