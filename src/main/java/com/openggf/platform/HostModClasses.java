package com.openggf.platform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loaders the host made for verified downloads. Android names its stack frames without their classes,
 * so caller checks look mod names up here. A name may therefore belong to one open mod only. While the
 * mods reload, the new copy of a mod is open beside the old one, and its classes are the ones found.
 */
public final class HostModClasses {
    private record Copy(String mod, ClassLoader loader, Set<String> names) { }
    private record Open(List<Copy> copies, Map<String, ClassLoader> owners, Map<String, Class<?>> found) {
        Open(List<Copy> copies) { this(List.copyOf(copies), owners(copies), new ConcurrentHashMap<>()); }

        /** Newest last, so a newer copy replaces the names of an older one. */
        private static Map<String, ClassLoader> owners(List<Copy> copies) {
            var owners = new HashMap<String, ClassLoader>();
            for (Copy copy : copies) copy.names.forEach(name -> owners.put(name, copy.loader));
            return Map.copyOf(owners);
        }
    }

    private static volatile Open open = new Open(List.of());

    private HostModClasses() { }

    /** @throws IllegalArgumentException when another open mod has a class with the same name */
    public static synchronized void open(String mod, ClassLoader loader, Set<String> names) {
        for (Copy copy : open.copies)
            for (String name : copy.mod.equals(mod) ? Set.<String>of() : copy.names)
                if (names.contains(name))
                    throw new IllegalArgumentException(copy.mod + " already has the class " + name);
        var copies = new ArrayList<>(open.copies);
        copies.add(new Copy(mod, loader, Set.copyOf(names)));
        open = new Open(copies);
    }

    /** An older copy of the mod which is still open has its names again. */
    public static synchronized void close(ClassLoader loader) {
        open = new Open(open.copies.stream().filter(copy -> copy.loader != loader).toList());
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
