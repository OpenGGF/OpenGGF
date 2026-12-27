package com.openggf.game.sonic2.objects;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_2)
class TestHtzGroundEdges {
    @ParameterizedTest
    @CsvSource({"7, 2", "8, 6"})
    void levelTilesComeFromTheSubtypeMapping(int subtype, int first) throws Exception {
        var graphics = mock(GraphicsManager.class);
        var edge = new BridgeStakeObjectInstance(
                new ObjectSpawn(0x178, 0x3C8, 0x1C, subtype, 0, false, 0x3C8), "Edge");
        edge.setServices(new TestObjectServices().withGraphicsManager(graphics)
                .withRomReader(RomByteReader.fromRom(GameServices.rom().getRom())));
        edge.appendRenderCommands(List.of());
        verify(graphics).renderPattern(argThat(p -> p.get() == (0x4000 | first)), eq(0x170), eq(0x3C0));
        verify(graphics).renderPattern(argThat(p -> p.get() == (0x4000 | (first + 3))), eq(0x178), eq(0x3C8));
    }
}
