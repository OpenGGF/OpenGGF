import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.AbstractSequentialList;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.NoSuchElementException;
import java.util.function.Function;
import java.util.function.Supplier;

class RewriteFixture {
    public static void main(String[] args) throws Exception {
        ArrayList<String> array = new ArrayList<>();
        List<String> list = array;
        expect(NoSuchElementException.class, list::getFirst);
        expect(NoSuchElementException.class, list::getLast);
        expect(NoSuchElementException.class, array::removeFirst);
        expect(NoSuchElementException.class, array::removeLast);
        expect(UnsupportedOperationException.class, List.of()::removeFirst);
        expect(UnsupportedOperationException.class, List.of()::removeLast);
        list.addFirst("b");
        array.addFirst("a");
        list.addLast("c");
        Function<List<String>, String> first = List::getFirst;
        Supplier<String> last = array::getLast;
        check(first.apply(list).equals("a"));
        check(last.get().equals("c"));
        check(array.removeFirst().equals("a"));
        check(list.removeLast().equals("c"));
        var reverse = array.reversed();
        reverse.addFirst("c");
        reverse.addLast("a");
        check(list.equals(List.of("a", "b", "c")));
        check(reverse.equals(List.of("c", "b", "a")));
        check(reverse.reversed() == array);
        var deque = new ArrayDeque<>(list);
        Deque<String> reversedDeque = deque.reversed();
        reversedDeque.addFirst("d");
        check(deque.getLast().equals("d") && reversedDeque.removeLast().equals("a"));
        check(reversedDeque.reversed() == deque);
        check(reversedDeque.contains("d") && !reversedDeque.isEmpty());
        reversedDeque.clear();
        check(deque.isEmpty());

        var inherited = new EngineList();
        inherited.addFirst("x");
        Supplier<String> inheritedFirst = inherited::getFirst;
        check(inheritedFirst.get().equals("x"));
        FirstElement<String> redeclared = inherited;
        check(redeclared.getFirst().equals("x"));
        check(((Supplier<String>) redeclared::getFirst).get().equals("x"));
        check(inherited.sizeThroughSuper() == 1);
        check(inherited.reversed().getFirst().equals("x"));
        var inheritedDeque = new EngineDeque();
        inheritedDeque.addFirst("q");
        check(inheritedDeque.reversed().getFirst().equals("q"));

        IntClamp clamp = Math::clamp;
        check(clamp.apply(Long.MAX_VALUE, 2, 7) == 7);
        check(Math.clamp(Long.MIN_VALUE, 2L, 7L) == 2);
        check(Float.floatToRawIntBits(Math.clamp(-0.0f, 0.0f, 1.0f)) == 0);
        check(Double.isNaN(Math.clamp(Double.NaN, 0.0, 1.0)));
        expect(IllegalArgumentException.class, () -> Math.clamp(0L, 2, 1));

        Supplier<Boolean> empty = new StringBuilder()::isEmpty;
        check(empty.get());
        check(!new StringBuilder("a").isEmpty());

        var buffer = ByteBuffer.allocate(4);
        check(buffer.position(2).mark().position(3).reset().position() == 2);
        check(buffer.flip().limit() == 2);
        check(buffer.clear().limit(3).position(2).rewind().position() == 0);

        Path file = Path.of(args[0]);
        try (var channel = FileChannel.open(file, StandardOpenOption.CREATE,
                StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            MappedByteBuffer mapped = channel.map(FileChannel.MapMode.READ_WRITE, 0, 8);
            check(mapped.position(1).mark().position(4).reset().position() == 1);
            check(mapped.flip().limit() == 1);
            check(mapped.clear().limit(5).position(3).rewind().position() == 0);
            MappedByteBuffer mappedSlice = mapped.slice(2, 2);
            mappedSlice.put(0, (byte) 42);
            check(mapped.get(2) == 42);
        }
        Files.writeString(file, "å");
        check(Files.readString(file).equals("å"));
        Files.writeString(file, "β", StandardCharsets.UTF_16BE);
        Files.writeString(file, "λ", StandardCharsets.UTF_16BE, StandardOpenOption.APPEND);
        check(Files.readString(file, StandardCharsets.UTF_16BE).equals("βλ"));
        expect(MalformedInputException.class, () -> Files.writeString(file, "\ud800"));
        Files.write(file, new byte[] {(byte) 0xC3});
        expect(MalformedInputException.class, () -> Files.readString(file));

        expect(UnsupportedOperationException.class, () -> List.of().reversed().clear());
        var linked = new LinkedList<>(List.of("a", "b", "c", "d"));
        LinkedList<String> linkedReverse = linked.reversed();
        check(linkedReverse.reversed() == linked);
        check(((List<String>) linked).reversed() instanceof LinkedList<?>);
        check(((Deque<String>) linked).reversed() instanceof LinkedList<?>);
        check(linkedReverse.equals(List.of("d", "c", "b", "a")));
        check(linkedReverse.removeFirst().equals("d") && linked.getLast().equals("c"));
        try (var objects = new java.io.ObjectOutputStream(new java.io.ByteArrayOutputStream())) {
            expect(java.io.InvalidObjectException.class, () -> objects.writeObject(linkedReverse));
        }

        // An iterator-backed list with no indexed reads detects a quadratic fallback directly.
        List<String> sequential = new AbstractSequentialList<>() {
            @Override public int size() { return linked.size(); }
            @Override public ListIterator<String> listIterator(int index) { return linked.listIterator(index); }
            @Override public String get(int index) { throw new AssertionError("Unexpected indexed read"); }
        };
        List<String> reversed = sequential.reversed();
        check(reversed.iterator().next().equals("c"));
        var cursor = reversed.listIterator(1);
        check(cursor.nextIndex() == 1 && cursor.previousIndex() == 0);
        check(cursor.next().equals("b"));
        cursor.set("B");
        cursor.add("e");
        expect(IllegalStateException.class, cursor::remove);
        check(cursor.previous().equals("e"));
        cursor.remove();
        check(linked.equals(List.of("a", "B", "c")));
        var stale = reversed.iterator();
        linked.add("new");
        expect(ConcurrentModificationException.class, stale::next);
    }

    private static class ListBase extends ArrayList<String> {}
    private interface FirstElement<E> extends List<E> {
        @Override E getFirst();
    }
    private static final class EngineList extends ListBase implements FirstElement<String> {
        int sizeThroughSuper() { return super.size(); }
    }
    private static final class EngineDeque extends ArrayDeque<String> {}

    private interface IntClamp {
        int apply(long value, int min, int max);
    }

    private static void check(boolean result) {
        if (!result) {
            throw new AssertionError();
        }
    }

    private static void expect(Class<? extends Exception> type, Throwing operation) throws Exception {
        try {
            operation.run();
        } catch (Exception failure) {
            if (!type.isInstance(failure)) {
                throw failure;
            }
            return;
        }
        throw new AssertionError("Expected " + type);
    }

    private interface Throwing {
        void run() throws Exception;
    }
}
