package com.openggf.platform.gl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Work for the graphics card on a thread of its own, for what would hold up a picture, such as making shader programs.
 *
 * <p>The thread has a second GL context that shares programs, buffers, textures and renderbuffers with the engine's. Vertex
 * arrays and framebuffers belong to the context that made them, so the work must not leave any behind. What it did make can
 * be used once it is {@link #close closed}. The engine's GL thread starts it and closes it.</p>
 */
public final class GlAside {
    public interface Work {
        void run() throws IOException;
    }

    /** A context that is not current on any thread yet. */
    public interface Context {
        /** Makes it current on the calling thread, and returns what draws with it there. */
        GlDriver enter();

        /** The same thread is done with it. Getting rid of a context can take milliseconds, so this does that if it may. */
        void leave();

        /** What is left to do for the thread that made it. */
        default void close() { }
    }

    private static final List<GlAside> OPEN = new ArrayList<>();

    private final Context context;
    private final Worker worker;

    private GlAside(Context context, Work work) {
        this.context = context;
        worker = new Worker(context, work);
        OPEN.add(this);
        GL.asides = OPEN.size();
        worker.start();
    }

    /** Starts the work, or returns null where the host has no second context to give. */
    public static GlAside start(Work work) {
        Context context = GL.driver().aside();
        return context == null ? null : new GlAside(context, work);
    }

    static final class Worker extends Thread {
        private final Context context;
        private final Work work;
        private Throwable failure;
        GlDriver driver;

        private Worker(Context context, Work work) {
            super("graphics-aside");
            setDaemon(true);
            // It ends this thread. Whoever closes this hears of it.
            setUncaughtExceptionHandler((thread, failed) -> failure = failed);
            this.context = context;
            this.work = work;
        }

        @Override public void run() {
            try {
                driver = context.enter();
                work.run();
                // Only what is finished is sure to be there for another context.
                driver.glFinish();
            } catch (IOException failed) {
                failure = failed;
            } finally {
                context.leave();
            }
        }
    }

    /** Whether this is one of these threads. */
    public static boolean here() {
        return Thread.currentThread() instanceof Worker;
    }

    public boolean finished() {
        return !worker.isAlive();
    }

    /** Waits for the work if it is not finished, and says whether it got to its end. */
    public boolean join() {
        retire();
        return worker.failure == null;
    }

    /** {@link #join}s the work, and throws what went wrong in it. */
    public void close() throws IOException {
        retire();
        if (worker.failure instanceof IOException failed) throw failed;
        if (worker.failure instanceof RuntimeException failed) throw failed;
        if (worker.failure instanceof Error failed) throw failed;
    }

    /** For a host that is about to give up the engine's own context. Nobody will use what the work makes. */
    public static void closeAll() {
        while (!OPEN.isEmpty()) OPEN.getLast().retire();
    }

    private void retire() {
        if (!OPEN.remove(this)) return;
        boolean interrupted = false;
        while (worker.isAlive()) {
            try {
                worker.join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
        GL.asides = OPEN.size();
        context.close();
    }
}
