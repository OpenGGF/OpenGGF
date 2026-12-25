package com.openggf.io;

import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Drawing programs save PNG in more ways than eight bits a sample from top to bottom. */
class TestPngDepthsAndInterlacing {

    @ParameterizedTest
    @CsvSource({"1,1", "3,2", "4,9", "5,5", "8,8", "13,11", "64,33"})
    void interlacedPicturesLookTheSame(int width, int height) throws IOException {
        var random = new Random(7);
        var picture = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) picture.setRGB(x, y, random.nextInt());
        var writer = ImageIO.getImageWritersByFormatName("png").next();
        var out = new ByteArrayOutputStream();
        try (var stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            var how = writer.getDefaultWriteParam();
            how.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new javax.imageio.IIOImage(picture, null, null), how);
        } finally { writer.dispose(); }
        assertEquals(1, out.toByteArray()[28], "the picture is interlaced");
        var decoded = PngCodec.decode(out.toByteArray());
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) assertEquals(picture.getRGB(x, y), decoded.getRGB(x, y), x + "," + y);
    }

    @Test
    void sixteenBitsKeepTheUpperEight() throws IOException {
        assertEquals(0x80102030, PngCodec.decode(png(6, 16, 1, new byte[] {0x10, 1, 0x20, 2, 0x30, 3, (byte) 0x80, 4}, null)).getRGB(0, 0));
        assertEquals(0xFF102030, PngCodec.decode(png(2, 16, 1, new byte[] {0x10, 1, 0x20, 2, 0x30, 3}, null)).getRGB(0, 0));
        assertEquals(0x40909090, PngCodec.decode(png(4, 16, 1, new byte[] {(byte) 0x90, 1, 0x40, 0}, null)).getRGB(0, 0));
    }

    @Test
    void theClearColourOfASixteenBitPictureMustMatchInFull() throws IOException {
        byte[] two = {0x10, 1, 0x10, 2};
        var picture = PngCodec.decode(png(0, 16, 2, two, new byte[] {0x10, 1}));
        assertEquals(0x00101010, picture.getRGB(0, 0));
        assertEquals(0xFF101010, picture.getRGB(1, 0));
    }

    @Test
    void greyWithFewBitsCoversBlackToWhite() throws IOException {
        var four = PngCodec.decode(png(0, 4, 3, new byte[] {0x0F, (byte) 0x80}, new byte[] {0, 0}));
        assertEquals(0x00000000, four.getRGB(0, 0));
        assertEquals(0xFFFFFFFF, four.getRGB(1, 0));
        assertEquals(0xFF888888, four.getRGB(2, 0));
        var one = PngCodec.decode(png(0, 1, 2, new byte[] {0x40}, null));
        assertEquals(0xFF000000, one.getRGB(0, 0));
        assertEquals(0xFFFFFFFF, one.getRGB(1, 0));
    }

    @Test
    void depthsThatPngDoesNotHaveAreRefused() {
        assertThrows(IOException.class, () -> PngCodec.decode(png(3, 16, 1, new byte[2], null)));
        assertThrows(IOException.class, () -> PngCodec.decode(png(6, 4, 1, new byte[2], null)));
        assertThrows(IOException.class, () -> PngCodec.decode(png(0, 3, 1, new byte[1], null)));
    }

    /** One row of samples, unfiltered. */
    private static byte[] png(int type, int depth, int width, byte[] row, byte[] clear) throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(new byte[] {(byte) 137, 'P', 'N', 'G', 13, 10, 26, 10});
        chunk(out, "IHDR", ByteBuffer.allocate(13).putInt(width).putInt(1).put((byte) depth).put((byte) type).put(new byte[3]).array());
        if (clear != null) chunk(out, "tRNS", clear);
        var data = new ByteArrayOutputStream();
        try (var deflater = new DeflaterOutputStream(data)) { deflater.write(0); deflater.write(row); }
        chunk(out, "IDAT", data.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] body) throws IOException {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        var crc = new CRC32();
        crc.update(name);
        crc.update(body);
        var data = new DataOutputStream(out);
        data.writeInt(body.length);
        data.write(name);
        data.write(body);
        data.writeInt((int) crc.getValue());
    }
}
