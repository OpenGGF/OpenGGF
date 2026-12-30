package com.openggf.tools;

import org.graalvm.nativeimage.IsolateThread;
import org.graalvm.nativeimage.c.function.CEntryPoint;
import org.graalvm.nativeimage.c.type.CCharPointer;
import org.graalvm.nativeimage.c.type.CTypeConversion;

import java.nio.file.Path;

/** #1333. One fresh process per opening, through the same workload on the JVM and in a native isolate. */
public final class HeadlessBenchmark {
    private HeadlessBenchmark() {}

    public static void main(String[] args) throws Exception {
        run(args[0], args[1], args[2], Boolean.parseBoolean(args[3]), Integer.parseInt(args[4]));
    }

    @CEntryPoint(name = "openggf_headless")
    public static int benchmark(IsolateThread thread, CCharPointer rom, CCharPointer out,
                                CCharPointer game, int rewind, int frames) {
        try {
            run(CTypeConversion.utf8ToJavaString(rom), CTypeConversion.utf8ToJavaString(out),
                    CTypeConversion.utf8ToJavaString(game), rewind != 0, frames);
            return 0;
        } catch (Throwable error) {
            error.printStackTrace();
            return 1;
        }
    }

    private static void run(String rom, String out, String game, boolean rewind, int frames) throws Exception {
        long start = System.nanoTime();
        long[] boot = new long[1];
        String report = ArtFeasibilityProbe.run(Path.of(rom), Path.of(out), game, "off", rewind,
                frames, unused -> null, entering -> {
                    if (entering) boot[0] = System.nanoTime() - start;
                });
        System.out.println("HEADLESS bootNs=" + boot[0] + " " + report);
    }
}
