package com.openggf.game.sonic3k.objects;

import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.ObjectSolidExecutionContext;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PostContactState;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.solid.SolidExecutionRegistry;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TestSszRetractingSpringTeam {
    @Test
    void extraSidekickExtendsSpringAndRetainsItsOwnLaunchStepThroughRewind() {
        var spring = new SszRetractingSpringObjectInstance(new ObjectSpawn(0x200, 0x100, 0x74, 0, 0, false, 0));
        var main = player("sonic", 0x120);
        var first = player("tails", 0x120);
        var extra = player("knuckles", 0x1F0);
        var services = mock(ObjectServices.class);
        var registry = mock(SolidExecutionRegistry.class);
        when(services.playerQuery()).thenReturn(new ObjectPlayerQuery(() -> main, () -> List.of(first, extra)));
        when(services.solidExecution()).thenAnswer(invocation -> registry.currentObject());
        spring.setServices(services);

        var side = new PlayerSolidContactResult(ContactKind.SIDE, false, false, false, false,
                PreContactState.ZERO, new PostContactState((short) 0, (short) 0, false, false, false), 0);
        var batch = new SolidCheckpointBatch(spring, Map.of(extra, side));
        when(registry.currentObject()).thenReturn(new ObjectSolidExecutionContext(registry, spring, call -> batch));

        spring.update(1, main);
        spring.update(3, main);
        assertEquals(0x1F8, extra.getCentreX(), "Extra sidekick alone extends and arms the spring");
        assertEquals(0, extra.getXSpeed(), "Contact and launch occur on different passes");

        var identities = new RewindIdentityTable();
        identities.registerPlayer(main, PlayerRefId.mainPlayer());
        identities.registerPlayer(first, PlayerRefId.sidekick(0));
        identities.registerPlayer(extra, PlayerRefId.sidekick(1));
        var context = RewindCaptureContext.withIdentityTable(identities);
        var snapshot = spring.captureRewindState(context);

        first.setCentreX((short) 0x1F0);
        var both = new SolidCheckpointBatch(spring, Map.of(first, side, extra, side));
        when(registry.currentObject()).thenReturn(new ObjectSolidExecutionContext(registry, spring, call -> both));
        spring.update(4, main);
        assertEquals(-0xC00, extra.getXSpeed());
        assertEquals(0, first.getXSpeed(), "The later rider starts its own launch sequence");
        spring.update(5, main);
        assertEquals(-0xC00, first.getXSpeed());
        assertEquals(0, main.getXSpeed());

        spring.restoreRewindState(snapshot, context);
        extra.setXSpeed((short) 0);
        first.setXSpeed((short) 0);
        first.setCentreX((short) 0x120);
        when(registry.currentObject()).thenReturn(new ObjectSolidExecutionContext(registry, spring, call -> batch));
        spring.update(4, main);
        assertEquals(-0xC00, extra.getXSpeed(), "The restored contact launches the same actor on the next pass");
        assertEquals(0, first.getXSpeed());
    }

    private static TestablePlayableSprite player(String name, int x) {
        var player = new TestablePlayableSprite(name, (short) 0, (short) 0);
        player.setCentreX((short) x);
        player.setCentreY((short) 0x100);
        player.setCpuControlled(!name.equals("sonic"));
        return player;
    }
}
