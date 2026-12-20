package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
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
            art.draw(c, card, x + 4, y + 9, SMALL_W - 8, 28);
            c.fill(x + 4, y + 38, SMALL_W - 8, 2, stripe);
            List<String> nameLines = f.wrap(c, name, SMALL_W - 6);
            if (nameLines.size() > 2) {
                nameLines = List.of(abbreviate(c, name, SMALL_W - 6));
            }
            int ny = nameLines.size() == 1 ? y + 46 : y + 42;
            for (String line : nameLines) {
                f.drawShadowed(c, line, x + (SMALL_W - f.width(c, line)) / 2, ny, nameColor);
                ny += SmallFont.LINE;
            }
        } else {
            // Taller scripts (CJK, Arabic, Thai) get extra room below the type stripe.
            art.draw(c, card, x + 4, y + 8, SMALL_W - 8, 22);
            c.fill(x + 4, y + 31, SMALL_W - 8, 2, stripe);
            String shown = f.ellipsis(c, name, SMALL_W - 6);
            int th = f.height(c, shown);
            int ny = y + 34 + Math.max(0, (SMALL_H - 36 - th) / 2);
            f.drawShadowed(c, shown, x + (SMALL_W - f.width(c, shown)) / 2, ny, nameColor);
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

    private String abbreviate(SceneCanvas c, String name, int width) {
        SmallFont f = shell.font;
        if (f.width(c, name) <= width) {
            return name;
        }
        String[] words = name.replace("+", "").split(" ");
        String last = words[words.length - 1];
        if (f.width(c, last) <= width) {
            return last + (name.endsWith("+") ? "+" : "");
        }
        return f.ellipsis(c, name, width);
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
        boolean hostText = !f.ownFont(name) || !f.ownFont(text) || !f.ownFont(type);

        int textWrapW = hostText ? BIG_W - 8 : BIG_W - 12;
        List<String> lines = f.wrap(c, text, textWrapW);
        int textLinesH = f.linesHeight(c, lines);
        int textH = Math.max(2 * SmallFont.LINE, textLinesH) + (hostText ? 2 : 4);

        // Name banner, right of the cost gem.
        int nameLeft = x + 14;
        int nameRoom = BIG_W - 14 - 5;
        List<String> nameLines;
        int bannerH;
        if (f.ownFont(name)) {
            nameLines = f.width(c, name) <= nameRoom ? List.of(name) : f.wrap(c, name, nameRoom);
            if (nameLines.size() > 2) {
                nameLines = List.of(f.ellipsis(c, name, nameRoom));
            }
            bannerH = nameLines.size() > 1 ? 16 : 10;
        } else {
            String shown = f.ellipsis(c, name, nameRoom);
            nameLines = List.of(shown);
            bannerH = Math.max(12, f.height(c, shown) + 2);
        }
        int bannerColor = Colors.mix(frameColor(card), Colors.BLACK, 0.25f);
        c.fill(x + 4, y + 4, BIG_W - 8, bannerH, Colors.BLACK);
        c.fill(x + 5, y + 5, BIG_W - 10, bannerH - 2, bannerColor);
        int ny = f.ownFont(name) ? y + 7 : y + 4 + Math.max(0, (bannerH - f.height(c, nameLines.get(0))) / 2);
        for (String line : nameLines) {
            int lx = nameLeft + Math.max(0, (nameRoom - f.width(c, line)) / 2);
            f.drawShadowed(c, line, lx, ny, card.upgraded() ? Colors.TEXT_GOOD : Colors.WHITE);
            ny += f.lineHeight(c, line);
        }

        // Type tag height.
        int typeBoxH = f.ownFont(type) ? 8 : Math.max(10, f.height(c, type) + 2);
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

        String shownType = f.ellipsis(c, type, BIG_W - 16);
        int tw = Math.min(BIG_W - 10, f.width(c, shownType) + 8);
        int typeY = artTop + (artH > 0 ? artH + 1 : 0);
        c.fill(x + (BIG_W - tw) / 2, typeY, tw, typeBoxH, Colors.BLACK);
        c.fill(x + (BIG_W - tw) / 2 + 1, typeY + 1, tw - 2, typeBoxH - 2,
                Colors.mix(frameColor(card), Colors.BLACK, 0.4f));
        f.draw(c, shownType, x + (BIG_W - f.width(c, shownType)) / 2,
                typeY + Math.max(1, (typeBoxH - f.height(c, shownType)) / 2), Colors.TEXT_DIM);

        // Description, centred in the remaining box (clipped strictly to inner frame).
        int textTop = typeY + typeH;
        int textBottom = y + BIG_H - 4;
        int ty = textTop + Math.max(0, (textBottom - textTop - textLinesH) / 2);
        if (textBottom > textTop) {
            c.clip(x + 3, textTop, BIG_W - 6, textBottom - textTop);
            f.drawParagraphCentered(c, lines, x + BIG_W / 2, ty, Colors.TEXT);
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
