package com.openggf.isolation;

import java.io.InputStream;
import java.io.OutputStream;

/** The only two channels between the player and one disposable game. */
public interface SessionTransport extends AutoCloseable {
    InputStream input();
    OutputStream output();

    /** May race a blocked read or write. Must terminate the worker independently. */
    @Override void close();
}
