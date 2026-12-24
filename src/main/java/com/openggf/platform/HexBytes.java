package com.openggf.platform;

import java.util.Objects;

/** The engine's unseparated ASCII encoding for byte sequences and fingerprints. */
public final class HexBytes {
    private static final String LOWER = "0123456789abcdef";
    private static final String UPPER = "0123456789ABCDEF";

    private HexBytes() { }

    public static String format(byte[] bytes) {
        return format(bytes, 0, bytes.length, LOWER);
    }

    public static String format(byte[] bytes, int from, int to) {
        return format(bytes, from, to, LOWER);
    }

    public static String formatUpper(byte[] bytes) {
        return format(bytes, 0, bytes.length, UPPER);
    }

    private static String format(byte[] bytes, int from, int to, String digits) {
        Objects.checkFromToIndex(from, to, bytes.length);
        int length = to - from;
        if (length > Integer.MAX_VALUE / 2) {
            throw new OutOfMemoryError("Requested string length exceeds array size limit");
        }
        char[] result = new char[length * 2];
        for (int index = from, out = 0; index < to; index++) {
            int value = Byte.toUnsignedInt(bytes[index]);
            result[out++] = digits.charAt(value >>> 4);
            result[out++] = digits.charAt(value & 0x0f);
        }
        return new String(result);
    }

    public static byte[] parse(CharSequence text) {
        int length = text.length();
        if ((length & 1) != 0) {
            throw new IllegalArgumentException("string length not even: " + length);
        }
        byte[] result = new byte[length / 2];
        for (int index = 0; index < result.length; index++) {
            result[index] = (byte) ((digit(text.charAt(index * 2)) << 4) | digit(text.charAt(index * 2 + 1)));
        }
        return result;
    }

    private static int digit(char value) {
        if (value < 128) {
            int digit = Character.digit(value, 16);
            if (digit >= 0) return digit;
        }
        throw new NumberFormatException("not a hexadecimal digit: \"" + value + "\" = " + (int) value);
    }
}
