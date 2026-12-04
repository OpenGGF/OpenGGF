package com.openggf.graphics;

import com.openggf.io.PixelImage;

import java.nio.ByteBuffer;

public final class PngPixels {
    private PngPixels() { }

    public static ByteBuffer rgba(PixelImage image, boolean flipVertically) {
        ByteBuffer pixels = ByteBuffer.allocateDirect(Math.multiplyExact(image.pixels().length, 4));
        for (int row = 0; row < image.getHeight(); row++) {
            int y = flipVertically ? image.getHeight() - 1 - row : row;
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                pixels.put((byte) (argb >>> 16));
                pixels.put((byte) (argb >>> 8));
                pixels.put((byte) argb);
                pixels.put((byte) (argb >>> 24));
            }
        }
        return pixels.flip();
    }
}
