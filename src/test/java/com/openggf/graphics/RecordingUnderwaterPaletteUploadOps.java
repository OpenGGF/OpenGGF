package com.openggf.graphics;

import java.nio.ByteBuffer;

/** Test support for observing the headless underwater palette upload boundary. */
public final class RecordingUnderwaterPaletteUploadOps implements UnderwaterPaletteUploadOps {
    private int uploadCount;
    private byte[] uploaded;

    public byte[] paletteLine(int line) {
        int bytes = 16 * 4;
        return java.util.Arrays.copyOfRange(uploaded, line * bytes, (line + 1) * bytes);
    }

    public static RecordingUnderwaterPaletteUploadOps install(GraphicsManager graphics) {
        RecordingUnderwaterPaletteUploadOps recorder = new RecordingUnderwaterPaletteUploadOps();
        graphics.paletteTextures().setUnderwaterPaletteUploadOps(recorder);
        return recorder;
    }

    public int uploadCount() {
        return uploadCount;
    }

    @Override
    public int createTexture() {
        return 73;
    }

    @Override
    public void configureTexture(int textureId) {
    }

    @Override
    public void uploadTexture(int textureId, int totalLines, ByteBuffer rgbaBytes) {
        uploadCount++;
        uploaded = new byte[rgbaBytes.remaining()];
        rgbaBytes.duplicate().get(uploaded);
    }
}
