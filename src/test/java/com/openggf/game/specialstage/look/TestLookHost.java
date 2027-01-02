package com.openggf.game.specialstage.look;

import com.openggf.game.internal.SpecialStageDisplays.Shown;
import com.openggf.graphics.GraphicsManager;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

/** What the displays do on phones of every speed. The phones are made up: each has a clock of its own, and a chip that takes its time. */
class TestLookHost {
    private static final int WIDTH = 1280, HEIGHT = 720;
    private static final double TURN = 1 / 60.0;

    @Test
    void aQuickPhoneDrawsEverythingEveryTime() throws Exception {
        on(0.012, (phone, host) -> {
            assertEquals(new Shown("ORIGINAL", 0, 0, 1, false), host.shown());
            phone.play(host, 900);
            assertEquals(new Shown("MODERN", WIDTH, HEIGHT, 1, false), host.shown());
            assertEquals(900, phone.drawn, "new pictures");
            assertEquals(HEIGHT, phone.fewest, "lines");
            assertEquals(0, phone.waits, "pictures held up to time them");
        });
    }

    @Test
    void aSlowerPhoneDrawsFewerLinesAndThenKeepsUp() throws Exception {
        on(0.030, (phone, host) -> {
            phone.play(host, 200);
            int lines = phone.lines, waits = phone.waits;
            assertTrue(lines > HEIGHT / 2 && lines < HEIGHT, lines + " lines");
            assertEquals(new Shown("MODERN", Math.round((float) WIDTH * lines / HEIGHT), lines, 1, false), host.shown());
            keepsUp(phone, host, 1);
            host.close(host.graphics);
            keepsUp(phone, host, 1);
            assertEquals(lines, phone.lines, "the next stage starts all over");
            assertEquals(waits, phone.waits, "pictures held up to time them");
        });
    }

    /** A phone that was hot, or busy with something else, gets its lines back with the next stage. Nobody sees it being timed. */
    @Test
    void aPhoneThatHasBecomeQuickerDrawsMoreLinesInTheNextStage() throws Exception {
        on(0.030, (phone, host) -> {
            phone.play(host, 200);
            int cut = phone.lines;
            nextStage(phone, host, 60);
            keepsUp(phone, host, 1);
            assertEquals(cut, phone.lines, cut * 0.1, "lines on the same phone");
            phone.wholeScene = 0.010;
            nextStage(phone, host, 3);
            keepsUp(phone, host, 1);
            assertEquals(cut, phone.lines, cut * 0.1, "lines when the white screen was too short to tell");
            nextStage(phone, host, 7);
            keepsUp(phone, host, 1);
            assertEquals(HEIGHT, phone.lines, "lines on a quicker phone");
            phone.wholeScene = 0.030;
            phone.play(host, 200);
            keepsUp(phone, host, 1);
            assertEquals(cut, phone.lines, cut * 0.1, "lines once it is slow again");
        });
    }

    private static void nextStage(Phone phone, Host host, int hiddenPictures) {
        host.close(host.graphics);
        phone.visible = false;
        phone.play(host, hiddenPictures);
        phone.visible = true;
    }

    @Test
    void theSlowestPhoneShowsEveryPictureTwice() throws Exception {
        on(0.090, (phone, host) -> {
            phone.play(host, 200);
            assertTrue(phone.lines > HEIGHT / 3 && phone.lines < HEIGHT, phone.lines + " lines");
            keepsUp(phone, host, 2);
            assertEquals(2, host.shown().turns());
            // The other heavy display finds out for itself. Neither waits for the second turn of the other.
            host.choice = "3D_HIGH";
            phone.play(host, 200);
            keepsUp(phone, host, 2);
            for (String next : List.of("MODERN", "3D_HIGH", "3D_LOW", "MODERN")) {
                int drawn = phone.drawn;
                host.choice = next;
                phone.play(host, 1);
                assertEquals(drawn + 1, phone.drawn, next + ": the display before is still up");
            }
            nextStage(phone, host, 3);
            keepsUp(phone, host, 2);
        });
    }

    @Test
    void aPhoneDrawsNoMoreLinesOfAModernSceneThanAnyoneCanTellApart() throws Exception {
        on(0.001, (phone, host) -> {
            for (String each : List.of("MODERN", "3D_HIGH")) {
                host.choice = each;
                glViewport(0, 0, 3200, 1440);
                assertTrue(host.draw(host.graphics, true, 498));
                host.graphics.flushWithCamera((short) 0, (short) 0, (short) 498, (short) 224);
                boolean half = isEmbedded() && each.equals("MODERN");
                assertEquals(new Shown(each, half ? 1600 : 3200, half ? 720 : 1440, 1, false), host.shown());
            }
        });
    }

    /** The coarse ones are quick everywhere, and would look different with fewer lines. */
    @Test
    void aCoarseDisplayStaysAsItIs() throws Exception {
        on(0.090, (phone, host) -> {
            host.choice = "3D_MEDIUM";
            phone.play(host, 200);
            assertEquals(new Shown("3D_MEDIUM", 796, 448, 1, false), host.shown());
            assertEquals(200, phone.drawn, "new pictures");
            assertEquals(HEIGHT, phone.fewest, "lines");
            assertEquals(0, phone.waits, "pictures held up to time them");
        });
    }

    /** In a stage another thread opens it, and until then the one before goes on. Behind the white screen nobody can tell. */
    @Test
    void theGameGoesOnWhileTheNextDisplayOpens() throws Exception {
        on(0, (phone, unused) -> {
            Slow three = new Slow(64), modern = new Slow(128);
            Host host = new Host(() -> three, () -> modern, null);
            host.choice = "3D_HIGH";
            three.mayOpen.countDown();
            assertTrue(host.draw(host.graphics, false, 400));
            assertSame(Thread.currentThread(), three.openedOn, "opened behind the white screen");
            assertNull(three.rehearsedOn);
            assertEquals(64, seen(host));
            host.choice = "MODERN";
            for (int i = 0; i < 20; i++) assertEquals(64, seen(host), "the display before");
            modern.mayOpen.countDown();
            for (long began = System.nanoTime(); seen(host) != 128;) assertTrue(System.nanoTime() - began < 20_000_000_000L, "it never appears");
            assertNotSame(Thread.currentThread(), modern.openedOn, "opened in the middle of a stage");
            assertSame(modern.openedOn, modern.rehearsedOn);
            assertEquals(2, modern.drawn, "one picture that nobody saw, and this one");
            host.close(host.graphics);
            assertTrue(three.closed && modern.closed);
        });
    }

    /** Some stages hide no more than a picture or two behind the white. */
    @Test
    void theChosenDisplayIsTheFirstToOpenBehindTheWhiteScreen() throws Exception {
        on(0, (phone, unused) -> {
            Slow three = new Slow(64), modern = new Slow(128);
            three.mayOpen.countDown();
            modern.mayOpen.countDown();
            Host host = new Host(() -> three, () -> modern, null);
            for (String each : List.of("3D_HIGH", "MODERN")) {
                host.choice = each;
                hidden(host);
            }
            host.close(host.graphics);
            three.openedOn = modern.openedOn = null;
            hidden(host);
            assertNull(three.openedOn, "the one before comes first in the next stage");
            assertSame(Thread.currentThread(), modern.openedOn);
            assertEquals(128, seen(host));
            host.close(host.graphics);
        });
    }

    @Test
    void aStageThatEndsWhileADisplayOpensWaitsForIt() throws Exception {
        on(0, (phone, unused) -> {
            Slow three = new Slow(64);
            Host host = new Host(() -> three, () -> three, null);
            assertFalse(host.draw(host.graphics, true, 400), "the original");
            new Thread(() -> {
                LockSupport.parkNanos(50_000_000);
                three.mayOpen.countDown();
            }).start();
            host.close(host.graphics);
            assertTrue(three.closed);
            assertEquals(0, three.drawn);
        });
    }

    /** Nobody else should hear of it, least of all the end of the stage, which still has other things to tidy up. */
    @Test
    void onlyWhoeverWaitsForADisplayHearsThatItCannotOpen() throws Exception {
        on(0, (phone, unused) -> {
            StageLook<LookFrame> broken = new StageLook<>() {
                @Override public void open(LookArt art) throws IOException { throw new IOException("no shader"); }
                @Override public void draw(LookFrame frame, LookTarget target) { fail("drawn before it was open"); }
                @Override public void close() { fail("closed before it was open"); }
            };
            Host host = new Host(() -> broken, () -> broken, null);
            assertFalse(host.draw(host.graphics, true, 400), "the original");
            host.choice = "ORIGINAL";
            host.close(host.graphics);
            host.choice = "MODERN";
            long began = System.nanoTime();
            assertThrows(UncheckedIOException.class, () -> {
                while (System.nanoTime() - began < 20_000_000_000L) host.draw(host.graphics, true, 400);
            });
            host.close(host.graphics);
        });
    }

    /** However the stage got there while the player saw something else. In a pause no update tells a display either. */
    @Test
    void aDisplayStartsWhereTheStageIs() throws Exception {
        on(0, (phone, host) -> {
            phone.visible = false;
            run(phone, host, 30);
            phone.visible = true;
            run(phone, host, 1);
            assertEquals(30, host.moment, 1, "the update shown after the white screen");
            host.choice = "ORIGINAL";
            run(phone, host, 90);
            host.paused(true);
            host.choice = "3D_HIGH";
            phone.play(host, 5);
            assertEquals(120, host.moment, 1, "the update shown after the original, in a pause");
        });
    }

    private static void run(Phone phone, Host host, int updates) {
        for (int i = 0; i < updates; i++) {
            phone.time += TURN;
            host.motion.add(phone.time);
            host.draw(host.graphics, phone.visible, 400);
            host.graphics.flushWithCamera((short) 0, (short) 0, (short) 400, (short) 224);
        }
    }

    private static void hidden(Host host) {
        host.draw(host.graphics, false, 400);
        host.graphics.flushWithCamera((short) 0, (short) 0, (short) 400, (short) 224);
    }

    private static int seen(Host host) {
        glViewport(0, 0, WIDTH, HEIGHT);
        assertTrue(host.draw(host.graphics, true, 400));
        host.graphics.flushWithCamera((short) 0, (short) 0, (short) 400, (short) 224);
        return glReadPixelRed(0, 0);
    }

    /** Opens when it may, and then fills the screen with one shade. */
    private static final class Slow implements StageLook<LookFrame> {
        final CountDownLatch mayOpen = new CountDownLatch(1);
        final int shade;
        Thread openedOn, rehearsedOn;
        int drawn;
        boolean closed;

        Slow(int shade) {
            this.shade = shade;
        }

        @Override public void open(LookArt art) throws IOException {
            try {
                assertTrue(mayOpen.await(20, TimeUnit.SECONDS), "never opened");
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            openedOn = Thread.currentThread();
        }

        @Override public void rehearse() {
            rehearsedOn = Thread.currentThread();
        }

        @Override public void draw(LookFrame frame, LookTarget target) {
            drawn++;
            LookKit.begin(target);
            glClearColor(shade / 255f, 0, 0, 1);
            glClear(GL_COLOR_BUFFER_BIT);
        }

        @Override public void close() {
            assertNotNull(openedOn, "closed before it was open");
            closed = true;
        }
    }

    /** From now on there is a new picture every so many turns of the screen, always with as many lines. */
    private static void keepsUp(Phone phone, Host host, int turns) {
        int drawn = phone.drawn, waits = phone.waits;
        double began = phone.time;
        phone.fewest = HEIGHT;
        phone.play(host, 120);
        assertEquals(waits, phone.waits, "pictures held up to time them");
        assertEquals(120 / turns, phone.drawn - drawn, "new pictures");
        // A game that was held up just before is less than a picture behind, and catches up.
        assertEquals(120 * TURN, phone.time - began, TURN * 0.9, "seconds");
        assertEquals(phone.lines, phone.fewest, "lines");
    }

    private interface Use {
        void of(Phone phone, Host host) throws Exception;
    }

    /** @param wholeScene seconds that the chip takes for a scene of the screen's own size */
    private static void on(double wholeScene, Use use) throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(WIDTH, HEIGHT,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            Phone phone = new Phone(wholeScene);
            Host host = new Host(phone);
            use.of(phone, host);
            host.close(host.graphics);
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    /** A game can be one picture ahead of the chip: it goes on as soon as the last but one is on the screen. */
    private static final class Phone implements LongSupplier {
        double wholeScene;
        boolean visible = true;
        double time;
        private double work, free, shown;
        private boolean asked;
        int drawn, lines, fewest = HEIGHT, waits;

        Phone(double wholeScene) {
            this.wholeScene = wholeScene;
        }

        /** Whoever asks twice with work on the chip has waited for it in between. */
        @Override public long getAsLong() {
            if (work > 0 && asked) {
                waits++;
                time = free = Math.max(free, time) + work;
                work = 0;
            }
            asked = work > 0;
            return Math.round(time * 1e9);
        }

        void play(Host host, int pictures) {
            for (int i = 0; i < pictures; i++) {
                glViewport(0, 0, WIDTH, HEIGHT);
                glClearColor(0, 1, 1, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                boolean drew = host.draw(host.graphics, visible, 400);
                host.graphics.flushWithCamera((short) 0, (short) 0, (short) 400, (short) 224);
                if (visible) {
                    assertTrue(drew);
                    assertEquals(shade(drawn), glReadPixelRed(WIDTH - 1, HEIGHT - 1), "the latest picture is on the screen");
                }
                free = Math.max(free, time) + work;
                work = 0;
                asked = false;
                double turn = Math.ceil(Math.max(free, shown + TURN) / TURN - 1e-6) * TURN;
                time = Math.max(time, shown);
                shown = turn;
            }
        }

        StageLook<LookFrame> look() {
            return new StageLook<>() {
                @Override public void open(LookArt art) { }

                @Override public void draw(LookFrame frame, LookTarget target) {
                    drawn++;
                    lines = target.sceneLines;
                    fewest = Math.min(fewest, lines);
                    work += wholeScene * lines * lines / HEIGHT / HEIGHT;
                    asked = false;
                    LookKit.begin(target);
                    glClearColor(shade(drawn) / 255f, 0, 0, 1);
                    glClear(GL_COLOR_BUFFER_BIT);
                }

                @Override public void close() { }
            };
        }
    }

    /** Every picture has a colour that the ones around it don't have. */
    private static int shade(int picture) {
        return picture % 5 * 51;
    }

    private static int glReadPixelRed(int x, int y) {
        ByteBuffer pixel = ByteBuffer.allocateDirect(4);
        glReadPixels(x, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        return pixel.get(0) & 255;
    }

    /** Remembers nothing but the updates themselves. They come faster than it expects. */
    private static final class Count extends LookMotion<Boolean> {
        Count() {
            super(38, 2);
        }

        void add(double now) {
            remember(true, now);
        }

        double show(double now) {
            advance(now);
            return shown;
        }
    }

    private static final class Host extends LookHost<LookFrame, Count> {
        final GraphicsManager graphics = new GraphicsManager();
        String choice = "MODERN";
        /** The update that the last picture showed. */
        double moment;

        Host(Phone phone) {
            this(phone::look, phone::look, phone);
        }

        /** @param clock null for real time */
        Host(Supplier<StageLook<LookFrame>> plain, Supplier<StageLook<LookFrame>> modern, LongSupplier clock) {
            super(new Count(), 1, 224, plain, modern);
            setClock(clock);
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
        }

        @Override protected String choice() { return choice; }
        @Override protected LookImage sky(GraphicsManager graphics) { return null; }
        @Override protected void colours(GraphicsManager graphics, LookFrame frame) { }

        @Override protected LookFrame frame(GraphicsManager graphics) {
            if (motion.newest() != null) moment = motion.show(now());
            return new LookFrame() { };
        }
    }
}
