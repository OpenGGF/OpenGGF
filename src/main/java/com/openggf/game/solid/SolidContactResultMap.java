package com.openggf.game.solid;

import com.openggf.game.PlayableEntity;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Identity-keyed per-player result map for one solid checkpoint.
 *
 * <p>A checkpoint is built for every solid object every frame and holds a
 * leader plus its sidekicks, so the former spelling — an {@code IdentityHashMap}
 * filled by the resolver, then copied into a second {@code IdentityHashMap}
 * behind an unmodifiable wrapper by {@link SolidCheckpointBatch} — cost two
 * hash tables and a wrapper per object per frame. This map keeps the first two
 * entries in fields and only spills to arrays for larger teams.
 *
 * <p>The resolver fills it with {@link #put}; {@link SolidCheckpointBatch}
 * seals it on construction, after which every mutator throws, so the batch it
 * belongs to is as immutable as before and is never copied. Keys compare by
 * identity, like the map it replaces; iteration follows insertion order (P1,
 * then P2 and the extension sidekicks), the order the ROM resolves them.
 */
public final class SolidContactResultMap extends AbstractMap<PlayableEntity, PlayerSolidContactResult> {
    private PlayableEntity key0;
    private PlayerSolidContactResult value0;
    private PlayableEntity key1;
    private PlayerSolidContactResult value1;
    private PlayableEntity[] extraKeys;
    private PlayerSolidContactResult[] extraValues;
    private int size;
    private boolean sealed;
    private Set<Entry<PlayableEntity, PlayerSolidContactResult>> entrySet;

    public SolidContactResultMap() { }

    /** An identity-keyed, sealed copy of {@code source}. */
    public static SolidContactResultMap sealedCopyOf(
            Map<? extends PlayableEntity, ? extends PlayerSolidContactResult> source) {
        SolidContactResultMap copy = new SolidContactResultMap();
        if (source instanceof SolidContactResultMap compact) {
            for (int i = 0; i < compact.size; i++) copy.put(compact.keyAt(i), compact.valueAt(i));
        } else {
            source.forEach(copy::put);
        }
        copy.sealed = true;
        return copy;
    }

    /** Freezes this map; afterwards every mutator throws. Returns this map. */
    SolidContactResultMap seal() {
        sealed = true;
        return this;
    }

    private PlayableEntity keyAt(int i) {
        return i == 0 ? key0 : i == 1 ? key1 : extraKeys[i - 2];
    }

    private PlayerSolidContactResult valueAt(int i) {
        return i == 0 ? value0 : i == 1 ? value1 : extraValues[i - 2];
    }

    private int indexOf(Object key) {
        if (size > 0 && key0 == key) return 0;
        if (size > 1 && key1 == key) return 1;
        for (int i = 2; i < size; i++) {
            if (extraKeys[i - 2] == key) return i;
        }
        return -1;
    }

    private void setValueAt(int i, PlayerSolidContactResult value) {
        if (i == 0) value0 = value;
        else if (i == 1) value1 = value;
        else extraValues[i - 2] = value;
    }

    @Override
    public PlayerSolidContactResult put(PlayableEntity key, PlayerSolidContactResult value) {
        if (sealed) throw new UnsupportedOperationException("Solid checkpoint results are immutable");
        int index = indexOf(key);
        if (index >= 0) {
            PlayerSolidContactResult old = valueAt(index);
            setValueAt(index, value);
            return old;
        }
        if (size == 0) {
            key0 = key;
            value0 = value;
        } else if (size == 1) {
            key1 = key;
            value1 = value;
        } else {
            int slot = size - 2;
            if (extraKeys == null) {
                extraKeys = new PlayableEntity[2];
                extraValues = new PlayerSolidContactResult[2];
            } else if (slot == extraKeys.length) {
                extraKeys = java.util.Arrays.copyOf(extraKeys, slot * 2);
                extraValues = java.util.Arrays.copyOf(extraValues, slot * 2);
            }
            extraKeys[slot] = key;
            extraValues[slot] = value;
        }
        size++;
        return null;
    }

    @Override
    public PlayerSolidContactResult get(Object key) {
        int index = indexOf(key);
        return index < 0 ? null : valueAt(index);
    }

    @Override
    public PlayerSolidContactResult getOrDefault(Object key, PlayerSolidContactResult defaultValue) {
        int index = indexOf(key);
        return index < 0 ? defaultValue : valueAt(index);
    }

    @Override
    public boolean containsKey(Object key) {
        return indexOf(key) >= 0;
    }

    @Override
    public boolean containsValue(Object value) {
        for (int i = 0; i < size; i++) {
            if (Objects.equals(valueAt(i), value)) return true;
        }
        return false;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public boolean isEmpty() {
        return size == 0;
    }

    @Override
    public void forEach(BiConsumer<? super PlayableEntity, ? super PlayerSolidContactResult> action) {
        Objects.requireNonNull(action, "action");
        for (int i = 0; i < size; i++) action.accept(keyAt(i), valueAt(i));
    }

    @Override public PlayerSolidContactResult remove(Object key) { throw immutable(); }
    @Override public void clear() { throw immutable(); }
    @Override public void putAll(Map<? extends PlayableEntity, ? extends PlayerSolidContactResult> m) {
        if (sealed) throw immutable();
        m.forEach(this::put);
    }

    private static UnsupportedOperationException immutable() {
        return new UnsupportedOperationException("Solid checkpoint results are immutable");
    }

    /** Identity hash of keys and values, matching {@code IdentityHashMap#hashCode}. */
    @Override
    public int hashCode() {
        int h = 0;
        for (int i = 0; i < size; i++) {
            h += System.identityHashCode(keyAt(i)) ^ System.identityHashCode(valueAt(i));
        }
        return h;
    }

    /**
     * Matches the {@code IdentityHashMap} this replaces: against another
     * identity map both keys and values compare by reference; against any
     * other map, by the ordinary {@link Map#equals} contract.
     */
    @Override
    public boolean equals(Object o) {
        if (o == this) return true;
        if (!(o instanceof SolidContactResultMap) && !(o instanceof java.util.IdentityHashMap<?, ?>)) {
            return super.equals(o);
        }
        Map<?, ?> other = (Map<?, ?>) o;
        if (other.size() != size) return false;
        for (int i = 0; i < size; i++) {
            PlayableEntity key = keyAt(i);
            if (other.get(key) != valueAt(i) || !other.containsKey(key)) return false;
        }
        return true;
    }

    @Override
    public Set<Entry<PlayableEntity, PlayerSolidContactResult>> entrySet() {
        Set<Entry<PlayableEntity, PlayerSolidContactResult>> view = entrySet;
        if (view == null) {
            view = new AbstractSet<>() {
                @Override public int size() { return size; }
                @Override public Iterator<Entry<PlayableEntity, PlayerSolidContactResult>> iterator() {
                    return new Iterator<>() {
                        private int next;
                        @Override public boolean hasNext() { return next < size; }
                        @Override public Entry<PlayableEntity, PlayerSolidContactResult> next() {
                            if (next >= size) throw new NoSuchElementException();
                            int i = next++;
                            return new SimpleImmutableEntry<>(keyAt(i), valueAt(i));
                        }
                    };
                }
            };
            entrySet = view;
        }
        return view;
    }
}
