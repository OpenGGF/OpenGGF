package com.openggf.game;

import com.openggf.platform.EngineThreads;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** One cancellable background read. Only the owning UI thread consumes its result. */
final class MenuLoadTask<T> {
    private final FutureTask<T> task;
    private final Thread worker;

    MenuLoadTask(Callable<T> read) {
        task = new FutureTask<>(read);
        worker = EngineThreads.start("menu-catalog-read", task);
    }

    boolean done() { return task.isDone(); }
    T result() throws ExecutionException, InterruptedException { return task.get(); }
    void cancel() { task.cancel(true); worker.interrupt(); }
}
