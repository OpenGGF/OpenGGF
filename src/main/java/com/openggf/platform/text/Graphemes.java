package com.openggf.platform.text;

import java.text.BreakIterator;

/**
 * Extended grapheme cluster boundaries (Unicode 16, including Indic conjunct and emoji
 * sequences, as implemented by the JDK). Editing, fitting and wrapping never split these.
 */
public final class Graphemes {
    private static final ThreadLocal<Cursor> CURSOR = ThreadLocal.withInitial(Cursor::new);

    private Graphemes() { }

    // JDK 25 builds the whole boundary list in setText. Keep just the immutable String
    // already held by this thread's iterator, even when callers interleave different walks.
    private static final class Cursor {
        private final BreakIterator iterator = BreakIterator.getCharacterInstance();
        private String text;

        BreakIterator forText(String value) {
            if (text != value) {
                iterator.setText(value);
                text = value;
            }
            return iterator;
        }
    }

    /** The boundary after {@code index}, or {@code text.length()}. */
    public static int next(String text, int index) {
        if (index >= text.length()) return text.length();
        BreakIterator iterator = CURSOR.get().forText(text);
        int start = Math.max(0, index);
        int next = iterator.current() == start ? iterator.next() : iterator.following(start);
        return next == BreakIterator.DONE ? text.length() : next;
    }

    /** The boundary before {@code index}, or zero. */
    public static int previous(String text, int index) {
        if (index <= 0) return 0;
        BreakIterator iterator = CURSOR.get().forText(text);
        int end = Math.min(text.length(), index);
        // On JDK 25 preceding(length) returns DONE if the cursor is already at the end.
        int previous = iterator.current() == end ? iterator.previous() : iterator.preceding(end);
        return previous == BreakIterator.DONE ? 0 : previous;
    }

    /** Whether {@code index} is a cluster boundary. */
    public static boolean isBoundary(String text, int index) {
        if (index <= 0 || index >= text.length()) return true;
        return CURSOR.get().forText(text).isBoundary(index);
    }

    /** Number of user-perceived characters. */
    public static int count(String text) {
        int count = 0;
        for (int index = 0; index < text.length(); index = next(text, index)) count++;
        return count;
    }
}
