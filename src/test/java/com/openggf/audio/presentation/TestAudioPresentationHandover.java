package com.openggf.audio.presentation;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class TestAudioPresentationHandover {
    private final Object monitor = new Object();
    private final AudioPresentationHandover handover = new AudioPresentationHandover(monitor);

    @AfterEach
    void stop() {
        handover.stop();
    }

    @Test
    void lentWorkRunsElsewhereAsItsHostAndFinishesOnTheHost() {
        Thread host = Thread.currentThread();
        var worker = new AtomicReference<Thread>();
        var owner = new AtomicReference<Thread>();
        var finisher = new AtomicReference<Thread>();
        handover.lend(() -> {
            worker.set(Thread.currentThread());
            owner.set(AudioPresentationHandover.currentOwner());
        }, () -> finisher.set(Thread.currentThread()));
        handover.takeBack();
        assertNotSame(host, worker.get());
        assertSame(host, owner.get());
        assertSame(host, finisher.get());
        assertSame(host, AudioPresentationHandover.currentOwner());
        assertFalse(handover.lent());
    }

    @Test
    void takingBackWaitsWithoutHoldingTheMonitorTheWorkNeeds() {
        List<String> order = new ArrayList<>();
        var started = new CountDownLatch(1);
        synchronized (monitor) {
            handover.lend(() -> {
                started.countDown();
                synchronized (monitor) {
                    order.add("work");
                }
            }, () -> order.add("finish"));
            // The caller holds the monitor here, as a synchronized AudioManager method does.
            handover.takeBack();
            order.add("host");
        }
        assertEquals(0, started.getCount());
        assertEquals(List.of("work", "finish", "host"), order);
    }

    @Test
    void anotherThreadWaitsForTheWorkButLeavesTheFinishToTheHost() throws Exception {
        List<String> order = java.util.Collections.synchronizedList(new ArrayList<>());
        var release = new CountDownLatch(1);
        handover.lend(() -> {
            await(release);
            order.add("work");
        }, () -> order.add("finish"));
        Thread other = Thread.ofPlatform().start(() -> {
            handover.takeBack();
            order.add("other");
        });
        assertTrue(handover.working());
        release.countDown();
        other.join();
        assertEquals(List.of("work", "other"), order);
        assertTrue(handover.lent());
        assertFalse(handover.working());
        handover.takeBack();
        assertEquals(List.of("work", "other", "finish"), order);
    }

    @Test
    void aFailureSurfacesOnTheHostOnceAndTheNextLoanWorks() {
        var failure = new IllegalStateException("driver");
        var finished = new ArrayList<String>();
        handover.lend(() -> { throw failure; }, () -> finished.add("failed"));
        assertSame(failure, assertThrows(IllegalStateException.class, handover::takeBack));
        handover.takeBack();
        handover.lend(() -> { }, () -> finished.add("next"));
        handover.takeBack();
        assertEquals(List.of("next"), finished);
    }

    @Test
    void onlyOneLoanAtATimeAndStoppingAllowsALaterOne() {
        var finished = new ArrayList<Integer>();
        handover.lend(() -> { }, () -> finished.add(1));
        assertThrows(IllegalStateException.class, () -> handover.lend(() -> { }, () -> finished.add(2)));
        handover.stop();
        handover.lend(() -> { }, () -> finished.add(3));
        handover.takeBack();
        assertEquals(List.of(1, 3), finished);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }
}
