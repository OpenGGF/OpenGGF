import java.nio.ByteBuffer;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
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

        var inherited = new EngineList();
        inherited.addFirst("x");
        Supplier<String> inheritedFirst = inherited::getFirst;
        check(inheritedFirst.get().equals("x"));
        check(inherited.reversed().getFirst().equals("x"));
        check(new OverrideList().getFirst().equals("override"));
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
        Files.writeString(file, "å");
        check(Files.readString(file).equals("å"));
        Files.writeString(file, "β", StandardCharsets.UTF_16BE);
        Files.writeString(file, "λ", StandardCharsets.UTF_16BE, StandardOpenOption.APPEND);
        check(Files.readString(file, StandardCharsets.UTF_16BE).equals("βλ"));
        expect(MalformedInputException.class, () -> Files.writeString(file, "\ud800"));
        Files.write(file, new byte[] {(byte) 0xC3});
        expect(MalformedInputException.class, () -> Files.readString(file));
    }

    private static class ListBase extends ArrayList<String> {}
    private interface FirstElement {
        Object getFirst();
    }
    private static final class EngineList extends ListBase implements FirstElement {}
    private static final class EngineDeque extends ArrayDeque<String> {}
    private static final class OverrideList extends ListBase {
        @Override public String getFirst() { return "override"; }
    }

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
