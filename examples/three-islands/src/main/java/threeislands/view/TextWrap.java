package threeislands.view;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;

/**
 * Locale-aware line wrapper using {@link BreakIterator#getLineInstance(Locale)} so scripts without
 * spaces (Chinese, Japanese, Thai) wrap cleanly at measured pixel widths.
 */
public final class TextWrap {
    private TextWrap() {
    }

    public static List<String> wrap(String text, int maxWidth, ToIntFunction<String> measure, String languageTag) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        Locale locale = (languageTag == null || languageTag.isEmpty())
                ? Locale.ROOT : Locale.forLanguageTag(languageTag);
        int limit = Math.max(16, maxWidth);
        for (String paragraph : text.split("\n", -1)) {
            if (paragraph.isEmpty()) {
                out.add("");
                continue;
            }
            BreakIterator breaker = BreakIterator.getLineInstance(locale);
            breaker.setText(paragraph);
            StringBuilder line = new StringBuilder();
            int start = breaker.first();
            for (int end = breaker.next(); end != BreakIterator.DONE; start = end, end = breaker.next()) {
                String seg = paragraph.substring(start, end);
                String trial = (line.toString() + seg).stripTrailing();
                if (line.length() > 0 && measure.applyAsInt(trial) > limit) {
                    out.add(line.toString().stripTrailing());
                    line.setLength(0);
                    seg = seg.stripLeading();
                }
                if (line.length() == 0 && measure.applyAsInt(seg.stripTrailing()) > limit) {
                    // Single unbreakable segment wider than the box: split by grapheme cluster.
                    BreakIterator chars = BreakIterator.getCharacterInstance(locale);
                    chars.setText(seg);
                    int cs = chars.first();
                    for (int ce = chars.next(); ce != BreakIterator.DONE; cs = ce, ce = chars.next()) {
                        String ch = seg.substring(cs, ce);
                        if (line.length() > 0 && measure.applyAsInt(line.toString() + ch) > limit) {
                            out.add(line.toString().stripTrailing());
                            line.setLength(0);
                        }
                        line.append(ch);
                    }
                } else {
                    line.append(seg);
                }
            }
            if (line.length() > 0) out.add(line.toString().stripTrailing());
        }
        return out;
    }
}
