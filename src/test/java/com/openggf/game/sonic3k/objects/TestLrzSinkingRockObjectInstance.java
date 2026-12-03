package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code Obj_LRZSinkingRock} (sonic3k.asm:87944-87987, ROM {@code $4279E}).
 *
 * <p>Every expectation here is the routine's own arithmetic or a byte of the ROM's
 * {@code SineTable} ({@code Levels/Misc/sine.bin}, read out for the four angles asserted below),
 * not a value taken from a trace or from {@link com.openggf.physics.TrigLookupTable}.
 */
class TestLrzSinkingRockObjectInstance {

    private static final int OBJECT_ID = Sonic3kObjectIds.LBZ_RIDE_GRAPPLE;
    private static final int BASE_X = 0x04F8;
    private static final int BASE_Y = 0x0543;

    @BeforeEach
    void makeRockVisible() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 0x1000, 0x1000, 0);
    }

    @AfterEach
    void clearCameraBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    /** {@code move.w #$1B,d1 / #$10,d2 / #$11,d3} (sonic3k.asm:87980-87982). */
    @Test
    void solidParamsAreTheRoutineArguments() {
        LrzSinkingRockObjectInstance rock = rock();
        assertEquals(0x1B, rock.getSolidParams().halfWidth(), "d1");
        assertEquals(0x10, rock.getSolidParams().airHalfHeight(), "d2");
        assertEquals(0x11, rock.getSolidParams().groundHalfHeight(), "d3");
    }

    /** {@code move.w y_pos(a0),$46(a0)} (:87950); act 1 keeps {@code mapping_frame} 0 (:87954). */
    @Test
    void initLatchesThePlacedYAndActOneMappingFrame() {
        LrzSinkingRockObjectInstance rock = rock();
        assertEquals(BASE_Y, rock.baseY());
        assertEquals(0, rock.mappingFrame());
        assertEquals(0, rock.angle());
        assertEquals(BASE_Y, rock.getCentreY(), "sin(0) = 0, so the rock starts on its placed Y");
    }

    /**
     * {@code loc_427F8} (:87970-87973): a standing player raises {@code $2E} by one a frame and
     * {@code cmpi.b #$40} stops it there. The standing bit is the one the PREVIOUS frame's
     * {@code SolidObjectFull} left, so the first update after a contact is the first rise.
     */
    @Test
    void standingRaisesTheAngleOneAFrameAndStopsAtFortyHex() {
        ObjectManager objects = manager();
        LrzSinkingRockObjectInstance rock = objects.createDynamicObject(TestLrzSinkingRockObjectInstance::rock);
        TestablePlayableSprite player = standingPlayer();

        for (int frame = 1; frame <= 0x40; frame++) {
            standAndUpdate(objects, rock, player, frame);
            assertEquals(frame, rock.angle(), "angle after " + frame + " standing frames");
        }
        for (int frame = 0x41; frame <= 0x50; frame++) {
            standAndUpdate(objects, rock, player, frame);
            assertEquals(0x40, rock.angle(), "the angle is clamped at $40");
        }
    }

    /**
     * {@code loc_427E2} (:87965-87968): with no standing bit the angle counts back down and
     * {@code tst.b} stops it at zero rather than wrapping to {@code $FF}.
     */
    @Test
    void releasingLowersTheAngleBackToZeroWithoutWrapping() {
        ObjectManager objects = manager();
        LrzSinkingRockObjectInstance rock = objects.createDynamicObject(TestLrzSinkingRockObjectInstance::rock);
        TestablePlayableSprite player = standingPlayer();

        for (int frame = 1; frame <= 10; frame++) {
            standAndUpdate(objects, rock, player, frame);
        }
        assertEquals(10, rock.angle());

        objects.solidContacts().releaseObjectStandingLatchForAllPlayers(rock);
        for (int frame = 11; frame <= 20; frame++) {
            rock.update(frame, player);
            assertEquals(20 - frame, rock.angle(), "angle after " + (frame - 10) + " idle frames");
        }
        for (int frame = 21; frame <= 25; frame++) {
            rock.update(frame, player);
            assertEquals(0, rock.angle(), "the angle is clamped at zero");
        }
    }

    @Test
    void anAdditionalSidekickCanStillSinkTheRock() {
        TestablePlayableSprite nativeSidekick = standingPlayer();
        TestablePlayableSprite extraSidekick = standingPlayer();
        ObjectManager objects = new TestObjectServices()
                .withSidekicks(List.of(nativeSidekick, extraSidekick))
                .withIsolatedObjectManager().objectManager();
        LrzSinkingRockObjectInstance rock = objects.createDynamicObject(TestLrzSinkingRockObjectInstance::rock);
        objects.forceRidingObjectForBootstrap(extraSidekick, rock);
        assertTrue(objects.hasObjectStandingBit(extraSidekick, rock));

        rock.update(1, null);

        assertEquals(1, rock.angle());
    }

    /**
     * {@code loc_42804} (:87975-87979): {@code GetSineCosine} then {@code asr.w #3} then a word add
     * onto {@code $46(a0)}. The four sine values are ROM bytes: {@code sine.bin} holds
     * {@code $0000}, {@code $0061}, {@code $00B5} and {@code $0100} at angles 0, {@code $10},
     * {@code $20} and {@code $40}, which the arithmetic shift turns into 0, 12, 22 and 32 pixels.
     */
    @Test
    void yPositionIsTheBasePlusTheRomSineOverEight() {
        int[][] cases = {{0x00, 0}, {0x10, 12}, {0x20, 22}, {0x40, 32}};
        for (int[] testCase : cases) {
            ObjectManager objects = manager();
            LrzSinkingRockObjectInstance rock = objects.createDynamicObject(TestLrzSinkingRockObjectInstance::rock);
            TestablePlayableSprite player = standingPlayer();
            for (int frame = 1; frame <= testCase[0]; frame++) {
                standAndUpdate(objects, rock, player, frame);
            }
            assertEquals(testCase[0], rock.angle());
            assertEquals(BASE_Y + testCase[1], rock.getCentreY(),
                    "angle $" + Integer.toHexString(testCase[0]));
        }
    }

    /** {@code move.w #$280,priority(a0)} and a clear priority bit (:87946, :87949). */
    @Test
    void renderStateIsTheInitWrites() {
        LrzSinkingRockObjectInstance rock = rock();
        assertEquals(0x10, rock.getOnScreenHalfWidth(), "width_pixels");
        assertEquals(0x10, rock.getOnScreenHalfHeight(), "height_pixels");
        org.junit.jupiter.api.Assertions.assertFalse(rock.isHighPriority(),
                "make_art_tile($0D3,2,0) leaves the priority bit clear");
    }

    private static LrzSinkingRockObjectInstance rock() {
        return new LrzSinkingRockObjectInstance(
                new ObjectSpawn(BASE_X, BASE_Y, OBJECT_ID, 0, 0, false, 0));
    }

    private static TestablePlayableSprite standingPlayer() {
        TestablePlayableSprite player = new TestablePlayableSprite("sonic",
                (short) BASE_X, (short) (BASE_Y - 0x11));
        player.setCentreX((short) BASE_X);
        player.setAirForTest(false);
        return player;
    }

    static void standAndUpdate(ObjectManager objects, LrzSinkingRockObjectInstance rock,
                               TestablePlayableSprite player, int frame) {
        objects.forceRidingObjectForBootstrap(player, rock);
        assertTrue(objects.hasObjectStandingBit(player, rock), "the fixture seeded the live standing bit");
        rock.update(frame, player);
    }

    private static ObjectManager manager() {
        return new TestObjectServices().withIsolatedObjectManager().objectManager();
    }
}
