package com.openggf.android.artprobe;

import java.io.IOException;
import java.util.Properties;

/** Probe-only adapters for APIs absent from the tested ART images. */
public final class ArtCompat {
    private ArtCompat() {}

    private static final class Nests {
        static final Properties HOSTS = read();

        private static Properties read() {
            var hosts = new Properties();
            try (var input = ArtCompat.class.getResourceAsStream("/META-INF/openggf-art-probe-nests.properties")) {
                if (input == null) throw new IOException("Missing packaged nest metadata");
                hosts.load(input);
                return hosts;
            } catch (IOException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
    }

    public static Class<?> getNestHost(Class<?> type) {
        String host = Nests.HOSTS.getProperty(type.getName());
        if (host == null || type.getClassLoader() != ArtCompat.class.getClassLoader()) return type.getNestHost();
        try {
            return Class.forName(host, false, type.getClassLoader());
        } catch (ClassNotFoundException failure) {
            throw new LinkageError("Missing nest host " + host, failure);
        }
    }

    public static int clamp(long value, int min, int max) {
        if (min > max) throw new IllegalArgumentException("inverted clamp bounds");
        return (int) Math.min(Math.max(value, min), max);
    }

    public static long clamp(long value, long min, long max) {
        if (min > max) throw new IllegalArgumentException("inverted clamp bounds");
        return Math.min(Math.max(value, min), max);
    }

    public static double clamp(double value, double min, double max) {
        if (Double.isNaN(min) || Double.isNaN(max) || Double.compare(min, max) > 0)
            throw new IllegalArgumentException("invalid clamp bounds");
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max) {
        return (float) clamp((double) value, min, max);
    }
}
