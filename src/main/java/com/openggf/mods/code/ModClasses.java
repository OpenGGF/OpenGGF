package com.openggf.mods.code;

import com.openggf.io.SnapshotModAssetRoot;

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
        Set<String> names = archive.validatedEntryNames().stream()
                .filter(name -> name.endsWith(".class"))
                .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
                .collect(Collectors.toUnmodifiableSet());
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
}
