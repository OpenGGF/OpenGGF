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
        // The same ROM Chaos Emerald as the fight's energy counter, greyed when unaffordable.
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
        f.drawOutlined(c, cost, x + (size - f.width(cost)) / 2, y + (size - SmallFont.HEIGHT) / 2,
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
        art.draw(c, card, x + 4, y + 9, SMALL_W - 8, 28);
        int stripe = switch (card.type()) {
            case CardType.ATTACK -> 0xFFDA4824;
            case CardType.SKILL -> 0xFF2490DA;
            case CardType.POWER -> 0xFFDAB624;
            default -> 0xFF6C6C6C;
        };
        c.fill(x + 4, y + 38, SMALL_W - 8, 2, stripe);
        SmallFont f = shell.font;
        List<String> nameLines = f.wrap(card.name().toUpperCase(), SMALL_W - 6);
        if (nameLines.size() > 2) {
            nameLines = List.of(abbreviate(card.name().toUpperCase(), SMALL_W - 6));
        }
        int ny = nameLines.size() == 1 ? y + 46 : y + 42;
        for (String line : nameLines) {
            f.drawShadowed(c, line, x + (SMALL_W - f.width(line)) / 2, ny,
                    card.upgraded() ? Colors.TEXT_GOOD : Colors.TEXT);
            ny += SmallFont.LINE;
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

    private String abbreviate(String name, int width) {
        SmallFont f = shell.font;
        if (f.width(name) <= width) {
            return name;
        }
        String[] words = name.replace("+", "").split(" ");
        String last = words[words.length - 1];
        if (f.width(last) <= width) {
            return last + (name.endsWith("+") ? "+" : "");
        }
        String s = name;
        while (s.length() > 1 && f.width(s) > width) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /** A full-size card with text; numbers reflect {@code combat} and {@code target} when given. */
    public void drawBig(SceneCanvas c, Card card, Combat combat, Enemy target, int x, int y, boolean dim) {
        shell.keepClear(x, y, BIG_W, 18, 10);
        shell.keepClear(x, y + 18, BIG_W, BIG_H - 18, 1);
        frame(c, card, x, y, BIG_W, BIG_H, false);
        SmallFont f = shell.font;
        // The text first: it decides how much of the card the picture gets, so a short
        // description leaves no empty box and a long one still fits.
        String text = Cards.describe(card, combat, target);
        List<String> lines = f.wrap(text, BIG_W - 12);
        int textH = Math.max(2, lines.size()) * SmallFont.LINE + 4;
        // Name banner, right of the cost gem; a long name takes two lines.
        String name = card.name().toUpperCase();
        int nameLeft = x + 14;
        int nameRoom = BIG_W - 14 - 5;
        List<String> nameLines = f.width(name) <= nameRoom ? List.of(name) : f.wrap(name, nameRoom);
        int bannerH = nameLines.size() > 1 ? 16 : 10;
        int bannerColor = Colors.mix(frameColor(card), Colors.BLACK, 0.25f);
        c.fill(x + 4, y + 4, BIG_W - 8, bannerH, Colors.BLACK);
        c.fill(x + 5, y + 5, BIG_W - 10, bannerH - 2, bannerColor);
        int ny = y + 7;
        for (String line : nameLines) {
            int lx = nameLeft + Math.max(0, (nameRoom - f.width(line)) / 2);
            f.drawShadowed(c, line, lx, ny, card.upgraded() ? Colors.TEXT_GOOD : Colors.WHITE);
            ny += SmallFont.LINE;
        }
        // Art window, then the type tag under it, then the text.
        int artTop = y + 4 + bannerH + 2;
        int typeH = 9;
        int artH = Math.max(30, (y + BIG_H - 4) - artTop - typeH - textH - 1);
        c.fill(x + 5, artTop, BIG_W - 10, artH, Colors.BLACK);
        art.draw(c, card, x + 6, artTop + 1, BIG_W - 12, artH - 2);
        String type = card.type().toString().toUpperCase(java.util.Locale.ROOT);
        int tw = f.width(type) + 8;
        int typeY = artTop + artH + 1;
        c.fill(x + (BIG_W - tw) / 2, typeY, tw, 8, Colors.BLACK);
        c.fill(x + (BIG_W - tw) / 2 + 1, typeY + 1, tw - 2, 6, Colors.mix(frameColor(card), Colors.BLACK, 0.4f));
        f.draw(c, type, x + (BIG_W - f.width(type)) / 2, typeY + 1, Colors.TEXT_DIM);
        // Description, centred in the space left.
        // The font draws lowercase as capitals, so the markup tags can stay lowercase.
        int textTop = typeY + typeH;
        int textBottom = y + BIG_H - 5;
        int ty = textTop + Math.max(0, (textBottom - textTop - lines.size() * SmallFont.LINE) / 2);
        f.drawParagraphCentered(c, lines, x + BIG_W / 2, ty, Colors.TEXT);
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
