package com.openggf.isolation;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** Binary stdin/stdout entry point in the read-only, platform-restricted worker image. */
public final class IsolatedGameMain {
    private IsolatedGameMain() { }

    public static void main(String[] args) throws IOException {
        if (args.length != 0) throw new IllegalArgumentException("Worker accepts no paths");
        // Never extract a native library into creator-writable scratch.
        System.setProperty("org.lwjgl.librarypath",
                java.nio.file.Path.of(System.getProperty("java.home"), "bin").toString());
        var input = new FileInputStream(FileDescriptor.in);
        var output = new FileOutputStream(FileDescriptor.out);
        System.setOut(System.err);
        // The installed worker image supplies exactly one provider. No mod JAR is
        // on this class path and no package bytes have been read yet.
        var providers = java.util.ServiceLoader.load(WorkerPlatform.class, WorkerPlatform.class.getClassLoader())
                .iterator();
        if (!providers.hasNext()) throw new IOException("Missing worker platform");
        WorkerPlatform platform = providers.next();
        if (providers.hasNext()) throw new IOException("Ambiguous worker platform");
        SessionWorker.run(platform, input, output);
    }
}
