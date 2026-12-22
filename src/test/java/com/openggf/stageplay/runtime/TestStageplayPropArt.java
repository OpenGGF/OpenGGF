package com.openggf.stageplay.runtime;

import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.stageplay.StageplayDocument.Facing;
import com.openggf.stageplay.StageplayDocument.Interpolation;
import com.openggf.stageplay.StageplayStaging.Prop;
import com.openggf.stageplay.StageplayStaging.PropKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A creator picture becomes native 4-bit tiles on one palette line, or is refused with a reason. */
class TestStageplayPropArt {
    @TempDir Path directory;

    private static Prop prop(int frameWidth, int frameHeight) {
        return new Prop("p", "P", "p.png", frameWidth, frameHeight, 4, 2, 6, 3, true,
                List.of(new PropKey(0, 0, 0, Facing.RIGHT, true, -1, Interpolation.LINEAR)));
    }

    private byte[] png(int width, int height, java.util.function.IntBinaryOperator colour) throws IOException {
        int[] argb = new int[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) argb[y * width + x] = colour.applyAsInt(x, y);
        var file = directory.resolve("p" + System.nanoTime() + ".png");
        PngCodec.write(file, new PixelImage(width, height, argb));
        return Files.readAllBytes(file);
    }

    @Test
    void framesBecomeTilesRelativeToTheOriginWithOnePaletteLine() throws IOException {
        // Two 16x8 frames side by side; the left 8x8 of frame 0 is empty and is skipped.
        byte[] bytes = png(32, 8, (x, y) -> x >= 8 && x < 16 ? 0xFFFF0000 : x >= 16 ? 0xFF00FF00 : 0);
        var picture = StageplayPropArt.decode(prop(16, 8), bytes);
        assertEquals(2, picture.frames().size());
        assertEquals(List.of(0xFFFF0000, 0xFF00FF00), picture.colours());
        var template = StageplayPropArt.template(picture, 2, true);
        var part = template.parts().getFirst();
        assertEquals(2, part.bucket());
        assertEquals(1, part.poses().getFirst().tiles().size(), "empty tiles are not drawn");
        var tile = part.poses().getFirst().tiles().getFirst();
        assertEquals(8 - 4, tile.x(), 0);
        assertEquals(-2, tile.y(), 0);
        assertTrue(tile.priority());
        assertEquals(0, tile.occlusionMask());
        assertEquals(2, part.poses().get(1).tiles().size());
        assertEquals(1, part.animations().size(), "a multi-frame sheet loops");
        assertEquals(5, part.animations().getFirst().delay(), "native delays count frames after the first");
        var palette = template.palettes().getFirst().argb();
        assertEquals(16, palette.size());
        assertEquals(0, palette.getFirst());
        assertEquals(0xFFFF0000, palette.get(1));
        assertFalse(StageplayPropArt.template(picture, 3, false).parts().getFirst().poses().getFirst()
                .tiles().getFirst().priority());
    }

    @Test
    void refusesPicturesNativeArtCannotHold() throws IOException {
        assertThrows(IOException.class, () -> StageplayPropArt.decode(prop(16, 8), png(20, 8, (x, y) -> 0xFF000000)),
                "frames must tile the picture");
        assertThrows(IOException.class, () -> StageplayPropArt.decode(prop(8, 8), png(8, 8, (x, y) -> 0x80FFFFFF)),
                "partial alpha");
        var error = assertThrows(IOException.class, () -> StageplayPropArt.decode(prop(16, 1),
                png(16, 1, (x, y) -> 0xFF000000 | x * 0x101010)));
        assertTrue(error.getMessage().contains("15 colours"), error.getMessage());
        assertDoesNotThrow(() -> StageplayPropArt.decode(prop(16, 1),
                png(16, 1, (x, y) -> x == 0 ? 0 : 0xFF000000 | x * 0x101010)));
    }
}
