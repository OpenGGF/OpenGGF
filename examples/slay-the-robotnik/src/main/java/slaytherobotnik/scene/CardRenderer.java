package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import java.util.Map;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.CardColor;
import slaytherobotnik.core.CardDef;
import slaytherobotnik.core.CardRarity;
import slaytherobotnik.core.CardType;
import slaytherobotnik.core.Cards;
import slaytherobotnik.core.Combat;
import slaytherobotnik.core.Enemy;
import slaytherobotnik.core.TextKeys;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.SmallFont;

/**
 * Draws cards in two sizes: a {@link #SMALL_W}x{@link #SMALL_H} hand card (cost, art, type
 * stripe) and a {@link #BIG_W}x{@link #BIG_H} card with the full name and text, used for
 * previews, rewards, the shop and the deck.
 */
public final class CardRenderer {
    public static final int SMALL_W = 46;
    public static final int SMALL_H = 60;
    public static final int BIG_W = 88;
    public static final int BIG_H = 124;

    private final Shell shell;
    private final CardArt art;

    CardRenderer(Shell shell) {
        this.shell = shell;
        this.art = new CardArt(shell);
    }

    private static int frameColor(Card card) {
        return Colors.opaque(CardColor.rgb(card.color()));
    }

    private static int rarityTrim(Card card) {
        return switch (card.rarity()) {
            case CardRarity.UNCOMMON -> 0xFF6CB6FF;
            case CardRarity.RARE -> 0xFFFFDA24;
            case CardRarity.CURSE -> 0xFF9048B6;
            default -> 0xFFB6B6B6;
        };
    }

    /** Cost shown on the gem: the combat cost when a combat is given. */
    private static String costText(Card card, Combat combat) {
        int printed = card.def().cost(card.upgraded());
        if (printed == CardDef.COST_NONE) {
            return null;
        }
        if (printed == CardDef.COST_X) {
            return "X";
        }
        int cost = combat == null ? card.baseCost() : combat.effectiveCost(card);
        if (card.freeToPlayOnce()) {
            cost = 0;
        }
        return Integer.toString(cost);
    }

    private static int costColor(Card card, Combat combat) {
        if (combat == null) {
            return Colors.WHITE;
        }
        int printed = card.def().cost(card.upgraded());
        int now = combat.effectiveCost(card);
        if (card.freeToPlayOnce() || (printed >= 0 && now < printed)) {
            return Colors.TEXT_GOOD;
        }
        if (printed >= 0 && now > printed) {
            return Colors.TEXT_BAD;
        }
        return Colors.WHITE;
    }

    private void costGem(SceneCanvas c, Card card, Combat combat, int x, int y, int size, boolean playable) {
        String cost = costText(card, combat);
        if (cost == null) {
            return;
        }
        com.openggf.mods.scene.SceneSprite gem = shell.art.romFrame("intro_emeralds", 0);
        if (gem != null) {
            float scale = (size + 3) / (float) Math.max(gem.width(), gem.height());
            Poses.centre(c, gem, x + size / 2f, y + size / 2f, com.openggf.mods.scene.SceneDraw.plain()
                    .withScale(scale).withTint(playable ? Colors.WHITE : 0xFF686868));
        } else {
            int fill = playable ? 0xFF24B66C : 0xFF485048;
            c.fill(x + 1, y, size - 2, size, Colors.BLACK);
            c.fill(x, y + 1, size, size - 2, Colors.BLACK);
            c.fill(x + 1, y + 1, size - 2, size - 2, fill);
        }
        SmallFont f = shell.font;
        f.drawOutlined(c, cost, x + (size - f.width(c, cost)) / 2, y + (size - SmallFont.HEIGHT) / 2,
                costColor(card, combat), 1);
    }

    private void frame(SceneCanvas c, Card card, int x, int y, int w, int h, boolean dim) {
        int color = frameColor(card);
        int body = Colors.mix(color, Colors.BLACK, 0.55f);
        int edge = Colors.mix(color, Colors.WHITE, 0.25f);
        c.fill(x + 1, y, w - 2, h, Colors.BLACK);
        c.fill(x, y + 1, w, h - 2, Colors.BLACK);
        c.fill(x + 1, y + 1, w - 2, h - 2, color);
        c.fill(x + 3, y + 3, w - 6, h - 6, body);
        c.fill(x + 2, y + 1, w - 4, 1, edge);
        c.fill(x + 1, y + 2, 1, h - 4, edge);
        Gfx.outline(c, x + 2, y + 2, w - 4, h - 4, Colors.alpha(rarityTrim(card), 0.85f));
        if (dim) {
            c.fill(x, y, w, h, 0x70000000);
        }
    }

    /** A hand card. {@code playable} brightens the cost gem; {@code dim} greys it out. */
    public void drawSmall(SceneCanvas c, Card card, Combat combat, int x, int y, boolean playable, boolean dim) {
        shell.keepClear(x, y, SMALL_W, SMALL_H, 3);
        frame(c, card, x, y, SMALL_W, SMALL_H, false);
        int stripe = switch (card.type()) {
            case CardType.ATTACK -> 0xFFDA4824;
            case CardType.SKILL -> 0xFF2490DA;
            case CardType.POWER -> 0xFFDAB624;
            default -> 0xFF6C6C6C;
        };
        SmallFont f = shell.font;
        String name = Cards.name(shell.messages(), card);
        int nameColor = card.upgraded() ? Colors.TEXT_GOOD : Colors.TEXT;
        if (f.ownFont(name)) {
            List<String> nameLines = handNameLines(f, name, hyphenation());
            boolean three = nameLines.size() > 2; // a third line takes rows from the picture
            art.draw(c, card, x + 4, y + (three ? 8 : 9), SMALL_W - 8, three ? 20 : 28);
            c.fill(x + 4, y + (three ? 29 : 38), SMALL_W - 8, 2, stripe);
            int ny = three ? y + 34 : nameLines.size() == 1 ? y + 46 : y + 42;
            for (String line : nameLines) {
                f.drawFitted(c, line, x + (SMALL_W - f.fittedWidth(line, HAND_NAME_W)) / 2, ny, nameColor, HAND_NAME_W);
                ny += SmallFont.LINE;
            }
        } else {
            // Taller/non-ASCII scripts wrap to up to 2 lines so card names stay recognisable in hand.
            int nameW = SMALL_W - 4;
            List<String> nameLines = f.wrapBounded(c, name, nameW, nameW, 2, true);
            int lineH = nameLines.isEmpty() ? SmallFont.LINE : f.lineHeight(c, nameLines.get(0), true);
            if (nameLines.size() <= 1) {
                art.draw(c, card, x + 4, y + 8, SMALL_W - 8, 22);
                c.fill(x + 4, y + 31, SMALL_W - 8, 2, stripe);
                if (!nameLines.isEmpty()) {
                    String shown = nameLines.get(0);
                    int ny = y + 34 + Math.max(0, (SMALL_H - 36 - lineH) / 2);
                    c.clip(x + 2, y + 33, SMALL_W - 4, SMALL_H - 35);
                    f.drawShadowed(c, shown, x + (SMALL_W - f.width(c, shown, 1, true)) / 2, ny, nameColor, 1, true);
                    c.unclip();
                }
            } else {
                int step = f.compactStep(c, nameLines.get(0), true);
                int artY = lineH > 16 ? y + 4 : y + 5;
                int artH = lineH <= 12 ? 22 : lineH <= 16 ? 17 : 13;
                int stripeY = artY + artH + 1;
                art.draw(c, card, x + 4, artY, SMALL_W - 8, artH);
                c.fill(x + 4, stripeY, SMALL_W - 8, 2, stripe);
                int textTop = stripeY + 2;
                int textBoxH = (y + SMALL_H - 2) - textTop;
                int totalH = step + lineH;
                int ny = textTop + Math.max(0, (textBoxH - totalH) / 2);
                c.clip(x + 2, textTop, SMALL_W - 4, textBoxH);
                for (String line : nameLines) {
                    f.drawShadowed(c, line, x + (SMALL_W - f.width(c, line, 1, true)) / 2, ny, nameColor, 1, true);
                    ny += step;
                }
                c.unclip();
            }
        }
        costGem(c, card, combat, x - 2, y - 2, 11, playable);
        if (dim) {
            c.fill(x, y, SMALL_W, SMALL_H, 0x60000000);
        }
    }

    /**
     * A card in flight, centred on ({@code cx}, {@code cy}) at {@code scale} of a hand card: its
     * frame, its real picture (zoomed with the card) and its type stripe, so it shrinks smoothly
     * into the deck.
     */
    public void drawMini(SceneCanvas c, Card card, float cx, float cy, float scale) {
        int w = Math.max(3, Math.round(SMALL_W * scale));
        int h = Math.max(4, Math.round(SMALL_H * scale));
        int x = Math.round(cx - w / 2f);
        int y = Math.round(cy - h / 2f);
        int color = frameColor(card);
        c.fill(x, y, w, h, Colors.BLACK);
        c.fill(x + 1, y + 1, w - 2, h - 2, color);
        if (w < 10 || h < 12) {
            return;
        }
        c.fill(x + 2, y + 2, w - 4, h - 4, Colors.mix(color, Colors.BLACK, 0.55f));
        int artX = Math.round(x + 4 * scale);
        int artY = Math.round(y + 9 * scale);
        art.draw(c, card, artX, artY, Math.max(1, w - Math.round(8 * scale)), Math.max(1, Math.round(28 * scale)),
                0.5f * scale);
        int stripe = switch (card.type()) {
            case CardType.ATTACK -> 0xFFDA4824;
            case CardType.SKILL -> 0xFF2490DA;
            case CardType.POWER -> 0xFFDAB624;
            default -> 0xFF6C6C6C;
        };
        c.fill(artX, Math.round(y + 38 * scale), w - Math.round(8 * scale), Math.max(1, Math.round(2 * scale)), stripe);
    }

    /** Room for a hand card's name in the pixel face. */
    static final int HAND_NAME_W = SMALL_W - 6;

    /**
     * A hand card's name in the pixel face: up to three lines broken at spaces or after hyphens, never inside a word
     * ("HAYMAKER+" squeezes its letter gaps rather than wrapping as "HAYMAKE / R+"). Only a word too wide for the card
     * even squeezed takes a visible hyphen, at its listed point in {@code hyphenation} when it has one; a name that
     * will not fit even so shows its last word.
     */
    private String hyphenationSource;
    private Map<String, Integer> hyphenationTable = Map.of();

    /** The active language's card-name hyphenation points ({@code card.name_hyphenation}), parsed once per text. */
    private Map<String, Integer> hyphenation() {
        String text = shell.tr("card.name_hyphenation");
        if (!text.equals(hyphenationSource)) {
            hyphenationSource = text;
            hyphenationTable = parseHyphenation(text);
        }
        return hyphenationTable;
    }

    /**
     * Parses a hyphenation table: space-separated words each written with one hyphen at its break point
     * ("After-image"), keyed by the lower-case word without the hyphen, valued by the letters before the break.
     */
    static Map<String, Integer> parseHyphenation(String table) {
        Map<String, Integer> points = new java.util.HashMap<>();
        if (table == null) {
            return points;
        }
        for (String entry : table.trim().split("\\s+")) {
            int at = entry.indexOf('-');
            if (at > 0 && at < entry.length() - 1 && entry.indexOf('-', at + 1) < 0) {
                points.put(entry.replace("-", "").toLowerCase(java.util.Locale.ROOT), at);
            }
        }
        return points;
    }

    static List<String> handNameLines(SmallFont f, String name, Map<String, Integer> hyphenation) {
        List<String> lines = nameLines(f, name, HAND_NAME_W, 3, hyphenation);
        if (lines != null) {
            return lines;
        }
        String[] words = name.replace("+", "").trim().split(" +");
        String last = words[words.length - 1] + (name.endsWith("+") ? "+" : "");
        return List.of(f.fitsSqueezed(last, HAND_NAME_W) ? last : f.ellipsis(null, last, HAND_NAME_W));
    }

    /** Room for a big card's name banner in the pixel face (right of the cost gem). */
    static final int BANNER_NAME_W = BIG_W - 14 - 5;

    /** A big card's name in the pixel face: one line when it fits, else two, by the same rule as a hand card. */
    static List<String> bannerNameLines(SmallFont f, String name, Map<String, Integer> hyphenation) {
        List<String> lines = nameLines(f, name, BANNER_NAME_W, 2, hyphenation);
        return lines != null ? lines : List.of(f.ellipsis(null, name, BANNER_NAME_W));
    }

    /**
     * A card name on at most {@code maxLines} lines of {@code room} pixels, never broken inside a word without a
     * hyphen, trying in order: the plain wrap at spaces and hyphens ("KNUCKLE / BARRAGE+"); the language's listed
     * hyphenation points ({@code card.name_hyphenation}: "INVINCI- / BILITY+") for words too wide as drawn; squeezed
     * letter gaps ("HAYMAKER+" on one line); and last, a hyphen where a too-wide word's halves are closest in width.
     * Null when none fits.
     */
    static List<String> nameLines(SmallFont f, String name, int room, int maxLines, Map<String, Integer> hyphenation) {
        List<String> lines = f.wrapName(name, room, maxLines, false);
        if (lines != null) {
            return lines;
        }
        String listed = hyphenate(f, name, room, hyphenation, false);
        if (!listed.equals(name)) {
            lines = f.wrapName(listed, room, maxLines, false);
            if (lines == null) {
                lines = f.wrapName(listed, room, maxLines, true);
            }
            if (lines != null) {
                return lines;
            }
        }
        lines = f.wrapName(name, room, maxLines, true);
        if (lines != null) {
            return lines;
        }
        return f.wrapName(hyphenate(f, name, room, hyphenation, true), room, maxLines, true);
    }

    /**
     * {@code name} with a hyphen inside each word too wide for {@code room} as drawn: at its listed point, or (with
     * {@code balanced}, for a word too wide even squeezed and not listed) where its halves, of at least three letters
     * each, are closest in width.
     */
    private static String hyphenate(SmallFont f, String name, int room, Map<String, Integer> hyphenation,
            boolean balanced) {
        StringBuilder out = new StringBuilder();
        for (String word : name.trim().split(" +")) {
            if (out.length() > 0) {
                out.append(' ');
            }
            int cut = -1;
            if (f.width(null, word) > room && !word.contains("-")) {
                Integer at = hyphenation.get(word.replace("+", "").toLowerCase(java.util.Locale.ROOT));
                if (at != null && at > 0 && at < word.length()) {
                    cut = at;
                } else if (balanced && !f.fitsSqueezed(word, room)) {
                    int bestGap = Integer.MAX_VALUE;
                    for (int k = 3; k <= word.replace("+", "").length() - 3; k++) {
                        String head = word.substring(0, k) + "-";
                        String tail = word.substring(k);
                        int gap = Math.abs(f.width(null, head) - f.width(null, tail));
                        if (f.fitsSqueezed(head, room) && f.fitsSqueezed(tail, room) && gap < bestGap) {
                            bestGap = gap;
                            cut = k;
                        }
                    }
                }
            }
            out.append(cut < 0 ? word : word.substring(0, cut) + "-" + word.substring(cut));
        }
        return out.toString();
    }

    /** A full-size card with text; numbers reflect {@code combat} and {@code target} when given. */
    public void drawBig(SceneCanvas c, Card card, Combat combat, Enemy target, int x, int y, boolean dim) {
        shell.keepClear(x, y, BIG_W, 18, 10);
        shell.keepClear(x, y + 18, BIG_W, BIG_H - 18, 1);
        frame(c, card, x, y, BIG_W, BIG_H, false);
        SmallFont f = shell.font;
        String name = Cards.name(shell.messages(), card);
        String text = Cards.describe(shell.messages(), card, combat, target);
        String type = shell.tr(TextKeys.cardType(card.type()));
        boolean nameHost = !f.ownFont(name);
        boolean descHost = !f.ownFont(text);
        boolean typeHost = !f.ownFont(type);
        boolean hostText = nameHost || descHost || typeHost;

        int textWrapW = descHost ? BIG_W - 8 : BIG_W - 12;
        List<String> lines = f.wrap(c, text, textWrapW, descHost);
        int textLinesH = f.linesHeight(c, lines, descHost);
        int textH = Math.max(2 * SmallFont.LINE, textLinesH) + (descHost ? 2 : 4);

        // Name banner: ASCII stays on the compact pixel font; non-ASCII wraps across up to 2–3 lines
        // (full width on line 2+ below the cost gem) so focused and compendium cards show full names.
        int bannerColor = Colors.mix(frameColor(card), Colors.BLACK, 0.25f);
        int nameColor = card.upgraded() ? Colors.TEXT_GOOD : Colors.WHITE;
        int bannerH;
        if (!nameHost) {
            int nameLeft = x + 14;
            int nameRoom = BANNER_NAME_W;
            List<String> nameLines = bannerNameLines(f, name, hyphenation());
            bannerH = nameLines.size() > 1 ? 16 : 10;
            c.fill(x + 4, y + 4, BIG_W - 8, bannerH, Colors.BLACK);
            c.fill(x + 5, y + 5, BIG_W - 10, bannerH - 2, bannerColor);
            int ny = y + 7;
            for (String line : nameLines) {
                int lx = nameLeft + Math.max(0, (nameRoom - f.fittedWidth(line, nameRoom)) / 2);
                f.drawFitted(c, line, lx, ny, nameColor, nameRoom);
                ny += SmallFont.LINE;
            }
        } else {
            boolean hasCost = costText(card, combat) != null;
            int firstLeft = hasCost ? x + 14 : x + 5;
            int firstRoom = hasCost ? BIG_W - 14 - 4 : BIG_W - 10;
            int fullRoom = BIG_W - 10;
            int lineH = f.lineHeight(c, name, true);
            int maxNameLines = lineH <= 14 ? 3 : 2;
            List<String> nameLines = f.wrapBounded(c, name, firstRoom, fullRoom, maxNameLines, true);
            int step = f.compactStep(c, name, true);
            int totalNameH = nameLines.isEmpty() ? lineH : (nameLines.size() - 1) * step + lineH;
            bannerH = nameLines.size() <= 1
                    ? Math.max(12, lineH + (lineH > 16 ? 0 : 2))
                    : totalNameH + (lineH > 16 ? -2 : 2);
            c.fill(x + 4, y + 4, BIG_W - 8, bannerH, Colors.BLACK);
            c.fill(x + 5, y + 5, BIG_W - 10, bannerH - 2, bannerColor);
            int ny = y + 4 + Math.max(0, (bannerH - totalNameH) / 2);
            c.clip(x + 5, y + 4, BIG_W - 10, bannerH);
            for (int i = 0; i < nameLines.size(); i++) {
                String line = nameLines.get(i);
                int left = i == 0 ? firstLeft : x + 5;
                int room = i == 0 ? firstRoom : fullRoom;
                int lx = left + Math.max(0, (room - f.width(c, line, 1, true)) / 2);
                f.drawShadowed(c, line, lx, ny, nameColor, 1, true);
                ny += step;
            }
            c.unclip();
        }

        // Type tag height.
        int typeBoxH = !typeHost ? 8 : Math.min(18, Math.max(10, f.height(c, type, 1, true) + 2));
        int typeH = typeBoxH + 1;

        // Art window shrinks as needed so translated card descriptions stay inside the frame.
        int artTop = y + 4 + bannerH + 2;
        int minArtH = hostText ? 16 : 30;
        int availArt = (y + BIG_H - 4) - artTop - typeH - textH - 1;
        int artH = hostText ? (availArt < minArtH ? 0 : availArt) : Math.max(minArtH, availArt);
        if (artH >= 6) {
            c.fill(x + 5, artTop, BIG_W - 10, artH, Colors.BLACK);
            art.draw(c, card, x + 6, artTop + 1, BIG_W - 12, artH - 2);
        } else {
            artH = 0;
        }

        String shownType = f.ellipsis(c, type, BIG_W - 16, typeHost);
        int tw = Math.min(BIG_W - 10, f.width(c, shownType, 1, typeHost) + 8);
        int typeY = artTop + (artH > 0 ? artH + 1 : 0);
        c.fill(x + (BIG_W - tw) / 2, typeY, tw, typeBoxH, Colors.BLACK);
        c.fill(x + (BIG_W - tw) / 2 + 1, typeY + 1, tw - 2, typeBoxH - 2,
                Colors.mix(frameColor(card), Colors.BLACK, 0.4f));
        int th = f.height(c, shownType, 1, typeHost);
        f.draw(c, shownType, x + (BIG_W - f.width(c, shownType, 1, typeHost)) / 2,
                typeY + (typeBoxH - th) / 2, Colors.TEXT_DIM, 1, typeHost);

        // Description, centred in the remaining box (clipped strictly to inner frame).
        int textTop = typeY + typeH;
        int textBottom = y + BIG_H - 4;
        int textBoxH = Math.max(0, textBottom - textTop);
        int drawnH = f.linesHeightFitting(c, lines, textBoxH, descHost);
        int ty = textTop + Math.max(0, (textBoxH - drawnH) / 2);
        if (textBoxH > 0) {
            c.clip(x + 3, textTop, BIG_W - 6, textBoxH);
            f.drawParagraphCenteredFitting(c, lines, x + BIG_W / 2, ty, textBoxH, Colors.TEXT, descHost);
            c.unclip();
        }
        costGem(c, card, combat, x - 3, y - 3, 14, combat == null || combat.canPlay(card));
        if (dim) {
            c.fill(x, y, BIG_W, BIG_H, 0x70000000);
        }
    }

    /** The art window alone (for previews in lists). */
    public void drawArt(SceneCanvas c, Card card, int x, int y, int w, int h) {
        art.draw(c, card, x, y, w, h);
    }
}
