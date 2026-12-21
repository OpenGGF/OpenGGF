package com.openggf.mods.code;

import java.io.Closeable;

/** Class lookup and rewind ownership for one enabled mod. */
interface ModClasses extends Closeable {
    Class<?> loadClass(String binaryName) throws ClassNotFoundException;
    boolean owns(Class<?> type);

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
}
