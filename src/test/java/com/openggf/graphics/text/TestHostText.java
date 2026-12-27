package com.openggf.graphics.text;

import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.text.FontShaper;
import com.openggf.platform.text.Graphemes;

import org.junit.jupiter.api.Test;
import com.openggf.graphics.MenuGlyphs;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** ROM-free and GL-free checks of the shared host text owner. */
class TestHostText {
    private static final HostText TEXT = HostText.shared();
    private static final TextLanguage EN = TextLanguage.of("en");

    @Test
    void cachedMeasurementsStayWithTheirLanguageRoleAndLineBreaks() {
        FontRegistry registry = FontRegistry.bundled();
        HostText host = new HostText(registry);
        String mixed = "OpenGGF العربية ไทย 42";
        String block = "\r\n" + mixed + "\rA\n";
        assertEquals(List.of("", mixed, "A", ""), HostText.lines(block));
        assertEquals(List.of(""), HostText.lines(""));
        for (String tag : List.of("en", "ar", "th", "zh-Hant", "zh-Hans", "en")) {
            TextLanguage language = TextLanguage.of(tag);
            for (TextFace role : TextFace.values()) {
                NativeFace face = registry.nativeFace(role);
                LineMetrics expected = new LineMetrics(face.cellHeight(), face.baseline(),
                        face.ascent(), face.descent());
                for (HostFace preferred : registry.preferred(role, language)) {
                    if (preferred.available()) expected = expected.include(preferred.ascent(), preferred.descent());
                }
                LineMetrics metrics = host.lineMetrics(role, language);
                assertEquals(expected, metrics);
                assertSame(metrics, host.lineMetrics(role, TextLanguage.of(tag)));
                assertEquals(expected.scaled(2), metrics.scaled(2));
                int width = host.shape(mixed, role, language).width();
                assertEquals(width, host.width(mixed, role, language));
                assertEquals(width, host.width(block, role, language));
                assertEquals(width, host.width(block, role, TextLanguage.of(tag)));
            }
        }
    }

    @Test
    void printableAsciiUsesProportionalMenuMetricsAndFixedOverlayCells() {
        ShapedLine compact = TEXT.shape("OpenGGF 1.0", TextFace.COMPACT, EN);
        ShapedLine label = TEXT.shape("OpenGGF 1.0", TextFace.LABEL, EN);
        ShapedLine fixed = TEXT.shape("OpenGGF 1.0", TextFace.FIXED, EN);
        assertEquals(60, compact.width());
        assertEquals(90, label.width());
        assertEquals(66, fixed.width());
        assertEquals(10, compact.glyphs().size(), "Spaces draw nothing on the ASCII fast path");
        for (PlacedGlyph glyph : fixed.glyphs()) {
            assertEquals(PlacedGlyph.Kind.NATIVE, glyph.kind());
            assertEquals(glyph.cluster() * 6, glyph.x(), "Overlay cells keep their original positions");
        }
        assertEquals(10, TEXT.shape("iWi", TextFace.COMPACT, EN).width());
        assertEquals(15, TEXT.shape("iWi", TextFace.LABEL, EN).width());
        assertEquals(18, TEXT.shape("iWi", TextFace.FIXED, EN).width());
        assertEquals(new LineMetrics(8, 7, 7, 1), TEXT.lineMetrics(TextFace.COMPACT, EN));
        assertEquals(8, TEXT.lineMetrics(TextFace.FIXED, EN).lineHeight());
        assertEquals(10, TEXT.lineMetrics(TextFace.LABEL, EN).lineHeight());
        assertEquals("iiii...", TEXT.fit("iiiiWWWW", 20, TextFace.COMPACT, EN));
        assertEquals("OpenGGF...", TEXT.fit("OpenGGF settings", 60, TextFace.FIXED, EN));
        assertEquals("..", TEXT.fit("OpenGGF", 12, TextFace.FIXED, EN));
    }

    @Test
    void anotherWindowBringsItsOwnFontsAndSize() {
        TextLanguage arabic = TextLanguage.of("ar");
        HostText once = HostText.withFonts("fonts/window-fonts.json", 1);
        HostText twice = HostText.withFonts("fonts/window-fonts.json", 2);
        ShapedLine small = once.shape("حفظ المستوى", TextFace.COMPACT, arabic);
        ShapedLine large = twice.shape("حفظ المستوى", TextFace.COMPACT, arabic);
        assertTrue(small.complete() && large.complete());
        assertEquals(2, large.width() / (double) small.width(), .15, "The scale multiplies the manifest's pixel sizes");
        ShapedLine latin = once.shape("OpenGGF", TextFace.COMPACT, EN);
        assertTrue(latin.glyphs().stream().noneMatch(glyph -> glyph.kind() == PlacedGlyph.Kind.NATIVE),
                "A manifest without a native face never falls back to the menu's pixel lettering");
        assertThrows(java.io.UncheckedIOException.class, () -> HostText.withFonts("fonts/absent.json", 1));
    }

    @Test
    void europeanAndCyrillicTextStaysInTheAuthoredMenuLettering() {
        Map<String, String> samples = Map.of(
                "es", "Configuración ¿Guardar? ¡Sí! Año",
                "fr", "Paramètres « vidéo » Œuvre déjà été",
                "de", "Übernehmen Größe Ärger Öl",
                "pt-BR", "Configurações ação não Ônibus",
                "pt-PT", "Definições gravação",
                "it", "Proprietà città perché è",
                "pl", "Zażółć gęślą jaźń ŁÓDŹ",
                "id", "Pengaturan suara",
                "ru", "Настройки звука Ёлка щука ЭЮЯ");
        samples.forEach((tag, sample) -> {
            for (TextFace role : TextFace.values()) {
                ShapedLine line = TEXT.shape(sample, role, TextLanguage.of(tag));
                assertTrue(line.complete(), tag + " " + line.missing());
                assertTrue(line.glyphs().stream().allMatch(g -> g.kind() == PlacedGlyph.Kind.NATIVE),
                        () -> tag + " must not leave the native lettering: " + fonts(line));
                MenuGlyphs.Face artwork = role == TextFace.FIXED ? MenuGlyphs.Face.FIXED
                        : role == TextFace.LABEL ? MenuGlyphs.Face.BOLD : MenuGlyphs.Face.LIGHT;
                int expected = sample.codePoints().map(cp -> MenuGlyphs.advance(artwork, cp)).sum();
                assertEquals(expected, line.width(), tag + " native advances must match shaped placement");
                for (PlacedGlyph glyph : line.glyphs())
                    assertEquals(MenuGlyphs.advanceIndex(artwork, glyph.glyph()), glyph.advance());
                boolean tall = sample.codePoints().anyMatch(cp -> Character.isUpperCase(cp)
                        && Normalizer.normalize(Character.toString(cp), Normalizer.Form.NFD).length() > 1);
                assertEquals(!tall ? 0 : artwork == MenuGlyphs.Face.BOLD ? 1 : 2, line.above(),
                        tag + " only a mark over a capital leaves the native cell");
            }
        });
        for (String pair : new String[] {"ÜU", "ÉE", "ŚS", "ŹZ", "ÂA", "ÑN", "ÇC", "ЁЕ", "ЙИ"})
            assertArrayEquals(java.util.Arrays.copyOf(MenuGlyphs.rows(MenuGlyphs.index(pair.charAt(1))), 7),
                    java.util.Arrays.copyOf(MenuGlyphs.rows(MenuGlyphs.index(pair.charAt(0))), 7),
                    pair + ": a capital is as tall with a mark as without");
        ShapedLine decomposed = TEXT.shape("é", TextFace.COMPACT, EN);
        assertEquals(TEXT.shape("é", TextFace.COMPACT, EN).glyphs().getFirst().glyph(),
                decomposed.glyphs().getFirst().glyph(), "Decomposed input normalizes to the same native letter");
        assertEquals(6, decomposed.width());
    }

    @Test
    void hanGlyphFormsFollowTheLanguageAndHangulAndKanaAreCovered() {
        String bone = "骨"; // 骨 differs between Simplified, Traditional and Japanese forms
        String hans = fonts(TEXT.shape(bone, TextFace.COMPACT, TextLanguage.of("zh-Hans")));
        String hant = fonts(TEXT.shape(bone, TextFace.COMPACT, TextLanguage.of("zh-TW")));
        String ja = fonts(TEXT.shape(bone, TextFace.COMPACT, TextLanguage.of("ja")));
        assertTrue(hans.contains("zh-hans"), hans);
        assertTrue(hant.contains("zh-hant"), hant);
        assertTrue(ja.contains("-ja"), ja);
        for (String[] sample : new String[][] {{"ja", "設定を保存しました。カタカナ"}, {"ko", "설정 저장 완료"},
                {"zh-Hans", "保存设置（需要重启）"}, {"zh-Hant", "儲存設定（需要重新啟動）"}}) {
            ShapedLine line = TEXT.shape(sample[1], TextFace.COMPACT, TextLanguage.of(sample[0]));
            assertTrue(line.complete(), sample[0] + " " + line.missing());
            assertTrue(line.width() > 0);
        }
        LineMetrics ja13 = TEXT.lineMetrics(TextFace.COMPACT, TextLanguage.of("ja"));
        assertTrue(ja13.lineHeight() >= 13, "Ten-pixel CJK keeps a legible pitch: " + ja13);
    }

    @Test
    void arabicAndUrduAreJoinedRightToLeftByTheShaper() {
        TextLanguage ar = TextLanguage.of("ar");
        String word = "سلام";
        ShapedLine joined = TEXT.shape(word, TextFace.COMPACT, ar);
        assertTrue(joined.complete());
        assertTrue(fonts(joined).contains("arabic"), fonts(joined));
        List<Integer> isolated = new ArrayList<>();
        for (int i = 0; i < word.length(); i++) {
            isolated.add(TEXT.shape(word.substring(i, i + 1), TextFace.COMPACT, ar).glyphs().getFirst().glyph());
        }
        List<Integer> contextual = joined.glyphs().stream().map(PlacedGlyph::glyph).collect(Collectors.toList());
        java.util.Collections.reverse(contextual); // visual order is right to left
        assertNotEquals(isolated, contextual, "Joining must select contextual forms, not isolated glyphs");
        PlacedGlyph first = joined.glyphs().stream().filter(g -> g.cluster() == 0).findFirst().orElseThrow();
        assertTrue(joined.glyphs().stream().allMatch(g -> g.x() <= first.x()),
                "The first logical letter is the rightmost in right-to-left text");
        ShapedLine urdu = TEXT.shape("ٹھیک ہے، ڈرائیو اور ڑ ں ے", TextFace.COMPACT, TextLanguage.of("ur"));
        assertTrue(urdu.complete(), urdu.missing().toString());
        ShapedLine mixed = TEXT.shape("حفظ ROM 123", TextFace.COMPACT, ar);
        assertTrue(mixed.complete());
        assertTrue(fonts(mixed).contains("menu"), "Latin and digits inside Arabic keep the native lettering");
    }

    @Test
    void indicConjunctsAndReorderingComeFromTheShaper() {
        for (String[] sample : new String[][] {{"hi", "कि", "क्ष"}, {"bn", "কি", "ক্ষ"}}) {
            TextLanguage language = TextLanguage.of(sample[0]);
            ShapedLine reordered = TEXT.shape(sample[1], TextFace.COMPACT, language);
            assertTrue(reordered.complete());
            assertEquals(2, reordered.glyphs().size());
            // The pre-base vowel sign is the second character but the first glyph.
            assertTrue(reordered.glyphs().get(0).glyph() != TEXT.shape(sample[1].substring(0, 1),
                    TextFace.COMPACT, language).glyphs().getFirst().glyph(), sample[0] + " i-matra precedes its consonant");
            ShapedLine conjunct = TEXT.shape(sample[2], TextFace.COMPACT, language);
            assertTrue(conjunct.complete());
            assertTrue(conjunct.glyphs().size() < sample[2].length(), sample[0] + " conjunct is a ligature");
            assertEquals(1, Graphemes.count(sample[2]), "Conjuncts are one grapheme for editing and fitting");
        }
        ShapedLine thai = TEXT.shape("น้ำ การตั้งค่า", TextFace.COMPACT, TextLanguage.of("th"));
        assertTrue(thai.complete());
        assertTrue(fonts(thai).contains("thai"));
        int widthOfBase = TEXT.shape("น", TextFace.COMPACT, TextLanguage.of("th")).width();
        assertTrue(thai.glyphs().stream().anyMatch(g -> g.advance() == 0), "Thai marks stack with zero advance");
        assertTrue(widthOfBase > 0);
    }

    @Test
    void shapedGlyphsMatchAnIndependentLayoutEngineUsingTheSameFonts() throws Exception {
        String[][] samples = {
                {"ar", "fonts/NotoSansArabicUI-Regular.ttf", "11", "الإعدادات"},
                {"ur", "fonts/NotoSansArabicUI-Regular.ttf", "11", "ترتیبات ٹھیک ہے"},
                {"hi", "fonts/NotoSansDevanagariUI-Regular.ttf", "12", "सेटिंग्स क्षमा कि"},
                {"bn", "fonts/NotoSansBengaliUI-Regular.ttf", "12", "সেটিংস ক্ষমা কি"},
                {"th", "fonts/NotoSansThai-Regular.ttf", "11", "การตั้งค่า น้ำ"}};
        FontRenderContext context = new FontRenderContext(null, false, false);
        for (String[] sample : samples) {
            Font font;
            try (InputStream in = getClass().getClassLoader().getResourceAsStream(sample[1])) {
                font = Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(Float.parseFloat(sample[2]));
            }
            char[] chars = sample[3].toCharArray();
            boolean rtl = sample[0].equals("ar") || sample[0].equals("ur");
            GlyphVector reference = font.layoutGlyphVector(context, chars, 0, chars.length,
                    rtl ? Font.LAYOUT_RIGHT_TO_LEFT : Font.LAYOUT_LEFT_TO_RIGHT);
            List<Integer> expected = new ArrayList<>();
            for (int i = 0; i < reference.getNumGlyphs(); i++) expected.add(reference.getGlyphCode(i));
            List<Integer> actual = TEXT.shape(sample[3], TextFace.COMPACT, TextLanguage.of(sample[0])).glyphs().stream()
                    .map(PlacedGlyph::glyph).toList();
            assertEquals(expected, actual, sample[0] + " glyph sequence must match the JDK layout engine");
        }
    }

    @Test
    void scriptsWithoutABundledShaperAreReportedMissingInsteadOfDrawnAsIsolatedGlyphs() {
        // Unifont has Tamil and Gujarati glyphs, but only an OpenType shaper can order and join them.
        for (String sample : new String[] {"தமிழ்", "ગુજરાતી"}) {
            ShapedLine line = TEXT.shape(sample, TextFace.COMPACT, EN);
            assertFalse(line.complete(), sample);
            assertTrue(line.glyphs().stream().allMatch(g -> g.kind() == PlacedGlyph.Kind.MISSING), fonts(line));
        }
        ShapedLine emoji = TEXT.shape("A👨‍👩‍👧B", TextFace.COMPACT, EN);
        assertEquals(List.of("👨‍👩‍👧"), emoji.missing(), "A ZWJ family is one missing cluster");
        assertEquals(18, emoji.width());
        ShapedLine controls = TEXT.shape("⁨ROM⁩‍", TextFace.COMPACT, EN);
        assertTrue(controls.complete(), "Bidi isolates and joiners are invisible, not missing");
        assertEquals(18, controls.width());
    }

    @Test
    void fittingNeverSplitsAGraphemeAndStaysWithinTheWidth() {
        String[][] samples = {{"en", "Zoé 👨‍👩‍👧 family name"}, {"hi", "क्षमा क्षमा क्षमा क्षमा"},
                {"ar", "الإعدادات المتقدمة للعبة"}, {"ja", "設定を保存しました。ゲームを再起動"}, {"th", "การตั้งค่าเสียงและภาพ"}};
        for (String[] sample : samples) {
            TextLanguage language = TextLanguage.of(sample[0]);
            for (int max = 20; max < 120; max += 7) {
                String fitted = TEXT.fit(sample[1], max, TextFace.COMPACT, language);
                assertTrue(TEXT.width(fitted, TextFace.COMPACT, language) <= max, fitted + " @" + max);
                if (fitted.endsWith("...") && fitted.length() > 3) {
                    String kept = fitted.substring(0, fitted.length() - 3);
                    assertTrue(sample[1].startsWith(kept));
                    assertTrue(Graphemes.isBoundary(sample[1], kept.length()), sample[0] + " split at " + kept.length());
                }
            }
        }
    }

    @Test
    void wrappingUsesLanguageBreaksAndEveryLineFits() {
        String[][] samples = {{"th", "การตั้งค่าเสียงและภาพสำหรับเกมนี้"}, {"ja", "設定を保存しました。ゲームを再起動してください"},
                {"zh-Hans", "保存设置后需要重新启动游戏才能生效"}, {"ar", "حفظ الإعدادات الآن من فضلك قبل الخروج"},
                {"hi", "सेटिंग्स सहेजने के लिए खेल को फिर से शुरू करें"}, {"de", "Donaudampfschifffahrtsgesellschaftskapitän fährt"},
                {"fr", "Les paramètres vidéo seront appliqués au prochain démarrage"}};
        for (String[] sample : samples) {
            TextLanguage language = TextLanguage.of(sample[0]);
            List<String> lines = TEXT.wrap(sample[1], 80, TextFace.COMPACT, language);
            assertTrue(lines.size() > 1, sample[0]);
            for (String line : lines) {
                assertTrue(TEXT.width(line, TextFace.COMPACT, language) <= 80, sample[0] + ": " + line);
            }
            assertEquals(sample[1].replace(" ", ""), String.join("", lines).replace(" ", ""), "Wrapping loses no text");
            for (String line : lines) assertFalse(line.isEmpty());
        }
        List<String> thai = TEXT.wrap("การตั้งค่าเสียงและภาพ", 60, TextFace.COMPACT, TextLanguage.of("th"));
        assertTrue(thai.stream().allMatch(line -> Graphemes.isBoundary(line, 0)));
        assertEquals(List.of("", "A", ""), TEXT.wrap("\nA\n", 40, TextFace.COMPACT, EN));
    }

    @Test
    void wrappedLinesKeepTheirParagraphDirection() {
        TextLanguage ar = TextLanguage.of("ar");
        record Case(String text, TextLanguage language, boolean rightToLeft, boolean mixed) { }
        Case[] cases = {
                new Case("هذا المشروع غير تابع لشركة Sega ولا يحظى بتأييدها. Sonic the Hedgehog وكل الشخصيات "
                        + "والأسماء والعلامات التجارية ملك لشركة Sega Corporation. بيانات ROM يوفرها المستخدم.", ar, true, true),
                // Translated messages often open with a key name or number: still right to left.
                new Case("D-pad 2026 تحريك المؤشر، A اختيار، X مفتاح، Y عرض الممثل، Start الأوامر والخط الزمني", ar, true, true),
                // An English interface keeps a Latin-first paragraph left to right.
                new Case("OpenGGF ROM Sonic the Hedgehog Sega Mega Drive 2026 حفظ الإعدادات الآن من فضلك قبل الخروج", EN, false, true),
                // An English fallback message stays left to right in Arabic, also where a line starts inside the
                // Arabic name inserted into it.
                new Case("\u2068مشروع كبير طويل جدا\u2069 could not be loaded today", ar, false, true),
                // Text with no right-to-left letters stays left to right in Arabic.
                new Case("Sonic the Hedgehog 2 for the Sega Mega Drive / Genesis, 1992 ROM", ar, false, false)};
        for (Case test : cases) {
            int crossedStarts = 0;
            for (int width = 60; width <= 300; width += 4) {
                List<String> lines = TEXT.wrap(test.text(), width, TextFace.COMPACT, test.language());
                StringBuilder joined = new StringBuilder();
                for (String line : lines) {
                    String visible = line.replace("\u200E", "").replace("\u200F", "");
                    boolean ownRightToLeft = !new java.text.Bidi(visible, test.rightToLeft()
                            ? java.text.Bidi.DIRECTION_DEFAULT_RIGHT_TO_LEFT : java.text.Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
                            .baseIsLeftToRight();
                    if (ownRightToLeft != test.rightToLeft()) crossedStarts++;
                    ShapedLine shaped = TEXT.shape(line, TextFace.COMPACT, test.language());
                    assertEquals(test.rightToLeft(), shaped.rightToLeft(), width + " px: " + visible);
                    assertTrue(shaped.complete(), width + " px: " + shaped.missing());
                    assertTrue(shaped.width() <= width, width + " px: " + visible);
                    assertTrue(line.equals(visible) || line.equals("\u200E\u200E" + visible)
                            || line.equals("\u200F\u200F" + visible), "Marks stand only at the start: " + line);
                    joined.append(visible);
                }
                assertEquals(test.text().replace(" ", ""), joined.toString().replace(" ", ""),
                        "Wrapping loses no text at " + width + " px");
                String rejoined = HostText.joinWrapped(lines);
                assertTrue(rejoined.startsWith(lines.getFirst()), rejoined);
                String rest = rejoined.substring(lines.getFirst().length());
                assertFalse(rest.contains("\u200E") || rest.contains("\u200F"), "Only the first line keeps its marks");
                assertEquals(test.rightToLeft(), TEXT.shape(rejoined, TextFace.COMPACT, test.language()).rightToLeft(),
                        "Rejoined lines keep the paragraph's direction: " + rejoined);
            }
            // Mixed paragraphs must produce lines that would flip without the mark, or nothing was tested.
            assertEquals(test.mixed(), crossedStarts > 0, test.text());
        }
        for (String line : TEXT.wrap("Sonic the Hedgehog and friends run through the zone", 80, TextFace.COMPACT, EN))
            assertFalse(line.contains("\u200E") || line.contains("\u200F"), "Unmixed text gets no marks: " + line);
    }

    @Test
    void arabicAndUrduKeepANumberInOnePiece() {
        for (String tag : List.of("ar", "ur")) {
            for (String number : List.of("+5", "-5", "+25%", "\u00B13", "1'23\"45", "0:12.34", "-\u206812\u2069", "+\u06F5", "\u206845\u2069\u00B0")) {
                for (String text : List.of(number, "سرعت " + number + " ہے", "Sonic سرعت " + number)) {
                    String visible = number.replace("\u2068", "").replace("\u2069", "");
                    assertEquals(visible, drawn(text, tag, visible.chars().mapToObj(Character::toString).toList()),
                            tag + ": " + text);
                }
            }
        }
        assertEquals("3-5", drawn("3-5", "ar", List.of("3", "-", "5")), "A range is not a negative number");
    }

    @Test
    void arabicAndUrduLinesTakeTheirDirectionFromTheirOwnLettersAndThenFromTheValuesInThem() {
        record Case(String tag, String text, boolean rightToLeft, String drawn) { }
        for (Case test : List.of(
                new Case("ur", "Stageplay محفوظ کریں", true, "کمS"),
                new Case("ar", "Sonic 3 & Knuckles", false, "S3K"),
                new Case("ar", "\u2068مشروع\u2069 in this library", false, "مil"),
                new Case("ar", "\u2068Motobug\u2069 \u2068B\u2069", false, "MB"),
                new Case("ur", "\u2068موٹو بگ\u2069 \u2068B\u2069", true, "Bم"),
                // A stage name made of values, inside a sentence and inside a value of an English message.
                new Case("ur", "\u2068\u2068کوارٹز\u2069 \u20682 / \u2068حال\u2069\u2069\u2069 مکمل", true, "مح/2و"),
                new Case("ar", "Loading \u2068\u2068کوارٹز\u2069 \u20682 / \u2068حال\u2069\u2069\u2069", false, "Lح/2و"))) {
            assertEquals(test.rightToLeft(), TEXT.shape(test.text(), TextFace.COMPACT, TextLanguage.of(test.tag())).rightToLeft(),
                    test.text());
            assertEquals(test.drawn(), drawn(test.text(), test.tag(),
                    test.drawn().chars().mapToObj(Character::toString).toList()), test.text());
        }
    }

    @Test
    void arabicTextMayHoldAVeryLongNumberOrOpenWithAMarkOfItsOwn() {
        TextLanguage ar = TextLanguage.of("ar");
        // A mod's description can hold anything, and the Mods screen measures all of it at once.
        assertTrue(TEXT.shape("1".repeat(4_000) + " سرعت", TextFace.COMPACT, ar).rightToLeft());
        assertTrue(TEXT.shape("\u200E.bk2\u200E سرعت", TextFace.COMPACT, ar).rightToLeft());
    }

    /** The given characters, each once in the text, in the order they are drawn from left to right. */
    private static String drawn(String text, String tag, List<String> characters) {
        ShapedLine line = TEXT.shape(text, TextFace.COMPACT, TextLanguage.of(tag));
        return characters.stream().sorted(java.util.Comparator.comparingInt(character -> line.glyphs().stream()
                .filter(glyph -> glyph.cluster() == text.indexOf(character)).findFirst().orElseThrow().x()))
                .collect(Collectors.joining());
    }

    @Test
    void lineMetricsReserveTallerScriptsWithoutShrinkingThem() {
        for (String tag : new String[] {"ar", "ur", "hi", "bn", "th"}) {
            LineMetrics compact = TEXT.lineMetrics(TextFace.COMPACT, TextLanguage.of(tag));
            assertTrue(compact.lineHeight() >= 15, tag + " " + compact);
            assertEquals(7, compact.baseline(), "Callers' cell baseline is unchanged");
            ShapedLine line = TEXT.shape(switch (tag) {
                case "ar" -> "الإعدادات"; case "ur" -> "ترتیبات"; case "hi" -> "सेटिंग्स";
                case "bn" -> "সেটিংস"; default -> "การตั้งค่า"; }, TextFace.COMPACT, TextLanguage.of(tag));
            assertTrue(line.metrics().lineHeight() <= compact.lineHeight(), "The reserved pitch covers real lines");
        }
        assertEquals(8, TEXT.lineMetrics(TextFace.COMPACT, TextLanguage.of("ru")).lineHeight());
    }

    @Test
    void caretAndHitTestingUseTheShapedPositions() {
        ShapedLine line = TEXT.shape("Zoé!", TextFace.COMPACT, EN);
        assertEquals(0, line.caretX(0));
        assertEquals(12, line.caretX(2));
        assertEquals(18, line.caretX(3), "Inside a cluster takes the following boundary");
        assertEquals(18, line.caretX(4));
        assertEquals(20, line.caretX(5));
        assertEquals(5, line.hitIndex(100));
        assertEquals(4, line.hitIndex(19), "Hit-testing returns grapheme boundaries only");
    }

    @Test
    void activatingTheContextChangesItsRevisionOnlyOnRealChanges() {
        TextLanguage before = HostTextContext.current();
        try {
            HostTextContext.activate(TextLanguage.of("fr"));
            long revision = HostTextContext.revision();
            HostTextContext.activate(TextLanguage.of("fr"));
            assertEquals(revision, HostTextContext.revision());
            HostTextContext.activate(java.util.Locale.forLanguageTag("ar"));
            assertEquals(revision + 1, HostTextContext.revision());
            assertEquals("ar", HostTextContext.current().tag());
        } finally {
            HostTextContext.activate(before);
        }
    }

    @Test
    void addedFontScriptsUseCanonicalIsoTagsInsteadOfGuessedNamePrefixes() throws Exception {
        var method = OpenTypeFace.class.getDeclaredMethod("scriptTag", Character.UnicodeScript.class);
        method.setAccessible(true);
        var aliases = Map.of(
                Character.UnicodeScript.MALAYALAM, "Mlym",
                Character.UnicodeScript.TAMIL, "Taml",
                Character.UnicodeScript.GURMUKHI, "Guru",
                Character.UnicodeScript.GUJARATI, "Gujr",
                Character.UnicodeScript.KANNADA, "Knda",
                Character.UnicodeScript.SYRIAC, "Syrc",
                Character.UnicodeScript.TAI_THAM, "Lana",
                Character.UnicodeScript.CANADIAN_ABORIGINAL, "Cans",
                Character.UnicodeScript.MIAO, "Plrd");
        for (var alias : aliases.entrySet())
            assertEquals(alias.getValue(), method.invoke(null, alias.getKey()),
                    "HarfBuzz needs the ISO 15924 tag for " + alias.getKey());
    }

    private static String fonts(ShapedLine line) {
        return line.glyphs().stream().map(PlacedGlyph::fontName).distinct().collect(Collectors.joining(","));
    }

    /** Android has no HarfBuzz or FreeType natives; its host shapes the same bundled fonts. */
    @Test
    void hostShaperDrawsJoinedAndReorderedScripts() {
        FontShaper shaper = (bytes, pixels) -> new FontShaper.Font() {
            @Override public int ascent() { return pixels; }
            @Override public int descent() { return 3; }
            @Override public boolean covers(int codePoint) { return codePoint != 'x'; }
            @Override public FontShaper.Run shape(String text, int start, int end, boolean rtl, Locale language) {
                int[] clusters = IntStream.range(start, end).map(i -> rtl ? end - 1 - (i - start) : i).toArray();
                return new FontShaper.Run(IntStream.of(clusters).map(text::charAt).toArray(), clusters,
                        IntStream.of(clusters).map(i -> 5 * 64).toArray());
            }
            @Override public FontShaper.Coverage coverage(int glyph) {
                return new FontShaper.Coverage(1, 1, 2, -glyph, new byte[] {-1});
            }
        };
        PlatformHost host = mock(PlatformHost.class);
        when(host.fontShaper()).thenReturn(shaper);
        PlatformRuntime.install(host);
        try {
            HostText text = new HostText(FontRegistry.bundled());
            Map.of("ar", "العربية", "bn", "বাংলা", "hi", "हिन्दी", "th", "ไทย", "ur", "اردو").forEach((tag, name) -> {
                // The language picker draws every name in the current language, not its own.
                ShapedLine line = text.shape(name, TextFace.COMPACT, EN);
                assertTrue(line.complete(), () -> tag + " " + line.missing());
                assertEquals(name.length() * 5, line.width(), tag);
                int first = line.rightToLeft() ? name.length() - 1 : 0;
                assertEquals(first, line.glyphs().getFirst().cluster(), tag + " runs from the left edge");
                assertEquals(-name.charAt(first), line.glyphs().getFirst().bitmap().top(), tag);
            });
        } finally {
            PlatformRuntime.clear();
        }
    }
}
