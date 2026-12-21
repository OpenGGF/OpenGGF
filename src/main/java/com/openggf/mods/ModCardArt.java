package com.openggf.mods;

import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.io.PngCodec;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.level.resources.LoadOp;
import com.openggf.level.resources.ResourceLoader;

import java.io.IOException;

/** ROM-free card image loaded through the owner package's bounded asset source. */
public final class ModCardArt {
    private static final int MAX_BYTES = 128 * 1024;
    private static final int MAX_WIDTH = 256;
    private static final int MAX_HEIGHT = 160;

    private ModCardArt() { }

    public static Image read(ModAssetRoot assets, String path) throws IOException {
        byte[] bytes = ResourceLoader.forModAssetsOnly().loadSingle(LoadOp.modAssetBase(assets, path), MAX_BYTES);
        var info = PngCodec.info(bytes);
        if (info.width() > MAX_WIDTH || info.height() > MAX_HEIGHT)
            throw new IOException("Card art exceeds 256 × 160 pixels");
        if (info.width() * 19 != info.height() * 31)
            throw new IOException("Card art must use the 124 × 76 aspect ratio");
        var pixels = PngCodec.decode(bytes);
        byte[] rgba = new byte[info.width() * info.height() * 4];
        int i = 0;
        for (int argb : pixels.pixels()) {
            rgba[i++] = (byte) (argb >>> 16);
            rgba[i++] = (byte) (argb >>> 8);
            rgba[i++] = (byte) argb;
            rgba[i++] = (byte) (argb >>> 24);
        }
        return new Image(info.width(), info.height(), rgba);
    }

    public static Image read(ModDescriptor descriptor, String path) throws IOException {
        if (descriptor.retainedSource() != null) return readSnapshot(descriptor, descriptor.retainedSource(), path);
        var jar = descriptor.jarPath().toAbsolutePath().normalize();
        try (var assets = ModAssetRoot.jar(jar.getParent(), jar, ModInputLimits.production())) {
            return readSnapshot(descriptor, assets, path);
        }
    }

    private static Image readSnapshot(ModDescriptor descriptor, SnapshotModAssetRoot assets, String path) throws IOException {
        if (!descriptor.sha256().equals(assets.immutableSha256()))
            throw new IOException("Mod package changed since discovery");
        return read(assets, path);
    }
}
