package com.openggf.tests.trace.s3k;

import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.objects.S3kCameraGradualObjectInstance;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.trace.AbstractTraceReplayTest;
import com.openggf.trace.TraceExecutionPhase;
import com.openggf.trace.TraceFrame;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Comparison-only replay of the Knuckles complete-run LBZ2 segment that
 * contains Big Arm and the post-capsule route into MHZ.
 */
@RequiresRom(SonicGame.SONIC_3K)
public class TestS3kKnucklesLbz2BigArmTraceReplay extends AbstractTraceReplayTest {
    @Override
    protected SonicGame game() {
        return SonicGame.SONIC_3K;
    }

    @Override
    protected int zone() {
        return 6;
    }

    @Override
    protected int act() {
        return 1;
    }

    @Override
    protected void onRewindReferenceClosureValidated(
            int traceIndex, TraceFrame frame, TraceExecutionPhase phase) {
        // The recorded slot_dump after the floor settles has three Child1_Act2LevelSize
        // entries. Updating the bounds outside the table lets extra explosions spawn.
        if (frame.frame() == 6000) {
            var objects = GameServices.level().getObjectManager();
            assertEquals(List.of(20, 21, 22), objects.activeObjectsOfType(S3kCameraGradualObjectInstance.class)
                    .stream().map(S3kCameraGradualObjectInstance::getSlotIndex).sorted().toList());
        }
        // Native aux_state rng_seed on either side of the first constrained burst.
        if (frame.frame() == 6040) {
            assertEquals(0xA6049763L, GameServices.rng().getSeed());
        } else if (frame.frame() == 6041) {
            assertEquals(0xD5973EDBL, GameServices.rng().getSeed(), "only one explosion found a free slot");
        }
    }

    @Override
    protected Path traceDirectory() {
        return Path.of("src/test/resources/traces/s3k/runs/"
                + "s3k-knuckles-complete-superemeralds/lbz_2");
    }
}
