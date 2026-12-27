package com.openggf.editor.share;

import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class TestSpritePictures {
    @TempDir Path tempDir;

    @Test
    void quantiserReducesRichSyntheticArtTo15GenesisColorsWithLowPerceptualErrorAndStableOutput() throws Exception {
        // Synthetic 32x32 sprite with 80+ distinct colours across warm/cool gradients + dark outline.
        int w = 32, h = 32;
        int[] argb = new int[w * h];
        for (int y = 2; y < h - 2; y++) {
            for (int x = 2; x < w - 2; x++) {
                boolean border = x == 2 || x == w - 3 || y == 2 || y == h - 3;
                if (border) {
                    argb[y * w + x] = 0xFF181828;
                } else if (y < 16) {
                    int r = 180 + (x * 75) / w;
                    int g = 40 + (y * 140) / 16;
                    int b = 20 + ((x + y) * 30) / 48;
                    argb[y * w + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                } else {
                    int r = 20 + ((x * 50) / w);
                    int g = 90 + ((y - 16) * 120) / 16;
                    int b = 170 + ((x * 80) / w);
                    argb[y * w + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
        }
        byte[] png = PngCodec.encode(new PixelImage(w, h, argb));

        var opts = SpritePictures.ImportOptions.defaults()
                .withSheetMode(new SpritePictures.SheetMode.Single())
                .withPaletteName("Hero");
        var first = SpritePictures.importPng(png, opts);
        var second = SpritePictures.importPng(png, opts);

        // Deterministic / stable output.
        assertEquals(first.palette(), second.palette());
        assertEquals(first.frames(), second.frames());
        assertEquals(32, first.frameWidth());
        assertEquals(32, first.frameHeight());
        assertEquals(1, first.frames().size());
        assertTrue(first.distinctSourceColors() > 50, "Expected rich synthetic source colours");
        assertTrue(first.paletteColorsUsed() >= 10 && first.paletteColorsUsed() <= 15);
        assertEquals(0, first.palette().color(0), "Slot 0 must stay transparent");

        // Measure mean perceptual Oklab error across all opaque pixels.
        var rendered = first.renderFrame(0);
        double totalLabErr = 0;
        int opaqueCount = 0;
        for (int i = 0; i < argb.length; i++) {
            boolean srcOpaque = (argb[i] >>> 24) >= 128;
            boolean dstOpaque = (rendered.pixels()[i] >>> 24) >= 128;
            assertEquals(srcOpaque, dstOpaque, "Transparency mask must match exactly");
            if (srcOpaque) {
                var srcLab = SpritePictures.srgbToOklab(argb[i] & 0xFFFFFF);
                var dstLab = SpritePictures.srgbToOklab(rendered.pixels()[i] & 0xFFFFFF);
                totalLabErr += Math.sqrt(srcLab.distSq(dstLab));
                opaqueCount++;
            }
        }
        double meanErr = totalLabErr / opaqueCount;
        assertTrue(meanErr < 0.065, "Mean Oklab error should stay low on 15-colour Genesis quantisation, got " + meanErr);

        // Ordered dither option produces a valid deterministic frame that differs in gradient areas.
        var dithered = SpritePictures.importPng(png, opts.withOrderedDither(true));
        var ditheredAgain = SpritePictures.importPng(png, opts.withOrderedDither(true));
        assertEquals(dithered.frames(), ditheredAgain.frames());
        assertNotEquals(first.frames().getFirst(), dithered.frames().getFirst());
    }

    @Test
    void exactGenesisPaletteAndExistingPaletteMatchingAndCornerTransparency() throws Exception {
        // 4 exact Genesis colours on a magenta corner-keyed opaque background.
        int magenta = 0xFFFF00FF;
        int c1 = CreationPalette.rgb(0x000E); // red
        int c2 = CreationPalette.rgb(0x00E0); // green
        int c3 = CreationPalette.rgb(0x0E00); // blue
        int c4 = CreationPalette.rgb(0x0EEE); // white
        int[] argb = new int[16 * 16];
        Arrays.fill(argb, magenta);
        for (int y = 4; y < 12; y++) {
            for (int x = 4; x < 12; x++) {
                int color = switch (((x - 4) / 4) + ((y - 4) / 4) * 2) {
                    case 0 -> c1;
                    case 1 -> c2;
                    case 2 -> c3;
                    default -> c4;
                };
                argb[y * 16 + x] = 0xFF000000 | color;
            }
        }
        byte[] png = PngCodec.encode(new PixelImage(16, 16, argb));
        var preview = SpritePictures.importPng(png, SpritePictures.ImportOptions.defaults()
                .withSheetMode(new SpritePictures.SheetMode.Single())
                .withTransparency(new SpritePictures.Transparency.Corner(SpritePictures.CornerPosition.TOP_LEFT)));

        assertEquals(4, preview.paletteColorsUsed());
        PixelImage rendered = preview.renderFrame(0);
        assertEquals(0, rendered.getRGB(0, 0), "Corner colour must become transparent");
        assertEquals(0xFF000000 | c1, rendered.getRGB(4, 4));
        assertEquals(0xFF000000 | c2, rendered.getRGB(8, 4));
        assertEquals(0xFF000000 | c3, rendered.getRGB(4, 8));
        assertEquals(0xFF000000 | c4, rendered.getRGB(8, 8));

        // Match to a user-provided existing palette (only red + blue).
        int[] userColors = new int[16];
        userColors[1] = 0x000E;
        userColors[2] = 0x0E00;
        CreationPalette existing = new CreationPalette("User", userColors);
        var matched = SpritePictures.importPng(png, SpritePictures.ImportOptions.defaults()
                .withSheetMode(new SpritePictures.SheetMode.Single())
                .withTransparency(new SpritePictures.Transparency.Corner(SpritePictures.CornerPosition.TOP_LEFT))
                .withExistingPalette(existing));
        assertEquals(existing, matched.palette());
        assertEquals(1, matched.frames().getFirst().pixel(4 * 16 + 4));
        assertEquals(2, matched.frames().getFirst().pixel(8 * 16 + 4));
    }

    @Test
    void detectsGappedHorizontalSheetRegularGridAndDownscales2x3x4xArt() throws Exception {
        // 1. Horizontal strip: 4 sprites of 16x16 separated by 3px transparent gutters -> 4*16 + 3*3 = 73x16.
        int stripW = 73, stripH = 16;
        int[] strip = new int[stripW * stripH];
        int[] frameColors = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00};
        for (int f = 0; f < 4; f++) {
            int startX = f * 19;
            for (int y = 2; y < 14; y++) {
                for (int x = 2; x < 14; x++) {
                    strip[y * stripW + (startX + x)] = frameColors[f];
                }
            }
        }
        var stripPreview = SpritePictures.importPng(PngCodec.encode(new PixelImage(stripW, stripH, strip)),
                SpritePictures.ImportOptions.defaults());
        assertEquals(4, stripPreview.frames().size());
        assertEquals(16, stripPreview.frameWidth());
        assertEquals(16, stripPreview.frameHeight());

        // 2. Regular 2x2 padded 32x32 cell sheet (64x64) with 3 occupied cells.
        int[] grid = new int[64 * 64];
        for (int idx = 0; idx < 3; idx++) {
            int gx = (idx % 2) * 32;
            int gy = (idx / 2) * 32;
            for (int y = 8; y < 24; y++) {
                for (int x = 8; x < 24; x++) {
                    grid[(gy + y) * 64 + (gx + x)] = frameColors[idx];
                }
            }
        }
        var gridPreview = SpritePictures.importPng(PngCodec.encode(new PixelImage(64, 64, grid)),
                SpritePictures.ImportOptions.defaults());
        assertEquals(3, gridPreview.frames().size());
        assertEquals(32, gridPreview.frameWidth());
        assertEquals(32, gridPreview.frameHeight());

        // 3. Explicit adjustable grid overrides detection.
        var explicitGrid = SpritePictures.importPng(PngCodec.encode(new PixelImage(64, 64, grid)),
                SpritePictures.ImportOptions.defaults().withSheetMode(new SpritePictures.SheetMode.Grid(32, 32)));
        assertEquals(3, explicitGrid.frames().size());

        // 4. Nearest-pixel downscale for 2x, 3x, 4x art.
        for (int scale : new int[]{2, 3, 4}) {
            int base = 16;
            int scaledW = base * scale;
            int[] big = new int[scaledW * scaledW];
            for (int y = 0; y < base; y++) {
                for (int x = 0; x < base; x++) {
                    int color = ((x + y) & 1) == 0 ? 0xFFFF0000 : 0xFF0000FF;
                    for (int sy = 0; sy < scale; sy++) {
                        for (int sx = 0; sx < scale; sx++) {
                            big[(y * scale + sy) * scaledW + (x * scale + sx)] = color;
                        }
                    }
                }
            }
            var down = SpritePictures.importPng(PngCodec.encode(new PixelImage(scaledW, scaledW, big)),
                    SpritePictures.ImportOptions.defaults()
                            .withSheetMode(new SpritePictures.SheetMode.Single())
                            .withScale(scale));
            assertEquals(16, down.frameWidth(), "scale " + scale);
            assertEquals(16, down.frameHeight(), "scale " + scale);
            // Checkerboard pattern preserved cleanly.
            var frame = down.frames().getFirst();
            assertNotEquals(frame.pixel(0), frame.pixel(1));
            assertEquals(frame.pixel(0), frame.pixel(2));
        }
    }

    @Test
    void exportsFrameSheetAndSpecCompliantApngWithExact60HzTiming() throws Exception {
        int[] colors = new int[16];
        colors[1] = 0x000E;
        colors[2] = 0x00E0;
        colors[3] = 0x0E00;
        CreationPalette palette = new CreationPalette("RGB", colors);
        List<CreationDefinition.Frame> frames = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            byte[] pixels = new byte[16 * 16];
            for (int y = 2; y < 14; y++) {
                for (int x = 2; x < 14; x++) {
                    pixels[y * 16 + x] = (byte) (i + 1);
                }
            }
            frames.add(new CreationDefinition.Frame(pixels));
        }
        var creation = new CreationDefinition("walker", "Walker", 16, 16, CreationDefinition.CUSTOM_PALETTE,
                frames, List.of(new CreationDefinition.Animation(CreationDefinition.Role.IDLE,
                        CreationDefinition.Loop.PING_PONG, List.of(
                                new CreationDefinition.Step(0, 6),
                                new CreationDefinition.Step(1, 10),
                                new CreationDefinition.Step(2, 12)))),
                new CreationDefinition.Hitbox(2, 2, 12, 12), new CreationBehaviour.Scenery(false));

        // Frame PNG export & atomic file write.
        Path frameFile = tempDir.resolve("frame.png");
        SpritePictures.exportFramePng(frameFile, frames.getFirst(), 16, 16, palette);
        PixelImage decodedFrame = PngCodec.decode(frameFile);
        assertEquals(16, decodedFrame.getWidth());
        assertEquals(0, decodedFrame.getRGB(0, 0));
        assertEquals(0xFF000000 | CreationPalette.rgb(0x000E), decodedFrame.getRGB(4, 4));

        // Sheet PNG export & re-import via AutoSheet.
        Path sheetFile = tempDir.resolve("sheet.png");
        SpritePictures.exportSheetPng(sheetFile, frames, 16, 16, palette, 3, 2);
        var reimported = SpritePictures.importPng(sheetFile, SpritePictures.ImportOptions.defaults());
        assertEquals(3, reimported.frames().size());
        assertEquals(16, reimported.frameWidth());

        // Animated APNG export: PING_PONG of [0,1,2] expands to 4 frames [0,1,2,1].
        Path apngFile = tempDir.resolve("preview.apng");
        SpritePictures.exportAnimatedPng(apngFile, creation, palette, CreationDefinition.Role.IDLE);
        byte[] apng = Files.readAllBytes(apngFile);

        // First frame must be readable by standard PNG decoder.
        PixelImage firstFrame = PngCodec.decode(apng);
        assertEquals(16, firstFrame.getWidth());
        assertEquals(0xFF000000 | CreationPalette.rgb(0x000E), firstFrame.getRGB(4, 4));

        // Verify APNG chunks, CRCs, acTL frame count, fcTL 60Hz timing, and fdAT count.
        List<String> chunkTypes = new ArrayList<>();
        int fctlCount = 0;
        int fdatCount = 0;
        int actlFrames = -1;
        int cursor = 8;
        while (cursor < apng.length) {
            int len = ByteBuffer.wrap(apng, cursor, 4).getInt();
            String type = new String(apng, cursor + 4, 4, StandardCharsets.US_ASCII);
            CRC32 crc = new CRC32();
            crc.update(apng, cursor + 4, 4 + len);
            int actualCrc = ByteBuffer.wrap(apng, cursor + 8 + len, 4).getInt();
            assertEquals((int) crc.getValue(), actualCrc, "CRC mismatch for chunk " + type);
            chunkTypes.add(type);
            if ("acTL".equals(type)) {
                actlFrames = ByteBuffer.wrap(apng, cursor + 8, 4).getInt();
            } else if ("fcTL".equals(type)) {
                fctlCount++;
                short den = ByteBuffer.wrap(apng, cursor + 8 + 22, 2).getShort();
                assertEquals(60, den, "APNG delay denominator must be 60 Hz");
            } else if ("fdAT".equals(type)) {
                fdatCount++;
            }
            cursor += 12 + len;
        }
        assertEquals(4, actlFrames);
        assertEquals(4, fctlCount);
        assertEquals(3, fdatCount);
        assertTrue(chunkTypes.containsAll(List.of("IHDR", "PLTE", "tRNS", "acTL", "fcTL", "IDAT", "fdAT", "IEND")));
    }

    @Test
    void rejectsHostileOversizedTruncatedAndCorruptedPngBeforeAllocation() throws Exception {
        // 1. Huge IHDR bomb (65536 x 65536 = 4 billion pixels) in a tiny byte array.
        byte[] hugeHeader = craftedPng(65536, 65536, true, true);
        IOException hugeError = assertThrows(IOException.class,
                () -> SpritePictures.importPng(hugeHeader, SpritePictures.ImportOptions.defaults()));
        assertTrue(hugeError.getMessage().contains("exceeds"), hugeError.getMessage());

        // 2. Pixel-count bomb (4096 x 4096 = 16M > 4M pixels).
        byte[] pixelBomb = craftedPng(4096, 4096, true, true);
        IOException bombError = assertThrows(IOException.class,
                () -> SpritePictures.inspectHeader(pixelBomb));
        assertTrue(bombError.getMessage().contains("pixels"), bombError.getMessage());

        // 3. Truncated PNG missing IEND.
        byte[] truncated = craftedPng(16, 16, true, false);
        assertThrows(IOException.class, () -> SpritePictures.inspectHeader(truncated));

        // 4. Corrupted IHDR CRC.
        byte[] badCrc = craftedPng(16, 16, true, true);
        badCrc[30] ^= 0x55;
        assertThrows(IOException.class, () -> SpritePictures.inspectHeader(badCrc));

        // 5. Non-PNG bytes.
        assertThrows(IOException.class, () -> SpritePictures.inspectHeader("not a png at all".getBytes(StandardCharsets.UTF_8)));

        // 6. Valid 200x200 single sprite exceeds 128x128 sprite limit at 1x, succeeds at 2x.
        int[] bigSprite = new int[200 * 200];
        Arrays.fill(bigSprite, 0xFFFF0000);
        byte[] bigPng = PngCodec.encode(new PixelImage(200, 200, bigSprite));
        IOException sizeErr = assertThrows(IOException.class, () -> SpritePictures.importPng(
                bigPng, SpritePictures.ImportOptions.defaults().withSheetMode(new SpritePictures.SheetMode.Single())));
        assertTrue(sizeErr.getMessage().contains("128x128"), sizeErr.getMessage());
        var scaledOk = SpritePictures.importPng(bigPng, SpritePictures.ImportOptions.defaults()
                .withSheetMode(new SpritePictures.SheetMode.Single()).withScale(2));
        assertEquals(104, scaledOk.frameWidth()); // 200/2 = 100 rounded up to multiple of 8 -> 104
    }

    private static byte[] craftedPng(int width, int height, boolean includeIdat, boolean includeIend) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}, 0, 8);
        ByteBuffer ihdr = ByteBuffer.allocate(13);
        ihdr.putInt(width).putInt(height).put((byte) 8).put((byte) 6).put((byte) 0).put((byte) 0).put((byte) 0);
        writeChunk(out, "IHDR", ihdr.array());
        if (includeIdat) writeChunk(out, "IDAT", new byte[]{0x78, (byte) 0x9C, 0x03, 0x00, 0x00, 0x00, 0x00, 0x01});
        if (includeIend) writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] body) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.write(ByteBuffer.allocate(4).putInt(body.length).array(), 0, 4);
        out.write(typeBytes, 0, 4);
        out.write(body, 0, body.length);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(body);
        out.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array(), 0, 4);
    }
}
