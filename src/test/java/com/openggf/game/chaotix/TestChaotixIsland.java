package com.openggf.game.chaotix;

import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.data.RomByteReader;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;

import static com.openggf.game.chaotix.ChaotixIsland.STAGE;
import static com.openggf.game.chaotix.ChaotixPad.*;
import static com.openggf.game.chaotix.ChaotixSensors.Side.FLOOR;
import static com.openggf.game.chaotix.ChaotixSensors.Side.forAngle;
import static org.junit.jupiter.api.Assertions.*;

class TestChaotixIsland {
    @Test
    void replaysPhysicalPadsAndRejectsAChangedResultMissingPollOrExtraRow() throws IOException {
        // Empty air, quarter-pixel gravity, both players on the next Y
        // repetition. One standing ring is at P1, no player input at launch.
        String run = """
                spin 100 65534
                start 100 65535 0
                102 0 0 0 128 1 0 0 8 12058624 15745024 0 16384 0 0 0 128 16 18 0 512 2058 256 256 43384838 0 0 1 0 8 8912896 15745024 0 16384 0 0 0 0 16 18 0 0 2058 256 256 43384838 0 0 1 0
                end 3 1
                """;
        assertTrue(replay(run).contains("Matched 1 controller"));
        var x = assertThrows(IOException.class, () -> replay(run.replace("12058624", "12058625")));
        assertTrue(x.getMessage().contains("P1 x"));
        assertThrows(IOException.class, () -> replay(run.replace("102 0 0", "102 0 8")));
        assertThrows(IOException.class, () -> replay(run.replace("102 0 0", "102 1 0")));
        assertThrows(IOException.class, () -> replay(run.replace("end 3 1", "")));
        assertThrows(IOException.class, () -> replay(run + "end 3 1\n"));
    }

    @Test
    void delayLineIsIndependentAndRecallSpendsTenRingsOnlyOnAPress() throws IOException {
        var stage = island();
        stage.spin();
        stage.start(0);
        stage.step(RIGHT);
        assertEquals(1 << 12, stage.first.vx);
        assertEquals(0, stage.second.vx);
        for (int i = 0; i < 15; i++) stage.step(0);
        assertEquals(0, stage.second.pad.current);
        stage.step(0);
        assertEquals(RIGHT, stage.second.pad.current);
        assertEquals(1, stage.objects.balance);
        stage.step(RECALL);
        stage.step(RECALL);
        assertEquals(-9, stage.objects.balance);
        assertEquals(ChaotixPlayer.RECALLING, stage.second.routine);
        assertEquals(248, stage.second.scale);
        assertTrue(stage.second.layer < stage.first.layer);
    }

    @Test
    void simultaneousContactCollectsOneRingAndStartsOneCameraLock() throws IOException {
        var stage = island();
        stage.spin();
        stage.start(0);
        stage.second.x = stage.first.x;
        stage.step(0);
        assertEquals(1, stage.objects.balance);
        assertFalse(stage.objects.cleared());
        stage.first.x = stage.second.x = 260 << 16;
        stage.step(0);
        assertTrue(stage.objects.cleared());
        assertEquals(0, stage.finishTicks);
        stage.step(RIGHT);
        assertEquals(1, stage.finishTicks);
        stage.step(LEFT);
        assertEquals(0, stage.first.pad.current);
        assertEquals(0, stage.second.pad.current);
        assertEquals(1, stage.objects.balance);
    }

    @Test
    void breakingAMonitorBouncesOnlyAboveTheDiagonalAndAwardsOnePairOfShoes() throws IOException {
        for (int dx : new int[] {21, 22}) {
            var stage = island();
            var a = stage.first;
            var b = stage.second;
            // Attack the same monitor with both characters. At exactly
            // 22 by 22 pixels the attack is a side hit, with no rebound.
            for (var player : new ChaotixPlayer[] {a, b}) {
                player.x = (400 - dx) << 16;
                player.y = (240 - 22) << 16;
                player.width = 8;
                player.height = 10;
                player.status = 16;
                player.vy = 0x18000;
            }
            stage.objects.step(a, b, 0, 128);
            assertEquals(dx == 22 ? 0x18000 : -0x1C000, a.vy);
            assertEquals(1200, a.shoes);
            assertTrue(a.showShoes());
            assertEquals(0, b.shoes);
            stage.objects.step(a, b, 900, 128);
            stage.objects.step(a, b, 0, 128);
            assertEquals(1200, a.shoes);
            assertEquals(0, b.shoes);
        }
    }

    @Test
    void wrappingRebasesThePreviousCameraBeforeTheRingsAreDrawn() throws IOException {
        var stage = island();
        stage.spin();
        stage.start(0);
        stage.step(0);
        int oldCamera = stage.cameraY;
        // Move far enough above this repetition to clear the camera dead zone.
        stage.first.y = stage.second.y = (oldCamera + 112 - 24) << 16;
        stage.step(0);
        assertEquals(oldCamera + stage.view.wrapHeight(), stage.ringCameraY);
        assertEquals(stage.ringCameraY - 16, stage.cameraY);
    }

    @Test
    void floorProbesReadSeparateBanksAndHonorTheInclusiveFloorBoundary() throws IOException {
        var data = TestChaotixTerrain.cartridge(STAGE);
        data.put(0x22D000 + 2 * 16 + 3, (byte) 6).put(0x22D000 + 4 * 16 + 3, (byte) 12);
        data.put(0x22E000 + 2, (byte) 8).put(0x22E000 + 4, (byte) 16);
        var rom = RomByteReader.fromBytes(data.array());
        var terrain = new ChaotixSensors(rom, ChaotixMap.read(rom, STAGE), STAGE);
        assertEquals(FLOOR, forAngle(32));
        assertEquals(ChaotixSensors.Side.LEFT, forAngle(33));
        assertEquals(new ChaotixSensors.Hit(0, 8, 3), terrain.sense(3, 5, false, FLOOR, true));
        assertEquals(new ChaotixSensors.Hit(-6, 16, 3), terrain.sense(3, 5, true, FLOOR, true));
    }

    @Test
    void jumpGrabAndRecallRemainDistinctOnTheSharedController() {
        var polls = new Polls(false);
        assertEquals(LEFT | RECALL, polls.sample(pad(InputActionMasks.ACTION_A)));
        assertEquals(LEFT | HOLD, polls.sample(pad(InputActionMasks.ACTION_B)));
        assertEquals(LEFT | JUMP, polls.sample(pad(InputActionMasks.ACTION_C)));
        assertEquals(LEFT, polls.sample(pad(InputActionMasks.ACTION_X)));
    }

    @Test
    void palKeepsATapAndReleasesAGrabOnTheNextAdmittedPoll() {
        var clock = new Polls(true);
        int action = InputActionMasks.ACTION_C;
        assertEquals(Polls.SKIP, clock.sample(PlayerInputState.of(RIGHT, RIGHT, action, action, true, true)));
        assertEquals(RIGHT | JUMP | Polls.START, clock.sample(PlayerInputState.neutral()));
        for (int i = 0; i < 4; i++) {
            assertEquals(LEFT | HOLD, clock.sample(pad(InputActionMasks.ACTION_B)));
        }
        assertEquals(Polls.SKIP, clock.sample(pad(InputActionMasks.ACTION_B)));
        assertEquals(0, clock.sample(PlayerInputState.neutral()));
    }

    private static PlayerInputState pad(int action) {
        return PlayerInputState.of(ChaotixPad.LEFT, 0, action, 0, false, false);
    }

    private static String replay(String data) throws IOException {
        return new ChaotixReplay(island()).compare(new BufferedReader(new StringReader(data)));
    }

    // Artificial stage with a single pose per character. Use the real ROM
    // readers, camera, objects, controller histories and movement owners.
    private static ChaotixIsland island() throws IOException {
        ByteBuffer b = TestChaotixTerrain.cartridge(STAGE);
        b.putShort(0x211004, (short) 3);
        b.putShort(0x240006, (short) 800).putShort(0x24000A, (short) 512);
        b.putInt(0x4EEA + 4 * STAGE.attraction(), 0x88A000);
        b.putInt(0xA004, 0x88A010).putInt(0xA010, 0x88A020).putInt(0xA020, 0x88A100);
        b.position(0xA100);
        b.putShort((short) 184).putShort((short) 240).putInt(0x00240100);
        b.putShort((short) 260).putShort((short) 240).putInt(0x03140002);
        b.putShort((short) 400).putShort((short) 240).putInt(0x010C0001);
        b.putShort((short) -1);
        for (int character : new int[] {ChaotixCharacter.MIGHTY, ChaotixCharacter.KNUCKLES}) {
            b.putInt(0xBE58 + 4 * character, 0x886600);
            b.putInt(0x228F56 + 4 * character, 0x952000);
            b.putInt(0x228F76 + 4 * character, 0x2960000);
        }
        b.putShort(0x6604, (short) 0x1000).putInt(0x660A, 0x4000);
        b.putShort(0x252000 + ChaotixCharacter.ROLL, (short) 0x100);
        b.putShort(0x260000, (short) 4).putShort(0x260004, (short) 0x080A);
        return new ChaotixIsland(RomByteReader.fromBytes(b.array()), new ChaotixLink(100, 175, ignored -> 8));
    }
}
