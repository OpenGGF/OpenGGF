package com.openggf.android;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** One observation on the engine thread. Never export the stat line (it includes process data). */
final class CoreSample {
    private CoreSample() { }

    static String read(Path stat, Path cpus) {
        try {
            String line = new String(Files.readAllBytes(stat), StandardCharsets.US_ASCII);
            // Linux proc_pid_stat field 39. Field 2 can contain spaces and closing parentheses.
            int end = line.lastIndexOf(')');
            if (end < 0) return "unavailable";
            int core = Integer.parseInt(line.substring(end + 1).trim().split("\\s+")[39 - 3]);
            if (core < 0) return "unavailable";
            Path policy = cpus.resolve("cpu" + core).resolve("cpufreq");
            long khz = frequency(policy.resolve("cpuinfo_cur_freq"));
            if (khz > 0) return core + "/" + khz;
            // scaling_cur_freq can be the requested P-state, even when hardware runs slower.
            khz = frequency(policy.resolve("scaling_cur_freq"));
            return core + "/" + (khz > 0 ? khz + "*" : "?");
        } catch (IOException | RuntimeException unavailable) {
            return "unavailable";
        }
    }

    private static long frequency(Path path) {
        try {
            return Long.parseLong(new String(Files.readAllBytes(path), StandardCharsets.US_ASCII).trim());
        } catch (IOException | RuntimeException unavailable) {
            return -1;
        }
    }
}
