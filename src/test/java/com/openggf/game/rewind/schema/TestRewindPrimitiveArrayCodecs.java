package com.openggf.game.rewind.schema;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class TestRewindPrimitiveArrayCodecs {
    private static final Object[] NO_OPAQUE_VALUES = {};
    private static final int TRAILING_VALUE = 0x76123489;

    private static class Arrays {
        boolean[] booleans;
        byte[] bytes;
        char[] chars;
        short[] shorts;
        int[] ints;
        long[] longs;
        float[] floats;
        double[] doubles;

        final boolean[] booleansInPlace = new boolean[2];
        final byte[] bytesInPlace = new byte[2];
        final char[] charsInPlace = new char[2];
        final short[] shortsInPlace = new short[2];
        final int[] intsInPlace = new int[2];
        final long[] longsInPlace = new long[2];
        final float[] floatsInPlace = new float[2];
        final double[] doublesInPlace = new double[2];
    }

    private record Sample(String field, Object values, String payload) {
        @Override public String toString() { return field; }
    }

    private static Stream<Sample> samples() {
        return Stream.of(
                new Sample("booleans", new boolean[]{true, false}, "01 00"),
                new Sample("bytes", new byte[]{Byte.MIN_VALUE, Byte.MAX_VALUE}, "80 7f"),
                new Sample("chars", new char[]{'\u1234', Character.MAX_VALUE}, "3412 ffff"),
                new Sample("shorts", new short[]{Short.MIN_VALUE, 0x1234}, "0080 3412"),
                new Sample("ints", new int[]{Integer.MIN_VALUE, 0x12345678}, "00000080 78563412"),
                new Sample("longs", new long[]{Long.MIN_VALUE, 0x123456789abcdef0L},
                        "0000000000000080 f0debc9a78563412"),
                new Sample("floats", new float[]{-0f, Float.intBitsToFloat(0x7fc01234)}, "00000080 3412c07f"),
                new Sample("doubles", new double[]{-0d, Double.longBitsToDouble(0x7ff8123456789abcL)},
                        "0000000000000080 bc9a78563412f87f"));
    }

    @ParameterizedTest
    @MethodSource("samples")
    void preservesLegacyBytesAndRestoresFreshAndFinalArrays(Sample sample) throws Exception {
        var target = new Arrays();
        Field field = Arrays.class.getDeclaredField(sample.field());
        var codec = RewindCodecs.codecFor(field).orElseThrow();
        byte[] expected = bytes("02000000 " + sample.payload() + " 89341276");

        field.set(target, sample.values());
        assertArrayEquals(expected, capture(field, codec, target));
        restore(field, codec, target, expected);
        assertNotSame(sample.values(), field.get(target));
        assertArrayEquals(expected, capture(field, codec, target));

        Field finalField = Arrays.class.getDeclaredField(sample.field() + "InPlace");
        var finalCodec = RewindCodecs.codecFor(finalField).orElseThrow();
        Object original = finalField.get(target);
        restore(finalField, finalCodec, target, expected);
        assertSame(original, finalField.get(target));
        assertArrayEquals(expected, capture(finalField, finalCodec, target));
    }

    @ParameterizedTest
    @MethodSource("samples")
    void distinguishesNullFromEmpty(Sample sample) throws Exception {
        var target = new Arrays();
        Field field = Arrays.class.getDeclaredField(sample.field());
        var codec = RewindCodecs.codecFor(field).orElseThrow();
        byte[] empty = bytes("00000000 89341276");
        byte[] absent = bytes("ffffffff 89341276");

        assertArrayEquals(absent, capture(field, codec, target));
        restore(field, codec, target, empty);
        assertEquals(0, Array.getLength(field.get(target)));
        assertArrayEquals(empty, capture(field, codec, target));
        restore(field, codec, target, absent);
        assertNull(field.get(target));
    }

    private static byte[] capture(Field field, RewindCodec codec, Arrays target) {
        var buffer = new RewindStateBuffer();
        var opaque = new ArrayList<>();
        codec.capture(field, target, buffer, opaque);
        assertTrue(opaque.isEmpty());
        buffer.writeInt(TRAILING_VALUE);
        return buffer.toByteArray();
    }

    private static void restore(Field field, RewindCodec codec, Arrays target, byte[] bytes) {
        var reader = RewindStateBuffer.reader(bytes);
        codec.restore(field, target, reader, NO_OPAQUE_VALUES, new RewindCodec.OpaqueIndex());
        assertEquals(TRAILING_VALUE, reader.readInt());
        assertEquals(0, reader.remaining());
    }

    private static byte[] bytes(String hex) {
        return HexFormat.of().parseHex(hex.replace(" ", ""));
    }
}
