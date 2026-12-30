package com.openggf.android;

import android.media.AudioManager;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.*;

class AndroidAudioFocusTest {
    @Test void previewAndGameShareFocusAcrossSwitchesInterruptionsAndResume() {
        var system = new FakeSystem();
        var focus = new AndroidAudioFocus(system);
        var gameLosses = new AtomicInteger();
        var previewLosses = new AtomicInteger();
        Runnable game = gameLosses::incrementAndGet;
        Runnable preview = previewLosses::incrementAndGet;
        focus.start(game);
        focus.start(preview);
        focus.stop(preview);
        focus.start(preview);
        assertEquals(1, system.requests);
        assertEquals(0, system.releases);

        var first = system.listener;
        first.accept(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK);
        assertTrue(focus.canPlay());
        first.accept(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        focus.stop(preview);
        focus.start(preview);
        assertFalse(focus.canPlay());
        assertEquals(1, system.requests);
        first.accept(AudioManager.AUDIOFOCUS_GAIN);
        assertTrue(focus.canPlay());
        assertEquals(1, gameLosses.get());
        assertEquals(1, previewLosses.get());

        // The engine pauses the game device. The preview still belongs to the hub worker.
        focus.stop(game);
        focus.suspend();
        assertFalse(focus.canPlay());
        assertEquals(1, system.releases);
        assertEquals(2, previewLosses.get());
        focus.resume(focus.recovery());
        focus.start(game);
        first.accept(AudioManager.AUDIOFOCUS_LOSS);
        assertTrue(focus.canPlay());
        assertEquals(2, system.requests);
        focus.stop(preview);
        assertTrue(focus.canPlay());
        focus.stop(game);
        assertEquals(2, system.releases);
    }

    @Test void aLatePreviewCannotUnmuteTheSpeakerAfterUnplug() {
        var system = new FakeSystem();
        var focus = new AndroidAudioFocus(system);
        focus.start(() -> {});
        var oldListener = system.listener;
        focus.noisyRoute();
        focus.start(() -> {});
        oldListener.accept(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(focus.canPlay());
        var stale = focus.recovery();
        focus.suspend();
        focus.noisyRoute();
        focus.resume(stale);
        stale.run();
        assertFalse(focus.canPlay());
        var connected = focus.recovery();
        connected.run();
        connected.run();
        assertTrue(focus.canPlay());
        assertEquals(2, system.requests);
        focus.noisyRoute();
        focus.suspend();
        focus.controlPressed();
        assertFalse(focus.canPlay());
        focus.resume(focus.recovery());
        assertTrue(focus.canPlay());
    }

    @Test void pressingAControlAfterUnplugRequestsFocusWithTheGameStillOpen() {
        var system = new FakeSystem();
        var focus = new AndroidAudioFocus(system);
        Runnable game = () -> {};
        Runnable preview = () -> {};
        focus.start(game);
        focus.start(preview);
        var oldListener = system.listener;

        focus.noisyRoute();
        oldListener.accept(AudioManager.AUDIOFOCUS_GAIN);
        focus.start(game); // The same stream is still registered.
        focus.stop(preview);
        assertFalse(focus.canPlay());
        assertEquals(1, system.requests);

        focus.controlPressed();
        assertEquals(2, system.requests);
        assertTrue(focus.canPlay());
    }

    @Test void aPreviewThatFinishesOpeningInTheBackgroundWaitsForResume() {
        var system = new FakeSystem();
        var focus = new AndroidAudioFocus(system);
        focus.suspend();
        Runnable preview = () -> fail("No interruption expected");
        focus.start(preview);
        assertFalse(focus.canPlay());
        assertEquals(0, system.requests);
        focus.resume(focus.recovery());
        assertTrue(focus.canPlay());
        focus.stop(preview);
        system.listener.accept(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(focus.canPlay());
    }

    private static final class FakeSystem implements AndroidAudioFocus.SystemFocus {
        int requests, releases;
        IntConsumer listener;

        @Override public boolean request(IntConsumer next) {
            requests++;
            listener = next;
            return true;
        }

        @Override public void abandon() { releases++; }
    }
}
