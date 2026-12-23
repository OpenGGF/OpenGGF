package com.openggf.android;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.Adler32;

/**
 * Reads the binary names of the classes one DEX file defines, so a package's Android
 * bytecode can be bound to the class names its owner was trusted for. Every offset is
 * bounds-checked. ART still verifies the bytecode inside the isolated process.
 */
final class DexClassNames {
    static final int MAX_CLASSES = 65_536;
    private static final int HEADER = 0x70;

    private DexClassNames() { }

    static Set<String> read(byte[] dex, boolean rejectNativeRecords) throws IOException {
        if (dex.length < HEADER) throw invalid();
        ByteBuffer data = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN);
        // DEX 035-039 are the single-file formats that API 34 loads. 041 containers are refused.
        if (dex[0] != 'd' || dex[1] != 'e' || dex[2] != 'x' || dex[3] != '\n' || dex[4] != '0'
                || dex[5] != '3' || dex[6] < '5' || dex[6] > '9' || dex[7] != 0) throw invalid();
        var adler = new Adler32();
        adler.update(dex, 12, dex.length - 12);
        if ((int) adler.getValue() != data.getInt(8) || data.getInt(32) != dex.length
                || data.getInt(36) != HEADER || data.getInt(40) != 0x12345678) throw invalid();
        int strings = count(data, 56);
        int stringIds = offset(data, 60, strings, 4);
        int types = count(data, 64);
        int typeIds = offset(data, 68, types, 4);
        int classes = count(data, 96);
        int classDefs = offset(data, 100, classes, 32);
        if (classes > MAX_CLASSES || types > 65_536) throw invalid();
        // Older creator packages can crash the Android 14 collector after entering a
        // scene. Check type IDs, so a string literal alone cannot disqualify a package.
        if (rejectNativeRecords) {
            for (int i = 0; i < types; i++) {
                int descriptor = index(data, typeIds + 4 * i, strings);
                int position = index(data, stringIds + 4 * descriptor, dex.length);
                if ("Ldalvik/annotation/Record;".equals(string(dex, position))) throw invalid();
            }
        }
        var names = new LinkedHashSet<String>();
        for (int i = 0; i < classes; i++) {
            int type = index(data, classDefs + 32 * i, types);
            int string = index(data, typeIds + 4 * type, strings);
            String descriptor = string(dex, index(data, stringIds + 4 * string, dex.length));
            if (descriptor.length() < 3 || descriptor.charAt(0) != 'L'
                    || descriptor.charAt(descriptor.length() - 1) != ';') throw invalid();
            String internal = descriptor.substring(1, descriptor.length() - 1);
            if (internal.indexOf(';') >= 0 || internal.indexOf('.') >= 0 || internal.indexOf('[') >= 0
                    || internal.startsWith("/") || internal.endsWith("/") || internal.contains("//")) {
                throw invalid();
            }
            if (!names.add(internal.replace('/', '.'))) throw invalid();
        }
        return Set.copyOf(names);
    }

    private static int count(ByteBuffer data, int at) throws IOException {
        int value = data.getInt(at);
        if (value < 0) throw invalid();
        return value;
    }

    private static int offset(ByteBuffer data, int at, int count, int width) throws IOException {
        int value = data.getInt(at);
        if (count == 0) return 0;
        if (value < HEADER || (long) value + (long) count * width > data.capacity()) throw invalid();
        return value;
    }

    private static int index(ByteBuffer data, int at, int bound) throws IOException {
        int value = data.getInt(at);
        if (value < 0 || value >= bound) throw invalid();
        return value;
    }

    /** A ULEB128 UTF-16 length, then modified UTF-8 terminated by a zero byte. */
    private static String string(byte[] dex, int at) throws IOException {
        int length = 0;
        int position = at;
        for (int shift = 0; ; shift += 7) {
            if (shift > 28 || position >= dex.length) throw invalid();
            int b = dex[position++] & 0xff;
            length |= (b & 0x7f) << shift;
            if ((b & 0x80) == 0) break;
        }
        if (length < 0 || length > 4096) throw invalid();
        var out = new StringBuilder(length);
        while (true) {
            if (position >= dex.length) throw invalid();
            int a = dex[position++] & 0xff;
            if (a == 0) break;
            char c;
            if (a < 0x80) {
                c = (char) a;
            } else if ((a & 0xe0) == 0xc0) {
                c = (char) (((a & 0x1f) << 6) | continuation(dex, position++));
            } else if ((a & 0xf0) == 0xe0) {
                int b = continuation(dex, position++);
                c = (char) (((a & 0x0f) << 12) | (b << 6) | continuation(dex, position++));
            } else {
                throw invalid();
            }
            out.append(c);
            if (out.length() > length) throw invalid();
        }
        if (out.length() != length) throw invalid();
        return out.toString();
    }

    private static int continuation(byte[] dex, int at) throws IOException {
        if (at >= dex.length || (dex[at] & 0xc0) != 0x80) throw invalid();
        return dex[at] & 0x3f;
    }

    private static IOException invalid() {
        return new IOException("Invalid Android bytecode");
    }
}
