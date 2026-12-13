package com.openggf.level;

import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestRunwayGrade {
    private record Step(int x, int y, int subX, int subY, int ground, int vx, int vy, int angle) { }

    @Test
    void samplingAWaitingLapCannotChangeNativeSlopeMotion() {
        var nativeRun = coast(false);
        assertTrue(nativeRun.stream().anyMatch(s -> s.vy() > 0));
        assertTrue(nativeRun.stream().anyMatch(s -> s.vy() < 0));
        var sampled = coast(true);
        for (int i = 0; i < sampled.size(); i++) assertEquals(nativeRun.get(i), sampled.get(i), "tick " + i);
    }

    @Test
    void theBankUsesThePlayersTopSolidBitAndRetainsThatPathThroughRewind() {
        HeadlessTestFixture.builder().withZoneAndAct(1, 0).withSkippedZoneIntro()
                .startPosition((short) 0x200, (short) 0x36C).startPositionIsCentre().build();
        var manager = GameServices.level();
        var player = manager.camera.getFocusedSprite();
        // The native $C048 cell on this Hydrocity ledge has no top on
        // the primary path. Both dictionaries contain the same shape.
        var cell = manager.getChunkDescAt((byte) 0, 0x3680, 0x380);
        assertNull(manager.getSolidTileForChunkDesc(cell, 0x0C));
        assertNotNull(manager.getSolidTileForChunkDesc(cell, 0x0E));
        player.setTopSolidBit((byte) 0x0E);
        var track = manager.runway;
        track.start(new LevelRunway.Recipe(0x3680, 32, 0, 0x800, 0x400, 0x380));
        assertNotNull(track.bank);
        assertEquals(0x380, track.bank.surface(0, player.getXRadius()));
        var state = track.capture();
        player.setTopSolidBit((byte) 0x0C);
        track.resetPhase();
        track.restore(state);
        assertNotNull(track.bank, "restore may precede the playable owner");
        assertEquals(0x380, track.bank.surface(0, player.getXRadius()));
    }

    @Test
    void rewindingTheMovingDeckRestoresItsFloorWithoutTileSupport() {
        // DEZ3_ScreenInit (sonic3k.asm:120291-120315) draws the walkway
        // on the second plane. The platform itself supports the runner.
        HeadlessTestFixture.builder().withZoneAndAct(23, 0).withSkippedZoneIntro()
                .startPosition((short) 0x230, (short) 0xCD).startPositionIsCentre().build();
        var track = GameServices.level().runway;
        track.start(new LevelRunway.Recipe(0x100, 128, 0, 0xA00, 0x880, 0xE0));
        assertNull(track.bank);
        int floor = track.standingFloor();
        assertTrue(floor > 0);
        var state = track.capture();
        track.resetPhase();
        track.restore(state);
        assertSame(state.phase().strip(), track.foregroundStrip());
        assertNull(track.bank);
        assertEquals(floor, track.standingFloor());
    }

    @Test
    void anImplicitExitRowUsesTheStandingSurfaceForBothLedges() {
        HeadlessTestFixture.builder().withZoneAndAct(2, 0).withSkippedZoneIntro()
                .startPosition((short) 0x2CD0, (short) 0xEBC).startPositionIsCentre().build();
        var level = GameServices.level();
        var track = level.runway;
        level.camera.getFocusedSprite().setAir(false);
        var implicit = new LevelRunway.Recipe(0x2E80, 128, 0x2B00, 0x3000, 0x2E00);
        track.start(implicit);
        var floor = track.standingFloor();
        int row = floor - Math.floorMod(floor, Chunk.CHUNK_HEIGHT);
        assertEquals(0xED0, row);
        var held = ledgeTiles(level, floor);
        track.resetPhase();
        track.start(new LevelRunway.Recipe(0x2E80, 128, 0x2B00, 0x3000, 0x2E00, row));
        var explicit = ledgeTiles(level, floor);
        assertEquals(32, explicit.size());
        assertTrue(explicit.stream().anyMatch(tile -> tile.patternId() != 0));
        assertEquals(explicit, held);
    }

    private static List<com.openggf.graphics.SpritePresentation.Tile> ledgeTiles(LevelManager level, int floor) {
        var ledge = new RunwayLedge(level, null, 0x2B00, floor);
        var frame = com.openggf.level.render.SpritePresentationRenderer.prepare(level.graphicsManager,
                0x2B00, floor - 160, () -> ledge.draw(level, 0x2B00, 0));
        return List.copyOf(frame.tiles());
    }

    private List<Step> coast(boolean sample) {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(2, 0).withSkippedZoneIntro()
                .startPosition((short) 0x2CD0, (short) 0xEBC).startPositionIsCentre().build();
        var manager = GameServices.level();
        var player = manager.camera.getFocusedSprite();
        // The Marble Garden 1 bank contains no straight long enough for a full stride.
        var track = manager.runway;
        track.start(new LevelRunway.Recipe(0x2E80, 128, 0x2B00, 0x3000, 0x2E00, 0xED0));
        var waiting = new HostedGameHandoff(GameId.S3K,
                new LevelRunway.Encounter(2, 1, 0x3C00, 0x73C, 6), 1, "sonic", world -> { });
        var result = new ArrayList<Step>();
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        int opportunities = 0;
        for (int tick = 0; tick < 480; tick++) {
            if (sample && waiting.departureStride(player)) opportunities++;
            fixture.stepFrame(false, false, false, true, false);
            if (sample && track.retainGround(manager.camera.getX(), 0xE20, null) != null) {
                low = Math.min(low, track.standingFloor());
                high = Math.max(high, track.standingFloor());
                assertEquals(0xED0 - 0xE20, track.displayedFloor(), "the visible row stays fixed through a dip");
            }
            result.add(new Step(player.getCentreX() + track.distance(), player.getCentreY(),
                    player.getXSubpixelRaw(), player.getYSubpixelRaw(), player.getGSpeed(),
                    player.getXSpeed(), player.getYSpeed(), player.getAngle()));
        }
        if (sample) {
            assertTrue(opportunities > 1, "the host deferred several eligible departures");
            assertTrue(high > low, "the retained scene crossed a dip");
        }
        assertTrue(track.distance() > 2 * track.sourcePeriod());
        return result;
    }
}
