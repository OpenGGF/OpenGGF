package com.openggf.editor.hud;

import com.openggf.editor.EditorSpawnEditMode;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;

/**
 * What one editor frame costs on a full Sonic 3 act: time on the drawing thread, time until the GPU is
 * done, and bytes allocated, for the level view and the open library. Purpose: compare before and
 * after a change to the view. Run by name with {@code -DreuseForks=false} on a quiet machine;
 * {@code -Dopenggf.editor.drawCostSize=1920x1080} picks the window.
 * Origin: creator studio canvas work, 2026-12-24.
 */
final class EditorDrawCost {
    private static final int WARM = 400, FRAMES = 300;
    private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    @Test
    void levelViewAndLibrary() throws Exception {
        Path rom = Path.of(System.getProperty("s3k.rom.path", ""));
        assertTrue(rom.isAbsolute() && Files.isRegularFile(rom), "s3k.rom.path");
        String[] size = System.getProperty("openggf.editor.drawCostSize", "1920x1080").split("x");
        try (var screen = new EditorCanvasScreen(rom, 3, 0, Integer.parseInt(size[0]), Integer.parseInt(size[1]), false,
                Path.of("target/editor-canvas").toAbsolutePath())) {
            var controller = screen.controller;
            var level = controller.currentLevel();
            System.out.printf("COST %s, window %sx%s, %d objects, %d rings%n", glGetString(GL_RENDERER), size[0], size[1],
                    level.getObjects().size(), level.getRings().size());
            controller.setSpawnEditMode(EditorSpawnEditMode.OBJECTS);
            int width = level.getMap().getWidth() * level.getBlockPixelSize();
            measure(screen, "level view, still", frame -> { });
            measure(screen, "level view, scrolling", frame -> screen.moveTo(400 + frame * 8 % Math.max(1, width - 800), 1200));
            controller.canvasView().zoomOut();
            measure(screen, "level view at half size", frame -> screen.moveTo(400 + frame * 8 % Math.max(1, width - 800), 1200));
            controller.canvasView().zoomOut();
            measure(screen, "level view at quarter size", frame -> screen.moveTo(400 + frame * 8 % Math.max(1, width - 800), 1200));
            controller.canvasView().resetZoom();
            screen.tick(2);
            screen.key(GLFW_KEY_TAB);
            measure(screen, "library, objects", frame -> { });
            screen.key(GLFW_KEY_1);
            measure(screen, "library, blocks", frame -> { });
        }
    }

    private interface Step { void before(int frame); }

    /** With {@code -Dopenggf.editor.drawCostProfile=true}: which code allocates, by share of sampled bytes. */
    private static void profile(EditorCanvasScreen screen, String name, Step step) throws Exception {
        if (!Boolean.getBoolean("openggf.editor.drawCostProfile")) return;
        var weights = new java.util.HashMap<String, Long>();
        Path file = Path.of("target/editor-draw-cost.jfr");
        try (var recording = new jdk.jfr.Recording()) {
            recording.enable("jdk.ObjectAllocationSample").with("throttle", "5000/s").withStackTrace();
            recording.start();
            for (int i = 0; i < 1500; i++) { step.before(i); screen.renderWorld(); screen.renderChrome(); }
            recording.stop();
            recording.dump(file);
        }
        long all = 0;
        for (var event : jdk.jfr.consumer.RecordingFile.readAllEvents(file)) {
            if (event.getStackTrace() == null || !event.getThread().getJavaName().equals(Thread.currentThread().getName())) continue;
            long weight = event.getLong("weight");
            all += weight;
            var where = new StringBuilder();
            int shown = 0;
            for (var frame : event.getStackTrace().getFrames()) {
                String type = frame.getMethod().getType().getName();
                if (!type.startsWith("com.openggf")) continue;
                where.append(shown == 0 ? "" : " < ").append(type.substring(type.lastIndexOf('.') + 1)).append('.')
                        .append(frame.getMethod().getName()).append(':').append(frame.getLineNumber());
                if (++shown == 3) break;
            }
            weights.merge(event.getClass("objectClass").getName() + "  " + where, weight, Long::sum);
        }
        long total = Math.max(1, all);
        System.out.println("ALLOC " + name);
        weights.entrySet().stream().sorted(java.util.Map.Entry.<String, Long>comparingByValue().reversed()).limit(22)
                .forEach(e -> System.out.printf("ALLOC %5.1f%%  %s%n", 100.0 * e.getValue() / total, e.getKey()));
    }

    private static void measure(EditorCanvasScreen screen, String name, Step step) throws Exception {
        long[] world = new long[FRAMES], chrome = new long[FRAMES], whole = new long[FRAMES];
        long bytes = 0;
        for (int i = -WARM; i < FRAMES; i++) {
            step.before(i + WARM);
            glFinish();
            long allocated = THREADS.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
            screen.renderWorld();
            long middle = System.nanoTime();
            screen.renderChrome();
            long end = System.nanoTime();
            allocated = THREADS.getCurrentThreadAllocatedBytes() - allocated;
            glFinish();
            if (i < 0) continue;
            world[i] = middle - start;
            chrome[i] = end - middle;
            whole[i] = System.nanoTime() - start;
            bytes += allocated;
        }
        System.out.printf("COST %-28s world %5.2f ms, chrome %5.2f ms, until drawn %5.2f ms (p95 %5.2f), %7.1f KiB per frame%n",
                name, at(world, .5), at(chrome, .5), at(whole, .5), at(whole, .95), bytes / 1024.0 / FRAMES);
        profile(screen, name, step);
    }

    private static double at(long[] times, double part) {
        long[] sorted = times.clone();
        Arrays.sort(sorted);
        return sorted[(int) (part * (sorted.length - 1))] / 1e6;
    }
}
