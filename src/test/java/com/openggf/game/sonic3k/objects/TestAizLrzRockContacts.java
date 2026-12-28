package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises both players through the real solid checkpoint and rider release. */
class TestAizLrzRockContacts {
    private static final int X = 144;
    private static final int Y = 112;
    private int zone = Sonic3kZoneIds.ZONE_AIZ;
    private SpriteManager sprites;
    private ObjectManager objects;
    private Sonic sonic;
    private Tails tails;

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var config = SonicConfigurationService.createStandalone();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        sprites = new SpriteManager(config);
        sonic = new Sonic("sonic", (short) 0, (short) 0);
        tails = new Tails("tails_p2", (short) 0, (short) 0);
        sprites.addSprite(sonic);
        tails.setCpuControlled(true);
        tails.setRenderFlagOnScreen(true);
        sprites.addSprite(tails);
        var camera = new Camera(config);
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices() {
            @Override public int romZoneId() { return zone; }
        }.withCamera(camera).withSpriteManager(sprites)
                .withConfiguration(config).withGameModule(GameModuleRegistry.getCurrent())
                .withGameState(GameServices.gameState()).withSolidExecutionRegistry(new DefaultSolidExecutionRegistry());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void sidekickBreakingTheRockDoesNotBounceTheLeaderMidJump() {
        var rock = rock(0x21);
        sonic.setAir(true);
        sonic.setYSpeed((short) -0x180);
        land(tails, rock, true);
        step(1);

        assertFalse(rock.isSolidFor(tails));
        assertEquals(-0x180, sonic.getYSpeed());
        assertFalse(sonic.getRolling());
        assertBounced(tails);
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true", "true,true"})
    void eachRiderBouncesOnlyForTheirOwnRoll(boolean sonicRolls, boolean tailsRolls) {
        var rock = rock(0x21);
        land(sonic, rock, sonicRolls);
        land(tails, rock, tailsRolls);
        step(1);

        assertFalse(rock.isSolidFor(sonic));
        assertEquals(sonicRolls ? -0x300 : 0, sonic.getYSpeed());
        assertEquals(tailsRolls ? -0x300 : 0, tails.getYSpeed());
        assertReleased(sonic);
        assertReleased(tails);
        assertEquals(3, objects.activeObjectsOfType(RockDebrisChild.class).size());
    }

    @Test
    void sideContactCannotMakeAStandingRiderBounce() {
        var rock = rock(0x21);
        land(sonic, rock, false);
        rollIntoSide(tails, rock);
        step(1);

        assertTrue(tails.getPushing());
        assertTrue(rock.isSolidFor(sonic));
        assertSame(rock, objects.getRidingObject(sonic));
        assertEquals(0, sonic.getYSpeed());
    }

    @Test
    void switchedFollowerKeepsTheBounceThroughRewind() {
        var rock = rock(0x21);
        SpriteManagerInternalAccess.commitLeaderRole(sprites, sonic, tails);
        sonic.setRenderFlagOnScreen(true);
        land(tails, rock, false);
        land(sonic, rock, false);
        step(1);

        var rewind = new RewindRegistry();
        rewind.register(objects.rewindSnapshottable());
        rewind.register(sprites.rewindSnapshottable());
        var standing = rewind.capture();
        breakUnderBothRiders(rock);

        rewind.restore(standing);
        sprites.refreshLatchedSolidObjectsAfterRewindRestore(objects);
        breakUnderBothRiders(objects.activeObjectsOfType(AizLrzRockObjectInstance.class).getFirst());
    }

    private void breakUnderBothRiders(AizLrzRockObjectInstance rock) {
        assertSame(tails, sprites.getMainPlayable());
        assertSame(rock, objects.getRidingObject(sonic));
        assertSame(rock, objects.getRidingObject(tails));
        sonic.setRolling(true);
        sonic.setAnimationId(Sonic3kAnimationIds.ROLL);
        step(2);
        assertFalse(rock.isSolidFor(sonic));
        assertBounced(sonic);
        assertEquals(0, tails.getYSpeed());
        assertReleased(tails);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void offscreenRiderKeepsTheirOwnStandingBitUntilBreak(boolean sidekickRolls) {
        var rock = rock(0x21);
        land(tails, rock, false);
        step(1);
        assertSame(rock, objects.getRidingObject(tails));

        // SolidObjectFull skips an offscreen P2, leaving the standing bit set.
        tails.setRenderFlagOnScreen(false);
        if (sidekickRolls) {
            tails.setAnimationId(Sonic3kAnimationIds.ROLL);
        } else {
            land(sonic, rock, true);
        }
        step(2);
        assertFalse(rock.isSolidFor(tails));
        assertBounced(sidekickRolls ? tails : sonic);
        assertEquals(0, (sidekickRolls ? sonic : tails).getYSpeed());
        assertFalse(objects.hasObjectStandingBit(tails, rock));
        assertReleased(tails);
    }

    @Test
    void knucklesMustStandOnTheRockHimselfEvenWithMultipleFollowers() {
        var rock = rock(0x1F);
        var knuckles = new Knuckles("knuckles_p3", (short) 0, (short) 0);
        knuckles.setCpuControlled(true);
        sprites.addSprite(knuckles);
        SpriteManagerInternalAccess.commitLeaderRole(sprites, sonic, knuckles);
        land(tails, rock, false);
        step(1);
        assertSame(rock, objects.getRidingObject(tails));
        assertEquals(0, knuckles.getYSpeed());

        land(knuckles, rock, false);
        step(2);
        assertFalse(rock.isSolidFor(knuckles));
        assertBounced(knuckles);
        assertEquals(0, tails.getYSpeed());
        assertReleased(tails);
    }

    @Test
    void sidekickKeepsHorizontalSpeedOnASideBreak() {
        var rock = rock(0x04);
        rollIntoSide(tails, rock);
        step(1);
        assertFalse(rock.isSolidFor(tails));
        assertEquals(0x480, tails.getXSpeed());
        assertEquals(0, sonic.getXSpeed());
    }

    @Test
    void sidekickKeepsVerticalSpeedOnAnUndersideBreak() {
        zone = Sonic3kZoneIds.ZONE_LRZ;
        var rock = rock(0x68);
        tails.setCentreX((short) X);
        // SolidObjectFull adds four pixels before checking vertical overlap.
        tails.setCentreY((short) (Y + rock.getSolidParams().airHalfHeight() + tails.getYRadius() - 5));
        tails.setAir(true);
        tails.setYSpeed((short) -0x400);
        step(1);
        assertFalse(rock.isSolidFor(tails));
        assertEquals(-0x400, tails.getYSpeed());
        assertEquals(0, sonic.getYSpeed());
    }

    private AizLrzRockObjectInstance rock(int subtype) {
        return objects.createDynamicObject(() -> new AizLrzRockObjectInstance(
                new ObjectSpawn(X, Y, Sonic3kObjectIds.AIZLRZ_ROCK, subtype, 0, false, 0)));
    }

    private void step(int frame) {
        objects.update(0, sprites.getMainPlayable(), sprites.getSidekicks(), frame, false, true, true);
    }

    private static void land(AbstractPlayableSprite player, AizLrzRockObjectInstance rock, boolean rolling) {
        player.setRolling(rolling);
        player.setAnimationId(rolling ? Sonic3kAnimationIds.ROLL : Sonic3kAnimationIds.WALK);
        player.setCentreX((short) X);
        player.setCentreY((short) (Y - rock.getSolidParams().airHalfHeight() - player.getYRadius() + 1));
        player.setAir(true);
        player.setYSpeed((short) 0x100);
    }

    private static void rollIntoSide(AbstractPlayableSprite player, AizLrzRockObjectInstance rock) {
        player.setRolling(true);
        player.setAnimationId(Sonic3kAnimationIds.ROLL);
        player.setCentreX((short) (X - rock.getSolidParams().halfWidth() + 1));
        player.setCentreY((short) Y);
        player.setAir(false);
        player.setXSpeed((short) 0x480);
    }

    private void assertBounced(AbstractPlayableSprite player) {
        assertEquals(-0x300, player.getYSpeed());
        assertTrue(player.getRolling());
        assertEquals(Sonic3kAnimationIds.ROLL.id(), player.getAnimationId());
        assertEquals(7, player.getXRadius());
        assertEquals(14, player.getYRadius());
        assertReleased(player);
    }

    private void assertReleased(AbstractPlayableSprite player) {
        assertTrue(player.getAir());
        assertFalse(player.isOnObject());
        assertFalse(objects.isRidingObject(player));
    }
}
