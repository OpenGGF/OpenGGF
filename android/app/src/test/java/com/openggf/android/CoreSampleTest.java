package com.openggf.android;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CoreSampleTest {
    @Test void reportsOnlyCoreAndFrequencyAndDistinguishesDriverRequests(@TempDir Path root) throws Exception {
        Path stat = root.resolve("stat");
        assertEquals("unavailable", CoreSample.read(stat, root));
        Files.writeString(stat, "123 (private ) name) R 1");
        assertEquals("unavailable", CoreSample.read(stat, root));
        Files.writeString(stat, "123 (private ) name) R " + "0 ".repeat(35) + "6 42");
        assertEquals("6/?", CoreSample.read(stat, root));
        Path policy = Files.createDirectories(root.resolve("cpu6/cpufreq"));
        Files.writeString(policy.resolve("scaling_cur_freq"), "2200000\n");
        assertEquals("6/2200000*", CoreSample.read(stat, root));
        Files.writeString(policy.resolve("cpuinfo_cur_freq"), "1400000\n");
        assertEquals("6/1400000", CoreSample.read(stat, root));
    }
}
