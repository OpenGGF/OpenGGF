package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameStateManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.game.sonic3k.runtime.MhzZoneRuntimeState;
import com.openggf.game.zone.ZoneRuntimeState;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.OwnedMocks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class TestMhzEndBossDefeatSignal {
    private final OwnedMocks mocks = new OwnedMocks();

    @AfterEach
    void releaseMocks() {
        mocks.close();
    }

    @Test
    void mhzEndBossFatalHitEntersRomDefeatDashHandoff() {
        int[] lastSfx = {-1};
        GameStateManager gameState = mocks.mock(GameStateManager.class);
        ObjectServices services = new StubObjectServices() {
            @Override
            public void playSfx(int soundId) {
                lastSfx[0] = soundId;
            }

            @Override
            public GameStateManager gameState() {
                return gameState;
            }
        };
        MhzEndBossInstance endBoss = new MhzEndBossInstance(new ObjectSpawn(
                0x4400, 0x02E0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
        endBoss.setServices(services);
        endBoss.getState().routine = 0x0E;
        endBoss.getState().hitCount = 2;
        endBoss.setCustomFlag(0x38, 0xC8);

        endBoss.onPlayerAttack(null, null);
        assertFalse(endBoss.isDefeated(), "loc_767B0 keeps the terminal hit flashing before escape");
        verifyNoInteractions(gameState);
        for (int flash = 0; flash < 0x20; flash++) {
            endBoss.update(flash, null);
        }

        assertEquals(1, endBoss.getState().hitCount,
                "loc_767F6 installs escape at collision_property1 after the hit flash");
        assertEquals(0x400, endBoss.getState().xVel,
                "loc_76822 starts the post-hit defeat dash with x_vel=$400 for non-Knuckles");
        assertEquals(0, endBoss.getCustomFlag(0x38) & 0x40,
                "loc_76822 clears $38 bit 6 before the defeat dash");
        assertEquals(0, endBoss.getState().invulnerabilityTimer,
                "the custom defeat handoff cancels the base hit flash timer");
        assertEquals(Sonic3kSfx.BOSS_HIT.id, lastSfx[0],
                "the final hit still plays sfx_BossHit before the defeat handoff");
        verify(gameState).setBossDefeatConfirmedThisStep(true);
        verifyNoMoreInteractions(gameState);
    }

    @Test
    void mhzEndBossKnucklesFatalHitUsesRomHigherDefeatDashVelocity() {
        GameStateManager gameState = mocks.mock(GameStateManager.class);
        ObjectServices services = new StubObjectServices() {
            @Override
            public GameStateManager gameState() {
                return gameState;
            }

            @Override
            public ZoneRuntimeState zoneRuntimeState() {
                return new MhzZoneRuntimeState(1, PlayerCharacter.KNUCKLES);
            }
        };
        MhzEndBossInstance endBoss = new MhzEndBossInstance(new ObjectSpawn(
                0x4400, 0x02E0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
        endBoss.setServices(services);
        endBoss.getState().routine = 0x0E;
        endBoss.getState().hitCount = 2;
        endBoss.setCustomFlag(0x38, 0xC8);

        endBoss.onPlayerAttack(null, null);
        assertFalse(endBoss.isDefeated(), "loc_767B0 keeps the terminal hit flashing before escape");
        verifyNoInteractions(gameState);
        for (int flash = 0; flash < 0x20; flash++) {
            endBoss.update(flash, null);
        }

        assertEquals(0x500, endBoss.getState().xVel,
                "loc_76822 starts the post-hit defeat dash with x_vel=$500 for Knuckles");
        assertEquals(0, endBoss.getCustomFlag(0x38) & 0x40,
                "loc_76822 still clears $38 bit 6 before the Knuckles defeat dash");
        verify(gameState).setBossDefeatConfirmedThisStep(true);
        verifyNoMoreInteractions(gameState);
    }
}
