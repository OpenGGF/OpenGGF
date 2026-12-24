package slaytherobotnik;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.scene.SceneCanvas;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import slaytherobotnik.content.Content;
import slaytherobotnik.core.*;
import slaytherobotnik.run.*;
import slaytherobotnik.ui.SmallFont;

/** Verifies every game content key resolves against the mod's ARB catalogs and non-ASCII text wraps cleanly. */
class CatalogCompletenessTest {
    private static final Path I18N_ROOT = Files.isRegularFile(Path.of("src/main/resources/META-INF/openggf-mod.yaml"))
            ? Path.of("src/main/resources/i18n") : Path.of("examples/slay-the-robotnik/src/main/resources/i18n");
    private static final List<String> ALL_LOCALES = List.of(
            "en", "ar", "bn", "de", "es", "es-419", "fr", "hi", "id", "it",
            "ja", "ko", "pl", "pt-BR", "pt-PT", "ru", "th", "ur", "zh-Hans", "zh-Hant");

    private static ModMessageCatalog loadModCatalog() throws Exception {
        Map<String, String> docs = new LinkedHashMap<>();
        Path source = I18N_ROOT.resolve("source/slay-the-robotnik.arb");
        docs.put("source/slay-the-robotnik.arb", Files.readString(source, StandardCharsets.UTF_8));
        try (var stream = Files.list(I18N_ROOT.resolve("locales"))) {
            for (Path p : stream.filter(f -> f.toString().endsWith(".arb")).sorted().toList()) {
                docs.put("locales/" + p.getFileName(), Files.readString(p, StandardCharsets.UTF_8));
            }
        }
        ModMessageCatalog cat = ModMessageCatalog.fromDocuments(
                "slay-the-robotnik", docs, ModInputLimits.production());
        assertTrue(cat.findings().isEmpty(), "Catalog findings: " + cat.findings());
        return cat;
    }

    @Test
    void everyContentKeyExistsAndFormatsAcrossLocales() throws Exception {
        Catalog content = Content.build();
        CharacterDef sonic = content.character("sonic");
        RunState rs = new RunState(content, sonic, 1L);
        Combat dummyCombat = new Combat(rs, List.of(), "test");
        ModMessageCatalog m = loadModCatalog();
        List<String> problems = new ArrayList<>();

        String previous = UiMessages.locale().toLanguageTag();
        try {
            for (String tag : List.of("en", "de", "ja", "ar", "th", "ru", "es-419", "zh-Hans")) {
                UiMessages.selectLanguage(tag);
                check(m, "mod.name", problems, tag);
                check(m, "mod.description", problems, tag);

                for (CardDef def : content.allCards()) {
                    for (boolean up : new boolean[] {false, true}) {
                        Card card = new Card(def, up);
                        String name = Cards.name(m, card);
                        if (name.startsWith("card.")) problems.add(tag + " missing card name: " + def.id());
                        String text = Cards.describe(m, card, dummyCombat, null);
                        if (text.contains("{") || text.contains("}") || text.startsWith("card.")) {
                            problems.add(tag + " bad card text: " + def.id() + " -> " + text);
                        }
                        for (String kw : def.keywords(up)) {
                            check(m, TextKeys.keywordName(kw), problems, tag);
                            check(m, TextKeys.keywordTip(kw), problems, tag);
                        }
                    }
                }
                for (Catalog.RelicEntry entry : content.allRelics()) {
                    Relic r = entry.factory().get();
                    check(m, TextKeys.relicName(r.id()), problems, tag);
                    check(m, TextKeys.relicDesc(r.id()), problems, tag);
                    if (!r.flavor().isEmpty()) check(m, TextKeys.relicFlavor(r.id()), problems, tag);
                }
                for (PotionDef p : content.allPotions()) {
                    check(m, TextKeys.potionName(p.id()), problems, tag);
                    Msg descMsg = p.describeMsg(p.potency());
                    String desc = descMsg.resolve(m);
                    if (desc.contains("{") || desc.equals(descMsg.id())) {
                        problems.add(tag + " bad potion desc: " + p.id() + " -> " + desc);
                    }
                }
                for (CharacterDef c : content.characters()) {
                    check(m, TextKeys.heroStat(c.id()), problems, tag);
                    check(m, TextKeys.heroBlurb(c.id()), problems, tag);
                }
                for (int act = 1; act <= content.actCount(); act++) {
                    check(m, TextKeys.actName(act), problems, tag);
                    check(m, TextKeys.actZone(act), problems, tag);
                    check(m, TextKeys.actDesc(act), problems, tag);
                }
                for (String rt : List.of(RoomType.MONSTER, RoomType.ELITE, RoomType.EVENT,
                        RoomType.TREASURE, RoomType.SHOP, RoomType.REST, RoomType.BOSS)) {
                    check(m, TextKeys.roomType(rt), problems, tag);
                    check(m, TextKeys.roomHint(rt), problems, tag);
                }
                for (CardType ct : CardType.values()) check(m, TextKeys.cardType(ct), problems, tag);
                for (EventDef ev : content.allEvents()) {
                    check(m, TextKeys.eventTitle(ev.id()), problems, tag);
                    Run run = Run.start(content, "sonic", 7L);
                    run.enterEvent(ev.id());
                    EventRoom room = (EventRoom) run.room();
                    String resolved = room.text().resolve(m);
                    if (resolved.equals(room.text().id())) {
                        problems.add(tag + " unresolved event text: " + room.text().id());
                    }
                }
            }
        } finally {
            UiMessages.selectLanguage(previous);
        }

        assertTrue(problems.isEmpty(), "Catalog problems:\n"
                + String.join("\n", problems.subList(0, Math.min(20, problems.size()))));
    }

    @Test
    void allNineteenLocalesAreLoadedAndDistinctFromMissingIds() throws Exception {
        ModMessageCatalog m = loadModCatalog();
        String previous = UiMessages.locale().toLanguageTag();
        try {
            UiMessages.selectLanguage("en");
            String englishDesc = m.text("mod.description");
            for (String tag : ALL_LOCALES) {
                UiMessages.selectLanguage(tag);
                String desc = m.text("mod.description");
                assertFalse(desc.equals("mod.description"), "Unresolved mod.description for " + tag);
                if (!tag.equals("en")) {
                    assertFalse(desc.equals(englishDesc), "Expected translated mod.description for " + tag);
                }
            }
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    @Test
    void smallFontWrapsCjkAndThaiWithoutSpaces() throws Exception {
        SmallFont font = new SmallFont(CatalogCompletenessTest.class.getResourceAsStream("/art/font.txt").readAllBytes());
        SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(
                SceneCanvas.class.getClassLoader(),
                new Class<?>[] {SceneCanvas.class},
                (p, m, a) -> switch (m.getName()) {
                    case "textWidth" -> a[0].toString().length() * 8;
                    case "textHeight" -> 12;
                    default -> null;
                });
        font.setLanguage("ja");
        List<String> jaLines = font.wrap(canvas, "すべての敵にダメージを与え、弱体化を付与する。", 80);
        assertTrue(jaLines.size() > 1, "Japanese should wrap without spaces: " + jaLines);
        font.setLanguage("th");
        List<String> thLines = font.wrap(canvas, "สร้างความเสียหายให้ศัตรูทั้งหมดและทำให้เปราะบาง", 100);
        assertTrue(thLines.size() > 1, "Thai should wrap via BreakIterator: " + thLines);
    }

    @Test
    void smallFontUsesUniformHostFaceAcrossMixedGermanParagraph() throws Exception {
        SmallFont font = new SmallFont(CatalogCompletenessTest.class.getResourceAsStream("/art/font.txt").readAllBytes());
        font.setLanguage("de");
        List<String> hostCalls = new ArrayList<>();
        int[] bitmapCalls = {0};
        SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(
                SceneCanvas.class.getClassLoader(),
                new Class<?>[] {SceneCanvas.class},
                (p, m, a) -> switch (m.getName()) {
                    case "textWidth" -> a[0].toString().replace("\u200B", "").length() * 7;
                    case "textHeight" -> 12;
                    case "text" -> {
                        hostCalls.add(a[0].toString());
                        yield null;
                    }
                    case "drawRegion" -> {
                        bitmapCalls[0]++;
                        yield null;
                    }
                    default -> null;
                });
        String narrative = "Tief in den Ruinen ruht ein grünes Idol auf einem Steinsockel. "
                + "Der Boden ringsum ist verdächtig abgelaufen.";
        List<String> lines = font.wrap(canvas, narrative, 160);
        assertTrue(lines.size() >= 3, "Expected multi-line paragraph: " + lines);
        font.drawParagraph(canvas, lines, 0, 0, 0xFFFFFFFF);
        assertTrue(bitmapCalls[0] == 0, "Mixed German paragraph must never fall back to bitmap glyphs");
        assertTrue(hostCalls.size() == lines.size(), "Every line must draw via canvas.text");
        for (String drawn : hostCalls) {
            assertFalse(font.ownFont(drawn),
                    "Every host-block line must carry a non-ASCII char or ZWSP to stay on HostText: " + drawn);
        }
    }

    @Test
    void cardNamesFitWithoutEarlyTruncationInHandAndPreview() throws Exception {
        SmallFont font = new SmallFont(CatalogCompletenessTest.class.getResourceAsStream("/art/font.txt").readAllBytes());
        SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(
                SceneCanvas.class.getClassLoader(),
                new Class<?>[] {SceneCanvas.class},
                (p, m, a) -> switch (m.getName()) {
                    case "textWidth" -> {
                        String s = a[0].toString().replace("\u200B", "");
                        int w = 0;
                        for (int i = 0; i < s.length(); i++) {
                            char ch = s.charAt(i);
                            w += ch == '\u2026' ? 11 : ch < 128 ? 7 : 10;
                        }
                        yield w;
                    }
                    case "textHeight" -> 15;
                    default -> null;
                });

        font.setLanguage("ja");
        for (String name : List.of("ホーミングアタック", "スピンダッシュ", "ドロップダッシュ")) {
            List<String> big = font.wrapBounded(canvas, name, 70, 78, 2, true);
            assertFalse(String.join("", big).contains("\u2026"),
                    "Focused card should show full Japanese name without truncation: " + big);
            List<String> small = font.wrapBounded(canvas, name, 42, 42, 2, true);
            String visibleSmall = String.join("", small).replace("\u2026", "");
            assertTrue(visibleSmall.length() >= 4,
                    "Hand card should show at least 4 CJK characters: " + small);
        }

        font.setLanguage("ar");
        for (String name : List.of("اندفاع دوّار", "هجوم موجه")) {
            List<String> big = font.wrapBounded(canvas, name, 70, 78, 2, true);
            assertFalse(String.join(" ", big).contains("\u2026"),
                    "Focused card should show full Arabic name without truncation: " + big);
            List<String> small = font.wrapBounded(canvas, name, 42, 42, 2, true);
            assertTrue(small.size() <= 2 && String.join(" ", small).length() >= 6,
                    "Hand card should show recognisable Arabic words: " + small);
        }
    }

    private static void check(ModMessageCatalog m, String id, List<String> problems, String tag) {
        String out = m.text(id);
        if (out.equals(id)) problems.add(tag + " unresolved key: " + id);
    }
}
