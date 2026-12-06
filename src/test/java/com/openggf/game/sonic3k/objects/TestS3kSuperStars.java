package com.openggf.game.sonic3k.objects;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.SuperState;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kSuperStars {
    private HeadlessTestFixture fixture;

    @AfterEach
    void cleanup() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonic", "knuckles"})
    void superUsesTheFixedSlotAndNativeBurstFrames(String character) {
        transform(character);
        var stars = stars();
        assertEquals(96, stars.getSlotIndex());
        assertEquals(1, stars.getPriorityBucket());
        // loc_1920E draws frame 0 immediately. loc_191B6 then draws two
        // passes per frame 1..5 and returns without drawing on overflow.
        // The timer remains 1 on overflow, so the next burst draws frame 0 twice.
        fixture.sprite().setObjectControlled(false);
        short gateSpeed = (short) (character.equals("sonic") ? 0x800 : -0x800);
        int[] frames = {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, -1, 0, 0, 1};
        for (int pass = 0; pass < frames.length; pass++) {
            // The gate only affects admission, so a dip cannot truncate the first burst.
            fixture.sprite().setGSpeed(pass >= 1 && pass <= 11 ? (short) 0 : gateSpeed);
            int x = 0x100 + pass * 8;
            NativePositionOps.writeXPosPreserveSubpixel(fixture.sprite(), x);
            updateObjects(pass + 1);
            assertEquals(frames[pass] >= 0, stars.isDrawing(), "pass " + pass);
            if (frames[pass] < 0) continue;
            assertEquals(frames[pass], stars.mappingFrame(), "pass " + pass);
            assertEquals(pass < 13 ? x : 0x160, stars.getX(), "pass " + pass);
            if (pass == 1) {
                var presentation = SpritePresentationRenderer.prepare(EngineServices.current().graphics(), 0, 0,
                        () -> stars.appendRenderCommands(new ArrayList<>()));
                // Map_SuperSonic_Stars frame 1 is a single 2x2 piece in palette 0.
                assertEquals(4, presentation.tiles().size());
                assertTrue(presentation.tiles().stream().allMatch(tile -> tile.palette() == 0));
            }
        }
    }

    @Test
    void belowGroundSpeedGateOrUnderObjectControlTheSlotDoesNotDraw() {
        transform("sonic");
        var stars = stars();
        fixture.sprite().setObjectControlled(false);
        fixture.sprite().setXSpeed((short) 0xA00);
        fixture.sprite().setGSpeed((short) 0x7FF);
        updateObjects(1);
        assertFalse(stars.isDrawing());

        fixture.sprite().setObjectControlled(true);
        fixture.sprite().setGSpeed((short) 0xA00);
        updateObjects(2);
        assertFalse(stars.isDrawing());

        fixture.sprite().setObjectControlled(false);
        fixture.sprite().setObjectMappingFrameControl(true);
        updateObjects(3);
        assertFalse(stars.isDrawing());

        fixture.sprite().setObjectMappingFrameControl(false);
        updateObjects(4);
        assertTrue(stars.isDrawing());
        assertEquals(0, stars.mappingFrame());
    }

    @Test
    void superKnucklesCanStartABurstDuringAFastGlideSlide() {
        transform("knuckles");
        var player = fixture.sprite();
        var stars = stars();
        // loc_1693E (sonic3k.asm:30794-30809) enters the slide with
        // its own mapping frame and retains the glide's ground velocity.
        player.setAir(true);
        player.setDoubleJumpFlag(3);
        player.setAbilityMappingFrameControl(true);
        player.setMappingFrame(0xCC);
        player.setGSpeed((short) 0x900);
        player.setXSpeed((short) 0x900);

        updateObjects(1);

        assertTrue(stars.isDrawing(), "glide-slide mapping ownership leaves the native control byte clear");
        assertEquals(0, stars.mappingFrame());
    }

    @Test
    void movementOnlyObjectLockBlocksANewBurst() {
        transform("sonic");
        var player = fixture.sprite();
        var stars = stars();
        player.setGSpeed((short) 0x800);
        player.setObjectControlSuppressesMovement(true);

        updateObjects(1);
        assertFalse(stars.isDrawing(), "native object_control bit 0 is sufficient to block a new burst");

        player.setObjectControlSuppressesMovement(false);
        updateObjects(2);
        assertTrue(stars.isDrawing());
        assertEquals(0, stars.mappingFrame());
    }

    @Test
    void detransformDeletesTheFixedSlotOnItsNextPass() {
        transform("sonic");
        var stars = stars();
        fixture.sprite().setObjectControlled(false);
        fixture.sprite().setGSpeed((short) 0x800);
        updateObjects(1);
        assertTrue(stars.isDrawing());

        fixture.sprite().getSuperStateController().debugDeactivate();
        updateObjects(2);
        assertTrue(GameServices.level().getObjectManager()
                .activeObjectsOfType(SuperStarsObjectInstance.class).isEmpty());
    }

    @Test
    void anActiveBurstFinishesDuringDeathAndRewindsAtItsOriginalSlot() {
        transform("sonic");
        var player = fixture.sprite();
        player.setGSpeed((short) 0x800);
        updateObjects(1);
        updateObjects(2);
        var registry = TestEnvironment.activeGameplayMode().getRewindRegistry();
        var saved = registry.capture();
        for (int replay = 0; replay < 2; replay++) {
            if (replay != 0) registry.restore(saved);
            assertTrue(player.applyPitDeath());
            player.getSuperStateController().update();
            for (int pass = 3; pass <= 15; pass++) {
                updateObjects(pass);
                var stars = stars();
                assertEquals(96, stars.getSlotIndex());
                assertEquals(pass < 12, stars.isDrawing(), "death pass " + pass);
            }
        }
    }

    private void transform(String character) {
        var config = SonicConfigurationService.getInstance();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        fixture = HeadlessTestFixture.builder().withZoneAndAct(7, 0).build();
        GameServices.gameState().restoreS3kEmeraldProgress(Collections.nCopies(7, 1), false);
        fixture.sprite().setRingCount(80);
        var controller = fixture.sprite().getSuperStateController();
        var objects = GameServices.level().getObjectManager();
        int nextFree = objects.firstFreeDynamicSlot();
        assertTrue(controller.activateFromAirAbility());
        assertEquals(nextFree, objects.firstFreeDynamicSlot());
        // The transformation fade advances only at AnPal_Load, which Animate_Palette skips
        // while the fresh level's Palette_fade_timer (loc_64DC: $16) still runs
        // (sonic3k.asm:5050-5063, 7906-7914). Step the real frames until it completes.
        for (int frame = 0; frame < 0x80 && controller.getState() == SuperState.TRANSFORMING; frame++) {
            fixture.stepIdleFrames(1);
        }
        assertEquals(SuperState.SUPER, controller.getState());
    }

    private SuperStarsObjectInstance stars() {
        return GameServices.level().getObjectManager().activeObjectsOfType(SuperStarsObjectInstance.class)
                .stream().findFirst().orElseThrow(() -> new AssertionError("Super_stars slot is empty"));
    }

    private void updateObjects(int pass) {
        GameServices.level().getObjectManager().update(fixture.camera().getX(), fixture.sprite(), List.of(), pass);
    }
}
