package com.openggf.tests.trace.runs;

import com.openggf.GameLoop;
import com.openggf.game.GameServices;
import com.openggf.level.NativeLevelLoadAccess;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.TraceFixtureRoot;
import com.openggf.trace.TraceRunManifest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Replays a complete native S3K run before installation. Supply openggf.probe.run,
 * optionally openggf.probe.movie for a shared BK2 and openggf.probe.polls for a
 * new CSV. The December 2026 Hydrocity investigation needed to distinguish an
 * unconsumed pause input from drift at a later level load. Samples describe
 * production steps, including waits. They never enter the replay or its verdict.
 */
@RequiresRom(SonicGame.SONIC_3K)
class S3kNativeRunProbe extends AbstractRunChainTest {
    private PrintWriter polls;

    @Test
    void completeNativeRun() throws Exception {
        String source = System.getProperty("openggf.probe.run");
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Set openggf.probe.run to a native S3K run directory");
        }
        Path run = Path.of(source).toAbsolutePath().normalize();
        var manifest = TraceRunManifest.load(TraceFixtureRoot.resolve(run).resolve("run_manifest.json"));
        assertEquals("s3k", manifest.game());
        String output = System.getProperty("openggf.probe.polls");
        if (output == null) {
            assertCompleteCampaignReplay(run);
            return;
        }
        try (var writer = new PrintWriter(Files.newBufferedWriter(Path.of(output),
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) {
            polls = writer;
            writer.println("poll,next,zone,act,level,vint,paused,sourcePending,postPending,rings,"
                    + "x,y,vx,vy,ground,xSub,ySub,angle,air,rolling,"
                    + "partnerX,partnerY,partnerVx,partnerVy,partnerGround,"
                    + "partnerXSub,partnerYSub,partnerAngle,partnerAir,partnerRolling,movingRings");
            assertCompleteCampaignReplay(run);
            if (writer.checkError()) throw new IOException("Failed writing " + output);
        } finally {
            polls = null;
        }
    }

    @Override
    protected Path resolveRunBk2(Path run, String name) throws IOException {
        String shared = System.getProperty("openggf.probe.movie");
        if (shared == null) return super.resolveRunBk2(run, name);
        Path movie = Path.of(shared);
        if (!Files.isRegularFile(movie) || !movie.getFileName().toString().equals(name)) {
            throw new IOException("Expected the named movie " + name + " at " + movie);
        }
        return movie;
    }

    @Override
    void stepEngineFrame(GameLoop loop) {
        if (polls == null) {
            super.stepEngineFrame(loop);
            return;
        }
        int poll = GameServices.playbackDebug().getCursorFrame();
        boolean before = NativeLevelLoadAccess.isPending(GameServices.level());
        super.stepEngineFrame(loop);
        var level = GameServices.level();
        var lead = GameServices.camera().getFocusedSprite();
        var partners = GameServices.sprites().getSidekicks();
        polls.println(poll + "," + GameServices.playbackDebug().getCursorFrame()
                + "," + level.getRomZoneId() + "," + level.getCurrentAct() + "," + level.getFrameCounter()
                + "," + level.getObjectManager().getVblaCounter() + "," + GameServices.gameState().isGamePaused()
                + "," + before + "," + NativeLevelLoadAccess.isPending(level)
                + "," + (lead == null ? "" : lead.getRingCount()) + "," + sample(lead)
                + "," + sample(partners.isEmpty() ? null : partners.getFirst())
                + "," + movingRings());
    }

    // Emit a group of seven words per moving slot. Preserve the native
    // unsigned positions and 16-bit fractions alongside signed velocities.
    private static String movingRings() {
        var fields = new StringBuilder();
        var objects = GameServices.level().getObjectManager();
        for (var ring : objects.activeObjectsOfType(LostRingObjectInstance.class)) {
            if (!ring.isLostRingCollectible() || ring.isCollected()) continue;
            if (!fields.isEmpty()) fields.append(' ');
            fields.append(ring.getSlotIndex()).append(' ')
                    .append(ring.getX() & 0xffff).append(' ').append(ring.getY() & 0xffff).append(' ')
                    .append((short) ring.getXVelForTest()).append(' ').append((short) ring.getYVelForTest()).append(' ')
                    .append((ring.getXSubpixelForTest() & 0xff) << 8).append(' ')
                    .append((ring.getYSubpixelForTest() & 0xff) << 8);
        }
        return fields.toString();
    }

    private static String sample(AbstractPlayableSprite sprite) {
        if (sprite == null) return ",".repeat(9);
        return sprite.getCentreX() + "," + sprite.getCentreY()
                + "," + sprite.getXSpeed() + "," + sprite.getYSpeed() + "," + sprite.getGSpeed()
                + "," + sprite.getXSubpixelRaw() + "," + sprite.getYSubpixelRaw()
                + "," + (sprite.getAngle() & 0xFF)
                + "," + (sprite.getAir() ? 1 : 0) + "," + (sprite.getRolling() ? 1 : 0);
    }
}
