package com.openggf.game.internal;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The service types a module's {@code getGameService} never names. Shared code asks every module for
 * every optional rule, many times a frame, so a repeated question skips the module's chain of checks.
 *
 * <p>Only the end of that chain may record a type. A type whose answer can change must return from
 * its own check, even when it currently has no answer.
 */
public final class UnofferedServices {
    private final Set<Class<?>> types = ConcurrentHashMap.newKeySet();

    public boolean contains(Class<?> type) {
        return types.contains(type);
    }

    /** Records {@code type} and answers {@code null}. A mod's own types are never retained. */
    public <T> T record(Class<T> type) {
        if (type.getClassLoader() == UnofferedServices.class.getClassLoader()) {
            types.add(type);
        }
        return null;
    }
}
