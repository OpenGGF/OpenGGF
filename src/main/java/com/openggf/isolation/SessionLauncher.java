package com.openggf.isolation;

import java.io.IOException;

/** Opens one fresh, OS-restricted worker. Failure must not start an ordinary JVM. */
@FunctionalInterface
public interface SessionLauncher {
    SessionTransport launch() throws IOException;
}
