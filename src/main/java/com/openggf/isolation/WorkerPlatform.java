package com.openggf.isolation;

import com.openggf.platform.HostCapabilities;
import com.openggf.platform.HostWindow;
import com.openggf.platform.PcmDevice;
import com.openggf.platform.PlatformHost;
import com.openggf.platform.StorageLocations;

/** OS-specific services inside the disposable process. Never installed in the player. */
public interface WorkerPlatform extends PlatformHost {
    /** Establish a current GL context, with a default framebuffer of the requested size. */
    AutoCloseable openOffscreen(int width, int height) throws Exception;

    /** Only platforms with a disposable private directory can use file-backed packages. */
    default boolean privateFiles() { return false; }

    /** Isolated UIDs may provide a private in-memory save volume without a filesystem grant. */
    default java.nio.file.Path saveRoot(java.nio.file.Path root) { return root.resolve("saves"); }

    @Override default HostWindow openWindow(String title, int width, int height, HostWindow.Events events) {
        throw new UnsupportedOperationException();
    }
    @Override default HostCapabilities capabilities() { return HostCapabilities.BASIC; }
    @Override default StorageLocations storage() { throw new UnsupportedOperationException(); }
    @Override default PcmDevice openPcmDevice(boolean isolated) { throw new UnsupportedOperationException(); }
}
