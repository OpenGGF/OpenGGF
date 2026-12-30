package com.openggf.platform.android;

import com.openggf.platform.EngineThreads;
import com.openggf.platform.HexBytes;

import java.util.Arrays;
import java.util.Objects;

/** JDK calls in the example projects, backed by the same portable operations as the engine. */
public final class AndroidModCompat {
    private AndroidModCompat() { }

    public static final class Hex {
        private final boolean upper;

        private Hex(boolean upper) { this.upper = upper; }
        public static Hex of() { return new Hex(false); }
        public Hex withUpperCase() { return new Hex(true); }
        public String formatHex(byte[] bytes) {
            return upper ? HexBytes.formatUpper(bytes) : HexBytes.format(bytes);
        }
        public String formatHex(byte[] bytes, int from, int to) {
            Objects.checkFromToIndex(from, to, bytes.length);
            return formatHex(Arrays.copyOfRange(bytes, from, to));
        }
        public byte[] parseHex(CharSequence text) { return HexBytes.parse(text); }
    }

    // Preserve the builder's interface call sites. ART uses the engine's daemon workers.
    public interface Worker {
        Worker name(String name);
        Thread unstarted(Runnable task);
        Thread start(Runnable task);
    }

    public static Worker ofVirtual() {
        return new Worker() {
            private String name;
            @Override public Worker name(String name) {
                this.name = Objects.requireNonNull(name);
                return this;
            }
            @Override public Thread unstarted(Runnable task) { return EngineThreads.unstarted(name, task); }
            @Override public Thread start(Runnable task) { return EngineThreads.start(name, task); }
        };
    }
}
