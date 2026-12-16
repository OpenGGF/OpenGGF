package com.openggf.game.sonic1.objects;

import com.openggf.game.GameServices;
import com.openggf.level.objects.ObjectManager;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_1)
class TestSonic1SpinConveyorRetirement {
    private HeadlessTestFixture fixture;
    private ObjectManager objects;
    private int tick;

    @Test
    void reversingAtTheRightEdgeRetiresAndReadmitsOneCompleteGroup() {
        fixture = HeadlessTestFixture.builder().withZoneAndAct(5, 0).build(); // SBZ1
        objects = GameServices.level().getObjectManager();
        fixture.camera().setX((short) 0xF00);
        objects.reset(0xF00);
        advanceTo(0xE80);
        advanceTo(0xE7F);
        var original = groupTwo();
        assertEquals(8, original.size());
        assertTrue(original.stream().anyMatch(platform -> platform.getX() < 0x1080));

        // The last admitted chunk moves from $1080 to $1000. The left leg
        // is still in $1000, but the entire group uses spinc_baseX = $1080.
        advanceTo(0xE7F);
        assertEquals(0, groupTwo().size());
        advanceTo(0xE80);
        assertEquals(1, groupTwo().size()); // only the spawner has loaded
        advanceTo(0xE80); // spawner becomes platform zero and allocates the other seven
        advanceTo(0xE80);
        assertEquals(8, groupTwo().size());
        assertTrue(groupTwo().stream().noneMatch(original::contains));
    }

    private void advanceTo(int nextCameraX) {
        // ExecuteObjects uses the old camera. ObjPosLoad sees the new one.
        objects.update(fixture.camera().getX(), fixture.sprite(), List.of(), ++tick, false);
        fixture.camera().setX((short) nextCameraX);
        objects.postCameraPlacementUpdate(nextCameraX);
    }

    private List<Sonic1SpinConveyorObjectInstance> groupTwo() {
        // SpinC_Data group 2 follows a separate loop within $1014..$10EF.
        return objects.getActiveObjects().stream()
                .filter(Sonic1SpinConveyorObjectInstance.class::isInstance)
                .map(Sonic1SpinConveyorObjectInstance.class::cast)
                .filter(platform -> platform.getX() >= 0x1014 && platform.getX() <= 0x10EF)
                .toList();
    }
}
