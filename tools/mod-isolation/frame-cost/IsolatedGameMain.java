package com.openggf.isolation;

import com.openggf.desktop.DesktopSessionLauncher;
import com.openggf.desktop.DesktopWorker;

import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;

/** Disposable Linux calibration worker and player. See run.py for inputs and staging. */
public final class IsolatedGameMain {
    public static void main(String[] args) throws Exception {
        System.setProperty("org.lwjgl.librarypath", Path.of(System.getProperty("java.home"), "bin").toString());
        var source = new FileInputStream(FileDescriptor.in);
        var sink = new FileOutputStream(FileDescriptor.out);
        System.setOut(System.err);
        FrameCost.serve(new DesktopWorker(), source, sink);
    }

    public static final class Player {
        public static void main(String[] args) throws Exception {
            var launcher = DesktopSessionLauncher.installed();
            if (launcher == null) throw new IOException("Missing calibration runtime");
            try (var context = new DesktopWorker().openOffscreen(SessionWire.WIDTH, SessionWire.HEIGHT);
                 var transport = launcher.launch()) {
                FrameCost.measure(transport, System.out::println);
            }
        }
    }
}
