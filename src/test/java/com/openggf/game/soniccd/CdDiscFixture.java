package com.openggf.game.soniccd;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.io.IOException;

/**
 * Class-owned, read-only media for tests that build a fresh gameplay session for each case.
 * The open still hashes the complete image. The disc owns its file handles and private
 * decoder cache, and returns detached bytes or independent read streams to each session.
 */
final class CdDiscFixture implements AfterAllCallback {
    private CdDiscDataSource source;

    CdDiscDataSource source() throws IOException {
        if (source == null) {
            source = CdDiscDataSource.open(CdTestMedia.usaCue());
        }
        return source;
    }

    @Override
    public void afterAll(ExtensionContext context) throws IOException {
        if (source != null) {
            try {
                source.close();
            } finally {
                source = null;
            }
        }
    }
}
