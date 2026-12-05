package com.openggf.net;

import java.lang.reflect.Method;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;

/** Network workers use virtual threads on the server JVM and daemon threads on older runtimes. */
public final class NetworkThreads {
    private static final Method VIRTUAL_BUILDER;
    private static final Method UNSTARTED;

    static {
        Method builder = null;
        Method unstarted = null;
        try {
            unstarted = Class.forName("java.lang.Thread$Builder").getMethod("unstarted", Runnable.class);
            builder = Thread.class.getMethod("ofVirtual");
        } catch (ClassNotFoundException | NoSuchMethodException unavailable) {
            // Older runtimes have only platform threads.
        }
        VIRTUAL_BUILDER = builder;
        UNSTARTED = unstarted;
    }

    private NetworkThreads() { }

    public static Thread start(String name, Runnable task) {
        Thread thread = unstarted(name, task);
        thread.start();
        return thread;
    }

    public static Thread unstarted(String name, Runnable task) {
        if (VIRTUAL_BUILDER == null) return daemon(name, task);
        try {
            Thread thread = (Thread) UNSTARTED.invoke(VIRTUAL_BUILDER.invoke(null), task);
            if (name != null) thread.setName(name);
            return thread;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not create a virtual network worker", failure);
        }
    }

    public static ThreadFactory virtualFactory(String prefix) {
        AtomicLong sequence = new AtomicLong();
        return task -> unstarted(prefix + sequence.getAndIncrement(), task);
    }

    public static ThreadFactory numberedDaemons(String prefix) {
        AtomicLong sequence = new AtomicLong();
        return task -> daemon(prefix + sequence.getAndIncrement(), task);
    }

    private static Thread daemon(String name, Runnable task) {
        Thread thread = name == null ? new Thread(task) : new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }
}
