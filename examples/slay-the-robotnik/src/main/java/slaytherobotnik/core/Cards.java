package slaytherobotnik.core;

import com.openggf.mods.ModMessages;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Card numbers and text as the player sees them.
 *
 * <p>Card text uses placeholders ({@code {D}} damage, {@code {B}} Block, {@code {M}} magic,
 * {@code {C}} Combo; {@code {M|card}} adds a pluralised noun, highlighted when written
 * {@code {M|*Ring Bomb*}}) and {@code *Keyword*} for highlighted terms. {@link #describe} turns
 * that into display markup understood by the card renderer:
 * {@code <g>12</g>} a number raised by modifiers (green), {@code <r>4</r>} a number lowered
 * (red), {@code <k>Vulnerable</k>} a keyword (gold). Keywords such as Exhaust are added on
 * their own line from the card's keyword set.
 *
 * <p>The {@link ModMessages}-taking overloads resolve every name, card description, keyword and
 * tooltip through the mod's ARB catalog in the player's language, keyed solely on stable IDs
 * rather than parsed display words.
 */
public final class Cards {
    private Cards() {
    }

    /** Stable reference to a tooltip term shown beside a card: a keyword ID or a referenced card. */
    public sealed interface TermRef {
        record KeywordRef(String keywordId) implements TermRef { }
        record CardRef(String cardId, boolean upgraded) implements TermRef { }
    }

    /** Per-hit base damage before Strength/Weak/Vulnerable. */
    public static int baseDamage(Combat combat, Card card, Enemy target) {
        CardDef.DamageFormula formula = card.def().damageFormula();
        if (formula != null && combat != null) {
            return formula.baseDamage(combat, card, target);
        }
        return card.damage();
    }

    /** Damage per hit the card would deal now (target may be null). */
    public static int previewDamage(Combat combat, Card card, Enemy target) {
        int base = baseDamage(combat, card, target);
        if (combat == null) {
            return base;
        }
        return combat.previewCardDamage(card, target, base);
    }

    /** Block the card would give now. */
    public static int previewBlock(Combat combat, Card card) {
        if (combat == null) {
            return card.block();
        }
        return combat.calculateBlock(combat.player(), card.block(), card);
    }

    /** Localised card display name (including the upgraded {@code +} marker). */
    public static String name(ModMessages messages, Card card) {
        if (messages == null) {
            return card.name();
        }
        String base = messages.text(TextKeys.cardName(card.id()));
        return card.upgraded() ? messages.text("card.upgraded_name", Map.of("name", base)) : base;
    }

    /** Localised card display name as a {@link Msg}. */
    public static Msg nameMsg(Card card) {
        return nameMsg(card.id(), card.upgraded());
    }

    /** Localised card display name as a {@link Msg}. */
    public static Msg nameMsg(String cardId, boolean upgraded) {
        Msg base = Msg.of(TextKeys.cardName(cardId));
        return upgraded ? Msg.of("card.upgraded_name", "name", base) : base;
    }

    /**
     * Localised display text for a card using the mod's ARB catalog. Numbers reflect combat
     * modifiers when {@code combat} is given; {@code *...*} markers in the translated pattern
     * become gold {@code <k>...</k>} highlights.
     */
    public static String describe(ModMessages messages, Card card, Combat combat, Enemy target) {
        if (messages == null) {
            return describe(card, combat, target);
        }
        CardDef def = card.def();
        boolean up = card.upgraded();
        Set<String> needed = def.placeholders(up);
        String key = def.textKey(up);
        String body;
        if (needed.isEmpty()) {
            body = messages.text(key);
        } else {
            Map<String, Object> args = new LinkedHashMap<>(needed.size());
            if (needed.contains("damage")) {
                args.put("damage", number('D', card, combat, target));
            }
            if (needed.contains("block")) {
                args.put("block", number('B', card, combat, target));
            }
            if (needed.contains("magic")) {
                args.put("magic", card.magic());
            }
            if (needed.contains("combo")) {
                args.put("combo", number('C', card, combat, target));
            }
            body = messages.text(key, args);
        }
        StringBuilder prefix = new StringBuilder();
        StringBuilder suffix = new StringBuilder();
        for (String keyword : card.keywords()) {
            String kwName = messages.text(TextKeys.keywordName(keyword));
            String inline = messages.text("card.keyword_inline", Map.of("keyword", "<k>" + kwName + "</k>"));
            if (keyword.equals(Keyword.UNPLAYABLE) && card.type().equals(CardType.CURSE)) {
                prefix.append(inline).append(' ');
                continue;
            }
            if (Keyword.printedFirst(keyword)) {
                prefix.append(inline).append(' ');
            } else {
                suffix.append('\n').append(inline);
            }
        }
        return (prefix + starToMarkup(body) + suffix).trim();
    }

    /** Converts {@code *Term*} highlight markers into {@code <k>Term</k>} display markup. */
    public static String starToMarkup(String text) {
        if (text.indexOf('*') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length() + 16);
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == '*') {
                int end = text.indexOf('*', i + 1);
                if (end < 0) {
                    out.append(ch);
                    i++;
                } else {
                    out.append("<k>").append(text, i + 1, end).append("</k>");
                    i = end + 1;
                }
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }

    /**
     * Stable tooltip references for {@code card}, derived solely from its canonical keywords and
     * immutable English definition (never from translated display text).
     */
    public static List<TermRef> termRefs(Catalog catalog, Card card) {
        List<TermRef> refs = new ArrayList<>();
        for (String term : terms(card)) {
            TermRef ref = resolveTermRef(catalog, term);
            if (ref != null && !refs.contains(ref)) {
                refs.add(ref);
            }
        }
        return refs;
    }

    private static TermRef resolveTermRef(Catalog catalog, String term) {
        if (!Keyword.tooltip(term).isEmpty()) {
            return new TermRef.KeywordRef(Keyword.headword(term));
        }
        Card card = namedCard(catalog, term);
        return card == null ? null : new TermRef.CardRef(card.id(), card.upgraded());
    }

    /** Localised heading for a card tooltip term. */
    public static String termName(ModMessages messages, Catalog catalog, TermRef ref) {
        if (ref instanceof TermRef.KeywordRef kw) {
            return messages == null ? kw.keywordId() : messages.text(TextKeys.keywordName(kw.keywordId()));
        }
        TermRef.CardRef cr = (TermRef.CardRef) ref;
        Card card = new Card(catalog.card(cr.cardId()), cr.upgraded());
        return name(messages, card);
    }

    /** Localised body explaining a card tooltip term. */
    public static String explainTerm(ModMessages messages, Catalog catalog, TermRef ref) {
        if (ref instanceof TermRef.KeywordRef kw) {
            return messages == null ? Keyword.tooltip(kw.keywordId())
                    : messages.text(TextKeys.keywordTip(kw.keywordId()));
        }
        TermRef.CardRef cr = (TermRef.CardRef) ref;
        Card card = new Card(catalog.card(cr.cardId()), cr.upgraded());
        int cost = card.def().cost(card.upgraded());
        boolean noCost = cost == CardDef.COST_NONE || card.type().equals(CardType.STATUS)
                || card.type().equals(CardType.CURSE);
        String costStr = cost == CardDef.COST_X ? "X" : Integer.toString(cost);
        String typeStr = messages == null ? card.type().toString() : messages.text(TextKeys.cardType(card.type()));
        String body = describe(messages, card, null, null).replaceAll("</?[grk]>", "").replace('\n', ' ');
        if (messages == null) {
            return (noCost ? "" : costStr + "-cost ") + typeStr + ". " + body;
        }
        return noCost
                ? messages.text("tip.card_ref.no_cost", Map.of("type", typeStr, "body", body))
                : messages.text("tip.card_ref.cost", Map.of("cost", costStr, "type", typeStr, "body", body));
    }

    /**
     * Display text for a card (canonical English template expansion, used by plain-Java tests
     * and canonical term extraction).
     */
    public static String describe(Card card, Combat combat, Enemy target) {
        String text = card.def().text(card.upgraded());
        StringBuilder out = new StringBuilder();
        StringBuilder prefix = new StringBuilder();
        StringBuilder suffix = new StringBuilder();
        for (String keyword : card.keywords()) {
            if (keyword.equals(Keyword.UNPLAYABLE) && card.type().equals(CardType.CURSE)) {
                prefix.append("<k>Unplayable</k>. ");
                continue;
            }
            if (Keyword.printedFirst(keyword)) {
                prefix.append("<k>").append(keyword).append("</k>. ");
            } else {
                suffix.append("\n<k>").append(keyword).append("</k>.");
            }
        }
        out.append(prefix);
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == '{' && i + 2 < text.length() && text.charAt(i + 2) == '}') {
                out.append(number(text.charAt(i + 1), card, combat, target));
                i += 3;
            } else if (ch == '{' && i + 2 < text.length() && text.charAt(i + 2) == '|' && text.indexOf('}', i) > 0) {
                int end = text.indexOf('}', i);
                String noun = text.substring(i + 3, end);
                String shown = number(text.charAt(i + 1), card, combat, target);
                boolean one = shown.replaceAll("</?[gr]>", "").equals("1");
                boolean term = noun.length() > 2 && noun.startsWith("*") && noun.endsWith("*");
                String nouns = (term ? noun.substring(1, noun.length() - 1) : noun) + (one ? "" : "s");
                out.append(shown).append(' ').append(term ? "<k>" + nouns + "</k>" : nouns);
                i = end + 1;
            } else if (ch == '*') {
                int end = text.indexOf('*', i + 1);
                if (end < 0) {
                    out.append(ch);
                    i++;
                } else {
                    out.append("<k>").append(text, i + 1, end).append("</k>");
                    i = end + 1;
                }
            } else {
                out.append(ch);
                i++;
            }
        }
        out.append(suffix);
        return out.toString().trim();
    }

    /** The card's highlighted canonical terms, each once, in the order the English template shows them. */
    public static List<String> terms(Card card) {
        String text = describe(card, null, null);
        List<String> terms = new ArrayList<>();
        int at = text.indexOf("<k>");
        while (at >= 0) {
            int end = text.indexOf("</k>", at);
            if (end < 0) {
                break;
            }
            String term = text.substring(at + 3, end);
            if (!terms.contains(term)) {
                terms.add(term);
            }
            at = text.indexOf("<k>", end);
        }
        return terms;
    }

    /**
     * What a canonical highlighted term means in English (used by plain-Java tests).
     */
    public static String explainTerm(Catalog catalog, String term) {
        String glossary = Keyword.tooltip(term);
        if (!glossary.isEmpty()) {
            return glossary;
        }
        Card card = namedCard(catalog, term);
        if (card == null) {
            return "";
        }
        int cost = card.def().cost(card.upgraded());
        boolean noCost = cost == CardDef.COST_NONE || card.type().equals(CardType.STATUS)
                || card.type().equals(CardType.CURSE);
        String costText = noCost ? "" : (cost == CardDef.COST_X ? "X" : Integer.toString(cost)) + "-cost ";
        return costText + card.type() + ". " + plainText(card).replace('\n', ' ');
    }

    /** The English heading for a canonical term's explanation. */
    public static String termName(Catalog catalog, String term) {
        if (!Keyword.tooltip(term).isEmpty()) {
            return Keyword.headword(term);
        }
        Card card = namedCard(catalog, term);
        return card == null ? term : card.name();
    }

    /** The card a canonical English term names, singular or plural, upgraded when it ends in "+"; null if none. */
    private static Card namedCard(Catalog catalog, String term) {
        boolean upgraded = term.endsWith("+");
        String name = upgraded ? term.substring(0, term.length() - 1) : term;
        for (CardDef def : catalog.allCards()) {
            if (def.name().equals(name) || (def.name() + "s").equals(name)) {
                return new Card(def, upgraded);
            }
        }
        return null;
    }

    /** The same English text with markup removed (for logs and tests). */
    public static String plainText(Card card) {
        return describe(card, null, null).replaceAll("</?[grk]>", "");
    }

    private static String number(char kind, Card card, Combat combat, Enemy target) {
        int printed;
        int actual;
        switch (kind) {
            case 'D' -> {
                printed = card.def().damage(card.upgraded());
                actual = combat == null ? baseDamage(null, card, target) : previewDamage(combat, card, target);
                if (combat != null && card.def().damageFormula() != null) {
                    printed = baseDamage(combat, card, target);
                }
            }
            case 'B' -> {
                printed = card.def().block(card.upgraded());
                actual = previewBlock(combat, card);
            }
            case 'M' -> {
                printed = card.magic();
                actual = printed;
            }
            case 'C' -> {
                printed = card.combo();
                actual = combat == null ? printed : combat.comboCount(card);
            }
            default -> {
                return "{" + kind + "}";
            }
        }
        if (actual > printed) {
            return "<g>" + actual + "</g>";
        }
        if (actual < printed) {
            return "<r>" + actual + "</r>";
        }
        return Integer.toString(actual);
    }
}
