package com.openggf.tests;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.session.LevelEntryProvenance;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kCharacterEvents {
    @AfterEach
    void reset() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SessionManager.clear();
    }

    @ParameterizedTest
    @ValueSource(strings = {"knuckles", "sonic", "tails"})
    void mgz2UpperRouteBackgroundLift(String character) {
        var fixture = load(character, Sonic3kZoneIds.ZONE_MGZ, 1, true);
        fixture.stepIdleFrames(1);
        var events = eventManager().getMgzEvents();
        events.updateBackgroundEvents(1);
        var player = fixture.sprite();
        player.setCentreX((short) 0x3800);
        player.setCentreY((short) 0x180);
        events.updateBackgroundEvents(1);
        assertEquals(0, events.getBgRiseRoutine());

        player.setCentreY((short) 0x80);
        events.updateBackgroundEvents(1);
        if (!character.equals("knuckles")) {
            assertEquals(0, events.getBgRiseRoutine());
            player.setCentreX((short) 0x34C0);
            player.setCentreY((short) 0x800);
            events.updateBackgroundEvents(1);
            assertEquals(8, events.getBgRiseRoutine());
            return;
        }
        assertEquals(4, events.getBgRiseRoutine());
        for (int frame = 0; frame < 7; frame++) events.updateBackgroundEvents(1);
        assertFalse(GameServices.gameState().isBackgroundCollisionFlag());
        events.updateBackgroundEvents(1);
        assertTrue(GameServices.gameState().isBackgroundCollisionFlag());

        player.setCentreX((short) 0x38A0);
        player.setCentreY((short) 0x401);
        events.updateBgRiseObjectAfterPlayerPhysics(1);
        assertEquals(0, events.getBgRiseOffset());
        player.setCentreX((short) 0x38A1);
        for (int frame = 0; frame < 3; frame++) events.updateBgRiseObjectAfterPlayerPhysics(1);
        assertEquals(1, events.getBgRiseOffset());
        assertEquals(0x400, player.getCentreY());
        assertTrue(eventManager().isKnucklesBgRiseWallGrabSuppressed());

        player.setCentreY((short) 0x1FF);
        events.updateBgRiseObjectAfterPlayerPhysics(1);
        assertEquals(1, events.getBgRiseOffset());
        var registry = fixture.gameplayMode().getRewindRegistry();
        var moving = registry.capture();
        for (int frame = 1; frame < 0x220; frame++) events.updateBgRiseObjectAfterPlayerPhysics(1);
        assertEquals(0x220, events.getBgRiseOffset());
        assertTrue(eventManager().isKnucklesBgRiseWallGrabSuppressed());
        events.updateBgRiseObjectAfterPlayerPhysics(1);
        assertFalse(eventManager().isKnucklesBgRiseWallGrabSuppressed());
        registry.restore(moving);
        assertEquals(1, events.getBgRiseOffset());
        assertTrue(eventManager().isKnucklesBgRiseWallGrabSuppressed());
        events.updateBgRiseObjectAfterPlayerPhysics(1);
        assertEquals(2, events.getBgRiseOffset());
    }

    @ParameterizedTest
    @ValueSource(strings = {"knuckles", "sonic", "tails"})
    void lbz1UpperCameraBoundUsesNativePlayerWindow(String character) {
        var fixture = load(character, Sonic3kZoneIds.ZONE_LBZ, 0, true);
        var player = fixture.sprite();
        var camera = fixture.camera();
        var events = eventManager().getLbzEvents();
        camera.setMinY((short) 0x123);
        player.setCentreX((short) 0x37BF);
        player.setCentreY((short) 0x600);
        events.update(0, 0);
        assertEquals(0x123, camera.getMinY());
        player.setCentreX((short) 0x37C0);
        events.update(0, 0);
        boolean knuckles = character.equals("knuckles");
        assertEquals(knuckles ? 0x40C : 0x123, camera.getMinY());
        assertEquals(0x123, camera.getMinYTarget());
        player.setCentreX((short) 0x3801);
        events.update(0, 0);
        camera.updateBoundaryEasing();
        eventManager().updateAfterCameraBoundaryEasing();
        assertEquals(knuckles ? 0x40C : 0x123, camera.getMinY());
        player.setCentreX((short) 0x3800);
        player.setCentreY((short) 0x640);
        events.update(0, 0);
        assertEquals(knuckles ? 0 : 0x123, camera.getMinY());
    }

    @ParameterizedTest
    @ValueSource(strings = {"tails", "sonic", "knuckles"})
    void icz1TailsAloneLaunchAndImpact(String character) {
        var fixture = load(character, Sonic3kZoneIds.ZONE_ICZ, 0, false);
        var player = fixture.sprite();
        fixture.stepIdleFrames(1);
        if (!character.equals("tails")) {
            assertFalse(player.getCentreX() >= 0x3780);
            return;
        }
        assertEquals(0x3780, player.getCentreX());
        assertEquals(0x1E4, player.getCentreY());
        assertEquals(0x36F0, fixture.camera().getX());
        assertEquals(0x800, player.getXSpeed());
        assertEquals(0x480, player.getYSpeed());
        assertTrue(player.isControlLocked());
        fixture.stepIdleFrames(28);
        assertEquals(0x3780, player.getCentreX());
        for (int frame = 0; frame < 60 && fixture.camera().getMinY() == 0x200; frame++) {
            fixture.stepIdleFrames(1);
        }
        assertEquals(-0x200, player.getXSpeed(),
                () -> "Expected rebound at $38F0, reached X=$" + Integer.toHexString(player.getCentreX()));
        assertEquals(-0x400, player.getYSpeed());
        assertEquals(-0x100, fixture.camera().getMinY());
        assertEquals(-0x100, fixture.camera().getMinYTarget());
    }

    private static HeadlessTestFixture load(String character, int zone, int act, boolean skipIntro) {
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, skipIntro);
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        return HeadlessTestFixture.builder().withZoneAndAct(zone, act)
                .withEntryProvenance(LevelEntryProvenance.NATIVE_LEVEL_START)
                .withFreshLevelStartLifecycle().build();
    }

    private static Sonic3kLevelEventManager eventManager() {
        return (Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider();
    }
}
