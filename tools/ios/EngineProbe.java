import com.openggf.game.GameRng;
import com.openggf.game.rewind.snapshot.GameRngSnapshot;
import com.openggf.platform.Records;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.platform.image.PngPixels;

import java.util.Arrays;
import java.util.zip.CRC32;

import org.graalvm.nativeimage.IsolateThread;
import org.graalvm.nativeimage.c.function.CEntryPoint;

/**
 * iOS feasibility (#1333). Exercise real rewind reflection, zlib and direct
 * memory with synthetic pixels. The host JVM supplies the reference values.
 */
public final class EngineProbe {
    private static long checksum(int seed) throws Exception {
        var rng = new GameRng(GameRng.Flavour.S3K, seed);
        var snapshot = rng.capture();
        var shape = Records.shape(snapshot.getClass());
        var values = new Object[shape.components().size()];
        for (int i = 0; i < values.length; i++) {
            values[i] = shape.components().get(i).accessor().invoke(snapshot);
        }
        var copy = (GameRngSnapshot) shape.canonicalConstructor().newInstance(values);
        if (!snapshot.equals(copy)) {
            throw new IllegalStateException("Reconstructed snapshot differs");
        }

        var image = PixelImage.blank(8, 8);
        Arrays.setAll(image.pixels(), i -> rng.nextRaw());
        var decoded = PngCodec.decode(PngCodec.encode(image));
        rng.restore(copy);
        for (int pixel : decoded.pixels()) {
            if (pixel != rng.nextRaw()) {
                throw new IllegalStateException("PNG or rewind mismatch");
            }
        }

        // Compare pixels across zlib versions, never compressed bytes.
        var pixels = PngPixels.rgba(decoded, true);
        if (!pixels.isDirect() || pixels.remaining() != 8 * 8 * 4) {
            throw new IllegalStateException("Invalid RGBA buffer");
        }
        var crc = new CRC32();
        crc.update(pixels);
        return crc.getValue();
    }

    @CEntryPoint(name = "openggf_probe")
    public static long run(IsolateThread thread, int seed) {
        try {
            return checksum(seed);
        } catch (Throwable failure) {
            failure.printStackTrace();
            return -1; // Java exceptions cannot cross the C boundary.
        }
    }

    public static void main(String[] args) throws Exception {
        for (String seed : args) {
            System.out.println(checksum(Integer.decode(seed)));
        }
    }
}
