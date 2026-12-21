package com.openggf.isolation;

import java.io.IOException;

/** Optional trusted controller exchange. The game receives two bytes, never a token or endpoint. */
public interface SessionPairing extends AutoCloseable {
    String invite(String profile) throws IOException;
    String inspect(String profile, String invitation) throws IOException;
    void connect() throws IOException;
    boolean needsConsent();
    boolean accept();
    boolean connected();
    SessionInput sample(SessionInput local);
    @Override void close();
}
