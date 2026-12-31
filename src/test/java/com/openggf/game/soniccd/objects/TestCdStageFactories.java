package com.openggf.game.soniccd.objects;

import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.objects.common.CdAnimal;
import com.openggf.game.soniccd.objects.shared.ObjFallingBlock;
import com.openggf.game.soniccd.objects.shared.ObjSwitch;
import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

class TestCdStageFactories {
    @Test
    void theSameSlotResolvesAgainstEachStageEvenOnReturn() {
        var registry = new SonicCdObjectRegistry();
        var spawn = new ObjectSpawn(96, 80, 0x24, 0, 0, false, 80);

        assertInstanceOf(CdAnimal.class, registry.stageFactory(CdStagePayload.R11A, 0x24).create(spawn, registry));
        assertInstanceOf(ObjFallingBlock.class, registry.stageFactory(CdStagePayload.R51A, 0x24).create(spawn, registry));
        assertInstanceOf(ObjSwitch.class, registry.stageFactory(CdStagePayload.R61C, 0x24).create(spawn, registry));
        assertNull(registry.stageFactory(CdStagePayload.R61C, 0x19), "monitor falls through to fixed common ID");
        assertInstanceOf(CdAnimal.class, registry.stageFactory(CdStagePayload.R11A, 0x24).create(spawn, registry));
    }
}
