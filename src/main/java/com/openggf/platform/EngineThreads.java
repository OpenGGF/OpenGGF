package com.openggf.platform;

import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicLong;

/** Engine workers use virtual threads when the runtime provides them. */
public final class EngineThreads {
    private EngineThreads() { }

    public static Thread start(String name, Runnable task) {
        Thread thread = unstarted(name, task);
        thread.start();
        return thread;
    }

    public static Thread unstarted(String name, Runnable task) {
        Thread virtual = PlatformRuntime.virtualWorker(name, task);
        return virtual == null ? daemon(name, task) : virtual;
    }

    public static ThreadFactory virtualFactory(String prefix) {
        AtomicLong sequence = new AtomicLong();
        return task -> unstarted(prefix + sequence.getAndIncrement(), task);
    }

    public static ThreadFactory daemonFactory(String name) {
        return task -> daemon(name, task);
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
