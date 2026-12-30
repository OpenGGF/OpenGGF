package com.openggf.mods.code;

import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.platform.HostModClasses;

import java.io.Closeable;
import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

/** Class lookup and rewind ownership for one enabled mod. */
interface ModClasses extends Closeable {
    Class<?> loadClass(String binaryName) throws ClassNotFoundException;
    boolean owns(Class<?> type);

    /**
     * The APK loader is shared by the engine and all examples. Only names from this
     * owner's verified archive belong to it. No bytecode is loaded from the archive.
     */
    static ModClasses prelinked(ClassLoader app, SnapshotModAssetRoot archive) throws IOException {
        Set<String> names = classNames(archive);
        return new ModClasses() {
            @Override public Class<?> loadClass(String binaryName) throws ClassNotFoundException {
                if (!names.contains(binaryName)) throw new ClassNotFoundException(binaryName);
                Class<?> type = Class.forName(binaryName, false, app);
                if (!owns(type)) throw new ClassNotFoundException(binaryName);
                return type;
            }

            @Override public boolean owns(Class<?> type) {
                return type.getClassLoader() == app && names.contains(type.getName());
            }

            @Override public void close() { /* The application owns its loader. */ }
        };
    }

    /**
     * Classes linked by an isolated worker. Only names from this owner's linked set belong to
     * it, and only when its defining loader produced them.
     */
    static Isolated isolated(IsolatedModLoader.Linked linked) {
        return new Isolated(java.util.Objects.requireNonNull(linked, "linked"));
    }

    record Isolated(IsolatedModLoader.Linked linked) implements ModClasses {
        @Override public Class<?> loadClass(String binaryName) throws ClassNotFoundException {
            if (!linked.classNames().contains(binaryName)) throw new ClassNotFoundException(binaryName);
            Class<?> type = Class.forName(binaryName, false, linked.loader());
            if (!owns(type)) throw new ClassNotFoundException(binaryName);
            return type;
        }

        @Override public boolean owns(Class<?> type) {
            return linked.owns(type);
        }

        @Override public void close() { /* The worker process owns its loaders until exit. */ }
    }

    /** A verified download in a loader of its own, which the host made from the archive's Android bytecode. */
    static ModClasses downloaded(String mod, ClassLoader loader, SnapshotModAssetRoot archive) throws IOException {
        Set<String> names = classNames(archive);
        HostModClasses.open(mod, loader, names);
        return new ModClasses() {
            @Override public Class<?> loadClass(String binaryName) throws ClassNotFoundException {
                if (!names.contains(binaryName)) throw new ClassNotFoundException(binaryName);
                Class<?> type = Class.forName(binaryName, false, loader);
                // The engine's loader is asked first, so a mod can never replace one of its classes.
                if (!owns(type)) throw new ClassNotFoundException(binaryName);
                return type;
            }

            @Override public boolean owns(Class<?> type) { return type.getClassLoader() == loader; }

            @Override public void close() { HostModClasses.close(loader); }
        };
    }

    /** The packages of the archive's own classes. The engine's namespace is never a mod's to supply. */
    static Set<String> packages(SnapshotModAssetRoot archive) throws IOException {
        return classNames(archive).stream()
                .map(name -> name.substring(0, Math.max(0, name.lastIndexOf('.'))))
                .filter(name -> !name.equals("com.openggf") && !name.startsWith("com.openggf."))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Set<String> classNames(SnapshotModAssetRoot archive) throws IOException {
        return archive.validatedEntryNames().stream()
                .filter(name -> name.endsWith(".class"))
                .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
                .collect(Collectors.toUnmodifiableSet());
    }
}
