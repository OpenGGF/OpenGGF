package com.openggf.platform.text;

import org.junit.jupiter.api.Test;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestGraphemes {
    @Test
    void canReverseAtTheEndAndResumeAfterAnotherWalk() {
        String text = "a👩🏽‍🚀";
        assertEquals(text.length(), Graphemes.next(text, 1));
        assertEquals(1, Graphemes.previous(text, text.length()));
        assertEquals(1, Graphemes.count("\r\n"));
        assertEquals(text.length(), Graphemes.next(text, 1));
        assertEquals(1, Graphemes.previous(text, Integer.MAX_VALUE));
    }

    @Test
    void randomAccessMatchesTheJdkAtEveryUtf16Offset() {
        BreakIterator reference = BreakIterator.getCharacterInstance();
        Random random = new Random(20261227);
        for (String text : List.of("", "abc", "a\u0301b", "a\r\nb\n", "क्षि क्‍ष বাংলা",
                "🇬🇧🇫🇷🇯👩‍👩‍👧‍👦", "\ud800A\udc00\ud800", "x".repeat(256))) {
            reference.setText(text);
            var boundaries = new TreeSet<Integer>();
            for (int i = reference.first(); i != BreakIterator.DONE; i = reference.next()) boundaries.add(i);
            assertEquals(boundaries.size() - 1, Graphemes.count(text));

            var offsets = new ArrayList<>(List.of(Integer.MIN_VALUE, Integer.MAX_VALUE));
            for (int i = 0; i <= text.length(); i++) offsets.add(i);
            Collections.shuffle(offsets, random);
            for (int index : offsets) {
                if (random.nextBoolean()) Graphemes.next("x\u0301y", 0);
                int at = Math.clamp(index, 0, text.length());
                Integer next = boundaries.higher(at);
                Integer previous = boundaries.lower(at);
                String context = text + " at " + index;
                assertEquals(next == null ? text.length() : next, Graphemes.next(text, index), context);
                assertEquals(boundaries.contains(at), Graphemes.isBoundary(text, index), context);
                assertEquals(previous == null ? 0 : previous, Graphemes.previous(text, index), context);
            }
        }
    }
}
