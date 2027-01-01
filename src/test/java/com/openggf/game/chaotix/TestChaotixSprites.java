package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.game.chaotix.ChaotixSprites.Actor;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import static com.openggf.game.chaotix.ChaotixRaster.WIDTH;
import static org.junit.jupiter.api.Assertions.*;

class TestChaotixSprites {
    // Three pixels at (-1,-1) followed by a terminator. The packed form uses
    // two bits for X, one for Y and two for each colour above base index 1.
    private static final String PLAIN = "0000000000000000 FF02FF00 010203 0000";
    private static final String PACKED = "001142 FF02 FF01 0102 E61800";

    @Test
    void readsBothSpanFormatsAndChecksTheExpandedSize() throws IOException {
        for (String encoding : List.of(PLAIN, PACKED)) {
            byte[] data = bytes(encoding);
            var spans = ChaotixSpriteBank.decode(RomByteReader.fromBytes(data), 0);
            assertEquals(1, spans.size());
            var span = spans.getFirst();
            assertEquals(-1, span.x());
            assertEquals(-1, span.y());
            assertArrayEquals(new byte[] {1, 2, 3}, span.pixels());
            var truncated = RomByteReader.fromBytes(Arrays.copyOf(data, data.length - 1));
            assertThrows(IOException.class, () -> ChaotixSpriteBank.decode(truncated, 0));
        }
        var wrongLength = RomByteReader.fromBytes(bytes(PACKED.replace("0011", "0012")));
        assertThrows(IOException.class, () -> ChaotixSpriteBank.decode(wrongLength, 0));
    }

    @Test
    void clipsMirroredAndScaledRunsAndReassignsPlayerColours() throws IOException {
        var image = image();
        image.begin(1, 2);
        image.draw(1, 0, 0, 1);
        assertArrayEquals(new byte[] {20, 21, 0}, row(image, 0, 0, 3));
        image.draw(2, 0, 4, 0, 3, 256, 256);
        assertArrayEquals(new byte[] {39, 38, 37}, row(image, 0, 2, 5));
        image.draw(1, 0, 318, 4, 4, 128, 128);
        assertArrayEquals(new byte[] {-109, -109, -108, -108}, row(image, 2, 316, 320));
        assertArrayEquals(row(image, 2, 316, 320), row(image, 3, 316, 320));
        assertEquals(0, image.pixels()[WIDTH * 4], "a clipped span must not wrap into the next line");
        image.begin(2, 3);
        image.draw(1, 0, 1, 1);
        image.draw(2, 0, 4, 1);
        assertArrayEquals(new byte[] {1, 2, 3, 19, 20, 21}, row(image, 0, 0, 6));
        assertThrows(IOException.class, () -> image.draw(1, 0, 1, 1, 0, 0, 256));
    }

    @Test
    void clipsBothEndsOfALineAndFillsThroughTheLastColumnOfAFace() throws IOException {
        var image = image();
        var geometry = new ChaotixGeometry(RomByteReader.fromBytes(new byte[0x80000]), image, 0);
        geometry.line(323, 6, -3, 6, 8);
        for (byte pixel : row(image, 6, 0, WIDTH)) assertEquals(8, pixel);
        geometry.line(4, 9, 0, 7, 3);
        assertArrayEquals(new byte[] {3, 3, 0}, row(image, 8, 1, 4));
        var rectangle = new Actor(0, 0, 0, 0x307, 3, 317, 5, new int[] {317, 2, 322, 2, 322, 5});
        geometry.draw(rectangle);
        assertArrayEquals(new byte[] {0, 7, 7, 7}, row(image, 4, 316, 320));
        assertEquals(0, image.pixels()[5 * WIDTH + 317]);
    }

    @Test
    void movesTheShedSpanIntoParticlesThenClearsItOnStageChange() {
        var image = image();
        var effect = new ChaotixDissolve(RomByteReader.fromBytes(new byte[0x80000]));
        effect.start(List.of(new ChaotixSpriteBank.Span(-1, 0, new byte[] {1, 0, 3})), 3, 2, 1);
        effect.draw(image, 0, 0);
        assertArrayEquals(new byte[] {3, 0, 1}, row(image, 2, 1, 4));
        image.begin(1, 2);
        effect.draw(image, 1, 1);
        assertArrayEquals(new byte[] {3, 0, 1}, row(image, 1, 0, 3));
        effect.resetStage();
        image.begin(1, 2);
        effect.draw(image, 1, 1);
        assertArrayEquals(new byte[3], row(image, 1, 0, 3));
    }

    @Test
    void countsOnlyNewPicturesAndChecksBothPriorityAndOrderWithinALayer() throws IOException {
        // Lower numbered layers win. At equal priority the later sprite wins.
        var pixels = new byte[224 * WIDTH];
        pixels[0] = 19;
        pixels[1] = 37;
        pixels[2] = 38;
        pixels[3] = 39;
        pixels[4] = 21;
        String hash = RomFingerprint.of(pixels).sha1Hex();
        String scene = "0 0 4 8 0 0 0 0 0 3 52 1 1 1 0 256 256 52 2 1 2 0 256 256 56 3 1 1 0 256 256";
        String text = """
                stage 1 2 0 224
                %s 65535 40 50 %s
                held 65535 41 51 %s
                %s 0 42 52 %s
                end 3 2
                """.formatted(hash, scene, scene, hash, scene);
        assertTrue(new ChaotixPictures(spriteCartridge()).compare(new BufferedReader(new StringReader(text)))
                .contains("2 indexed pictures in 1 stage, 1 poll without a new draw"));
        assertThrows(IOException.class, () -> new ChaotixPictures(spriteCartridge()).compare(
                new BufferedReader(new StringReader(text.replace("0 42 52", "1 42 52")))));
    }

    @Test
    void rejectsIncompleteOrOutOfOrderDrawObservations() {
        var rom = spriteCartridge();
        for (String text : List.of("end 0 0", "stage 1 2 0 224\nend 0 0",
                "stage 1 2 0 224\nheld 0 100 1 0 0 0 4 0 0 0 0 0 0",
                "stage 1 2 0 240\nABC 0 100 1 0 0 0 4 0 0 0 0 0 1")) {
            assertThrows(IOException.class, () ->
                    new ChaotixPictures(rom).compare(new BufferedReader(new StringReader(text))));
        }
    }

    private static ChaotixRaster image() {
        return new ChaotixRaster(new ChaotixSpriteBank(spriteCartridge()), new int[128], 224);
    }

    private static RomByteReader spriteCartridge() {
        var rom = ByteBuffer.allocate(0xA1000);
        rom.putInt(0xA0004, 0x02000100).putInt(0xA0008, 0x02000100);
        rom.putInt(0x100, 0x02000200).position(0x200).put(bytes(PLAIN));
        // Empty palettes and a transparent frame for all HUD glyphs.
        rom.put(0xA0200, (byte) 255).putShort(0xA0258, (short) 0x100).put(0xA0310, (byte) 255);
        rom.putInt(0xA0000 + 19 * 4, 0x02000300);
        for (int i = 0; i < 64; i++) rom.putInt(0x300 + 4 * i, 0x02000400);
        return RomByteReader.fromBytes(rom.array());
    }

    private static byte[] row(ChaotixRaster image, int y, int from, int to) {
        return Arrays.copyOfRange(image.pixels(), y * WIDTH + from, y * WIDTH + to);
    }

    private static byte[] bytes(String data) {
        return HexFormat.of().parseHex(data.replace(" ", ""));
    }
}
