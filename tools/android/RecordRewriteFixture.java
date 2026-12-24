import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import com.openggf.platform.Records;

public class RecordRewriteFixture {
    record Empty() {}
    record All(boolean flag, byte b, short s, char c, int i, long l, float f, double d,
               String text, Object ref, char[] array) {}
    record Ordered(Object first, Object second) {}
    record Custom(int value) {
        @Override public int hashCode() { return -1; }
        @Override public String toString() { return "custom"; }
    }

    private record Observed(String name, List<String> calls) {
        @Override public boolean equals(Object other) {
            calls.add("equals." + name);
            return other instanceof Observed observed && name.equals(observed.name);
        }
        @Override public int hashCode() {
            calls.add("hash." + name);
            return name.hashCode();
        }
        @Override public String toString() {
            calls.add("string." + name);
            return name;
        }
    }

    // Compared verbatim between javac output and the Android rewrite under the same JVM.
    public static void main(String[] args) throws ReflectiveOperationException {
        var nulls = new All(false, (byte) -128, (short) -32768, 'λ', Integer.MIN_VALUE, Long.MIN_VALUE,
                -0.0f, 0.0, null, null, null);
        var signedZeros = new All(false, (byte) -128, (short) -32768, 'λ', Integer.MIN_VALUE, Long.MIN_VALUE,
                0.0f, -0.0, null, null, null);
        var zeros = new All(false, (byte) -128, (short) -32768, 'λ', Integer.MIN_VALUE, Long.MIN_VALUE,
                0.0f, 0.0, null, null, null);
        var nan = new All(true, (byte) 127, (short) 32767, '\n', 123456, -12345678901L,
                Float.NaN, Double.NaN, "hello", List.of("x"), null);
        var anotherNan = new All(true, (byte) 127, (short) 32767, '\n', 123456, -12345678901L,
                Float.intBitsToFloat(0x7fc00001), Double.longBitsToDouble(0x7ff8000000000001L),
                new String("hello"), new ArrayList<>(List.of("x")), null);
        var infinite = new All(true, (byte) 3, (short) 5, 'x', 7, -11, Float.NEGATIVE_INFINITY,
                Double.POSITIVE_INFINITY, "", "value", null);
        List<?> samples = List.of(new Empty(), new Empty(), new Custom(2), new Custom(3),
                nulls, signedZeros, zeros, nan, anotherNan, infinite);
        for (Object sample : samples) {
            System.out.println(sample + " " + sample.hashCode() + " " + sample.equals(null));
            for (Object other : samples) System.out.print(sample.equals(other) ? '1' : '0');
            System.out.println();
        }

        char[] letters = {'c', 'a', 't'};
        var array = withArray(letters);
        System.out.println(array.equals(withArray(letters)) + " "
                + array.equals(withArray(letters.clone())) + " "
                + (array.hashCode() == withArray(null).hashCode() + Objects.hashCode(letters)) + " "
                + array.toString().endsWith("array=" + letters + "]"));

        List<String> calls = new ArrayList<>();
        var a = new Ordered(new Observed("a", calls), new Observed("b", calls));
        var b = new Ordered(new Observed("a", calls), new Observed("b", calls));
        System.out.println(a.equals(b) + " " + calls);
        calls.clear();
        int hash = a.hashCode();
        System.out.println(hash + " " + calls);
        calls.clear();
        String display = a.toString();
        System.out.println(display + " " + calls);

        var shape = Records.shape(All.class);
        if (!shape.canonicalConstructor().newInstance(true, (byte) 127, (short) 32767, '\n', 123456,
                -12345678901L, Float.NaN, Double.NaN, "hello", List.of("x"), null).equals(nan)
                || !shape.components().getLast().name().equals("array")
                || shape.components().getLast().type() != char[].class
                || !shape.components().get(8).accessor().invoke(nan).equals("hello")
                || !Records.shape(Empty.class).canonicalConstructor().newInstance().equals(new Empty())) {
            throw new AssertionError("Packaged record metadata differs from the source declaration");
        }
    }

    private static All withArray(char[] array) {
        return new All(false, (byte) 0, (short) 0, 'a', 7, 9L, 1.0f, 2.0, "x", null, array);
    }
}
