package com.openggf.level.resources;

/** Link the typed first-use dependencies of a private level before it can be published. */
public final class HostedEntryLinkage {
    private HostedEntryLinkage() { }

    /** A stock module's level, presentation and driver types, independent of its ROM. */
    public interface Contributor {
        void linkHostedEntryTypes();
    }

    /**
     * These owners and their value types are safe to initialise on the worker.
     * No game loop, GL context or audio observer is attached there. In particular
     * module static reset methods still run only after the previous world retires.
     */
    public static void prepare(Class<?>... owners) {
        for (Class<?> owner : owners) {
            initialize(owner);
            for (var member : owner.getDeclaredClasses()) {
                if (com.openggf.platform.Records.isRecord(member) || member.isEnum()) initialize(member);
            }
        }
    }

    private static void initialize(Class<?> type) {
        try {
            Class.forName(type.getName(), true, type.getClassLoader());
        } catch (ClassNotFoundException impossible) {
            throw new LinkageError(type.getName(), impossible);
        }
    }
}
