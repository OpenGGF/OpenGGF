import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Run the same cases before and after rewriting on the same desktop JVM. */
class Api29RewriteFixture {
    private interface Operation { void run() throws Exception; }

    private static void outcome(Operation action) {
        try {
            action.run();
            System.out.println("ok");
        } catch (Exception exception) {
            System.out.println(exception.getClass().getName());
        }
    }

    private static InputStream shortReads(byte[] bytes) {
        return new ByteArrayInputStream(bytes) {
            @Override public synchronized int read(byte[] target, int offset, int length) {
                return super.read(target, offset, Math.min(1, length));
            }

            @Override public synchronized long skip(long count) {
                return 0;
            }
        };
    }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) {
            // JDK 25 can detect the duplicate before Map.copyOf encounters the null key.
            // The Android collector enforces the null-key contract during accumulation.
            try {
                Stream.of("a", "b").collect(Collectors.toUnmodifiableMap(v -> null, String::toString));
                throw new AssertionError("Expected a null-key failure");
            } catch (NullPointerException expected) {
                return;
            }
        }
        String text = "a\r\n\rb\nc\r\n";
        System.out.println(text.lines().parallel().toList());
        System.out.println("".lines().count());
        System.out.println("hello %s %04d".formatted("there", 7));
        System.out.println(int[][].class.getPackageName() + " " + String[].class.getPackageName()
                + " [" + Api29RewriteFixture.class.getPackageName() + "]");
        System.out.println(Path.of("foo", "bar") + " " + Path.of(Path.of("foo/bar").toUri()).endsWith("foo/bar"));
        System.out.println(URLEncoder.encode("ASCII? €𝄞 _ +", StandardCharsets.UTF_8));
        System.out.println(URLEncoder.encode("aé😀文 b", StandardCharsets.UTF_16));
        Thread.onSpinWait();
        java.util.Comparator<byte[]> unsigned = Arrays::compareUnsigned;
        System.out.println(unsigned.compare(new byte[]{(byte) 255}, new byte[]{1}));
        System.out.println(unsigned.compare(new byte[]{1}, new byte[]{1, 0}));
        System.out.println(unsigned.compare(null, new byte[0]));
        System.out.println(unsigned.compare(null, null));

        var list = Stream.of("one", null, "three").parallel().toList();
        System.out.println(list);
        outcome(() -> list.add("four"));
        outcome(() -> Stream.empty().toList().clear());
        System.out.println(Stream.of("b", "a", "b").parallel().collect(Collectors.toUnmodifiableSet())
                .equals(java.util.Set.of("a", "b")));
        outcome(() -> Stream.of("item").collect(Collectors.toUnmodifiableSet()).clear());
        outcome(() -> Stream.of((String) null).collect(Collectors.toUnmodifiableSet()));
        var map = Stream.of("a", "bb").parallel().collect(Collectors.toUnmodifiableMap(String::length, String::toString));
        System.out.println(map.equals(Map.of(1, "a", 2, "bb")));
        outcome(() -> map.clear());
        outcome(() -> Stream.of("a", "b").collect(Collectors.toUnmodifiableMap(String::length, String::toString)));
        outcome(() -> Stream.of("a").collect(Collectors.toUnmodifiableMap(v -> null, String::toString)));
        outcome(() -> Stream.of("a", "b").parallel()
                .collect(Collectors.toUnmodifiableMap(String::length, v -> null)));
        outcome(() -> Collectors.toUnmodifiableMap(null, String::toString));
        outcome(() -> Collectors.toUnmodifiableMap(String::length, null));

        var set = new LinkedHashSet<>(List.of("one", "two"));
        var arrayList = new ArrayList<>(set);
        IntFunction<String[]> generator = size -> {
            System.out.println(size);
            return new String[size + 1];
        };
        System.out.println(Arrays.toString(set.toArray(generator)));
        System.out.println(Arrays.toString(arrayList.toArray(generator)));

        var source = new byte[]{1, 2, 3, 4};
        try (var in = new DataInputStream(shortReads(source))) {
            var bytes = new byte[5];
            System.out.println(in.readNBytes(bytes, 1, 2) + " " + Arrays.toString(bytes));
            System.out.println(Arrays.toString(in.readNBytes(9)));
            System.out.println(in.readAllBytes().length);
        }
        outcome(() -> shortReads(source).readNBytes(-1));
        outcome(() -> shortReads(source).readNBytes(new byte[1], 1, 1));
        byte[] large = new byte[8192 * 3 + 11];
        new java.util.Random(392).nextBytes(large);
        try (var chunks = shortReads(large)) {
            System.out.println(chunks.readNBytes(0).length);
            System.out.println(Arrays.equals(chunks.readNBytes(8193), Arrays.copyOf(large, 8193)));
            System.out.println(Arrays.equals(chunks.readNBytes(Integer.MAX_VALUE),
                    Arrays.copyOfRange(large, 8193, large.length)));
            System.out.println(chunks.readNBytes(8192).length);
        }
        var in = shortReads(source);
        in.skipNBytes(-1);
        in.skipNBytes(2);
        var output = new ByteArrayOutputStream();
        System.out.println(in.transferTo(output) + " " + Arrays.toString(output.toByteArray()));
        outcome(() -> in.skipNBytes(1));
        output.reset();
        output.writeBytes("é".getBytes(StandardCharsets.UTF_8));
        System.out.println(output.toString(StandardCharsets.UTF_8));
        var sink = OutputStream.nullOutputStream();
        sink.write(source);
        sink.close();
        outcome(() -> sink.write(0));
        outcome(() -> sink.write(source, 0, 0));
        outcome(() -> sink.write(source, 0, 5));

        var buffer = ByteBuffer.wrap(source).order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(2).mark().limit(3);
        var slice = buffer.slice(0, 2);
        slice.put(1, (byte) 7);
        System.out.println(slice.get(0) + " " + source[1] + " " + slice.order() + " " + buffer.reset().position());
        outcome(() -> buffer.slice(2, 2));
        System.out.println(new IndexOutOfBoundsException(7).getMessage());
        System.out.println(new IndexOutOfBoundsException(Long.MAX_VALUE).getMessage());
        java.util.function.LongFunction<IndexOutOfBoundsException> constructor = IndexOutOfBoundsException::new;
        System.out.println(constructor.apply(Long.MIN_VALUE).getMessage());

        var closeable = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
        var job = closeable.submit(() -> 42);
        closeable.close();
        System.out.println(closeable.isTerminated() + " " + job.get());

        var failed = CompletableFuture.failedFuture(new IllegalArgumentException());
        outcome(failed::join);
        outcome(() -> CompletableFuture.failedFuture(null));
        var original = new CompletableFuture<String>();
        var copy = original.copy();
        original.complete("result");
        System.out.println(copy.join());
        original.obtrudeValue("different");
        System.out.println(copy.join());
        var cancelled = new CompletableFuture<String>();
        var cancelledCopy = cancelled.copy();
        cancelled.cancel(false);
        System.out.println(cancelledCopy.isCancelled());
        outcome(cancelledCopy::join);
        var timed = new CompletableFuture<String>();
        System.out.println(timed == timed.orTimeout(0, TimeUnit.MILLISECONDS));
        try {
            timed.get(5, TimeUnit.SECONDS);
        } catch (ExecutionException failure) {
            System.out.println(failure.getCause().getClass().getName());
        }
        outcome(() -> original.orTimeout(1, null));
        var complete = new CompletableFuture<String>();
        var executor = CompletableFuture.delayedExecutor(0, TimeUnit.MILLISECONDS);
        executor.execute(() -> complete.complete("delayed"));
        System.out.println(complete.get(5, TimeUnit.SECONDS));
        outcome(() -> executor.execute(null));
    }
}
