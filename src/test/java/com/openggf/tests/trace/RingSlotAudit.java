package com.openggf.tests.trace;

import com.openggf.level.objects.ObjectManager;
import com.openggf.level.rings.LostRingObjectInstance;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Read-only companion for SlotOccupancyProbe, added for the December 2026 release audit.
 * Observe every replay callback, including empty and interrupted rows. Compare the resulting
 * CSV with the power-on MovieEndpointProbe capture outside the game.
 */
final class RingSlotAudit implements AutoCloseable {
    private final BufferedWriter out;

    static RingSlotAudit open(Path source, Path output) throws IOException {
        if (source == null || output == null) return null;
        Path root = TraceFixtureRoot.resolve(Path.of("src/test/resources/traces"))
                .toAbsolutePath().normalize();
        Path path = source.toAbsolutePath().normalize();
        if (!path.startsWith(root)) return null;
        var relative = root.relativize(path);
        String stem = relative.toString().replace(relative.getFileSystem().getSeparator(), "--");
        var folder = Files.createDirectories(output);
        return new RingSlotAudit(Files.createTempFile(folder, stem + "~", ".csv"));
    }

    private RingSlotAudit(Path path) throws IOException {
        Files.writeString(path, "row,slot,x,y,x_speed,y_speed,x_sub,y_sub,phase,state\n");
        out = Files.newBufferedWriter(path, java.nio.file.StandardOpenOption.APPEND);
    }

    void observe(int row, ObjectManager manager) {
        try {
            if (manager == null) throw new IllegalStateException("No object pass at row " + row);
            out.write(row + ",,,,,,,,,\n");
            for (var object : manager.getActiveObjects()) {
                if (!(object instanceof LostRingObjectInstance ring) || ring.isDestroyed()) continue;
                // The live position is 8.8. Align its fraction to the high byte of the ROM word.
                String state = ring.isPendingSpillOwner() ? "pending" : ring.isCollected() ? "spark" : "moving";
                out.write(row + "," + ring.getSlotIndex() + "," + (ring.getX() & 0xffff)
                        + "," + (ring.getY() & 0xffff) + "," + (short) ring.getXVelForTest()
                        + "," + (short) ring.getYVelForTest() + "," + ((ring.getXSubpixelForTest() & 255) << 8)
                        + "," + ((ring.getYSubpixelForTest() & 255) << 8)
                        + "," + ring.getPhaseOffset() + "," + state + "\n");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() throws IOException {
        out.close();
    }
}
