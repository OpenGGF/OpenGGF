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
    private static final Path MOD = Path.of("examples/slay-the-robotnik/src/main/resources");
    private static ModMessageCatalog messages;
    private static SmallFont font;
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
        assertEquals(List.of("Self-", "Doubt+"), CardRenderer.handNameLines(font, "Self-Doubt+"));
    }

    @Test
    void aWordTooWideEvenSqueezedTakesAVisibleHyphen() {
        List<String> lines = CardRenderer.handNameLines(font, "Invincibility+");
        assertTrue(lines.size() == 2 && lines.get(0).endsWith("-"), "hyphenated: " + lines);
        assertEquals("Invincibility+", lines.get(0).replace("-", "") + lines.get(1));
    }

    @Test
    void haymakerPlusStaysOneWordOnAHandCard() {
        assertEquals(List.of("Haymaker+"), CardRenderer.handNameLines(font, "Haymaker+"));
        assertTrue(font.width(null, "Haymaker+") > CardRenderer.HAND_NAME_W, "the case needs squeezing");
        assertEquals(CardRenderer.HAND_NAME_W, font.fittedWidth("Haymaker+", CardRenderer.HAND_NAME_W));
    }

    @Test
    void longestEnglishNamesShowWholeOnHandAndZoomedCards() {
        for (String name : longestNames(8)) {
            assertWholeWords(name, CardRenderer.handNameLines(font, name), CardRenderer.HAND_NAME_W, "hand card");
            assertWholeWords(name, CardRenderer.bannerNameLines(font, name), CardRenderer.BANNER_NAME_W,
                    "zoomed card");
        }
    }

    @Test
    void everyEnglishHandCardNameShowsWholeWithoutBreakingAWord() {
        for (Card card : everyCard()) {
            String name = Cards.name(messages, card);
            List<String> lines = CardRenderer.handNameLines(font, name);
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
}
