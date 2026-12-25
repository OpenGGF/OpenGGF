package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameStateManager;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossInstance;
import com.openggf.game.sonic3k.objects.bosses.MhzEndBossSpikeChild;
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
    void hitFlashDisarmsBothSpikesWithoutInterruptingTheirAlternatingDispatch() {
        var boss = new MhzEndBossInstance(new ObjectSpawn(
                0x4100, 0x02E0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
        boss.setServices(new StubObjectServices());
        boss.getState().routine = 0x0E;
        boss.getState().hitCount = 5;
        boss.setCustomFlag(0x38, 0xC8);
        boss.setCustomFlag(0x2E, 0x5F); // Keep the dash active across a non-terminal hit.
        var near = new MhzEndBossSpikeChild(boss, 0, -0x14, 0x18);
        var far = new MhzEndBossSpikeChild(boss, 1, -0x2C, 0x18);

        boss.onPlayerAttack(null, null);
        for (int tick = 0; tick <= 0x20; tick++) {
            boss.update(tick, null);
            near.update(tick, null);
            far.update(tick, null);
            // The parent decrements $20 before the children run. Its last
            // flash tick re-arms both bytes, but only one slot is published.
            int flags = tick < 0x1F ? 0 : 0x8B;
            assertEquals(flags, near.getCollisionFlags(), "near spike, tick " + tick);
            assertEquals(flags, far.getCollisionFlags(), "far spike, tick " + tick);
            assertEquals((tick & 1) == 0, near.publishesTouchResponseListEntryThisFrame());
            assertEquals((tick & 1) != 0, far.publishesTouchResponseListEntryThisFrame());
        }

        boss.setCustomFlag(0x38, 0x88);
        near.update(0x21, null);
        far.update(0x21, null);
        assertFalse(near.publishesTouchResponseListEntryThisFrame());
        assertFalse(far.publishesTouchResponseListEntryThisFrame());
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
