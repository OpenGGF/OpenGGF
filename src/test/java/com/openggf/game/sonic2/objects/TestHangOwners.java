package com.openggf.game.sonic2.objects;

import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.*;

class TestHangOwners {
    private final ObjectServices services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
    private final AbstractPlayableSprite main = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite partner = mock(AbstractPlayableSprite.class);
    private final AbstractPlayableSprite third = mock(AbstractPlayableSprite.class);
    private final GrabObjectInstance bar = new GrabObjectInstance(
            new ObjectSpawn(160, 112, 0xD9, 0, 0, false, 0), "hang");

    private RewindCaptureContext roster(AbstractPlayableSprite extra) {
        var identities = new RewindIdentityTable();
        identities.registerPlayer(main, PlayerRefId.mainPlayer());
        identities.registerPlayer(partner, PlayerRefId.sidekick(0));
        identities.registerPlayer(extra, PlayerRefId.sidekick(1));
        when(services.gameState()).thenReturn(null);
        when(services.playerQuery().playersFor(any())).thenReturn(List.of(main, partner, extra));
        bar.setServices(services);
        return RewindCaptureContext.withIdentityTable(identities);
    }

    private void moveToBar(AbstractPlayableSprite player) {
        when(player.getCentreX()).thenReturn((short) 160);
        when(player.getCentreY()).thenReturn((short) 112);
    }

    @Test
    void oneFollowerCannotReleaseAnotherAndRewindRebindsTheGrip() {
        var original = roster(third);
        moveToBar(partner);
        moveToBar(third);
        bar.update(0, main);
        verify(third).setYSpeed((short) 0);
        var checkpoint = bar.captureRewindState(original);
        when(third.isRawControllerJumpJustPressed()).thenReturn(true);
        when(third.isJumpPressed()).thenReturn(true);
        bar.update(1, main);
        verify(third).setYSpeed((short) -0x300);
        var replacement = mock(AbstractPlayableSprite.class);
        bar.restoreRewindState(checkpoint, roster(replacement));
        bar.releasePlayersForVisualDirection();
        verify(replacement).setYSpeed((short) -0x300);
        verify(partner).setYSpeed((short) -0x300);
        verify(third).setYSpeed((short) -0x300);
    }

    @Test
    void droppingAPlayerFromTheRosterUnlocksThemWithoutLaunchingTheReplacement() {
        roster(third);
        moveToBar(third);
        bar.update(0, main);
        var replacement = mock(AbstractPlayableSprite.class);
        roster(replacement);
        bar.update(1, main);
        verify(third).applyObjectControlState(ObjectControlState.NONE);
        bar.releasePlayersForVisualDirection();
        verify(replacement, never()).setYSpeed((short) -0x300);
    }

    @Test
    void aHeldButtonCannotReleaseThePlayerUntilANewPress() {
        roster(third);
        moveToBar(main);
        when(main.isJumpPressed()).thenReturn(true);
        bar.update(0, main);
        bar.update(1, main);
        verify(main, never()).setYSpeed((short) -0x300);
        when(main.isRawControllerJumpJustPressed()).thenReturn(true);
        bar.update(2, main);
        verify(main).setYSpeed((short) -0x300);
    }
}
