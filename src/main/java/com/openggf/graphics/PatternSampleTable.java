package com.openggf.graphics;

import com.openggf.level.PatternPackedInternalAccess;

import java.util.Arrays;

/**
 * The atlas's latest CPU sample of each pattern id, stored as the four packed
 * words of a {@link SpritePresentation.PatternVersion} without allocating on write.
 *
 * <p>Every DPLC/AniPLC upload records a sample, so a {@code HashMap<Integer,
 * PatternVersion>} boxed the id and allocated a record per uploaded tile (about 5%
 * of steady-state allocation, 12% in SOZ). Readers are rare (SHADOW_15 validation
 * and frozen presentation capture): {@link #get} creates the record on first read
 * of a changed sample and returns that same instance until the sample changes.
 *
 * <p>Low IDs index a flat prefix. Other IDs use open addressing with linear
 * probing and backward-shift deletion, so removals leave no tombstones. Not thread-safe; owned by one {@link PatternAtlas}.
 */
final class PatternSampleTable {
    private static final int INITIAL_CAPACITY = 256;
    private static final int DIRECT_SIZE = PatternAtlas.FAST_ENTRIES_SIZE;

    private int[] keys = new int[INITIAL_CAPACITY];
    private boolean[] used = new boolean[DIRECT_SIZE + INITIAL_CAPACITY];
    // Four packed words per slot, in PatternVersion component order a, b, c, d.
    private long[] words = new long[(DIRECT_SIZE + INITIAL_CAPACITY) * 4];
    private SpritePresentation.PatternVersion[] versions =
            new SpritePresentation.PatternVersion[DIRECT_SIZE + INITIAL_CAPACITY];
    private int size;
    private int sparseSize;

    /** Records the 8x8 indexed pixels in {@code pixels[0..63]} as the sample for {@code patternId}. */
    void put(int patternId, byte[] pixels) {
        put(patternId, pack(pixels, 0), pack(pixels, 16), pack(pixels, 32), pack(pixels, 48), null);
    }

    /** A supplied version becomes the instance readers receive; packed writers stay allocation-free. */
    void put(int patternId, long a, long b, long c, long d, SpritePresentation.PatternVersion version) {
        int w = slotFor(patternId) * 4;
        if (words[w] != a || words[w + 1] != b || words[w + 2] != c || words[w + 3] != d) {
            words[w] = a;
            words[w + 1] = b;
            words[w + 2] = c;
            words[w + 3] = d;
            versions[w / 4] = version;
        } else if (version != null) {
            versions[w / 4] = version;
        }
    }

    void put(int patternId, SpritePresentation.PatternVersion version) {
        put(patternId, version.a(), version.b(), version.c(), version.d(), version);
    }

    SpritePresentation.PatternVersion get(int patternId) {
        int slot = find(patternId);
        if (slot < 0) {
            return null;
        }
        SpritePresentation.PatternVersion version = versions[slot];
        if (version == null) {
            int w = slot * 4;
            version = new SpritePresentation.PatternVersion(words[w], words[w + 1], words[w + 2], words[w + 3]);
            versions[slot] = version;
        }
        return version;
    }

    /** Copies the sample into caller-owned scratch without materializing a version. */
    boolean copyWords(int patternId, long[] out) {
        int slot = find(patternId);
        if (slot < 0) return false;
        System.arraycopy(words, slot * 4, out, 0, 4);
        return true;
    }

    boolean matches(int patternId, long a, long b, long c, long d) {
        int slot = find(patternId);
        if (slot < 0) return false;
        int w = slot * 4;
        return words[w] == a && words[w + 1] == b && words[w + 2] == c && words[w + 3] == d;
    }

    void remove(int patternId) {
        int slot = find(patternId);
        if (slot < 0) {
            return;
        }
        if (slot >= DIRECT_SIZE) {
            int mask = keys.length - 1;
            // Backward-shift deletion: pull later members of the probe run into the hole.
            int hole = slot - DIRECT_SIZE;
            for (int next = (hole + 1) & mask; used[DIRECT_SIZE + next]; next = (next + 1) & mask) {
                int home = indexFor(keys[next], mask);
                // Move the entry only if the hole lies on its cyclic probe path.
                if (((next - home) & mask) >= ((next - hole) & mask)) {
                    keys[hole] = keys[next];
                    copySample(DIRECT_SIZE + next, DIRECT_SIZE + hole);
                    hole = next;
                }
            }
            slot = DIRECT_SIZE + hole;
            sparseSize--;
        }
        used[slot] = false;
        versions[slot] = null;
        size--;
    }

    void clear() {
        Arrays.fill(used, false);
        Arrays.fill(versions, null);
        size = 0;
        sparseSize = 0;
    }

    int size() {
        return size;
    }

    /** Must match {@link SpritePresentation#patternVersion(byte[])}. */
    static long pack(byte[] pixels, int first) {
        return PatternPackedInternalAccess.pack(pixels, first);
    }

    private static boolean isDirect(int patternId) {
        return patternId >= 0 && patternId < DIRECT_SIZE;
    }

    private int find(int patternId) {
        if (isDirect(patternId)) {
            return used[patternId] ? patternId : -1;
        }
        int mask = keys.length - 1;
        for (int i = indexFor(patternId, mask); used[DIRECT_SIZE + i]; i = (i + 1) & mask) {
            if (keys[i] == patternId) {
                return DIRECT_SIZE + i;
            }
        }
        return -1;
    }

    /** Slot holding {@code patternId}, inserting it when absent. */
    private int slotFor(int patternId) {
        if (isDirect(patternId)) {
            if (!used[patternId]) {
                used[patternId] = true;
                size++;
            }
            return patternId;
        }
        int existing = find(patternId);
        if (existing >= 0) {
            return existing;
        }
        if ((sparseSize + 1) * 2 > keys.length) {
            grow();
        }
        int mask = keys.length - 1;
        int i = indexFor(patternId, mask);
        while (used[DIRECT_SIZE + i]) {
            i = (i + 1) & mask;
        }
        int slot = DIRECT_SIZE + i;
        used[slot] = true;
        keys[i] = patternId;
        sparseSize++;
        size++;
        return slot;
    }

    private void copySample(int from, int to) {
        System.arraycopy(words, from * 4, words, to * 4, 4);
        versions[to] = versions[from];
    }

    private void grow() {
        int[] oldKeys = keys;
        boolean[] oldUsed = used;
        long[] oldWords = words;
        SpritePresentation.PatternVersion[] oldVersions = versions;
        int capacity = oldKeys.length * 2;
        keys = new int[capacity];
        used = new boolean[DIRECT_SIZE + capacity];
        words = new long[(DIRECT_SIZE + capacity) * 4];
        versions = new SpritePresentation.PatternVersion[DIRECT_SIZE + capacity];
        System.arraycopy(oldUsed, 0, used, 0, DIRECT_SIZE);
        System.arraycopy(oldWords, 0, words, 0, DIRECT_SIZE * 4);
        System.arraycopy(oldVersions, 0, versions, 0, DIRECT_SIZE);
        int mask = capacity - 1;
        for (int old = 0; old < oldKeys.length; old++) {
            int from = DIRECT_SIZE + old;
            if (!oldUsed[from]) {
                continue;
            }
            int i = indexFor(oldKeys[old], mask);
            while (used[DIRECT_SIZE + i]) {
                i = (i + 1) & mask;
            }
            int to = DIRECT_SIZE + i;
            used[to] = true;
            keys[i] = oldKeys[old];
            System.arraycopy(oldWords, from * 4, words, to * 4, 4);
            versions[to] = oldVersions[from];
        }
    }

    private static int indexFor(int key, int mask) {
        int h = key * 0x9E3779B9;
        return (h ^ (h >>> 16)) & mask;
    }
}
