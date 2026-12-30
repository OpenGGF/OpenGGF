package com.openggf.tools;

import com.openggf.data.RetailRomRevision;
import com.openggf.data.RomByteReader;
import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.PlatformRuntime;
import com.openggf.platform.StorageLocations;
import org.graalvm.nativeimage.IsolateThread;
import org.graalvm.nativeimage.c.function.CEntryPoint;
import org.graalvm.nativeimage.c.type.CCharPointer;
import org.graalvm.nativeimage.c.type.CTypeConversion;

import java.nio.file.Files;
import java.nio.file.Path;

/** #1333. One fresh process per opening, through the same workload on the JVM and in a native isolate. */
public final class HeadlessBenchmark {
    private HeadlessBenchmark() {}

    public static void main(String[] args) throws Exception {
        if (!run(args[0], args[1], args[2], Boolean.parseBoolean(args[3]), Integer.parseInt(args[4]))) {
            throw new IllegalArgumentException("Expected Sonic 2 World REV01");
        }
    }

    @CEntryPoint(name = "openggf_headless")
    public static int benchmark(IsolateThread thread, CCharPointer rom, CCharPointer out,
                                CCharPointer game, int rewind, int frames) {
        try {
            return run(CTypeConversion.utf8ToJavaString(rom), CTypeConversion.utf8ToJavaString(out),
                    CTypeConversion.utf8ToJavaString(game), rewind != 0, frames) ? 0 : 2;
        } catch (Throwable error) {
            error.printStackTrace();
            return 1;
        }
    }

    static void installHost(Path root) {
        PlatformRuntime.install(new ProbeHost(StorageLocations.rootedAt(root)));
    }

    private record ProbeHost(StorageLocations storage) implements PlatformHost {
        @Override public HostCapabilities capabilities() { return HostCapabilities.BASIC; }

        @Override public HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
            throw new IllegalStateException("Unexpected window");
        }

        @Override public PcmDevice openPcmDevice(boolean isolated) {
            throw new IllegalStateException("Unexpected audio device");
        }
    }

    private static boolean run(String rom, String out, String game, boolean rewind, int frames) throws Exception {
        Path image = Path.of(rom).toAbsolutePath();
        // A readable wrong revision must be distinguishable from an inaccessible Mac path.
        if (game.equals("s2") && (Files.size(image) != RetailRomRevision.S2_REV01.knownImage().size()
                || RetailRomRevision.detect(new RomByteReader(Files.readAllBytes(image))) != RetailRomRevision.S2_REV01)) {
            return false;
        }
        Path output = Files.createDirectories(Path.of(out));
        installHost(output);
        try {
            measure(image, output, game, rewind, frames);
            return true;
        } finally {
            PlatformRuntime.clear();
        }
    }

    private static void measure(Path rom, Path out, String game, boolean rewind, int frames) throws Exception {
        long start = System.nanoTime();
        long[] boot = new long[1];
        String report = ArtFeasibilityProbe.run(rom, out, game, "off", rewind,
                frames, unused -> null, entering -> {
                    if (entering) boot[0] = System.nanoTime() - start;
                });
        String result = "HEADLESS bootNs=" + boot[0] + " " + report;
        Files.writeString(out.resolve("headless.txt"), result + "\n");
        System.out.println(result);
    }
}
