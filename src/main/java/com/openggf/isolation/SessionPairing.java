package com.openggf.isolation;

import java.io.IOException;

/** Optional trusted controller exchange. The game receives two logical pads, never a token or endpoint. */
public interface SessionPairing extends AutoCloseable {
    String invite(String profile) throws IOException;
    String inspect(String profile, String invitation) throws IOException;
    void connect() throws IOException;
    /** Returns the opaque id of the current prompt, or null when no peer awaits consent. */
    String pendingRequestId();
    boolean accept(String requestId);
    boolean connected();
    SessionInput sample(SessionInput local);
    @Override void close();
}
