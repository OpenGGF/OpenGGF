package slaytherobotnik.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModMessageCatalog;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import slaytherobotnik.content.Content;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.CardDef;
import slaytherobotnik.core.Cards;
import slaytherobotnik.ui.SmallFont;

/**
 * English card lettering on hand cards and the zoomed card: names never break inside a word, and descriptions
 * (including a keyword on its own line, such as Knuckle Barrage+'s Exhaust) stay in the mod's pixel face.
 */
class CardLetteringTest {
    private static final Path MOD = Files.isRegularFile(Path.of("src/main/resources/META-INF/openggf-mod.yaml"))
            ? Path.of("src/main/resources") : Path.of("examples/slay-the-robotnik/src/main/resources");
    private static ModMessageCatalog messages;
    private static SmallFont font;
    private static Map<String, Integer> hyphenation;
    private static String previousLocale;

    @BeforeAll
    static void load() throws Exception {
        Map<String, String> docs = new LinkedHashMap<>();
        docs.put("source/slay-the-robotnik.arb",
                Files.readString(MOD.resolve("i18n/source/slay-the-robotnik.arb"), StandardCharsets.UTF_8));
        messages = ModMessageCatalog.fromDocuments("slay-the-robotnik", docs, ModInputLimits.production());
        font = new SmallFont(Files.readAllBytes(MOD.resolve("art/font.txt")));
        previousLocale = UiMessages.locale().toLanguageTag();
        UiMessages.selectLanguage("en");
        hyphenation = CardRenderer.parseHyphenation(messages.text("card.name_hyphenation"));
    }

    @AfterAll
    static void restore() {
        UiMessages.selectLanguage(previousLocale);
    }

    private static List<Card> everyCard() {
        List<Card> cards = new ArrayList<>();
        for (CardDef def : Content.build().allCards()) {
            cards.add(new Card(def, false));
            cards.add(new Card(def, true));
        }
        return cards;
    }

    private static List<String> longestNames(int n) {
        return everyCard().stream().map(c -> Cards.name(messages, c)).distinct()
                .sorted(Comparator.comparingInt((String s) -> font.width(null, s)).reversed()).limit(n).toList();
    }

    private static void assertWholeWords(String name, List<String> lines, int room, String where) {
        StringBuilder joined = new StringBuilder();
        for (String line : lines) {
            if (joined.length() > 0 && joined.charAt(joined.length() - 1) == '-') {
                String soft = joined.substring(0, joined.length() - 1);
                if (!name.contains(joined + line.split(" ")[0])) {
                    // A visible hyphen added inside a word: only for a word too wide for the card even squeezed.
                    String word = (soft.substring(soft.lastIndexOf(' ') + 1) + line.split(" ")[0]);
                    assertTrue(!font.fitsSqueezed(word, room), where + " " + name + " hyphenates '" + word + "'");
                    joined.setLength(joined.length() - 1);
                }
            } else if (joined.length() > 0) {
                joined.append(' ');
            }
            joined.append(line);
        }
        assertEquals(name, joined.toString(), where + " " + name + " is split inside a word: " + lines);
        for (String line : lines) {
            assertTrue(font.fittedWidth(line, room) <= room, where + " line '" + line + "' overflows " + room);
        }
    }

    @Test
    void hyphenatedNameBreaksAfterItsHyphen() {
        assertEquals(List.of("Self-", "Doubt+"), CardRenderer.handNameLines(font, "Self-Doubt+", hyphenation));
    }

    @Test
    void aWordTooWideEvenSqueezedBreaksAtItsListedPoint() {
        assertEquals(List.of("Invinci-", "bility+"), CardRenderer.handNameLines(font, "Invincibility+", hyphenation));
        assertEquals(List.of("After-", "image"), CardRenderer.handNameLines(font, "Afterimage", hyphenation));
        assertEquals(List.of("Unbreak-", "able+"), CardRenderer.handNameLines(font, "Unbreakable+", hyphenation));
    }

    @Test
    void everyEnglishNameNeedingAHyphenBreaksExactlyAtItsTablePoint() {
        int checked = 0;
        for (Card card : everyCard()) {
            String name = Cards.name(messages, card);
            for (String word : name.split(" ")) {
                if (word.contains("-") || font.fitsSqueezed(word, CardRenderer.HAND_NAME_W)) {
                    continue; // fits, or already breaks at its own hyphen ("Self- / Doubt+")
                }
                Integer at = hyphenation.get(word.replace("+", "").toLowerCase(java.util.Locale.ROOT));
                assertTrue(at != null, "'" + word + "' (" + name + ") needs a hyphen but has no card.name_hyphenation entry");
                List<String> lines = CardRenderer.handNameLines(font, name, hyphenation);
                String head = word.substring(0, at) + "-";
                String tail = word.substring(at);
                int i = lines.indexOf(head) >= 0 ? lines.indexOf(head)
                        : java.util.stream.IntStream.range(0, lines.size()).filter(k -> lines.get(k).endsWith(" " + head))
                                .findFirst().orElse(-1);
                assertTrue(i >= 0 && i + 1 < lines.size() && lines.get(i + 1).startsWith(tail),
                        name + " should break as " + head + " / " + tail + " but shows " + lines);
                checked++;
            }
        }
        assertTrue(checked >= 14, "the 14 long English names are covered, checked " + checked);
    }

    @Test
    void wordsMissingFromTheTableFallBackToABalancedCut() {
        List<String> lines = CardRenderer.handNameLines(font, "Invincibility+", Map.of());
        assertTrue(lines.size() == 2 && lines.get(0).endsWith("-"), "hyphenated: " + lines);
        assertEquals("Invincibility+", lines.get(0).replace("-", "") + lines.get(1));
    }

    @Test
    void zoomedBannerPrefersTheNaturalTwoLineWrapToSqueezing() {
        // 77 px as one line: it would fit the 69 px banner squeezed, but the plain wrap at the space reads better.
        assertEquals(List.of("Knuckle", "Barrage+"), CardRenderer.bannerNameLines(font, "Knuckle Barrage+", hyphenation));
        assertEquals(List.of("Knuckle", "Barrage+"), CardRenderer.handNameLines(font, "Knuckle Barrage+", hyphenation));
    }

    @Test
    void namesThatFitAsDrawnAreNeverSqueezed() {
        for (Card card : everyCard()) {
            String name = Cards.name(messages, card);
            List<String> plain = font.wrapName(name, CardRenderer.BANNER_NAME_W, 2, false);
            if (plain != null) {
                assertEquals(plain, CardRenderer.bannerNameLines(font, name, hyphenation), name + " on the zoomed card");
            }
            List<String> hand = font.wrapName(name, CardRenderer.HAND_NAME_W, 3, false);
            if (hand != null) {
                assertEquals(hand, CardRenderer.handNameLines(font, name, hyphenation), name + " on a hand card");
            }
        }
    }

    @Test
    void aTableWordThatFitsSqueezedStaysWhole() {
        String word = "Aerobatics";
        assertTrue(font.width(null, word) > CardRenderer.HAND_NAME_W, "too wide as drawn");
        assertTrue(font.fitsSqueezed(word, CardRenderer.HAND_NAME_W), "fits once squeezed");
        assertTrue(hyphenation.containsKey("aerobatics"), "listed in the table");
        assertEquals(List.of(word), CardRenderer.handNameLines(font, word, hyphenation));
    }

    @Test
    void haymakerPlusStaysOneWordOnAHandCard() {
        assertEquals(List.of("Haymaker+"), CardRenderer.handNameLines(font, "Haymaker+", hyphenation));
        assertTrue(font.width(null, "Haymaker+") > CardRenderer.HAND_NAME_W, "the case needs squeezing");
        assertEquals(CardRenderer.HAND_NAME_W, font.fittedWidth("Haymaker+", CardRenderer.HAND_NAME_W));
    }

    @Test
    void longestEnglishNamesShowWholeOnHandAndZoomedCards() {
        for (String name : longestNames(8)) {
            assertWholeWords(name, CardRenderer.handNameLines(font, name, hyphenation), CardRenderer.HAND_NAME_W, "hand card");
            assertWholeWords(name, CardRenderer.bannerNameLines(font, name, hyphenation), CardRenderer.BANNER_NAME_W,
                    "zoomed card");
        }
    }

    @Test
    void everyEnglishHandCardNameShowsWholeWithoutBreakingAWord() {
        for (Card card : everyCard()) {
            String name = Cards.name(messages, card);
            List<String> lines = CardRenderer.handNameLines(font, name, hyphenation);
            assertTrue(lines.size() <= 3, "hand card " + name + " takes " + lines);
            assertWholeWords(name, lines, CardRenderer.HAND_NAME_W, "hand card");
        }
    }

    @Test
    void englishDescriptionsKeepThePixelFace() {
        for (Card card : everyCard()) {
            String text = Cards.describe(messages, card, null, null);
            assertTrue(font.ownFont(text), Cards.name(messages, card) + " description leaves the pixel face: " + text);
        }
    }

    @Test
    void knuckleBarragePlusExhaustLineKeepsThePixelFace() {
        Card barrage = everyCard().stream()
                .filter(c -> c.upgraded() && c.def().id().endsWith("knuckle_barrage")).findFirst().orElseThrow();
        String text = Cards.describe(messages, barrage, null, null);
        assertTrue(text.contains("\n"), "the Exhaust keyword sits on its own line: " + text);
        assertTrue(font.ownFont(text));
    }

    @Test
    void everyLocalePixelFaceWordNeedingAHyphenBreaksAtItsListedPoint() throws Exception {
        Map<String, String> docs = new LinkedHashMap<>();
        docs.put("source/slay-the-robotnik.arb",
                Files.readString(MOD.resolve("i18n/source/slay-the-robotnik.arb"), StandardCharsets.UTF_8));
        try (var stream = Files.list(MOD.resolve("i18n/locales"))) {
            for (Path p : stream.filter(f -> f.toString().endsWith(".arb")).sorted().toList()) {
                docs.put("locales/" + p.getFileName(), Files.readString(p, StandardCharsets.UTF_8));
            }
        }
        ModMessageCatalog allLocales = ModMessageCatalog.fromDocuments(
                "slay-the-robotnik", docs, ModInputLimits.production());
        assertTrue(allLocales.findings().isEmpty(), "Catalog findings: " + allLocales.findings());
        List<String> tags = List.of("ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it",
                "ja", "ko", "pl", "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant");
        try {
            for (String tag : tags) {
                UiMessages.selectLanguage(tag);
                Map<String, Integer> table = CardRenderer.parseHyphenation(allLocales.text("card.name_hyphenation"));
                java.util.Set<String> used = new java.util.HashSet<>();
                for (Card card : everyCard()) {
                    String name = Cards.name(allLocales, card);
                    if (!font.ownFont(name)) {
                        continue;
                    }
                    for (String word : name.trim().split(" +")) {
                        if (word.contains("-") || font.fitsSqueezed(word, CardRenderer.HAND_NAME_W)) {
                            continue;
                        }
                        String key = word.replace("+", "").toLowerCase(java.util.Locale.ROOT);
                        Integer at = table.get(key);
                        assertTrue(at != null,
                                tag + ": '" + word + "' (" + name + ") needs a card.name_hyphenation entry");
                        used.add(key);
                        List<String> lines = CardRenderer.handNameLines(font, name, table);
                        String head = word.substring(0, at) + "-";
                        String tail = word.substring(at);
                        int i = lines.indexOf(head) >= 0 ? lines.indexOf(head)
                                : java.util.stream.IntStream.range(0, lines.size())
                                        .filter(k -> lines.get(k).endsWith(" " + head))
                                        .findFirst().orElse(-1);
                        assertTrue(i >= 0 && i + 1 < lines.size() && lines.get(i + 1).startsWith(tail),
                                tag + ": " + name + " should break as " + head + " / " + tail + " but got " + lines);
                        assertWholeWords(name, lines, CardRenderer.HAND_NAME_W, tag + " hand card");
                    }
                    assertWholeWords(name, CardRenderer.bannerNameLines(font, name, table),
                            CardRenderer.BANNER_NAME_W, tag + " zoomed card");
                }
                assertEquals(used, table.keySet(), tag + ": unused card.name_hyphenation entries");
            }
        } finally {
            UiMessages.selectLanguage("en");
        }
    }
}
