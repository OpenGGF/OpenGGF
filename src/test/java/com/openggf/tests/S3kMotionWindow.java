package com.openggf.tests;

import com.openggf.game.GameServices;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.trace.TraceCharacterState;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compare an uninterrupted stretch of ordinary play to S3kRouteProbe's cartridge samples.
 * Read the initial state and every completed pad once, outside any local rewind trials.
 * See tools/bizhawk/README.md to reproduce the reference or locate a differing row.
 */
public final class S3kMotionWindow {
    private final String name;
    private final int first;
    private final int length;
    private final boolean partner;
    private final String reference;
    private final MessageDigest digest;
    private final ByteBuffer sample;
    private final boolean showRows;
    private int count;

    public S3kMotionWindow(String name, int first, int length, boolean partner, String reference) {
        this.name = name;
        this.first = first;
        this.length = length;
        this.partner = partner;
        this.reference = reference;
        sample = ByteBuffer.allocate(partner ? 40 : 20);
        showRows = name.equals(System.getProperty("openggf.motion.show"));
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public void observe(int row) {
        if (count == length) return;
        assertEquals(first + count, row, name);
        sample.clear();
        var sprites = GameServices.sprites();
        recordPlayer(sprites.getMainPlayable());
        if (partner) recordPlayer(sprites.getSidekicks().getFirst());
        digest.update(sample.array());
        if (showRows) System.out.println("MOTION " + row + " " + HexFormat.of().formatHex(sample.array()));
        count++;
    }

    private void recordPlayer(AbstractPlayableSprite player) {
        var c = TraceCharacterState.fromSprite(player);
        assertTrue(c.present(), name);
        // Ten big-endian words per actor, including both 16-bit fractions.
        sample.putShort((short) c.x()).putShort((short) c.y())
                .putShort((short) c.xSub()).putShort((short) c.ySub())
                .putShort((short) c.xSpeed()).putShort((short) c.ySpeed()).putShort((short) c.gSpeed())
                .putShort((short) (c.air() ? 1 : 0)).putShort((short) (c.rolling() ? 1 : 0))
                .putShort((short) (c.angle() & 0xff));
    }

    public void verify() {
        assertEquals(length, count, name + " sample count");
        assertEquals(reference, HexFormat.of().formatHex(digest.digest()),
                () -> name + " movement differs. Inspect with -Dopenggf.motion.show=" + name);
    }
}
