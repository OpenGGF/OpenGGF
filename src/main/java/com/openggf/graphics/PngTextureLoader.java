package com.openggf.graphics;

import com.openggf.platform.image.PngPixels;

import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * Utility for loading PNG images from the classpath into OpenGL textures.
 * Uses the engine PNG codec, with RGBA format and GL_NEAREST filtering.
 */
public class PngTextureLoader {

    private static int lastWidth;
    private static int lastHeight;

    /**
     * Loads a PNG from the classpath and creates an OpenGL texture.
     *
     * @param resourcePath classpath path (e.g. "titlescreen/background.png")
     * @return OpenGL texture ID
     * @throws IOException if the resource cannot be found or read
     */
    public static int loadTexture(String resourcePath) throws IOException {
        return loadTexture(resourcePath, false);
    }

    /**
     * Loads a high-resolution PNG drawn smaller than its pixel size (a vector-style logo), with
     * mipmapped linear filtering so it stays smooth at every window scale. Its texels should carry
     * edge colour into transparent pixels so filtering leaves no dark fringe.
     */
    public static int loadSmoothTexture(String resourcePath) throws IOException {
        return loadTexture(resourcePath, true);
    }

    private static int loadTexture(String resourcePath, boolean smooth) throws IOException {
        PixelImage image;
        try (InputStream is = PngTextureLoader.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IOException("PNG resource not found: " + resourcePath);
            }
            image = PngCodec.decode(is.readAllBytes());
        }

        int width = image.getWidth();
        int height = image.getHeight();
        lastWidth = width;
        lastHeight = height;
        ByteBuffer pixels = PngPixels.rgba(image, true);

        int textureId = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, textureId);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        if (smooth) {
            glGenerateMipmap(GL_TEXTURE_2D);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        } else {
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        }
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D, 0);

        return textureId;
    }

    public static int getLastWidth() {
        return lastWidth;
    }

    public static int getLastHeight() {
        return lastHeight;
    }

    public static void deleteTexture(int textureId) {
        if (textureId != 0) {
            glDeleteTextures(textureId);
        }
    }
}
