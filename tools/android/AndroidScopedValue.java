package com.openggf.platform.android;

import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * ThreadLocal-backed replacement for JDK 25 {@code java.lang.ScopedValue} on Android ART.
 * Bindings are strictly scoped to the dynamic extent of {@link Carrier#run(Runnable)} or
 * {@link Carrier#call(CallableOp)} on the calling thread.
 */
public final class AndroidScopedValue<T> {
    private static final Object UNBOUND = new Object();

    private final ThreadLocal<Object> slot = ThreadLocal.withInitial(() -> UNBOUND);

    private AndroidScopedValue() {
    }

    public static <T> AndroidScopedValue<T> newInstance() {
        return new AndroidScopedValue<>();
    }

    @SuppressWarnings("unchecked")
    public T get() {
        Object value = slot.get();
        if (value == UNBOUND) {
            throw new NoSuchElementException("ScopedValue is not bound");
        }
        return (T) value;
    }

    public boolean isBound() {
        return slot.get() != UNBOUND;
    }

    @SuppressWarnings("unchecked")
    public T orElse(T other) {
        Object value = slot.get();
        return value == UNBOUND ? other : (T) value;
    }

    public static <T> Carrier where(AndroidScopedValue<T> key, T value) {
        return new Carrier(Objects.requireNonNull(key, "key"), value, null);
    }

    @FunctionalInterface
    public interface CallableOp<T, X extends Throwable> {
        T call() throws X;
    }

    public static final class Carrier {
        private final AndroidScopedValue<?> key;
        private final Object value;
        private final Carrier previous;

        private Carrier(AndroidScopedValue<?> key, Object value, Carrier previous) {
            this.key = key;
            this.value = value;
            this.previous = previous;
        }

        public <T> Carrier where(AndroidScopedValue<T> key, T value) {
            return new Carrier(Objects.requireNonNull(key, "key"), value, this);
        }

        public void run(Runnable op) {
            Objects.requireNonNull(op, "op");
            call(() -> {
                op.run();
                return null;
            });
        }

        public <R, X extends Throwable> R call(CallableOp<? extends R, X> op) throws X {
            Objects.requireNonNull(op, "op");
            if (previous != null) {
                return previous.call(() -> bindAndCall(op));
            }
            return bindAndCall(op);
        }

        private <R, X extends Throwable> R bindAndCall(CallableOp<? extends R, X> op) throws X {
            Object old = key.slot.get();
            key.slot.set(value);
            try {
                return op.call();
            } finally {
                if (old == UNBOUND) {
                    key.slot.remove();
                } else {
                    key.slot.set(old);
                }
            }
        }
    }
}
