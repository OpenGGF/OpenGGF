package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ZONE_DEZ;
import static com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ZONE_EHZ;
import static com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ZONE_SCZ;
import static com.openggf.game.sonic2.scroll.Sonic2ZoneConstants.ZONE_WFZ;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_2)
class TestS2NativeSidekickRoster {
    @Test
    void nativeLoadsOmitTheSidekickSlotAndReassembleItOnAnEligibleAct() throws Exception {
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_EHZ, 0)
                .withFreshLevelStartLifecycle().build();
        var level = GameServices.level();
        var sprites = GameServices.sprites();
        var tails = sprites.getRegisteredSidekicks().getFirst();

        level.loadZoneAndActAtFreshTitleCardBoundary(ZONE_SCZ, 0);
        assertTrue(sprites.getSidekicks().isEmpty());
        assertTrue(sprites.getRegisteredSidekicks().isEmpty(),
                "InitPlayers skips Obj02 in Sky Chase");
        assertNull(sprites.getSprite(tails.getCode()));
        assertSame(fixture.sprite(), sprites.getMainPlayable());
        level.completeFreshLevelTransitionBoundary();

        level.restartCurrentLevelAfterDeath();
        assertTrue(sprites.getRegisteredSidekicks().isEmpty(),
                "A death reload runs the same InitPlayers omission");

        for (int zone : new int[] {ZONE_WFZ, ZONE_DEZ}) {
            level.loadZoneAndAct(zone, 0);
            assertTrue(sprites.getRegisteredSidekicks().isEmpty(),
                    "InitPlayers also skips Obj02 in Wing Fortress and Death Egg");
        }
        assertEquals("tails", config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));

        level.loadZoneAndAct(ZONE_EHZ, 1);
        assertEquals(1, sprites.getSidekicks().size());
        assertEquals("tails", sprites.getSidekickCharacterName(sprites.getSidekicks().getFirst()));
        assertSame(fixture.sprite(), sprites.getSidekicks().getFirst().getCpuController().getLeader());
        assertFalse(sprites.getSidekicks().getFirst().getDead());
    }

    @Test
    void tailsAloneStillOccupiesTheMainSlotInSkyChase() {
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "tails");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(ZONE_SCZ, 0)
                .withFreshLevelStartLifecycle().build();
        assertEquals("tails", fixture.sprite().characterKey().persisted());
        assertTrue(fixture.sprite().isNativeSlotPresent());
        assertSame(fixture.sprite(), GameServices.sprites().getMainPlayable());
        assertTrue(GameServices.sprites().getRegisteredSidekicks().isEmpty());
    }
}
