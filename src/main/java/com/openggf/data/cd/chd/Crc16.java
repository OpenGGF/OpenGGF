package com.openggf.data.cd.chd;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/** Non-reflected CRC-16 checks for CHD v5 maps/hunks and FLAC frames. */
public final class Crc16 {
    private static final VarHandle BIG_ENDIAN_INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final Crc16 CHD = new Crc16(0x1021);
    private static final Crc16 FLAC = new Crc16(0x8005);

    private final int[] byteCrc = new int[256];
    private final int[] oneMoreByte = new int[256];
    private final int[] twoMoreBytes = new int[256];
    private final int[] threeMoreBytes = new int[256];

    private Crc16(int polynomial) {
        for (int i = 0; i < 256; i++) {
            int crc = i << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ polynomial : crc << 1;
            }
            byteCrc[i] = crc & 0xFFFF;
        }
        for (int i = 0; i < 256; i++) {
            oneMoreByte[i] = appendZero(byteCrc[i]);
            twoMoreBytes[i] = appendZero(oneMoreByte[i]);
            threeMoreBytes[i] = appendZero(twoMoreBytes[i]);
        }
    }

    private int appendZero(int crc) {
        return ((crc << 8) & 0xFFFF) ^ byteCrc[crc >>> 8];
    }

    /** CRC-16/CCITT-FALSE, with an initial value of 0xFFFF. */
    public static int of(byte[] data, int offset, int length) {
        return CHD.checksum(data, offset, length, 0xFFFF);
    }

    static int ofFlac(byte[] data, int offset, int length) {
        return FLAC.checksum(data, offset, length, 0);
    }

    private int checksum(byte[] data, int offset, int length, int crc) {
        int i = offset;
        int end = offset + length;
        for (; i <= end - 4; i += 4) {
            // CRC is linear: fold in the old state, then XOR each byte's contribution.
            int word = (int) BIG_ENDIAN_INT.get(data, i) ^ (crc << 16);
            crc = threeMoreBytes[word >>> 24] ^ twoMoreBytes[(word >>> 16) & 0xFF]
                    ^ oneMoreByte[(word >>> 8) & 0xFF] ^ byteCrc[word & 0xFF];
        }
        for (; i < end; i++) {
            crc = ((crc << 8) & 0xFFFF) ^ byteCrc[((crc >>> 8) ^ data[i]) & 0xFF];
        }
        return crc;
    }
}
