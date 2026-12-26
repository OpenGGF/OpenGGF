package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import sonicbros.input.Controls;
import sonicbros.sim.Item;
import sonicbros.sim.Rules;
import sonicbros.view.BigFont;

/**
 * Localised message helpers and Unicode-aware line wrapping for Super Sonic Bros.
 */
public final class BrosMessages {
    private BrosMessages() { }

    /** Fallback handle used when a screen or view is built without a host scene context. */
    public static ModMessages fallback() {
        return new ModMessages() {
            @Override public String text(String id) { return id; }
            @Override public String text(String id, Map<String, ?> args) { return id; }
            @Override public String languageTag() { return "en"; }
        };
    }

    public static String stageKey(int index) {
        return switch (Math.floorMod(index, 10)) {
            case 0 -> "aiz";
            case 1 -> "hcz";
            case 2 -> "mgz";
            case 3 -> "cnz";
            case 4 -> "icz";
            case 5 -> "lbz";
            case 6 -> "mhz";
            case 7 -> "soz";
            case 8 -> "ssz";
            default -> "dez";
        };
    }

    public static String stageSubtitle(ModMessages m, int index) {
        return m.text("stage.subtitle." + stageKey(index));
    }

    public static String modeName(ModMessages m, Rules.Mode mode) {
        return switch (mode) {
            case STOCK -> m.text("rules.mode.stock");
            case TIME -> m.text("rules.mode.time");
            case STAMINA -> m.text("rules.mode.stamina");
        };
    }

    public static String rulesSummary(ModMessages m, Rules r) {
        String base = switch (r.mode) {
            case STOCK -> m.text("rules.summary.stock", Map.of("count", r.stocks));
            case TIME -> m.text("rules.summary.time", Map.of("count", r.minutes));
            case STAMINA -> m.text("rules.summary.stamina", Map.of("hp", r.stamina));
        };
        if (r.teams && r.itemFrequency == 0) {
            return m.text("rules.summary.teams_no_items", Map.of("base", base));
        }
        if (r.teams) {
            return m.text("rules.summary.teams", Map.of("base", base));
        }
        if (r.itemFrequency == 0) {
            return m.text("rules.summary.no_items", Map.of("base", base));
        }
        return base;
    }

    public static String itemFrequency(ModMessages m, int freq) {
        return switch (freq) {
            case 0 -> m.text("common.off");
            case 1 -> m.text("rules.freq.low");
            case 2 -> m.text("rules.freq.medium");
            default -> m.text("rules.freq.high");
        };
    }

    public static String itemName(ModMessages m, int kind) {
        return switch (kind) {
            case Item.SUPER_RING -> m.text("item.super_ring.name");
            case Item.FIRE_SHIELD -> m.text("item.fire_shield.name");
            case Item.BUBBLE_SHIELD -> m.text("item.bubble_shield.name");
            case Item.LIGHTNING_SHIELD -> m.text("item.lightning_shield.name");
            case Item.INVINCIBILITY -> m.text("item.invincibility.name");
            case Item.SPEED_SHOES -> m.text("item.speed_shoes.name");
            case Item.EGGMAN -> m.text("item.eggman.name");
            default -> m.text("item.super_emerald.name");
        };
    }

    public static String itemHelp(ModMessages m, int kind) {
        return switch (kind) {
            case Item.SUPER_RING -> m.text("item.super_ring.help");
            case Item.FIRE_SHIELD -> m.text("item.fire_shield.help");
            case Item.BUBBLE_SHIELD -> m.text("item.bubble_shield.help");
            case Item.LIGHTNING_SHIELD -> m.text("item.lightning_shield.help");
            case Item.INVINCIBILITY -> m.text("item.invincibility.help");
            case Item.SPEED_SHOES -> m.text("item.speed_shoes.help");
            case Item.EGGMAN -> m.text("item.eggman.help");
            default -> m.text("item.super_emerald.help");
        };
    }

    public static String costumeName(ModMessages m, String fighter, int costume) {
        String key = switch (fighter + ":" + costume) {
            case "sonic:1" -> "costume.emerald";
            case "sonic:2" -> "costume.shadow";
            case "sonic:3" -> "costume.golden";
            case "tails:1" -> "costume.silver";
            case "tails:2" -> "costume.sky";
            case "tails:3" -> "costume.rose";
            case "knuckles:1" -> "costume.2p_green";
            case "knuckles:2" -> "costume.amethyst";
            case "knuckles:3" -> "costume.midnight";
            default -> switch (costume) {
                case 0 -> "costume.classic";
                case 1 -> "costume.verdant";
                case 2 -> "costume.cobalt";
                default -> "costume.obsidian";
            };
        };
        return m.text(key);
    }

    public static String deviceName(ModMessages m, String device) {
        if (device == null) return "";
        return switch (device) {
            case Controls.KEYS_ARROWS -> m.text("device.keys_arrows");
            case Controls.KEYS_WASD -> m.text("device.keys_wasd");
            case Controls.LOGICAL_1 -> m.text("device.pad", Map.of("number", 1));
            case Controls.LOGICAL_2 -> m.text("device.pad", Map.of("number", 2));
            default -> {
                if (device.startsWith("PAD")) {
                    try {
                        // Pads without a small index (such as the touch pad) get the plain name.
                        int id = Integer.parseInt(device.substring(3));
                        if (id >= 0 && id < 64) yield m.text("device.gamepad", Map.of("number", id + 1));
                    } catch (NumberFormatException ignored) { }
                }
                yield m.text("device.gamepad_generic");
            }
        };
    }

    public static String difficultyName(ModMessages m, int index) {
        return switch (Math.max(0, Math.min(4, index))) {
            case 0 -> m.text("classic.diff.easy");
            case 1 -> m.text("classic.diff.normal");
            case 2 -> m.text("classic.diff.hard");
            case 3 -> m.text("classic.diff.very_hard");
            default -> m.text("classic.diff.intense");
        };
    }

    public static String roundTitle(ModMessages m, int round) {
        return switch (round) {
            case 2 -> m.text("classic.round_title.tag_team");
            case 3 -> m.text("classic.round_title.handicap");
            case 4 -> m.text("classic.round_title.steel_rival");
            case 5 -> m.text("classic.round_title.final");
            default -> m.text("classic.round_title.versus");
        };
    }

    public static String placeLabel(ModMessages m, int placement) {
        return switch (placement) {
            case 1 -> m.text("results.place.1");
            case 2 -> m.text("results.place.2");
            case 3 -> m.text("results.place.3");
            default -> m.text("results.place.other", Map.of("place", placement));
        };
    }

    public static String fighterBlurb(ModMessages m, String fighterId) {
        return m.text("fighter." + fighterId + ".blurb");
    }

    public static String moveName(ModMessages m, String moveId, String fallbackName) {
        if (moveId.endsWith(".grab") && (moveId.startsWith("sonic.") || moveId.startsWith("tails.")
                || moveId.startsWith("knuckles.") || moveId.startsWith("robo."))) {
            return m.text("move.common.grab");
        }
        String key = "move." + moveId;
        String resolved = m.text(key);
        return key.equals(resolved) ? fallbackName : resolved;
    }

    private static final String ATLAS_EXTRA = "\u00A3\u20AC\u00A9\u00AE\u00B0\u00BF\u00A1\u00AB\u00BB"
            + "\u2018\u2019\u201C\u201D\u00AC\u00D7\u00F7\u00BD\u00BE\u0394\u263A";

    /**
     * Marks an ASCII/atlas-only line so {@link SceneCanvas#text} shapes it with the host font
     * rather than switching back to the wide fixed-cell atlas mid-block. Strings that already
     * contain non-atlas characters (accented Latin, CJK, Arabic, Thai, etc.) pass through unchanged.
     */
    public static String hostText(String text) {
        if (text == null || text.isEmpty()) return "";
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch > 126 && ATLAS_EXTRA.indexOf(ch) < 0) return text;
        }
        return text + "\u2060";
    }

    public static int widthBlock(SceneCanvas c, BigFont font, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) return 0;
        return forceHost ? c.textWidth(hostText(text)) : font.width(c, text);
    }

    public static int heightBlock(SceneCanvas c, BigFont font, String text, boolean forceHost) {
        if (text == null || text.isEmpty()) return 8;
        return forceHost ? c.textHeight(hostText(text)) : font.lineHeight(c, text);
    }

    public static void drawBlockLine(SceneCanvas c, BigFont font, String text, int x, int y, int argb, boolean forceHost) {
        if (text == null || text.isEmpty()) return;
        if (forceHost) c.text(hostText(text), x, y, argb);
        else font.draw(c, text, x, y, argb);
    }

    public static void drawBlockCentered(SceneCanvas c, BigFont font, String text, int cx, int y, int argb, boolean forceHost) {
        if (text == null || text.isEmpty()) return;
        if (forceHost) {
            String h = hostText(text);
            c.text(h, cx - c.textWidth(h) / 2, y, argb);
        } else {
            font.drawCentered(c, text, cx, y, argb);
        }
    }

    public static String fitBlockWidth(SceneCanvas c, BigFont font, String text, int maxWidth, boolean forceHost) {
        if (text == null || text.isEmpty() || widthBlock(c, font, text, forceHost) <= maxWidth) return text;
        String dots = "...";
        int dotsW = widthBlock(c, font, dots, forceHost);
        if (dotsW >= maxWidth) return "";
        int end = text.length();
        while (end > 0) {
            int prev = text.offsetByCodePoints(end, -1);
            String sub = text.substring(0, prev).stripTrailing();
            if (widthBlock(c, font, sub, forceHost) + dotsW <= maxWidth) return sub + dots;
            end = prev;
        }
        return dots;
    }

    /**
     * Wraps {@code text} to fit {@code maxWidth} pixels using {@link BreakIterator} so CJK and
     * Thai break cleanly without spaces. When {@code forceHost} is true (or {@code text} itself
     * contains glyphs the small bitmap font lacks), every line is measured with
     * {@link SceneCanvas#textWidth} via {@link #hostText} so the caller can render the entire
     * block uniformly in one host font face.
     */
    public static List<String> wrapLines(SceneCanvas c, BigFont font, String text, int maxWidth, String languageTag) {
        return wrapLines(c, font, text, maxWidth, languageTag, !font.coversSmall(text));
    }

    public static List<String> wrapLines(SceneCanvas c, BigFont font, String text, int maxWidth,
                                         String languageTag, boolean forceHost) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) return lines;
        int limit = Math.max(24, maxWidth);
        java.util.function.ToIntFunction<String> measure = forceHost
                ? s -> c.textWidth(hostText(s)) : s -> font.width(c, s);
        Locale locale = (languageTag == null || languageTag.isBlank())
                ? Locale.ROOT : Locale.forLanguageTag(languageTag);
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                lines.add("");
                continue;
            }
            if (measure.applyAsInt(paragraph) <= limit) {
                lines.add(paragraph);
                continue;
            }
            BreakIterator bi = BreakIterator.getLineInstance(locale);
            bi.setText(paragraph);
            StringBuilder current = new StringBuilder();
            int start = bi.first();
            for (int end = bi.next(); end != BreakIterator.DONE; start = end, end = bi.next()) {
                String token = paragraph.substring(start, end);
                String candidate = current + token;
                if (!current.isEmpty() && measure.applyAsInt(candidate.stripTrailing()) > limit) {
                    lines.add(current.toString().stripTrailing());
                    current.setLength(0);
                    token = token.stripLeading();
                }
                if (measure.applyAsInt(token.stripTrailing()) > limit) {
                    // Very long unbroken token: break by code point.
                    for (int i = 0; i < token.length(); ) {
                        int cp = token.codePointAt(i);
                        String ch = new String(Character.toChars(cp));
                        if (!current.isEmpty() && measure.applyAsInt(current + ch) > limit) {
                            lines.add(current.toString().stripTrailing());
                            current.setLength(0);
                        }
                        current.append(ch);
                        i += Character.charCount(cp);
                    }
                } else {
                    current.append(token);
                }
            }
            if (!current.isEmpty()) lines.add(current.toString().stripTrailing());
        }
        return lines;
    }

    /** Clips {@code text} with an ellipsis if it exceeds {@code maxWidth} pixels. */
    public static String fitWidth(SceneCanvas c, BigFont font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || font.width(c, text) <= maxWidth) return text;
        String dots = "...";
        int dotsW = font.width(c, dots);
        if (dotsW >= maxWidth) return "";
        int end = text.length();
        while (end > 0) {
            int prev = text.offsetByCodePoints(end, -1);
            String sub = text.substring(0, prev).stripTrailing();
            if (font.width(c, sub) + dotsW <= maxWidth) return sub + dots;
            end = prev;
        }
        return dots;
    }
}
