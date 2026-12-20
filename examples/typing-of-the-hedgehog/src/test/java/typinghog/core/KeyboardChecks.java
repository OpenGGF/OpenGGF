package typinghog.core;

import java.util.Map;

/**
 * Behaviour checks for the keyboard-layout guide: the layout tables, language defaults, AUTO
 * from an operating-system reading (Latin, non-Latin, unreadable), the first-launch question and
 * the non-Latin typing filter. Engine-free; run directly with {@code main}.
 */
public final class KeyboardChecks {
    public static void main(String[] args) {
        everyLayoutTypesTheAlphabetOnceAndItsPrompts();
        rowsFollowTheLayout();
        findReportsKeyAndShift();
        languageDefaults();
        autoBuildsTheGuideFromALatinReading();
        autoFallsBackWithoutAReadingOrOnAnotherScript();
        firstLaunchQuestion();
        settingsCycleAndNormalise();
        foreignLettersAreDroppedNotMissed();
        readingsRoundTrip();
        System.out.println("10 keyboard checks passed");
    }

    private static void eq(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }

    private static void yes(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }

    /** A reading as the host would give it: {@code rows} are the four rows' unshifted characters. */
    static int[] reading(String... rows) {
        Map<Integer, Integer> keys = new java.util.HashMap<>();
        for (int row = 0; row < KeyLayout.ROWS; row++) {
            int[] cps = rows[row].codePoints().toArray();
            for (int col = 0; col < KeyLayout.columns(row) && col < cps.length; col++) {
                if (cps[col] != ' ') keys.put(KeyLayout.key(row, col), cps[col]);
            }
        }
        return KeyLayout.read(key -> keys.getOrDefault(key, 0));
    }

    public static void everyLayoutTypesTheAlphabetOnceAndItsPrompts() {
        for (KeyLayout layout : KeyLayout.manual()) {
            String letters = layout.homeRow() + layout.topRow() + layout.bottomRow();
            eq(26, letters.length());
            eq(26, (int) letters.chars().distinct().count());
            // Every character a prompt can ask for is on a drawn key, with or without Shift.
            String prompts = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789,.'!";
            for (char c : prompts.toCharArray()) yes(layout.find(c) >= 0, layout.id() + " cannot type " + c);
            // ABNT2's question mark is on its extra key beside right Shift, which the guide does not draw.
            if (!layout.id().equals("ABNT2")) yes(layout.find('?') >= 0, layout.id() + " cannot type ?");
        }
    }

    public static void rowsFollowTheLayout() {
        eq("asdfghjkl", KeyLayout.byId("US").homeRow());
        eq("qwertyuiop", KeyLayout.byId("US").topRow());
        eq("zxcvbnm", KeyLayout.byId("US").bottomRow());
        eq("qsdfghjklm", KeyLayout.byId("AZERTY").homeRow());
        eq("azertyuiop", KeyLayout.byId("AZERTY").topRow());
        eq("wxcvbn", KeyLayout.byId("AZERTY").bottomRow());
        eq("asdfghjkl", KeyLayout.byId("QWERTZ").homeRow());
        eq("yxcvbnm", KeyLayout.byId("QWERTZ").bottomRow());
        eq("aoeuidhtns", KeyLayout.byId("DVORAK").homeRow());
        eq("pyfgcrl", KeyLayout.byId("DVORAK").topRow());
        eq("arstdhneio", KeyLayout.byId("COLEMAK").homeRow());
        eq("asdfghjkl", KeyLayout.byId("ES").homeRow());
        // Guide labels: capitals for letters, the digit on AZERTY's shifted number row.
        eq("Q", KeyLayout.byId("AZERTY").label(2, 0));
        eq("1", KeyLayout.byId("AZERTY").label(0, 1));
        eq("²", KeyLayout.byId("AZERTY").label(0, 0));
        eq("'", KeyLayout.byId("ABNT2").label(0, 0));
        eq("Ö", KeyLayout.byId("QWERTZ").label(2, 9));
        // Every layout's number row shows the digits 1..0, never AZERTY's unshifted é/è/ç/à.
        for (KeyLayout layout : KeyLayout.manual()) {
            StringBuilder digits = new StringBuilder();
            for (int col = 1; col <= 10; col++) digits.append(layout.label(0, col));
            eq(layout.id() + " 1234567890", layout.id() + " " + digits);
        }
        yes(!KeyLayout.byId("US").drawn(2, 11), "ANSI boards have no ISO key");
        yes(KeyLayout.byId("UK").drawn(2, 11), "ISO boards draw the key left of Enter");
    }

    public static void findReportsKeyAndShift() {
        KeyLayout azerty = KeyLayout.byId("AZERTY");
        int one = azerty.find('1');
        eq(0, KeyLayout.row(one));
        eq(1, KeyLayout.column(one));
        yes(KeyLayout.shift(one), "AZERTY digits need Shift");
        int a = azerty.find('a');
        eq(1, KeyLayout.row(a));
        eq(0, KeyLayout.column(a));
        yes(!KeyLayout.shift(a), "a is unshifted");
        yes(KeyLayout.shift(azerty.find('A')), "capitals need Shift");
        int apostrophe = KeyLayout.byId("QWERTZ").find('\'');
        eq(2, KeyLayout.row(apostrophe));
        eq(11, KeyLayout.column(apostrophe));
        eq(-1, KeyLayout.byId("US").find('€'));
    }

    public static void languageDefaults() {
        eq("AZERTY", KeyLayout.forLanguage("fr").id());
        eq("AZERTY", KeyLayout.forLanguage("fr-FR").id());
        eq("US", KeyLayout.forLanguage("fr-CA").id());
        eq("QWERTZ", KeyLayout.forLanguage("de").id());
        eq("ES", KeyLayout.forLanguage("es").id());
        eq("ES", KeyLayout.forLanguage("es-419").id());
        eq("IT", KeyLayout.forLanguage("it").id());
        eq("PT", KeyLayout.forLanguage("pt-PT").id());
        eq("ABNT2", KeyLayout.forLanguage("pt-BR").id());
        eq("JIS", KeyLayout.forLanguage("ja").id());
        eq("UK", KeyLayout.forLanguage("en-GB").id());
        for (String tag : new String[] {"en", "ru", "ar", "ur", "hi", "bn", "th", "ko", "zh-Hans", "zh-Hant", "pl", "id", "", null}) {
            eq("US", KeyLayout.forLanguage(tag).id());
        }
    }

    public static void autoBuildsTheGuideFromALatinReading() {
        int[] azerty = reading("²&é\"'(-è_çà)=", "azertyuiop $", "qsdfghjklmù*", "wxcvbn,;:!");
        var active = KeyboardChoice.resolve("AUTO", azerty, "en");
        yes(active.automatic() && active.detected(), "AUTO uses a readable Latin layout");
        eq(null, active.foreign());
        eq("AZERTY", active.layout().nameId());
        eq("keyboard.layout.azerty", KeyboardText.layoutKey(active.layout().nameId()));
        eq("qsdfghjklm", active.layout().homeRow());
        // Shift levels come from the closest listed layout: digits still need Shift.
        yes(KeyLayout.shift(active.layout().find('1')), "detected AZERTY digits need Shift");
        // A key the platform could not name (a dead key) takes the closest layout's character.
        eq((int) '^', active.layout().base(1, 10));
        // A layout unlike any listed one keeps its own keys under a generic name.
        int[] odd = reading("`1234567890-=", "zyxwvutsrq[]", "ponmlkjihg;'", "fedcba,./");
        var custom = KeyboardChoice.resolve("AUTO", odd, "en");
        eq("DETECTED", custom.layout().nameId());
        eq("keyboard.layout.detected", KeyboardText.layoutKey(custom.layout().nameId()));
        eq("ponmlkjihg", custom.layout().homeRow());
        // A manual choice wins over the reading.
        eq("DVORAK", KeyboardChoice.resolve("DVORAK", azerty, "fr").layout().id());
    }

    public static void autoFallsBackWithoutAReadingOrOnAnotherScript() {
        var none = KeyboardChoice.resolve("AUTO", null, "de");
        yes(none.automatic() && !none.detected(), "no reading: language default");
        eq("QWERTZ", none.layout().id());
        eq(null, none.foreign());
        eq("US", KeyboardChoice.resolve("AUTO", new int[47], "ru").layout().id());
        int[] russian = reading("ё1234567890-=", "йцукенгшщзхъ", "фывапролджэ\\", "ячсмитьбю.");
        var cyrillic = KeyboardChoice.resolve("AUTO", russian, "ru");
        eq(Character.UnicodeScript.CYRILLIC, cyrillic.foreign());
        eq("US", cyrillic.layout().id());
        yes(!cyrillic.detected(), "a Cyrillic reading cannot draw an English guide");
        // A manual layout still reports that the keyboard is typing another script.
        eq(Character.UnicodeScript.CYRILLIC, KeyboardChoice.resolve("UK", russian, "ru").foreign());
        int[] arabic = reading("ذ1234567890-=", "ضصثقفغعهخحجد", "شسيبلاتنمكط\\", "ئءؤرلاىةوزظ");
        eq(Character.UnicodeScript.ARABIC, KeyLayout.foreignScript(arabic));
        eq(null, KeyLayout.foreignScript(reading("`1234567890-=", "qwertyuiop[]", "asdfghjkl;'\\", "zxcvbnm,./")));
    }

    public static void firstLaunchQuestion() {
        yes(KeyboardChoice.needsConfirmation(false, "AUTO", null, "fr"), "French player, no reading: ask");
        yes(KeyboardChoice.needsConfirmation(false, "AUTO", null, "ru"), "Russian player, no reading: ask (US guess)");
        yes(!KeyboardChoice.needsConfirmation(false, "AUTO", null, "en"), "English: QWERTY guess, no question");
        yes(!KeyboardChoice.needsConfirmation(false, "AUTO", null, "en-GB"), "English: no question");
        yes(!KeyboardChoice.needsConfirmation(true, "AUTO", null, "fr"), "asked once only");
        yes(!KeyboardChoice.needsConfirmation(false, "AZERTY", null, "fr"), "a chosen layout needs no question");
        int[] qwerty = reading("`1234567890-=", "qwertyuiop[]", "asdfghjkl;'\\", "zxcvbnm,./");
        yes(!KeyboardChoice.needsConfirmation(false, "AUTO", qwerty, "fr"), "a readable layout needs no question");
    }

    public static void settingsCycleAndNormalise() {
        eq("AUTO", KeyboardChoice.settings().getFirst());
        eq(12, KeyboardChoice.settings().size());
        eq("US", KeyboardChoice.cycle("AUTO", 1));
        eq("COLEMAK", KeyboardChoice.cycle("AUTO", -1));
        eq("AUTO", KeyboardChoice.cycle("COLEMAK", 1));
        eq("AUTO", KeyboardChoice.normalise("klingon"));
        eq("AZERTY", KeyboardChoice.normalise("azerty"));
    }

    public static void foreignLettersAreDroppedNotMissed() {
        eq("asd", KeyboardChoice.latinOnly("фasыd"));
        eq(Character.UnicodeScript.CYRILLIC, KeyboardChoice.foreignScript("фasd"));
        eq(null, KeyboardChoice.foreignScript("café, 42!"));
        eq("café, 42!", KeyboardChoice.latinOnly("café, 42!"));
        eq(Character.UnicodeScript.HAN, KeyboardChoice.foreignScript("你好"));
        eq("", KeyboardChoice.latinOnly("こんにちは"));
        eq("keyboard.script.cyrillic", KeyboardText.scriptKey(Character.UnicodeScript.CYRILLIC));
        eq("keyboard.script.hangul", KeyboardText.scriptKey(Character.UnicodeScript.HANGUL));
        eq("keyboard.script.kana", KeyboardText.scriptKey(Character.UnicodeScript.HIRAGANA));
        eq("keyboard.script.han", KeyboardText.scriptKey(Character.UnicodeScript.HAN));
        eq("keyboard.script.arabic", KeyboardText.scriptKey(Character.UnicodeScript.ARABIC));
        eq("keyboard.script.thai", KeyboardText.scriptKey(Character.UnicodeScript.THAI));
        for (KeyLayout layout : KeyLayout.manual()) {
            yes(KeyboardText.layoutKey(layout.nameId()) != null, "layout key for " + layout.id());
        }
    }

    public static void readingsRoundTrip() {
        int[] russian = reading("ё1234567890-=", "йцукенгшщзхъ", "фывапролджэ\\", "ячсмитьбю.");
        yes(java.util.Arrays.equals(russian, KeyLayout.decode(KeyLayout.encode(russian))), "reading round trip");
        eq(null, KeyLayout.decode("1,2,3"));
        eq(47, KeyLayout.read(key -> 0).length);
        eq(null, KeyLayout.decode("zz"));
        yes(!KeyLayout.readable(new int[47]), "all zero is unreadable");
    }
}
