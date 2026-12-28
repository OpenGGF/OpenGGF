package com.openggf.audio;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Assumptions;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs only the strict zero-byte check in a separate JVM, leaving the suite's JIT enabled. */
public final class InterpretedAllocationProbe {
    private InterpretedAllocationProbe() { }

    public static void run(Class<?> entryPoint, Path tempDir) throws Exception {
        allocationCounter(); // Keep the capability assumptions in the JUnit process.
        // HotSpot 25 can charge 896 bytes between consecutive reads even with no
        // workload. See tools/testing/ThreadAllocationCounterProbe.java. Run the
        // same workload interpreted so the zero-byte assertion needs no allowance.
        Path output = tempDir.resolve(entryPoint.getSimpleName() + ".log");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Process probe = new ProcessBuilder(java, "-Xint", "--enable-native-access=ALL-UNNAMED",
                "-Djava.io.tmpdir=" + tempDir, "-cp", classPath, entryPoint.getName())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
        try {
            assertTrue(probe.waitFor(30, TimeUnit.SECONDS), entryPoint.getSimpleName() + " allocation probe timed out");
            assertEquals(0, probe.exitValue(), Files.readString(output));
        } finally {
            if (probe.isAlive()) probe.destroyForcibly();
        }
    }

    public static ThreadMXBean allocationCounter() {
        var rawBean = ManagementFactory.getThreadMXBean();
        Assumptions.assumeTrue(rawBean instanceof ThreadMXBean, "JVM cannot report per-thread allocation");
        ThreadMXBean bean = (ThreadMXBean) rawBean;
        Assumptions.assumeTrue(bean.isThreadAllocatedMemorySupported(), "JVM cannot report per-thread allocation");
        if (!bean.isThreadAllocatedMemoryEnabled()) {
            try {
                bean.setThreadAllocatedMemoryEnabled(true);
            } catch (SecurityException | UnsupportedOperationException ignored) {
                // Skip only the metric when the JVM disallows enabling it.
            }
        }
        Assumptions.assumeTrue(bean.isThreadAllocatedMemoryEnabled(), "JVM cannot enable thread allocation");
        Assumptions.assumeTrue(bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) >= 0,
                "JVM cannot read thread allocation");
        return bean;
    }
}
