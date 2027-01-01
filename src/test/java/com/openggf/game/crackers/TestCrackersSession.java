package com.openggf.game.crackers;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.game.common.LinkedCartridge;
import com.openggf.game.crackers.CrackersTerrain.Side;
import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.level.Block;
import com.openggf.level.Chunk;
import com.openggf.level.ChunkDesc;
import com.openggf.level.LevelConstants;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.util.ArrayList;

import static com.openggf.game.crackers.CrackersPad.*;
import static org.junit.jupiter.api.Assertions.*;

/** Run the production session, placement and sensor paths on small, synthetic data. */
class TestCrackersSession {
    private static final int PLACEMENTS = 0xD500;

    @Test
    void aSecondControllerOverridesTheDelayOnlyInTwoPlayerMode() throws IOException {
        var session = stage(example(), true);
        // Remove the fixture's repeated solid rows. This leaves room to
        // fall for the whole delay without hitting the edge of the map.
        for (var block : session.layers.foreground().blocks()) {
            block.fromSegaFormat(new byte[LevelConstants.BLOCK_SIZE_IN_ROM]);
        }
        session.first.y = session.second.y = 72 << 16;
        session.step(RIGHT | 0x10, LEFT);
        assertEquals(0, session.secondary());
        for (int i = 1; i < 16; i++) session.step(0, LEFT);
        assertEquals(0, session.secondary());
        session.step(0, LEFT);
        assertEquals(RIGHT | ACTION, session.secondary());
        assertTrue(session.second.vx > 0);
        session.step(0, LEFT);
        assertEquals(0, session.secondary());

        var pair = stage(example(), false);
        pair.step(RIGHT, LEFT);
        assertEquals(LEFT, pair.secondary());
        assertTrue(pair.second.left);
        var held = CrackersPad.sample(0x20, ACTION, false, false);
        assertTrue(held.action());
        assertFalse(held.actionPressed());
    }

    @Test
    void theLinkDistinguishesResistanceFromBeingPulledAlongTheFloorOrIntoTheAir() throws IOException {
        var rom = example();
        rom.put(0xCFD4 + 127, (byte) 255);
        var session = stage(rom, false);
        var a = session.first;
        var b = session.second;
        a.x = 200 << 16;
        b.x = 73 << 16;
        b.grounded = true;
        assertEquals(127, session.link.apply(a, b, true, false));
        assertEquals(0, a.pull);
        b.x -= 1 << 16;
        assertEquals(128, session.link.apply(a, b, true, false));
        assertEquals(8, a.pull);
        assertEquals(0, b.pull);
        assertEquals(8, b.speed);
        a.x = 400 << 16;
        assertEquals(328, session.link.apply(a, b, true, true));
        assertEquals(327 << 16, a.x);
        assertEquals(2048, b.pull);
        a.x = b.x;
        a.y = b.y - (128 << 16);
        session.link.apply(a, b, false, false);
        assertEquals(CrackersPlayer.State.FALL, b.state);
        assertTrue(b.vy < 0);
        assertTrue(a.vy > 0);
    }

    @Test
    void aSteepTetherUsesTheLowWordOfTheRiseWhenTheSlopeOverflows() throws IOException {
        var rom = example();
        for (int i = 0; i < 64; i++) rom.putShort(0x4220 + i * 2, (short) (i * 64));
        var link = stage(rom, false).link;
        assertEquals(63, link.angle(1, 255));
        assertEquals(1, link.angle(1, 256));
        // The low word of 527 << 8 is 15 << 8. That equals entry 60
        // in this table. Truncating the quotient instead would choose 31.
        assertEquals(61, link.angle(2, 527));
        assertEquals(0x80 - 61, link.angle(-2, 527));
        assertEquals(0x100 - 61, link.angle(2, -527));
    }

    @Test
    void aNegativeColumnCanStillSelectSolidGroundInALaterRow() {
        var cells = new byte[4 * 128];
        cells[511] = 1;
        var solid = new Block();
        solid.fromSegaFormat(new byte[LevelConstants.BLOCK_SIZE_IN_ROM]);
        solid.setChunkDesc(7, 2, new ChunkDesc(0xF000));
        var chunk = new Chunk();
        var map = new CrackersStage.Layer(128, 4, cells, 0, new byte[32],
                new Chunk[] {chunk}, new Block[] {new Block(), solid});
        var shapes = new byte[0x2100];
        shapes[0x1000 + 14] = 6;
        var profiles = RomByteReader.fromBytes(shapes);
        var terrain = new CrackersTerrain(new CrackersStage.Layers(map, map, profiles), profiles);
        assertEquals(1, terrain.sense(-2, 38, false, Side.FLOOR, true).correction());
        assertEquals(Side.FLOOR.miss, terrain.sense(-2, 166, false, Side.FLOOR, true).correction());
    }

    @Test
    void slopeSensorsSelectTheBankAndInvertTheProfileIndependentlyOfArt() {
        var chunk = new Chunk();
        chunk.setSolidTileAltIndex(0xF0);
        chunk.setSolidTileIndex(3);
        var block = new Block();
        block.fromSegaFormat(new byte[LevelConstants.BLOCK_SIZE_IN_ROM]);
        // One top-only profile, one fully solid profile.
        block.setChunkDesc(2, 2, new ChunkDesc(0x7000));
        var layer = new CrackersStage.Layer(1, 1, new byte[] {0}, 0, new byte[32],
                new Chunk[] {chunk}, new Block[] {block});
        var profiles = new byte[0x2100];
        profiles[0x1F00 + 14] = 5;
        profiles[0x20F0] = 0x20;
        profiles[0x1030 + 1] = 7;
        profiles[0x30 + 6] = 4;
        var data = RomByteReader.fromBytes(profiles);
        var terrain = new CrackersTerrain(new CrackersStage.Layers(layer, layer, data), data);
        assertEquals(new CrackersTerrain.Contact(2, 0xE0), terrain.sense(33, 38, false, Side.FLOOR, true));
        assertEquals(0, terrain.sense(33, 38, true, Side.FLOOR, true).correction());
        assertEquals(Side.RIGHT.miss, terrain.sense(33, 38, false, Side.RIGHT, false).correction());
        assertEquals(-2, terrain.sense(33, 38, true, Side.RIGHT, false).correction());
        assertEquals(Side.LEFT.miss, terrain.sense(-18, 38, false, Side.LEFT, false).correction());

        chunk.setPatternDesc(0, 0, new PatternDesc(0x2301));
        chunk.setPatternDesc(1, 0, new PatternDesc(0x2302));
        assertEquals(0x2301, CrackersScene.plane(layer, 32, 32).words()[0]);
        block.setChunkDesc(2, 2, new ChunkDesc(0x7400));
        assertEquals(0x2B02, CrackersScene.plane(layer, 32, 32).words()[0]);
    }

    @Test
    void onlyUpwardOverflowKeepsTheGroundSpeedOnLeavingAWall() throws IOException {
        var session = stage(example(), false);
        for (var block : session.layers.foreground().blocks()) {
            block.fromSegaFormat(new byte[LevelConstants.BLOCK_SIZE_IN_ROM]);
        }
        // Two wall exits in opposite directions, both accelerating past 16.
        session.first.angle = 0xC0;
        session.second.angle = 0x40;
        session.first.speed = session.second.speed = 0x1000;
        session.step(RIGHT, RIGHT);
        assertEquals(CrackersPlayer.State.FALL, session.first.state);
        assertEquals(CrackersPlayer.State.FALL, session.second.state);
        assertEquals(-16 << 16, session.first.vy);
        assertEquals(16 << 16, session.second.vy);
        assertEquals(0x100C, session.first.speed);
        assertEquals(0x1000, session.second.speed);
        session.step(RIGHT, RIGHT);
        assertEquals(0, session.first.speed);
    }

    @Test
    void theTwoPlayersCanCrossAPathSwitchInOppositeDirections() throws IOException {
        var rom = example();
        rom.position(PLACEMENTS).putShort((short) 160).putShort((short) 112)
                .putShort((short) 0x74).putShort((short) 0x20).putShort((short) -1);
        var session = stage(rom, false);
        session.step(0, 0);
        assertFalse(session.first.secondBank);
        assertTrue(session.second.secondBank);
        assertTrue(session.second.highPriority);
        session.second.x = 160 << 16;
        session.objects.update(session);
        assertFalse(session.second.secondBank);
        assertFalse(session.second.highPriority);
    }

    @Test
    void onlyTheFrontOfTheSpringLaunchesAndPenetrationKeepsSubpixels() throws IOException {
        // Leave space for the three spring mapping offsets at $4235E.
        var rom = ByteBuffer.allocate(0x42364).put(example().array());
        rom.position(PLACEMENTS).putShort((short) 160).putShort((short) 92)
                .putShort((short) 8).putShort((short) -1).putShort((short) -1);
        int entry = 0xD226 + 8;
        rom.putShort(entry + 30, (short) 16).putShort(entry + 36, (short) 8);
        var session = stage(rom, false);
        session.first.x = 160 << 16;
        session.first.y = (72 << 16) + 0x2345;
        session.objects.update(session);
        assertEquals((68 << 16) + 0x2345, session.first.y);
        assertEquals(-15 << 16, session.first.vy);
        assertEquals(CrackersPlayer.State.FALL, session.first.state);
        assertEquals(113, session.second.centreY());
        assertEquals(0, session.second.vy);
    }

    @Test
    void aNewSpringCanResumeTheAnimationDelayOfARetiredOne() throws IOException {
        var rom = ByteBuffer.allocate(0x42420).put(example().array());
        rom.position(PLACEMENTS);
        for (int x : new int[] {160, 1152}) {
            rom.putShort((short) x).putShort((short) 92).putInt(0x0008FFFF);
        }
        rom.putShort((short) -1);
        int entry = 0xD226 + 8;
        rom.putInt(entry + 10, 0x42400).putShort(entry + 30, (short) 16).putShort(entry + 36, (short) 8);
        // Rest, compression and extension have distinct synthetic tiles.
        for (int i = 0; i < 3; i++) {
            int map = 0x42400 + i * 6;
            rom.putShort(0x4235E + i * 2, (short) (map - 0x4235E));
            rom.putShort(map + 2, (short) (i + 1)).put(map + 5, (byte) 0xFF);
        }
        rom.putInt(0xE2A4, 0x06010602);
        var session = stage(rom, false);
        var sprites = new CrackersSprites(session.image.rom(), new Pattern[2048]);
        var pieces = new ArrayList<SpriteSatEntry>();
        session.first.x = 160 << 16;
        session.first.y = 72 << 16;
        session.objects.update(session);
        session.objects.append(session, sprites, pieces);
        assertEquals(2, pieces.getFirst().piece().firstPatternIndex());

        session.cameraX = 500;
        session.objects.update(session);
        session.cameraX = 1024;
        session.first.x = 1152 << 16;
        session.first.y = 72 << 16;
        session.first.vy = 0;
        session.objects.update(session);
        assertEquals(-15 << 16, session.first.vy);
        pieces.clear();
        session.objects.append(session, sprites, pieces);
        assertEquals(1, pieces.getFirst().piece().firstPatternIndex());
        for (int i = 0; i < 4; i++) session.objects.update(session);
        pieces.clear();
        session.objects.append(session, sprites, pieces);
        assertEquals(3, pieces.getFirst().piece().firstPatternIndex());
    }

    @Test
    void spikeHitScattersMirroredRingsImmediatelyAndRetiresThemOnExpiry() throws IOException {
        var rom = example();
        rom.position(PLACEMENTS).putShort((short) 160).putShort((short) 96)
                .putInt(0x00540000).putShort((short) -1);
        int entry = 0xD226 + 0x54;
        rom.putShort(entry + 30, (short) 16).putShort(entry + 36, (short) 16);
        rom.putShort(0x3F2A + 0x88 * 2, (short) -0x1000)
                .putShort(0x3F2A + 0xC8 * 2, (short) -0x3000);
        rom.put(0xE339, (byte) 0xFF);
        var session = stage(rom, false);
        session.first.x = (160 << 16) + 0xA000;
        session.first.y = 70 << 16;
        session.objects.update(session);
        assertEquals(CrackersPlayer.State.HURT, session.first.state);
        assertEquals(-5 << 16, session.first.vy);
        assertEquals(32, session.objects.ringCount());
        var pieces = new ArrayList<SpriteSatEntry>();
        session.objects.appendRings(session, new CrackersSprites(session.image.rom(), new Pattern[2048]), pieces);
        assertEquals(159, pieces.get(0).piece().x());
        assertEquals(161, pieces.get(1).piece().x());
        assertEquals(61, pieces.getFirst().piece().y());

        // Branch just after the hit. The second player can land on the
        // same spikes while the first scatter still owns 32 slots.
        var overlap = new CrackersSession(session);
        overlap.second.x = 160 << 16;
        overlap.second.y = 70 << 16;
        overlap.objects.update(overlap);
        assertEquals(CrackersPlayer.State.HURT, overlap.second.state);
        // The synthetic Speed Slider header has no Tower palette objects.
        // Of the 49 available slots, one belongs to the spikes.
        assertEquals(48, overlap.objects.ringCount());
        for (int i = 2; i < 254; i++) overlap.objects.update(overlap);
        assertEquals(48, overlap.objects.ringCount());
        overlap.objects.update(overlap);
        assertEquals(16, overlap.objects.ringCount());
        overlap.objects.update(overlap);
        assertEquals(0, overlap.objects.ringCount());

        for (int i = 1; i < 254; i++) session.objects.update(session);
        assertEquals(32, session.objects.ringCount());
        session.objects.update(session);
        assertEquals(0, session.objects.ringCount());
    }

    @Test
    void aNearbyPartnerIsCarriedThenMovesInTheSameStepAsTheThrow() throws IOException {
        var session = flatStage();
        session.second.x = session.first.x - (19 << 16);
        session.step(ACTION, 0);
        assertEquals(CrackersPlayer.State.CARRY, session.first.state);
        assertEquals(CrackersPlayer.State.WALK, session.second.state);
        session.step(ACTION, 0);
        assertEquals(CrackersPlayer.State.HELD, session.second.state);
        assertEquals(session.first.centreX() + 10, session.second.centreX());
        assertEquals(session.first.centreY() - 10, session.second.centreY());
        int heldX = session.second.x;
        session.step(RIGHT, 0);
        assertEquals(CrackersPlayer.State.WALK, session.first.state);
        assertEquals(CrackersPlayer.State.FALL, session.second.state);
        // Throw eight pixels. The old distance is still under 16, so
        // loc_C746 pushes the pair another pixel apart before the
        // partner gets its own update, including air drag and gravity.
        assertEquals(14, session.distance);
        assertEquals(0x7F000, session.second.vx);
        assertEquals(0x3800, session.second.vy);
        assertEquals(heldX + (8 << 16) + (1 << 16) + session.second.vx, session.second.x);
    }

    @Test
    void releasingDownLaunchesAChargeAndConsumesOneReleaseUpdate() throws IOException {
        var session = flatStage();
        session.step(DOWN | ACTION, 0);
        assertEquals(CrackersPlayer.State.CHARGE, session.first.state);
        session.step(DOWN, 0);
        assertEquals(0, session.first.speed);
        session.step(RIGHT, 0);
        assertEquals(CrackersPlayer.State.RELEASE, session.first.state);
        assertEquals(0x800, session.first.speed);
        int x = session.first.x;
        session.step(RIGHT, 0);
        assertEquals(CrackersPlayer.State.WALK, session.first.state);
        assertEquals(x, session.first.x);
        session.step(RIGHT, 0);
        assertEquals(x + (0x80C << 8), session.first.x);
    }

    @Test
    void slowReversalReplacesTheFirstPlayersPathButOnlyFlipsTheSecondPlayer() throws IOException {
        var session = flatStage();
        session.step(LEFT, LEFT);
        assertTrue(session.first.left && session.second.left);
        assertTrue(session.first.secondBank && session.first.highPriority);
        assertFalse(session.second.secondBank || session.second.highPriority);
        session.step(RIGHT, RIGHT);
        assertFalse(session.first.left || session.second.left);
        assertFalse(session.first.secondBank || session.first.highPriority);
    }

    @Test
    void sliderKeepsUnreplacedBackgroundRowsAndClampsAtTheTop() throws IOException {
        var rom = example();
        rom.putShort(0x9C4A + 2, (short) 84).putShort(0x9C4A + 14, (short) 544);
        var session = stage(rom, false);
        session.first.y = 313 << 16;
        session.finishUpdate(1);
        assertEquals(74, session.backY);
        assertEquals(41, session.backgroundTileY(9), "opening jump reveals the original bottom row");
        var snapshot = new CrackersSession(session);
        session.first.y = 335 << 16;
        session.finishUpdate(2);
        session.first.y = 313 << 16;
        session.finishUpdate(3);
        assertEquals(9, session.backgroundTileY(9), "scrolling back up replaces the top row");
        assertEquals(41, snapshot.backgroundTileY(9), "the history still owns the opening row");
        snapshot.first.y = 127 << 16;
        snapshot.finishUpdate(4);
        assertEquals(0, snapshot.backY);
    }

    @Test
    void timerFreezesThePairUntilANewSessionStarts() throws IOException {
        var session = stage(example(), false);
        session.ticks = 0xEFF;
        session.step(RIGHT, LEFT);
        assertFalse(session.finished());
        session.step(RIGHT, LEFT);
        assertEquals(CrackersSession.Result.TIME_UP, session.result);
        int x = session.first.x;
        session.step(LEFT, 0);
        assertEquals(x, session.first.x);
        assertEquals(0xF00, session.ticks);
    }

    @Test
    void jumpingAboveRowZeroUsesTheLastBlockDescriptorsInAFullWidthMap() {
        var first = new Block();
        var last = new Block();
        last.fromSegaFormat(new byte[LevelConstants.BLOCK_SIZE_IN_ROM]);
        last.setChunkDesc(0, 0, new ChunkDesc(0x0100));
        var map = new CrackersStage.Layer(128, 1, new byte[128], 0, new byte[32],
                new Chunk[] {new Chunk()}, new Block[] {first, last});
        var layers = new CrackersStage.Layers(map, map, RomByteReader.fromBytes(new byte[0x800]));
        assertSame(last, layers.terrainBlock(32, -16));
        assertSame(first, layers.terrainBlock(160, -16));
        assertFalse(layers.coversTerrain(32, -257));
        assertNull(layers.terrainBlock(32, -257));
    }

    @Test
    void theStoredLayoutCanEndBeforeTheLastPlayableRow() throws IOException {
        var session = stage(example(), false);
        var layers = session.layers;
        // This layout has one stored row of two blocks and capacity for
        // two rows. The next two indices come from one background word.
        layers.background().chunks()[0].setPatternDesc(0, 0, new PatternDesc(0x0100));
        assertSame(layers.foreground().blocks()[1], layers.terrainBlock(40, 144));
        assertSame(layers.foreground().blocks()[0], layers.terrainBlock(184, 144));
        session.first.y = session.second.y = 144 << 16;
        session.step(RIGHT, RIGHT);
        assertFalse(session.finished());
        assertEquals(1, session.ticks);
        assertNull(layers.terrainBlock(184, 256));
        layers.background().chunks()[0].setPatternDesc(0, 0, new PatternDesc(0x01FF));
        assertNull(layers.terrainBlock(184, 144));
    }

    @Test
    void leavingTheDecodedMapStopsThePreviewBeforeCoordinatesCanWrap() throws IOException {
        var session = stage(example(), false);
        session.first.y = session.second.y = 272 << 16;
        session.step(0, 0);
        assertEquals(CrackersSession.Result.OUTSIDE_MAP, session.result);
        int y = session.first.y;
        session.step(RIGHT, 0);
        assertEquals(y, session.first.y);
    }

    @Test
    void incorrectObservationsFailInsteadOfMovingThePlayers() throws IOException {
        var session = stage(dotImage(), false);
        var input = new BufferedReader(new StringReader(CrackersComparison.HEADER + "\n"
                + "8 0 48 0 0 0 0 1 " + "0 ".repeat(26) + "0\n"));
        var error = assertThrows(IOException.class, () -> CrackersComparison.verify(session, input));
        assertTrue(error.getMessage().contains("one.x"), error::getMessage);
        assertEquals((184 << 16) + (12 << 8), session.first.x);
        assertEquals(1, session.ticks);
    }

    @Test
    void theFirstStretchedArmUsesTheEndOfTheStarLineAndTheSecondUsesItsBody() {
        var tether = new CrackersSprites.Tether(0, 0, 0, 2, false);
        assertEquals(2, tether.armOffset(false, 0));
        assertEquals(-2, tether.armOffset(true, 0));
        var shifted = new CrackersSprites.Tether(0, 16, 0, 2, false);
        assertEquals(-2, shifted.armOffset(false, 16));
        assertEquals(2, shifted.armOffset(true, 16));
    }

    @Test
    void aRawSpriteLoadsForBothPlayersAndMirrorsWithinItsPiece() throws IOException {
        var image = image(dotImage());
        var session = new CrackersSession(image, CrackersStage.SPEED_SLIDER, false);
        var scene = new CrackersScene(session);
        int[] initial = scene.pixels(DisplayColorExpansion.FULL);
        int dot = 110 * 320 + 180;
        assertEquals(0xFF0000, initial[dot]);
        assertEquals(initial[dot], initial[dot - 48]);
        assertNotEquals(initial[dot], initial[dot + 7]);
        session.first.flips = 8;
        int[] flipped = scene.pixels(DisplayColorExpansion.FULL);
        assertEquals(initial[dot], flipped[dot + 7]);
        assertEquals(initial[dot + 7], flipped[dot]);
        assertEquals(initial[dot - 48], flipped[dot - 48]);
    }

    @Test
    void theBodyAndTailHideOneUpdateBeforeTheArmAtTheLeftMargin() throws IOException {
        var session = stage(dotImage(), false);
        var sprites = new CrackersSprites(session.image.rom(), new Pattern[2048]);
        var pieces = new ArrayList<SpriteSatEntry>();
        // Both centres are far enough left that their dots would wrap
        // onto the right of the picture if the bodies were submitted.
        session.cameraX = 384;
        session.first.markVisibleArea(session.cameraX, 0);
        session.second.markVisibleArea(session.cameraX, 0);
        session.advance(1);
        sprites.append(session, pieces);
        assertEquals(10, pieces.size()); // Two previous arms and eight stars.
        var copy = new CrackersSession(session);
        copy.advance(2);
        pieces.clear();
        sprites.append(copy, pieces);
        assertEquals(8, pieces.size());
        copy.first.markVisibleArea(0, 0);
        copy.second.markVisibleArea(0, 0);
        copy.advance(3);
        pieces.clear();
        sprites.append(copy, pieces);
        assertEquals(11, pieces.size()); // Two returning bodies, the tail and eight stars.
    }

    @Test
    void anOffscreenSpringCannotMaskLaterSpritesOnTheSameLine() {
        var rom = image(dotImage()).rom();
        var sprites = new CrackersSprites(rom, new Pattern[2048]);
        var pieces = new ArrayList<SpriteSatEntry>();
        // The left edge is four pixels before the anchor. Both sides
        // of the wrapping range can otherwise land on the mask column.
        sprites.mapping(pieces, 0x1600, -124, 96, 0, 0);
        sprites.mapping(pieces, 0x1600, 388, 96, 0, 0);
        sprites.mapping(pieces, 0x1600, 4, 96, 0, 0);
        assertEquals(-127, pieces.get(0).piece().x());
        assertEquals(-127, pieces.get(1).piece().x());
        assertEquals(0, pieces.get(2).piece().x());
    }

    @Test
    void finishingBeforeTheNextDrawKeepsTheLastAdmittedSpritePositions() throws IOException {
        var session = stage(dotImage(), false);
        var scene = new CrackersScene(session);
        session.ticks = 0xEFF;
        scene.step(0, 0);
        int[] last = new CrackersScene(session).pixels(DisplayColorExpansion.FULL);
        session.first.x += 12 << 16;
        scene.step(0, 0);
        assertEquals(CrackersSession.Result.TIME_UP, session.result);
        assertArrayEquals(last, scene.pixels(DisplayColorExpansion.FULL));
        assertFalse(java.util.Arrays.equals(last, new CrackersScene(session).pixels(DisplayColorExpansion.FULL)));
    }

    static ByteBuffer dotImage() {
        var rom = example();
        // Body, second player's tail and both arms share one synthetic
        // frame. A single red dot identifies the top-left pixel of the tile.
        for (int i = 0; i < 2; i++) {
            int arm = i == 0 ? 0xB7E0 : 0xBBF6;
            rom.putInt(arm, 0x1400).putInt(arm + 6, 0x1600).putInt(arm + 12, 0x16A0);
            rom.putInt(0xC86A + 4 * i, 0x1400).putInt(0xC8AA + 4 * i, 0x1600).putInt(0xC88A + 4 * i, 0x16A0);
        }
        rom.position(0x1600).putShort((short) 0xFE).putShort((short) 0x69C).putShort((short) 0xFCFF);
        rom.position(0x16A0).putShort((short) 0x1000).putInt(0x97002800)
                .putShort((short) 0xD380).putShort((short) -1);
        rom.put(0x5000, (byte) 0x10).putShort(0x898A, (short) 0x000E);
        return rom;
    }

    @Test
    void aPickupConsumesTheBrakeBeforeTheDelayedPartnerMoves() throws IOException {
        for (boolean near : new boolean[]{true, false}) {
            var session = flatStage(true);
            session.second.x = session.first.x - ((near ? 19 : 40) << 16);
            session.second.speed = 0x500;
            session.step(RIGHT | ACTION, 0);
            assertEquals(near ? CrackersPlayer.State.CARRY : CrackersPlayer.State.JUMP, session.first.state);
            assertEquals(near ? 0x4F0 : 0, session.second.speed,
                    "Only an unconsumed action stops the following partner");
        }
    }

    private static CrackersSession flatStage() throws IOException {
        return flatStage(false);
    }

    private static CrackersSession flatStage(boolean following) throws IOException {
        var session = stage(example(), following);
        // A flat, fully solid top at Y 96 on both paths.
        for (var block : session.layers.foreground().blocks()) {
            block.fromSegaFormat(new byte[LevelConstants.BLOCK_SIZE_IN_ROM]);
            for (int x = 0; x < 8; x++) block.setChunkDesc(x, 6, new ChunkDesc(0xF000));
        }
        session.first.y = (95 - session.first.radiusY) << 16;
        session.second.y = (95 - session.second.radiusY) << 16;
        return session;
    }

    private static ByteBuffer example() {
        var rom = TestCrackersProbe.example();
        rom.putInt(0x8C20, PLACEMENTS).putShort(PLACEMENTS, (short) -1);
        rom.putShort(0xCFD0, (short) 128).putShort(0xCFD2, (short) 127);
        rom.putShort(0x3F2A + 64 * 2, (short) 0x4000);
        rom.putShort(0x3F2A + 192 * 2, (short) -0x4000);
        return rom;
    }

    private static CrackersSession stage(ByteBuffer rom, boolean following) throws IOException {
        return new CrackersSession(image(rom), CrackersStage.SPEED_SLIDER, following);
    }

    static LinkedCartridge image(ByteBuffer rom) {
        return new LinkedCartridge(LinkedCartridge.Revision.CRACKERS,
                RomByteReader.fromBytes(rom.array()), RomFingerprint.of(rom.array()), false);
    }
}
