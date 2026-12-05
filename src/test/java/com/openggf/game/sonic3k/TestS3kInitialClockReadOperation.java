package com.openggf.game.sonic3k;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameRng;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadPhaseAdmission.Phase;
import com.openggf.game.sonic3k.objects.GumballMachineObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The initial Process_Sprites pass splits before a callback that reads
 * V_int_run_count or the RNG. Obj_GumballMachine's move.l
 * V_int_run_count,RNG_seed ($60C7A, sonic3k.asm:127404-127412) is the
 * reviewed reader. A zero-routine interrupt the ROM takes before it, such as
 * one inside an earlier Obj_GumballTriangleBumper init (127639-127676), is
 * serviced in the first operation, so the seed sees the advanced clock.
 */
class TestS3kInitialClockReadOperation {
    private static final NativeLevelLoadInputs INPUTS = NativeLevelLoadInputs.fromRom(
            new RomByteReader(new byte[] {1, 2}), List.of(), List.of(2));

    @Test
    void aLiveClockReaderAddsAnEmptyOperationAndAServiceInItReachesTheSeed() {
        var rng = new GameRng(GameRng.Flavour.S3K, 0x13579BDFL);
        var services = new TestObjectServices().withRng(rng).withIsolatedObjectManager();
        var objects = services.objectManager();
        objects.createDynamicObject(() -> new GumballMachineObjectInstance(
                new ObjectSpawn(0x100, 0x200, 0x86, 0, 0, false, 0)));
        objects.initVblaCounter(0x3FC48);

        var operations = Sonic3kLevelInitProfile.initialClockReadOperation(() -> objects, () -> INPUTS);
        var preRead = operations.get();
        assertNotNull(preRead, "a live reader splits the pass");
        assertEquals(Phase.INITIAL_OBJECTS, preRead.phase());
        assertTrue(preRead.prepare().isEmpty() && preRead.commit().isEmpty(), "the pre-read operation does no work");
        assertNull(operations.get(), "the split is offered once per load");

        // A service admitted in the pre-read operation advances the clock first.
        objects.advanceVblaCounter();
        Sonic3kLevelInitProfile.prepareInitialClockReads(objects);
        assertEquals(0x3FC49L, rng.getSeed());
    }

    @Test
    void withoutAClockReaderThePassIsNotSplit() {
        var services = new TestObjectServices().withIsolatedObjectManager();
        var operations = Sonic3kLevelInitProfile.initialClockReadOperation(services::objectManager, () -> INPUTS);
        assertNull(operations.get());
        assertNull(operations.get());
    }
}
