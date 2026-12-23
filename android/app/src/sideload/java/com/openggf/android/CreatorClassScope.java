package com.openggf.android;

import com.openggf.mods.code.IsolatedModLoader;

import java.net.URL;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Parent of one owner's in-memory DEX loader. The owner's names never resolve here, so its
 * classes are always its own. Its direct dependencies resolve from their own loaders. Other
 * owners' classes and the Android host's classes are hidden. Everything else is the engine.
 */
final class CreatorClassScope extends ClassLoader {
    private static final String HOST_PACKAGE = "com.openggf.android.";
    private final ClassLoader engine;
    private final List<IsolatedModLoader.Linked> dependencies;
    private final Set<String> own;
    private final Predicate<String> otherOwners;

    CreatorClassScope(ClassLoader engine, List<IsolatedModLoader.Linked> dependencies, Set<String> own,
                      Predicate<String> otherOwners) {
        super(null);
        this.engine = engine;
        this.dependencies = List.copyOf(dependencies);
        this.own = Set.copyOf(own);
        this.otherOwners = otherOwners;
    }

    @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (own.contains(name)) throw new ClassNotFoundException(name);
        for (IsolatedModLoader.Linked dependency : dependencies) {
            if (!dependency.classNames().contains(name)) continue;
            Class<?> type = dependency.loader().loadClass(name);
            if (!dependency.owns(type)) throw new ClassNotFoundException(name);
            return type;
        }
        if (name.startsWith(HOST_PACKAGE) || otherOwners.test(name)) throw new ClassNotFoundException(name);
        return engine.loadClass(name);
    }

    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        throw new ClassNotFoundException(name);
    }

    // Packages carry assets through ModAssetRoot, never through class-loader resources.
    @Override public URL getResource(String name) { return null; }
    @Override public Enumeration<URL> getResources(String name) { return java.util.Collections.emptyEnumeration(); }
}
