package com.openggf.game.sonic3k.competition;

import java.util.AbstractList;
import java.util.List;
import java.util.RandomAccess;

/** Immutable packed words with a list view for diagnostics and rewind value equality. */
final class S3kCompetitionScrollWords extends AbstractList<Integer> implements RandomAccess {
    private final int[] words;

    /** Takes ownership of a detached raster or intermediate table. */
    S3kCompetitionScrollWords(int[] words) {
        this.words = words;
    }

    @Override public Integer get(int index) { return words[index]; }
    @Override public int size() { return words.length; }

    static List<Integer> copyOfScrollWords(List<Integer> words) {
        return words instanceof S3kCompetitionScrollWords ? words : List.copyOf(words);
    }

    static int[] copyScrollWordArray(List<Integer> words) {
        if (words instanceof S3kCompetitionScrollWords packed) return packed.words.clone();
        return words.stream().mapToInt(Integer::intValue).toArray();
    }
}
