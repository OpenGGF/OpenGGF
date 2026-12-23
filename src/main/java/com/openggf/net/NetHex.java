package com.openggf.net;

/** ASCII hexadecimal encoding for network fingerprints and tokens. */
public final class NetHex {
    private static final String DIGITS = "0123456789abcdef";

    private NetHex() { }

    public static String format(byte[] bytes) {
        return format(bytes, 0, bytes.length);
    }

    public static String format(byte[] bytes, int from, int to) {
        if (from < 0 || to < from || to > bytes.length) {
            throw new IndexOutOfBoundsException("Invalid byte range: " + from + " to " + to);
        }
        int length = to - from;
        if (length > Integer.MAX_VALUE / 2) {
            throw new OutOfMemoryError("Requested string length exceeds array size limit");
        }
        char[] result = new char[length * 2];
        for (int index = from, out = 0; index < to; index++) {
            int value = Byte.toUnsignedInt(bytes[index]);
            result[out++] = DIGITS.charAt(value >>> 4);
            result[out++] = DIGITS.charAt(value & 0x0f);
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
