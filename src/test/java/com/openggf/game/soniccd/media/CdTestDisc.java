package com.openggf.game.soniccd.media;

import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdTestMedia;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.io.IOException;

/**
 * One read-only disc for a test class. Register on a static field with
 * {@code @RegisterExtension}. Each test still owns its boot, module and sessions.
 * Tests of media identity, ownership or closing must open their own disc.
 */
public final class CdTestDisc implements AfterAllCallback {
    private CdDiscDataSource disc;

    /** Borrow until the test returns. Only this extension closes the source. */
    public synchronized CdDiscDataSource borrow() throws IOException {
        // Resolve inside the caller so missing media skips only the cases that use it.
        var path = CdTestMedia.usaCue();
        if (disc == null) {
            disc = CdDiscDataSource.open(path);
        } else {
            var image = disc.assets().discImage();
            image.requireDescriptor(path);
            for (var track : image.tracks()) {
                image.checkTrack(track.number());
            }
        }
        return disc;
    }

    @Override
    public synchronized void afterAll(ExtensionContext context) throws IOException {
        if (disc != null) {
            var opened = disc;
            disc = null;
            opened.close();
        }
    }
}
