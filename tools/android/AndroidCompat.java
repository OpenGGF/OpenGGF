package com.openggf.platform.android;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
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
        return Collectors.collectingAndThen(Collectors.toMap(key, value), Map::copyOf);
    }

    public static Path of(String first, String... rest) {
        return Paths.get(first, rest);
    }

    public static Path of(URI uri) {
        return Paths.get(uri);
    }

    public static String getPackageName(Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        if (type.isPrimitive()) return "java.lang";
        String name = type.getName();
        return name.substring(0, Math.max(0, name.lastIndexOf('.'))).intern();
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
        var bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[Math.min(length, 8192)];
        while (length > 0) {
            int read = readNBytes(stream, buffer, 0, Math.min(length, buffer.length));
            bytes.write(buffer, 0, read);
            if (read < Math.min(length, buffer.length)) break;
            length -= read;
        }
        return bytes.toByteArray();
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
