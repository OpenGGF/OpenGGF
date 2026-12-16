package com.openggf.tests.trace;

import com.openggf.game.GameServices;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.trace.TraceCharacterState;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.zip.GZIPOutputStream;

/**
 * Observe standalone S3K gameplay at the existing binder call. Does not read a
 * reference or supply game input. Origin: December 2026 release audit.
 * Use one test fork and a fresh -Daudit.sink=PATH in a disposable checkout.
 * See tools/bizhawk/README.md for the two call sites and the offline comparison.
 */
final class SpillSampleAudit {
    private static DataOutputStream out;
    private static int samples;

    private SpillSampleAudit() {}

    static void sample(String name, int frame, int comparisonFrame, int rings,
                       TraceCharacterState lead, TraceCharacterState partner) throws IOException {
        if (out == null) {
            Path file = Path.of(System.getProperty("audit.sink"));
            out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(
                    Files.newOutputStream(file, StandardOpenOption.CREATE_NEW))));
            out.writeUTF("OpenGGF-Spill-1");
        }
        var level = GameServices.level();
        var objects = level.getObjectManager();
        out.writeUTF(name);
        out.writeInt(frame);
        out.writeInt(comparisonFrame);
        out.writeInt(objects.getVblaCounter());
        out.writeInt(level.getFrameCounter());
        out.writeInt(rings);
        actor(lead);
        actor(partner);
        for (var ring : objects.activeObjectsOfType(LostRingObjectInstance.class)) {
            out.writeShort(ring.getSlotIndex());
            out.writeShort(ring.getX());
            out.writeShort(ring.getY());
            out.writeShort(ring.getXVelForTest());
            out.writeShort(ring.getYVelForTest());
            out.writeShort(ring.getPhaseOffset());
            out.writeByte(!ring.isLostRingCollectible() ? 2 : ring.isCollected() ? 1 : 0);
            // Position is 24.8 here. The integer part was recorded above.
            out.writeByte(ring.getXSubpixelForTest());
            out.writeByte(ring.getYSubpixelForTest());
        }
        out.writeShort(Short.MIN_VALUE);
        samples++;
    }

    private static void actor(TraceCharacterState p) throws IOException {
        if (p == null || !p.present()) {
            out.writeBoolean(false);
            return;
        }
        out.writeBoolean(true);
        out.writeShort(p.x());
        out.writeShort(p.y());
        out.writeShort(p.xSub());
        out.writeShort(p.ySub());
        out.writeShort(p.xSpeed());
        out.writeShort(p.ySpeed());
        out.writeShort(p.gSpeed());
        out.writeByte(p.angle());
        out.writeBoolean(p.air());
        out.writeBoolean(p.rolling());
        out.writeShort(p.routine());
        out.writeShort(p.statusByte());
    }

    static void finish() throws IOException {
        if (out == null) throw new IOException("No gameplay samples");
        try (DataOutputStream stream = out) {
            stream.writeUTF("");
            stream.writeInt(samples);
        } finally {
            out = null;
            samples = 0;
        }
    }
}
