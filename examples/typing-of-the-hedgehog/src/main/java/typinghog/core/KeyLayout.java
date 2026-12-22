package typinghog.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * A keyboard layout as Tails' guide draws it: what each physical key types, with and without
 * Shift. Keys are named by their US positions ({@code SceneKeys} codes, which are the US
 * characters), so the guide's grid is the same physical board for every layout and only the caps
 * change. Typing itself never reads this: the operating system's characters are scored, so any
 * layout types correctly; this only places the guide's highlights and picks the Typing School's
 * row letters. Engine-free.
 *
 * <p>The grid is four rows: the number row (the key left of {@code 1} to {@code =}), the top letter row
 * ({@code Q} to {@code ]}), the home row ({@code A} to {@code '} plus the ISO key left of Enter,
 * which GLFW reports as backslash) and the bottom row ({@code Z} to {@code /}). Layouts typed on
 * ANSI boards (US, Dvorak, Colemak) do not draw that ISO key.</p>
 */
public final class KeyLayout {
    // The physical keys of each drawn row, as SceneKeys codes (their US characters). The mod
    // validator admits only literal static constants, so the tables are built by methods.
    private static final String KEYS_0 = "`1234567890-=";
    private static final String KEYS_1 = "QWERTYUIOP[]";
    private static final String KEYS_2 = "ASDFGHJKL;'\\";
    private static final String KEYS_3 = "ZXCVBNM,./";
    public static final int ROWS = 4;
    /** Columns of each row that hold the row's letters (the rest are punctuation keys). */
    static final int LETTER_COLUMNS = 10;
    private static final int NONE = 0;

    /** The physical keys of drawn row {@code row}, as SceneKeys codes. */
    static String keys(int row) {
        return switch (row) {
            case 0 -> KEYS_0;
            case 1 -> KEYS_1;
            case 2 -> KEYS_2;
            default -> KEYS_3;
        };
    }

    /** The fixed layouts, in the order the options list them (built fresh: no static state). */
    public static List<KeyLayout> manual() {
        return List.of(
            new KeyLayout("US", false,
                    new String[] {"`1234567890-=", "qwertyuiop[]", "asdfghjkl;'\\", "zxcvbnm,./"},
                    new String[] {"~!@#$%^&*()_+", "QWERTYUIOP{}", "ASDFGHJKL:\"|", "ZXCVBNM<>?"}),
            new KeyLayout("UK", true,
                    new String[] {"`1234567890-=", "qwertyuiop[]", "asdfghjkl;'#", "zxcvbnm,./"},
                    new String[] {"¬!\"£$%^&*()_+", "QWERTYUIOP{}", "ASDFGHJKL:@~", "ZXCVBNM<>?"}),
            new KeyLayout("AZERTY", true,
                    new String[] {"²&é\"'(-è_çà)=", "azertyuiop^$", "qsdfghjklmù*", "wxcvbn,;:!"},
                    new String[] {" 1234567890°+", "AZERTYUIOP¨£", "QSDFGHJKLM%µ", "WXCVBN?./§"}),
            new KeyLayout("QWERTZ", true,
                    new String[] {"^1234567890ß´", "qwertzuiopü+", "asdfghjklöä#", "yxcvbnm,.-"},
                    new String[] {"°!\"§$%&/()=?`", "QWERTZUIOPÜ*", "ASDFGHJKLÖÄ'", "YXCVBNM;:_"}),
            new KeyLayout("ES", true,
                    new String[] {"º1234567890'¡", "qwertyuiop`+", "asdfghjklñ´ç", "zxcvbnm,.-"},
                    new String[] {"ª!\"·$%&/()=?¿", "QWERTYUIOP^*", "ASDFGHJKLÑ¨Ç", "ZXCVBNM;:_"}),
            new KeyLayout("IT", true,
                    new String[] {"\\1234567890'ì", "qwertyuiopè+", "asdfghjklòàù", "zxcvbnm,.-"},
                    new String[] {"|!\"£$%&/()=?^", "QWERTYUIOPé*", "ASDFGHJKLç°§", "ZXCVBNM;:_"}),
            new KeyLayout("PT", true,
                    new String[] {"\\1234567890'«", "qwertyuiop+´", "asdfghjklçº~", "zxcvbnm,.-"},
                    new String[] {"|!\"#$%&/()=?»", "QWERTYUIOP*`", "ASDFGHJKLÇª^", "ZXCVBNM;:_"}),
            new KeyLayout("ABNT2", true,
                    new String[] {"'1234567890-=", "qwertyuiop´[", "asdfghjklç~]", "zxcvbnm,.;"},
                    new String[] {"\"!@#$%¨&*()_+", "QWERTYUIOP`{", "ASDFGHJKLÇ^}", "ZXCVBNM<>:"}),
            new KeyLayout("JIS", true,
                    new String[] {" 1234567890-^", "qwertyuiop@[", "asdfghjkl;:]", "zxcvbnm,./"},
                    new String[] {" !\"#$%&'() =~", "QWERTYUIOP`{", "ASDFGHJKL+*}", "ZXCVBNM<>?"}),
            new KeyLayout("DVORAK", false,
                    new String[] {"`1234567890[]", "',.pyfgcrl/=", "aoeuidhtns-\\", ";qjkxbmwvz"},
                    new String[] {"~!@#$%^&*(){}", "\"<>PYFGCRL?+", "AOEUIDHTNS_|", ":QJKXBMWVZ"}),
            new KeyLayout("COLEMAK", false,
                    new String[] {"`1234567890-=", "qwfpgjluy;[]", "arstdhneio'\\", "zxcvbkm,./"},
                    new String[] {"~!@#$%^&*()_+", "QWFPGJLUY:{}", "ARSTDHNEIO\"|", "ZXCVBKM<>?"}));
    }

    /** US QWERTY, the guide's layout when nothing else is known. */
    public static KeyLayout us() { return manual().getFirst(); }

    private final String id;
    private final String nameId;
    private final String name;
    private final boolean iso;
    private final int[][] base = new int[ROWS][];
    private final int[][] shifted = new int[ROWS][];
    /** Code point to {@code row << 8 | column << 1 | shift}, first match wins (unshifted first). */
    private final Map<Integer, Integer> where = new HashMap<>();

    private KeyLayout(String id, boolean iso, String[] base, String[] shifted) {
        this.id = id;
        this.nameId = id;
        this.name = KeyboardText.layoutName(id);
        this.iso = iso;
        for (int row = 0; row < ROWS; row++) {
            this.base[row] = points(base[row], keys(row).length());
            this.shifted[row] = points(shifted[row], keys(row).length());
        }
        index();
    }

    private KeyLayout(String id, String nameId, String name, boolean iso, int[][] base, int[][] shifted) {
        this.id = id;
        this.nameId = nameId;
        this.name = name;
        this.iso = iso;
        for (int row = 0; row < ROWS; row++) {
            this.base[row] = base[row].clone();
            this.shifted[row] = shifted[row].clone();
        }
        index();
    }

    private static int[] points(String text, int length) {
        int[] out = new int[length];
        int[] cps = text.codePoints().toArray();
        if (cps.length != length) throw new IllegalArgumentException("row needs " + length + " keys: " + text);
        for (int i = 0; i < length; i++) out[i] = cps[i] == ' ' ? NONE : cps[i];
        return out;
    }

    private void index() {
        for (int pass = 0; pass < 2; pass++) {
            int[][] level = pass == 0 ? base : shifted;
            for (int row = 0; row < ROWS; row++) {
                for (int col = 0; col < level[row].length; col++) {
                    if (!drawn(row, col)) continue;
                    int cp = level[row][col];
                    if (cp != NONE) where.putIfAbsent(cp, row << 8 | col << 1 | pass);
                }
            }
        }
    }

    // ---- facts ------------------------------------------------------------------------------

    /** The stable saved name ({@code US}, {@code AZERTY}, ...; {@code AUTO} for a detected one). */
    public String id() { return id; }

    /** Stable layout identity for looking up the translated display name ({@code US}, ..., {@code DETECTED}). */
    public String nameId() { return nameId; }

    /** What the options show: {@code FRENCH AZERTY} (see {@link KeyboardText#layoutName}). */
    public String name() { return name; }

    /** Whether the board has the ISO key left of Enter (drawn at the end of the home row). */
    public boolean iso() { return iso; }

    /** Keys in {@code row} (some may not be drawn, see {@link #drawn}). */
    public static int columns(int row) { return keys(row).length(); }

    /** Whether the guide draws the key at {@code row, col}: ANSI boards have no ISO key. */
    public boolean drawn(int row, int col) {
        return row != 2 || col < 11 || iso;
    }

    /** What the key types without Shift (0 for nothing). */
    public int base(int row, int col) { return base[row][col]; }

    /** What the key types with Shift (0 for nothing). */
    public int shifted(int row, int col) { return shifted[row][col]; }

    /** The SceneKeys code of the physical key at {@code row, col}. */
    public static int key(int row, int col) { return keys(row).charAt(col); }

    /**
     * Where {@code codePoint} is typed: {@code row << 8 | column << 1 | shift}, or -1 when no drawn
     * key types it (an AltGr or dead-key character). Letters are matched case-sensitively, so an
     * upper-case letter reports its key with Shift.
     */
    public int find(int codePoint) {
        Integer at = where.get(codePoint);
        return at == null ? -1 : at;
    }

    public static int row(int found) { return found >> 8; }

    public static int column(int found) { return (found >> 1) & 0x7F; }

    public static boolean shift(int found) { return (found & 1) != 0; }

    /**
     * The label the guide prints on a cap: the digit for number-row keys that type one (with Shift
     * on AZERTY, whose unshifted é, è, ç and à English never needs), otherwise the letter in
     * capitals or the unshifted character ("" for none).
     */
    public String label(int row, int col) {
        int b = base[row][col], s = shifted[row][col];
        int shown = b;
        if (row == 0 && !Character.isDigit(b) && Character.isDigit(s)) shown = s;
        else if (Character.isLetter(b)) shown = Character.toUpperCase(b);
        else if (b == NONE) shown = s;
        return shown == NONE ? "" : new String(Character.toChars(shown));
    }

    /** The English letters {@code a..z} on the row's letter keys, in board order. */
    public String rowLetters(int row) {
        StringBuilder out = new StringBuilder();
        for (int col = 0; col < Math.min(LETTER_COLUMNS, base[row].length); col++) {
            int cp = base[row][col];
            if (cp >= 'a' && cp <= 'z') out.append((char) cp);
        }
        return out.toString();
    }

    /** The home row's letters: {@code asdfghjkl} on QWERTY, {@code qsdfghjklm} on AZERTY. */
    public String homeRow() { return rowLetters(2); }

    public String topRow() { return rowLetters(1); }

    public String bottomRow() { return rowLetters(3); }

    // ---- choosing ---------------------------------------------------------------------------

    /** The manual layout saved as {@code id}, or null. */
    public static KeyLayout byId(String id) {
        if (id == null) return null;
        for (KeyLayout layout : manual()) if (layout.id.equalsIgnoreCase(id.strip())) return layout;
        return null;
    }

    /**
     * The layout people writing in {@code languageTag} (BCP 47) most often type on, used when
     * the operating system's layout cannot be read. Speakers of languages written in other
     * scripts (Russian, Arabic, Hindi, Thai, Korean, Chinese...) type Latin text on US QWERTY.
     */
    public static KeyLayout forLanguage(String languageTag) {
        Locale locale = Locale.forLanguageTag(languageTag == null ? "" : languageTag.strip());
        String region = locale.getCountry();
        return switch (locale.getLanguage()) {
            case "fr" -> region.equals("CA") ? us() : byId("AZERTY"); // Canadian French boards are QWERTY
            case "de" -> byId("QWERTZ");
            case "es" -> byId("ES");
            case "it" -> byId("IT");
            case "pt" -> region.equals("BR") ? byId("ABNT2") : byId("PT");
            case "ja" -> byId("JIS");
            case "en" -> region.equals("GB") || region.equals("IE") ? byId("UK") : us();
            default -> us();
        };
    }

    /** True when the player's language is English, the language the mod's guide assumes. */
    public static boolean englishLanguage(String languageTag) {
        return Locale.forLanguageTag(languageTag == null ? "" : languageTag.strip()).getLanguage().equals("en")
                || languageTag == null || languageTag.isBlank();
    }

    // ---- detected layouts -------------------------------------------------------------------

    /**
     * What the operating system's layout types on each grid key, read through
     * {@code keyCharacter} (SceneKeys code to code point, 0 for unknown): one int per key, row
     * by row.
     */
    public static int[] read(IntUnaryOperator keyCharacter) {
        int[] out = new int[size()];
        int i = 0;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < columns(row); col++) out[i++] = keyCharacter.applyAsInt(key(row, col));
        }
        return out;
    }

    private static int size() {
        int n = 0;
        for (int row = 0; row < ROWS; row++) n += keys(row).length();
        return n;
    }

    /** The detected characters of the 26 letter-key positions that are letters of some script. */
    private static List<Integer> letterKeys(int[] detected) {
        List<Integer> out = new ArrayList<>();
        int i = 0;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < columns(row); col++, i++) {
                char us = keys(row).charAt(col);
                if (us >= 'A' && us <= 'Z' && Character.isLetter(detected[i])) out.add(detected[i]);
            }
        }
        return out;
    }

    /** True when the reading names any key at all. */
    public static boolean readable(int[] detected) {
        if (detected == null || detected.length != size()) return false;
        for (int cp : detected) if (cp != NONE) return true;
        return false;
    }

    /**
     * The script the detected layout's letter keys type when it is not Latin (CYRILLIC, ARABIC,
     * HANGUL...), or null for a Latin or unreadable layout. A majority of the letter keys decides.
     */
    public static Character.UnicodeScript foreignScript(int[] detected) {
        if (!readable(detected)) return null;
        Map<Character.UnicodeScript, Integer> counts = new HashMap<>();
        for (int cp : letterKeys(detected)) counts.merge(Character.UnicodeScript.of(cp), 1, Integer::sum);
        Character.UnicodeScript top = null;
        int best = 0;
        for (var e : counts.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                top = e.getKey();
            }
        }
        return top == null || top == Character.UnicodeScript.LATIN ? null : top;
    }

    /**
     * A layout built from the operating system's reading: its unshifted characters as read, its
     * Shift level and ISO key from the closest manual layout (the one sharing the most unshifted
     * characters), and that layout's characters for keys the platform could not name (dead keys).
     * Its name is the closest layout's when most keys match it, {@link KeyboardText#DETECTED} otherwise.
     */
    public static KeyLayout detected(int[] detected) {
        KeyLayout closest = us();
        int best = -1;
        for (KeyLayout layout : manual()) {
            int score = layout.matches(detected);
            if (score > best) {
                best = score;
                closest = layout;
            }
        }
        int[][] base = new int[ROWS][], shifted = new int[ROWS][];
        int i = 0;
        for (int row = 0; row < ROWS; row++) {
            base[row] = new int[columns(row)];
            shifted[row] = new int[columns(row)];
            for (int col = 0; col < columns(row); col++, i++) {
                int read = detected[i];
                boolean same = read == closest.base[row][col];
                base[row][col] = read != NONE ? read : closest.base[row][col];
                if (same || read == NONE) shifted[row][col] = closest.shifted[row][col];
                else if (Character.isLetter(read)) shifted[row][col] = Character.toUpperCase(read);
                else shifted[row][col] = NONE;
            }
        }
        boolean close = best * 10 >= size() * 8;
        return new KeyLayout("AUTO", close ? closest.id : "DETECTED",
                close ? closest.name : KeyboardText.DETECTED, closest.iso, base, shifted);
    }

    private int matches(int[] detected) {
        int score = 0, i = 0;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < columns(row); col++, i++) if (detected[i] != NONE && detected[i] == base[row][col]) score++;
        }
        return score;
    }

    /** A detected reading as saved text: comma-separated hex code points, row by row. */
    public static String encode(int[] detected) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < detected.length; i++) {
            if (i > 0) out.append(',');
            out.append(Integer.toHexString(detected[i]));
        }
        return out.toString();
    }

    /** {@link #encode}'s reading back, or null when damaged. */
    public static int[] decode(String text) {
        if (text == null || text.isBlank()) return null;
        String[] parts = text.strip().split(",");
        if (parts.length != size()) return null;
        int[] out = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                int cp = Integer.parseInt(parts[i].strip(), 16);
                out[i] = Character.isValidCodePoint(cp) ? cp : NONE;
            }
        } catch (NumberFormatException damaged) {
            return null;
        }
        return out;
    }

    @Override public String toString() { return name; }
}
