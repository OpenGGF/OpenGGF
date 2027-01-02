package com.openggf.physics;

import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.sonic2.kis2.Kis2GamePatch;
import com.openggf.game.sonic3k.Sonic3kZoneFeatureProvider;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Probe-result component controls complement the real ROM terrain/input trajectory. */
class TestGroundWallResponseAxis {
    @ParameterizedTest
    @CsvSource({
        "8,32,768,-2,false,33,545,0",
        "8,32,768,-2,true,33,545,0",
        "1,32,768,-2,false,545,33,768",
        "8,31,768,-2,false,33,545,0",
        "8,33,768,-2,false,545,33,768",
        "8,224,-768,-2,false,1057,545,0",
        "8,32,768,0,false,545,545,768",
        "8,32,768,2,false,545,545,768"
    })
    void responseBiasChangesOnlyNegativeSozQuadrantBoundary(int zone,int angle,int groundSpeed,
            int distance,boolean tails,int vx,int vy,int g) throws Exception {
        var probe=mock(GroundSensor.class);
        var collision=collisionFor(GameModuleRegistry.createStockModule(GameId.S3K), zone, probe);
        AbstractPlayableSprite player=tails?new Tails("tails",(short)0,(short)0):new Sonic("sonic",(short)0,(short)0);
        player.setCentreX((short)0x400);player.setCentreY((short)0x400);
        player.setAngle((byte)angle);player.setAir(false);
        player.setGSpeed((short)groundSpeed);player.setXSpeed((short)545);player.setYSpeed((short)545);
        when(probe.scanWorld(any(Direction.class),anyShort(),anyShort(),anyShort(),anyShort(),anyInt()))
            .thenReturn(new SensorResult((byte)angle,(byte)distance,1,Direction.DOWN));
        var declaredProbe=CollisionSystem.describeCalcRoomInFrontProbe(angle,(short)groundSpeed);
        var before=player.captureRewindState();
        for(int replay=0;replay<2;replay++){
            if(replay!=0)player.restoreRewindState(before);
            collision.resolveGroundWallCollision(player);
            assertEquals(vx,player.getXSpeed());assertEquals(vy,player.getYSpeed());assertEquals(g,player.getGSpeed());
        }
        verify(probe,times(2)).scanWorld(eq(declaredProbe.globalDirection()),
            eq(declaredProbe.offsetX()),eq(declaredProbe.offsetY()),anyShort(),anyShort(),anyInt());
    }

    private enum Run { PLAY, ORIGINAL_MOVIE, USER_RECORDING, RACE, SCENE, CHALLENGE }

    @ParameterizedTest
    @CsvSource({
        "S1, sonic, PLAY, false",
        "S2, sonic, PLAY, false",
        "S2, tails, PLAY, false",
        "S2, knuckles, PLAY, false",
        "S3K, sonic, PLAY, true",
        "SCD, sonic, PLAY, false",
        "S2, sonic, ORIGINAL_MOVIE, false",
        "S2, sonic, USER_RECORDING, true",
        "S2, sonic, RACE, true",
        "S2, sonic, SCENE, true",
        "S2, sonic, CHALLENGE, true",
        "SCD, sonic, RACE, false"
    })
    void cardinalWallChecksFollowTheHostAndRun(GameId host, String character, Run run,
                                               boolean checksAll) throws Exception {
        var module = GameModuleRegistry.createStockModule(host);
        if (character.equals("knuckles")) {
            module = new Kis2GamePatch().apply(module, mock(PatchContext.class));
        }
        var probe = mock(GroundSensor.class);
        var collision = collisionFor(module, 1, probe);
        var mode = TestEnvironment.activeGameplayMode();
        switch (run) {
            case PLAY -> { }
            case ORIGINAL_MOVIE -> {
                GameplayRunRouting.beginOriginalRecordingReplay(mode.getWorldSession());
                assertTrue(GameplayRunRouting.usesPublishedRunRules(), "other movie rules stay published");
            }
            case USER_RECORDING -> GameplayRunRouting.beginUserRecording(mode.getWorldSession());
            case RACE -> mode.beginGameplayRun(GameplayRunPolicy.competition(), 1, 0);
            case SCENE -> mode.beginSceneRun(GameplayRunPolicy.isolatedAct(), 1, 0, false);
            case CHALLENGE -> mode.setExclusiveLiveInput(true);
        }
        AbstractPlayableSprite player = switch (character) {
            case "tails" -> new Tails(character, (short) 0, (short) 0);
            case "knuckles" -> new Knuckles(character, (short) 0, (short) 0);
            default -> new Sonic(character, (short) 0, (short) 0);
        };
        when(probe.scanWorld(any(), anyShort(), anyShort(), anyShort(), anyShort(), anyInt()))
                .thenReturn(new SensorResult((byte) 0, (byte) -2, 1, Direction.LEFT));

        for (int angle : new int[] {0, 0x40, 0x80, 0xC0}) {
            for (short speed : new short[] {-0x800, 0x800}) {
                player.setAngle((byte) angle);
                player.setGSpeed(speed);
                player.setXSpeed((short) 0);
                player.setYSpeed((short) 0);
                collision.resolveGroundWallCollision(player);

                // A wall ahead stops horizontal motion. On a vertical surface it adjusts Y.
                boolean checks = checksAll || angle == 0 || angle == 0xC0;
                String context = "angle $%02X, speed %d".formatted(angle, speed);
                if (angle == 0 || angle == 0x80) {
                    assertEquals(checks ? 0 : speed, player.getGSpeed(), context);
                } else {
                    assertEquals(checks ? 0x200 : 0, Math.abs(player.getYSpeed()), context);
                }
            }
        }
    }

    private static CollisionSystem collisionFor(GameModule game, int zone, GroundSensor probe) throws Exception {
        TestEnvironment.configureGameModuleFixture(game);
        var mode=TestEnvironment.activeGameplayMode();
        var terrain=mode.getTerrainCollisionManager();
        var collision=new CollisionSystem(terrain);
        var level=mock(LevelManager.class);
        when(level.getCurrentLevel()).thenReturn(mock(Level.class));
        when(level.getGameModule()).thenReturn(mode.getWorldSession().getGameModule());
        var feature=new Sonic3kZoneFeatureProvider(){
            @Override protected int getFeatureZoneId(){return zone;}
        };
        when(level.getZoneFeatureProvider()).thenReturn(feature);
        mode.attachLevelManagers(mode.getWaterSystem(),mode.getParallaxManager(),terrain,
            collision,mode.getSpriteManager(),level);
        var field=CollisionSystem.class.getDeclaredField("calcRoomProbe");field.setAccessible(true);field.set(collision,probe);
        return collision;
    }
}
