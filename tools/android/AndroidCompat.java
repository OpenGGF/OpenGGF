package com.openggf.platform.android;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidObjectException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.ShortBuffer;
import java.nio.LongBuffer;
import java.nio.IntBuffer;
import java.nio.FloatBuffer;
import java.nio.DoubleBuffer;
import java.nio.MappedByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.AbstractList;
import java.util.AbstractCollection;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.ListIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/** Android equivalents for calls emitted against the desktop JDK. */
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
        try {
            return list.get(0);
        } catch (IndexOutOfBoundsException empty) {
            throw new NoSuchElementException();
        }
    }

    public static Object getLast(List<?> list) {
        try {
            return list.get(list.size() - 1);
        } catch (IndexOutOfBoundsException empty) {
            throw new NoSuchElementException();
        }
    }

    public static Object removeFirst(List<?> list) {
        try {
            return list.remove(0);
        } catch (IndexOutOfBoundsException empty) {
            throw new NoSuchElementException();
        }
    }

    public static Object removeLast(List<?> list) {
        try {
            return list.remove(list.size() - 1);
        } catch (IndexOutOfBoundsException empty) {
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
        if (list instanceof LinkedList<E> linked) {
            return reversed(linked);
        }
        return reverseList(list);
    }

    private static <E> List<E> reverseList(List<E> list) {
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
            return base.get(elementIndex(index));
        }

        @Override public E set(int index, E value) {
            return base.set(elementIndex(index), value);
        }

        @Override public E remove(int index) {
            return base.remove(elementIndex(index));
        }

        @Override public void add(int index, E value) {
            base.add(insertionIndex(index), value);
        }

        @Override public boolean addAll(int index, Collection<? extends E> values) {
            var copy = new ArrayList<>(values);
            Collections.reverse(copy);
            return base.addAll(insertionIndex(index), copy);
        }

        @Override public void clear() {
            base.clear();
        }

        @Override public Iterator<E> iterator() {
            return listIterator(0);
        }

        @Override public ListIterator<E> listIterator(int index) {
            ListIterator<E> cursor = base.listIterator(insertionIndex(index));
            return new ListIterator<>() {
                private boolean canModify;

                @Override public boolean hasNext() { return cursor.hasPrevious(); }
                @Override public boolean hasPrevious() { return cursor.hasNext(); }
                @Override public int nextIndex() { return size() - cursor.nextIndex(); }
                @Override public int previousIndex() { return nextIndex() - 1; }

                @Override public E next() {
                    E value = cursor.previous();
                    canModify = true;
                    return value;
                }

                @Override public E previous() {
                    E value = cursor.next();
                    canModify = true;
                    return value;
                }

                @Override public void remove() {
                    if (!canModify) throw new IllegalStateException();
                    cursor.remove();
                    canModify = false;
                }

                @Override public void set(E value) {
                    if (!canModify) throw new IllegalStateException();
                    cursor.set(value);
                }

                @Override public void add(E value) {
                    cursor.add(value);
                    // Leave the virtual cursor after the insertion in reverse order.
                    cursor.previous();
                    canModify = false;
                }
            };
        }

        @Override public List<E> subList(int from, int to) {
            int size = size();
            Objects.checkFromToIndex(from, to, size);
            return reverseList(base.subList(size - to, size - from));
        }

        private int elementIndex(int index) {
            int size = size();
            return size - 1 - Objects.checkIndex(index, size);
        }

        private int insertionIndex(int index) {
            int size = size();
            return size - Objects.checkIndex(index, size + 1);
        }
    }

    private static final class RandomAccessReverseList<E> extends ReverseList<E> implements RandomAccess {
        RandomAccessReverseList(List<E> base) {
            super(base);
        }
    }


    public static <E> Deque<E> reversed(Deque<E> deque) {
        if (deque instanceof LinkedList<E> linked) {
            return reversed(linked);
        }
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
        @Override public void clear() { base.clear(); }
        @Override public boolean isEmpty() { return base.isEmpty(); }
        @Override public boolean contains(Object value) { return base.contains(value); }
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

    public static <E> LinkedList<E> reversed(LinkedList<E> list) {
        return list instanceof ReverseLinkedList<E> reversed ? reversed.base : new ReverseLinkedList<>(list);
    }

    // The covariant JDK method exposes a live view as both a LinkedList and a Deque.
    // Delegate the methods that would otherwise access LinkedList's own empty node chain.
    private static final class ReverseLinkedList<E> extends LinkedList<E> {
        private final LinkedList<E> base;
        private final List<E> list;
        private final Deque<E> deque;

        ReverseLinkedList(LinkedList<E> base) {
            this.base = base;
            list = reverseList(base);
            deque = new ReverseDeque<>(base);
        }

        @Override public int size() { return list.size(); }
        @Override public boolean isEmpty() { return deque.isEmpty(); }
        @Override public void clear() { list.clear(); }
        @Override public boolean contains(Object value) { return deque.contains(value); }
        @Override public E get(int index) { return list.get(index); }
        @Override public E set(int index, E value) { return list.set(index, value); }
        @Override public void add(int index, E value) { list.add(index, value); }
        @Override public E remove(int index) { return list.remove(index); }
        @Override public boolean add(E value) { return list.add(value); }
        @Override public boolean remove(Object value) { return deque.remove(value); }
        @Override public boolean addAll(Collection<? extends E> values) { return list.addAll(size(), values); }
        @Override public boolean addAll(int index, Collection<? extends E> values) { return list.addAll(index, values); }
        @Override public int indexOf(Object value) { return list.indexOf(value); }
        @Override public int lastIndexOf(Object value) { return list.lastIndexOf(value); }
        @Override public List<E> subList(int from, int to) { return list.subList(from, to); }
        @Override public ListIterator<E> listIterator(int index) { return list.listIterator(index); }
        @Override public Iterator<E> iterator() { return list.iterator(); }
        @Override public Iterator<E> descendingIterator() { return base.iterator(); }
        @Override public Object[] toArray() { return list.toArray(); }
        @Override public <T> T[] toArray(T[] target) { return list.toArray(target); }
        @Override public Spliterator<E> spliterator() { return list.spliterator(); }
        @Override public E getFirst() { return deque.getFirst(); }
        @Override public E getLast() { return deque.getLast(); }
        @Override public E removeFirst() { return deque.removeFirst(); }
        @Override public E removeLast() { return deque.removeLast(); }
        @Override public void addFirst(E value) { deque.addFirst(value); }
        @Override public void addLast(E value) { deque.addLast(value); }
        @Override public boolean offer(E value) { return deque.offer(value); }
        @Override public boolean offerFirst(E value) { return deque.offerFirst(value); }
        @Override public boolean offerLast(E value) { return deque.offerLast(value); }
        @Override public E remove() { return deque.remove(); }
        @Override public E poll() { return deque.poll(); }
        @Override public E element() { return deque.element(); }
        @Override public E peek() { return deque.peek(); }
        @Override public E peekFirst() { return deque.peekFirst(); }
        @Override public E peekLast() { return deque.peekLast(); }
        @Override public E pollFirst() { return deque.pollFirst(); }
        @Override public E pollLast() { return deque.pollLast(); }
        @Override public void push(E value) { deque.push(value); }
        @Override public E pop() { return deque.pop(); }
        @Override public boolean removeFirstOccurrence(Object value) { return deque.removeFirstOccurrence(value); }
        @Override public boolean removeLastOccurrence(Object value) { return deque.removeLastOccurrence(value); }

        private Object writeReplace() throws InvalidObjectException {
            throw new InvalidObjectException("not serializable");
        }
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

    public static MappedByteBuffer position(MappedByteBuffer buffer, int value) {
        ((Buffer) buffer).position(value);
        return buffer;
    }

    public static MappedByteBuffer limit(MappedByteBuffer buffer, int value) {
        ((Buffer) buffer).limit(value);
        return buffer;
    }

    public static MappedByteBuffer clear(MappedByteBuffer buffer) {
        ((Buffer) buffer).clear();
        return buffer;
    }

    public static MappedByteBuffer flip(MappedByteBuffer buffer) {
        ((Buffer) buffer).flip();
        return buffer;
    }

    public static MappedByteBuffer mark(MappedByteBuffer buffer) {
        ((Buffer) buffer).mark();
        return buffer;
    }

    public static MappedByteBuffer reset(MappedByteBuffer buffer) {
        ((Buffer) buffer).reset();
        return buffer;
    }

    public static MappedByteBuffer rewind(MappedByteBuffer buffer) {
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
    @SuppressWarnings("unchecked")
    public static <T> List<T> toList(Stream<T> stream) {
        return Collections.unmodifiableList(Arrays.asList((T[]) stream.toArray()));
    }

    public static <T> T[] toArray(Collection<?> collection, IntFunction<T[]> generator) {
        Objects.requireNonNull(collection);
        return collection.toArray(generator.apply(0));
    }

    @SuppressWarnings("unchecked")
    public static <T> Collector<T, ?, Set<T>> toUnmodifiableSet() {
        return Collectors.collectingAndThen(Collectors.toSet(), values -> Set.of((T[]) values.toArray()));
    }

    public static <T, K, V> Collector<T, ?, Map<K, V>> toUnmodifiableMap(
            Function<? super T, ? extends K> key, Function<? super T, ? extends V> value) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(value);
        return Collectors.collectingAndThen(Collectors.toMap(
                item -> Objects.requireNonNull(key.apply(item)),
                item -> Objects.requireNonNull(value.apply(item))), Map::copyOf);
    }

    public static Path of(String first, String... rest) {
        return Paths.get(first, rest);
    }

    public static Path of(URI uri) {
        return Paths.get(uri);
    }

    public static long toSeconds(java.time.Duration duration) {
        return duration.getSeconds();
    }

    // ClassValue itself was added in API 34. Weak keys preserve class unloading on older ART.
    private static final Map<Class<?>, String> PACKAGE_NAMES =
            Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static String getPackageName(Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        if (type.isPrimitive()) return "java.lang";
        return PACKAGE_NAMES.computeIfAbsent(type, component -> {
            String name = component.getName();
            return name.substring(0, Math.max(0, name.lastIndexOf('.'))).intern();
        });
    }

    // Mod callback proxies must exclude sealed interfaces even on ART without Class.isSealed.
    public static boolean isSealed(Class<?> type) {
        return type.getClassLoader() == AndroidCompat.class.getClassLoader()
                && SealedTypes.NAMES.contains(type.getName());
    }

    private static final class SealedTypes {
        static final Set<String> NAMES = read();

        private static Set<String> read() {
            try (var in = AndroidCompat.class.getResourceAsStream("/META-INF/openggf/sealed-types.txt")) {
                if (in == null) throw new IllegalStateException("Missing packaged sealed type index");
                return Set.of(new String(readAllBytes(in), StandardCharsets.UTF_8).split("\n"));
            } catch (IOException error) {
                throw new IllegalStateException("Cannot read packaged sealed type index", error);
            }
        }
    }

    public static String formatted(String pattern, Object... arguments) {
        return String.format(pattern, arguments);
    }

    public static Stream<String> lines(String text) {
        return StreamSupport.stream(new Spliterators.AbstractSpliterator<String>(text.length(),
                Spliterator.ORDERED | Spliterator.NONNULL | Spliterator.IMMUTABLE) {
            private int from;

            @Override public boolean tryAdvance(Consumer<? super String> consumer) {
                Objects.requireNonNull(consumer);
                if (from >= text.length()) return false;
                int end = from;
                while (end < text.length() && text.charAt(end) != '\r' && text.charAt(end) != '\n') end++;
                String line = text.substring(from, end);
                from = end + 1;
                if (from < text.length() && text.charAt(end) == '\r' && text.charAt(from) == '\n') from++;
                consumer.accept(line);
                return true;
            }
        }, false);
    }

    public static byte[] readAllBytes(InputStream stream) throws IOException {
        return readNBytes(stream, Integer.MAX_VALUE);
    }

    public static byte[] readNBytes(InputStream stream, int length) throws IOException {
        Objects.requireNonNull(stream);
        if (length < 0) throw new IllegalArgumentException("len < 0");
        List<byte[]> chunks = null;
        byte[] first = null;
        int total = 0;
        while (length > 0) {
            byte[] buffer = new byte[Math.min(length, 8192)];
            int read = readNBytes(stream, buffer, 0, buffer.length);
            if (read == 0) break;
            if (first == null) {
                first = buffer;
            } else {
                if (chunks == null) {
                    chunks = new ArrayList<>();
                    chunks.add(first);
                }
                chunks.add(buffer);
            }
            total += read;
            length -= read;
            if (read < buffer.length) break;
        }
        if (first == null) return new byte[0];
        if (chunks == null) return total == first.length ? first : Arrays.copyOf(first, total);
        byte[] result = new byte[total];
        int offset = 0;
        for (byte[] chunk : chunks) {
            int count = Math.min(chunk.length, total - offset);
            System.arraycopy(chunk, 0, result, offset, count);
            offset += count;
        }
        return result;
    }

    public static int readNBytes(InputStream stream, byte[] bytes, int offset, int length) throws IOException {
        Objects.requireNonNull(stream);
        Objects.checkFromIndexSize(offset, length, bytes.length);
        int total = 0;
        while (total < length) {
            int read = stream.read(bytes, offset + total, length - total);
            if (read < 0) break;
            total += read;
        }
        return total;
    }

    public static void skipNBytes(InputStream stream, long count) throws IOException {
        Objects.requireNonNull(stream);
        while (count > 0) {
            long skipped = stream.skip(count);
            if (skipped > 0 && skipped <= count) {
                count -= skipped;
            } else if (skipped == 0) {
                if (stream.read() == -1) throw new EOFException();
                count--;
            } else {
                throw new IOException("Unable to skip exactly");
            }
        }
    }

    public static long transferTo(InputStream stream, OutputStream output) throws IOException {
        Objects.requireNonNull(stream);
        Objects.requireNonNull(output, "out");
        byte[] buffer = new byte[16 * 1024];
        long transferred = 0;
        int read;
        while ((read = stream.read(buffer, 0, buffer.length)) >= 0) {
            output.write(buffer, 0, read);
            transferred = transferred > Long.MAX_VALUE - read ? Long.MAX_VALUE : transferred + read;
        }
        return transferred;
    }

    public static void writeBytes(ByteArrayOutputStream output, byte[] bytes) {
        output.write(bytes, 0, bytes.length);
    }

    public static String toString(ByteArrayOutputStream output, Charset charset) {
        return new String(output.toByteArray(), charset);
    }

    public static OutputStream nullOutputStream() {
        return new OutputStream() {
            private volatile boolean closed;

            private void checkOpen() throws IOException {
                if (closed) throw new IOException("Stream closed");
            }

            @Override public void write(int value) throws IOException {
                checkOpen();
            }

            @Override public void write(byte[] bytes, int offset, int length) throws IOException {
                Objects.checkFromIndexSize(offset, length, bytes.length);
                checkOpen();
            }

            @Override public void close() {
                closed = true;
            }
        };
    }

    public static ByteBuffer slice(ByteBuffer source, int index, int length) {
        Objects.checkFromIndexSize(index, length, source.limit());
        ByteBuffer view = source.duplicate();
        ((Buffer) view).limit(index + length);
        ((Buffer) view).position(index);
        return view.slice();
    }

    public static MappedByteBuffer slice(MappedByteBuffer source, int index, int length) {
        return (MappedByteBuffer) slice((ByteBuffer) source, index, length);
    }

    public static String encode(String text, Charset charset) {
        Objects.requireNonNull(charset, "charset");
        StringBuilder result = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); ) {
            char character = text.charAt(index);
            if (formSafe(character)) {
                result.append(character);
                index++;
            } else if (character == ' ') {
                result.append('+');
                index++;
            } else {
                int start = index++;
                while (index < text.length() && text.charAt(index) != ' ' && !formSafe(text.charAt(index))) {
                    index++;
                }
                for (byte value : text.substring(start, index).getBytes(charset)) {
                    result.append('%').append("0123456789ABCDEF".charAt((value & 0xff) >>> 4))
                            .append("0123456789ABCDEF".charAt(value & 0x0f));
                }
            }
        }
        String encoded = result.toString();
        return encoded.equals(text) ? text : encoded;
    }

    private static boolean formSafe(char value) {
        return value >= 'a' && value <= 'z' || value >= 'A' && value <= 'Z'
                || value >= '0' && value <= '9' || value == '.' || value == '-'
                || value == '*' || value == '_';
    }

    public static int compareUnsigned(byte[] left, byte[] right) {
        if (left == right) return 0;
        if (left == null) return -1;
        if (right == null) return 1;
        int sharedLength = Math.min(left.length, right.length);
        for (int index = 0; index < sharedLength; index++) {
            int difference = (left[index] & 0xff) - (right[index] & 0xff);
            if (difference != 0) return difference;
        }
        return left.length - right.length;
    }

    public static void onSpinWait() {
        // The JDK specifies a hint only. The caller still owns its polling loop.
    }

    public static String indexMessage(int index) {
        return indexMessage((long) index);
    }

    public static String indexMessage(long index) {
        return "Index out of range: " + index;
    }

    public static IndexOutOfBoundsException indexException(int index) {
        return new IndexOutOfBoundsException(indexMessage(index));
    }

    public static IndexOutOfBoundsException indexException(long index) {
        return new IndexOutOfBoundsException(indexMessage(index));
    }

    public static void close(ExecutorService executor) {
        if (executor.isTerminated()) return;
        executor.shutdown();
        boolean interrupted = false;
        try {
            while (!executor.isTerminated()) {
                try {
                    executor.awaitTermination(1, TimeUnit.DAYS);
                } catch (InterruptedException failure) {
                    if (!interrupted) {
                        interrupted = true;
                        executor.shutdownNow();
                    }
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    public static <T> CompletableFuture<T> failedFuture(Throwable failure) {
        CompletableFuture<T> future = new CompletableFuture<>();
        future.completeExceptionally(Objects.requireNonNull(failure));
        return future;
    }

    public static <T> CompletableFuture<T> copy(CompletableFuture<T> future) {
        return future.thenApply(Function.identity());
    }

    public static <T> CompletableFuture<T> orTimeout(CompletableFuture<T> future, long delay, TimeUnit unit) {
        Objects.requireNonNull(future);
        Objects.requireNonNull(unit);
        if (!future.isDone()) {
            var timeout = FutureTimer.INSTANCE.schedule(
                    () -> future.completeExceptionally(new TimeoutException()), delay, unit);
            future.whenComplete((value, failure) -> timeout.cancel(false));
        }
        return future;
    }

    public static Executor delayedExecutor(long delay, TimeUnit unit) {
        Objects.requireNonNull(unit);
        Executor executor = ForkJoinPool.getCommonPoolParallelism() > 1 ? ForkJoinPool.commonPool()
                : task -> new Thread(task).start();
        return task -> {
            FutureTimer.INSTANCE.schedule(() -> executor.execute(task), delay, unit);
        };
    }

    public static <K, V> java.util.HashMap<K, V> newHashMap(int numMappings) {
        if (numMappings < 0) {
            throw new IllegalArgumentException("Negative number of mappings: " + numMappings);
        }
        return new java.util.HashMap<>((int) Math.ceil(numMappings / 0.75d));
    }

    private static final class FutureTimer {
        static final ScheduledThreadPoolExecutor INSTANCE = create();

        private static ScheduledThreadPoolExecutor create() {
            var timer = new ScheduledThreadPoolExecutor(1, task -> {
                Thread thread = new Thread(task, "OpenGGF-CompletableFutureDelayScheduler");
                thread.setDaemon(true);
                return thread;
            });
            timer.setRemoveOnCancelPolicy(true);
            return timer;
        }
    }
}
