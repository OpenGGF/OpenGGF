package com.openggf.platform;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loaders the host made for verified downloads. Android names its stack frames without their classes,
 * so caller checks look mod names up here. A name may therefore belong to one loaded mod only.
 */
public final class HostModClasses {
    private record Open(Map<String, ClassLoader> owners, Map<String, Class<?>> found) { }

    private static volatile Open open = new Open(Map.of(), new ConcurrentHashMap<>());

    private HostModClasses() { }

    /** @throws IllegalArgumentException when another open mod has a class with the same name */
    public static synchronized void open(ClassLoader loader, Set<String> names) {
        var owners = new HashMap<>(open.owners);
        for (String name : names)
            if (owners.putIfAbsent(name, loader) != null)
                throw new IllegalArgumentException("Another mod already has the class " + name);
        open = new Open(Map.copyOf(owners), new ConcurrentHashMap<>());
    }

    public static synchronized void close(ClassLoader loader) {
        var owners = new HashMap<>(open.owners);
        owners.values().removeIf(owner -> owner == loader);
        open = new Open(Map.copyOf(owners), new ConcurrentHashMap<>());
    }

    /** The open mod's class, or null when the name belongs to none of them. */
    public static Class<?> find(String name) {
        Open now = open;
        if (now.owners.isEmpty()) return null;
        Class<?> known = now.found.get(name);
        if (known != null) return known;
        ClassLoader owner = owner(now.owners, name);
        if (owner == null) return null;
        try {
            Class<?> type = Class.forName(name, false, owner);
            now.found.put(name, type);
            return type;
        } catch (ClassNotFoundException missing) {
            return null;
        }
    }

    /** The Android compiler names its helper classes after the mod class which needs them. */
    private static ClassLoader owner(Map<String, ClassLoader> owners, String name) {
        ClassLoader owner = owners.get(name);
        for (int end = name.length() - 1; owner == null && end > 0; end--)
            if (name.charAt(end) == '$' || name.charAt(end) == '-') owner = owners.get(name.substring(0, end));
        return owner;
    }
}
