package com.openggf.platform.android;

import java.io.IOException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.ShortBuffer;
import java.nio.LongBuffer;
import java.nio.IntBuffer;
import java.nio.FloatBuffer;
import java.nio.DoubleBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.AbstractCollection;
import java.util.Deque;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.RandomAccess;

/** API 34 equivalents for calls emitted against the desktop JDK. */
public final class AndroidCompat {
    private AndroidCompat() {}

    public static int clamp(long value, int min, int max) {
        if (min > max) throw new IllegalArgumentException("inverted clamp bounds");
        return (int) Math.min(Math.max(value, min), max);
    }

    public static long clamp(long value, long min, long max) {
        if (min > max) throw new IllegalArgumentException("inverted clamp bounds");
        return Math.min(Math.max(value, min), max);
    }

    public static double clamp(double value, double min, double max) {
        if (Double.isNaN(min) || Double.isNaN(max) || Double.compare(min, max) > 0)
            throw new IllegalArgumentException("invalid clamp bounds");
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return (float) clamp((double) value, min, max);
    }

    public static Object getFirst(List<?> list) {
        requireElement(list);
        return list.get(0);
    }

    public static Object getLast(List<?> list) {
        requireElement(list);
        return list.get(list.size() - 1);
    }

    public static Object removeFirst(List<?> list) {
        requireRemovableElement(list);
        return list.remove(0);
    }

    public static Object removeLast(List<?> list) {
        requireRemovableElement(list);
        return list.remove(list.size() - 1);
    }

    private static void requireRemovableElement(List<?> list) {
        if (list.isEmpty() && list.getClass() == List.of().getClass()) {
            throw new UnsupportedOperationException();
        }
        requireElement(list);
    }

    private static void requireElement(List<?> list) {
        if (list.isEmpty()) {
            throw new NoSuchElementException();
        }
    }

    public static <E> void addFirst(List<E> list, E value) {
        list.add(0, value);
    }

    public static <E> void addLast(List<E> list, E value) {
        list.add(value);
    }

    public static <E> List<E> reversed(List<E> list) {
        if (list instanceof ReverseList<E> reversed) {
            return reversed.base;
        }
        return list instanceof RandomAccess ? new RandomAccessReverseList<>(list) : new ReverseList<>(list);
    }

    private static class ReverseList<E> extends AbstractList<E> {
        final List<E> base;

        ReverseList(List<E> base) {
            this.base = Objects.requireNonNull(base);
        }

        @Override public int size() {
            return base.size();
        }

        @Override public E get(int index) {
            return base.get(size() - 1 - Objects.checkIndex(index, size()));
        }

        @Override public E set(int index, E value) {
            return base.set(size() - 1 - Objects.checkIndex(index, size()), value);
        }

        @Override public E remove(int index) {
            return base.remove(size() - 1 - Objects.checkIndex(index, size()));
        }

        @Override public void add(int index, E value) {
            base.add(insertionIndex(index), value);
        }

        @Override public boolean addAll(int index, Collection<? extends E> values) {
            var copy = new ArrayList<>(values);
            java.util.Collections.reverse(copy);
            return base.addAll(insertionIndex(index), copy);
        }

        private int insertionIndex(int index) {
            return size() - Objects.checkIndex(index, size() + 1);
        }
    }

    private static final class RandomAccessReverseList<E> extends ReverseList<E> implements RandomAccess {
        RandomAccessReverseList(List<E> base) {
            super(base);
        }
    }


    public static <E> Deque<E> reversed(Deque<E> deque) {
        return deque instanceof ReverseDeque<E> reversed ? reversed.base : new ReverseDeque<>(deque);
    }

    private static final class ReverseDeque<E> extends AbstractCollection<E> implements Deque<E> {
        final Deque<E> base;

        ReverseDeque(Deque<E> base) {
            this.base = Objects.requireNonNull(base);
        }

        @Override public void addFirst(E value) { base.addLast(value); }
        @Override public void addLast(E value) { base.addFirst(value); }
        @Override public boolean offerFirst(E value) { return base.offerLast(value); }
        @Override public boolean offerLast(E value) { return base.offerFirst(value); }
        @Override public E removeFirst() { return base.removeLast(); }
        @Override public E removeLast() { return base.removeFirst(); }
        @Override public E pollFirst() { return base.pollLast(); }
        @Override public E pollLast() { return base.pollFirst(); }
        @Override public E getFirst() { return base.getLast(); }
        @Override public E getLast() { return base.getFirst(); }
        @Override public E peekFirst() { return base.peekLast(); }
        @Override public E peekLast() { return base.peekFirst(); }
        @Override public boolean removeFirstOccurrence(Object value) { return base.removeLastOccurrence(value); }
        @Override public boolean removeLastOccurrence(Object value) { return base.removeFirstOccurrence(value); }
        @Override public Iterator<E> iterator() { return base.descendingIterator(); }
        @Override public Iterator<E> descendingIterator() { return base.iterator(); }
        @Override public int size() { return base.size(); }
        @Override public boolean add(E value) { base.addFirst(value); return true; }
        @Override public boolean offer(E value) { return base.offerFirst(value); }
        @Override public E remove() { return base.removeLast(); }
        @Override public E poll() { return base.pollLast(); }
        @Override public E element() { return base.getLast(); }
        @Override public E peek() { return base.peekLast(); }
        @Override public void push(E value) { base.addLast(value); }
        @Override public E pop() { return base.removeLast(); }
        @Override public boolean remove(Object value) { return base.removeLastOccurrence(value); }
    }

    public static boolean isEmpty(CharSequence value) {
        return value.length() == 0;
    }

    public static ByteBuffer position(ByteBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static ByteBuffer limit(ByteBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static ByteBuffer clear(ByteBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static ByteBuffer flip(ByteBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static ByteBuffer mark(ByteBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static ByteBuffer reset(ByteBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static ByteBuffer rewind(ByteBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static CharBuffer position(CharBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static CharBuffer limit(CharBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static CharBuffer clear(CharBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static CharBuffer flip(CharBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static CharBuffer mark(CharBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static CharBuffer reset(CharBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static CharBuffer rewind(CharBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static DoubleBuffer position(DoubleBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static DoubleBuffer limit(DoubleBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static DoubleBuffer clear(DoubleBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static DoubleBuffer flip(DoubleBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static DoubleBuffer mark(DoubleBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static DoubleBuffer reset(DoubleBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static DoubleBuffer rewind(DoubleBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static FloatBuffer position(FloatBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static FloatBuffer limit(FloatBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static FloatBuffer clear(FloatBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static FloatBuffer flip(FloatBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static FloatBuffer mark(FloatBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static FloatBuffer reset(FloatBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static FloatBuffer rewind(FloatBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static IntBuffer position(IntBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static IntBuffer limit(IntBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static IntBuffer clear(IntBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static IntBuffer flip(IntBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static IntBuffer mark(IntBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static IntBuffer reset(IntBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static IntBuffer rewind(IntBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static LongBuffer position(LongBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static LongBuffer limit(LongBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static LongBuffer clear(LongBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static LongBuffer flip(LongBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static LongBuffer mark(LongBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static LongBuffer reset(LongBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static LongBuffer rewind(LongBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static ShortBuffer position(ShortBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static ShortBuffer limit(ShortBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static ShortBuffer clear(ShortBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static ShortBuffer flip(ShortBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static ShortBuffer mark(ShortBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static ShortBuffer reset(ShortBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static ShortBuffer rewind(ShortBuffer buffer) {
        ((Buffer) buffer).rewind();
        return buffer;
    }

    public static String readString(Path path) throws IOException {
        return readString(path, StandardCharsets.UTF_8);
    }

    public static String readString(Path path, Charset charset) throws IOException {
        Objects.requireNonNull(charset);
        return charset.newDecoder().decode(ByteBuffer.wrap(Files.readAllBytes(path))).toString();
    }

    public static Path writeString(Path path, CharSequence text, OpenOption... options) throws IOException {
        return writeString(path, text, StandardCharsets.UTF_8, options);
    }

    public static Path writeString(Path path, CharSequence text, Charset charset, OpenOption... options)
            throws IOException {
        Objects.requireNonNull(path);
        ByteBuffer encoded = charset.newEncoder().encode(CharBuffer.wrap(text.toString()));
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        return Files.write(path, bytes, options);
    }
}
