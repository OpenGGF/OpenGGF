package com.openggf.level;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameModule;
import com.openggf.game.InitStep;
import com.openggf.game.InitialProcessSpritesLifecycle;
import com.openggf.game.LevelAssemblyKind;
import com.openggf.game.LevelInitProfile;
import com.openggf.game.LevelLoadContext;
import com.openggf.game.LevelLoadMode;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ShieldType;
import com.openggf.game.StaticFixup;
import com.openggf.game.session.LevelEntryProvenance;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.objects.BubbleShieldObjectInstance;
import com.openggf.game.sonic3k.objects.FireShieldObjectInstance;
import com.openggf.game.sonic3k.objects.LightningShieldObjectInstance;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSlotLayout;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.PositionedEntryRetainedObject;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behavioral regressions for live carried player shields across relocated camera
 * initialization vs full {@link ObjectManager} clears.
 *
 * <p>In S3K, loc_60DE (sonic3k.asm:7649-7653) clears the object table.
 * SpawnLevelMainSprites_SpawnPowerup (sonic3k.asm:8299-8356) installs the
 * carried shield in slot 100, Shield (sonic3k.constants.asm:325).
 * The call order at loc_6468 (sonic3k.asm:7880-7885) places nearby objects
 * after that shield is already live.
 */
@Isolated
class TestCarriedShieldCameraInitialization {
    private static final int S3K_SHIELD_FIXED_SLOT = 100;

    private LevelManager level;
    private ObjectManager objectManager;
    private Knuckles player;

    @BeforeEach
    void setup() throws Exception {
        TestEnvironment.resetAll();
        GraphicsManager.getInstance().initHeadless();
        GameModule module = new DelegatingGameModule(new Sonic3kGameModule(), "test:carried-shield-camera-init") {
            @Override
            public LevelInitProfile getLevelInitProfile() {
                return REQUESTING_PROFILE;
            }

            @Override
            public TouchResponseTable createTouchResponseTable(GameDataSource source) {
                return null;
            }

            @Override
            public ObjectRegistry createObjectRegistry() {
                return EMPTY_S3K_REGISTRY;
            }
        };
        TestEnvironment.configureGameModuleFixture(module);
        SonicConfigurationService.getInstance()
                .setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
        SonicConfigurationService.getInstance()
                .setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        var gameplay = TestEnvironment.activeGameplayMode();
        level = gameplay.getLevelManager();
        player = new Knuckles("knuckles", (short) 0x80, (short) 0x100);
        gameplay.getSpriteManager().addSprite(player);
        level.initializeCollisionOnly(new WideEmptyTerrain(), 0, 0);
        level.initObjectManager();
        objectManager = level.getObjectManager();
        objectManager.reset(0);
    }

    @AfterEach
    void cleanup() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        TestEnvironment.resetAll();
        GraphicsManager.getInstance().resetState();
    }

    @Test
    void deferredReturnCameraInitKeepsCarriedShieldInFixedSlot() throws Exception {
        armPendingInitialProcessSpritesPass(LevelEntryProvenance.POSITIONED_RETURN_SPAWN);

        player.giveShield(ShieldType.BUBBLE);
        BubbleShieldObjectInstance shield = assertInstanceOf(BubbleShieldObjectInstance.class, player.getShieldObject());
        assertTrue(objectManager.getActiveObjects().contains(shield));
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex());

        ArbitraryDynamicObject unrelated = new ArbitraryDynamicObject();
        objectManager.addDynamicObject(unrelated);
        assertTrue(objectManager.getActiveObjects().contains(unrelated));

        player.setCentreX((short) 0x1800);
        player.setCentreY((short) 0x300);
        LevelEntryInitialization.initializeCamera(level, LevelEntryProvenance.POSITIONED_RETURN_SPAWN, 0x600);

        assertEquals(0x600, level.camera.getMaxY(), "restored camera maxY must be applied by positioned return init");
        assertTrue(player.hasShield(), "carried shield protection must remain active");
        assertEquals(ShieldType.BUBBLE, player.getShieldType());
        assertSame(shield, player.getShieldObject());
        assertFalse(shield.isDestroyed());
        assertTrue(objectManager.getActiveObjects().contains(shield),
                "deferred return camera initialization must not evict the live carried shield object");
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex(),
                "carried shield must remain in its fixed S3K Shield SST slot");
        assertFalse(objectManager.getActiveObjects().contains(unrelated),
                "relocated placement reset must still clear unrelated dynamic objects");

        objectManager.update(level.camera.getX(), player, List.of(), 0);
        assertTrue(objectManager.getActiveObjects().contains(shield),
                "carried shield must remain live after its first object pass");
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex());
    }

    @Test
    void elementalShieldsCheckWaterWhenInvincibilityEnds() {
        for (var type : List.of(ShieldType.FIRE, ShieldType.LIGHTNING)) {
            player.setInWater(false);
            player.setAnimationId(0);
            player.setInvincibleFrames(8);
            player.giveShield(type);
            var shield = assertInstanceOf(com.openggf.level.objects.ShieldObjectInstance.class,
                    player.getShieldObject());
            player.updateWaterState(player.getCentreY() - 1);
            assertTrue(player.isInWater());
            shield.update(1, player);
            assertSame(shield, player.getShieldObject());
            player.setInvincibleFrames(0);
            player.setSuperSonic(true);
            shield.update(2, player);
            assertTrue(player.hasShield());
            player.setSuperSonic(false);
            shield.update(3, player);
            assertFalse(player.hasShield());
            assertTrue(shield.isDestroyed());
        }
    }

    @Test
    void waterEntryCannotDelegateToAnEvictedShield() {
        player.giveShield(ShieldType.FIRE);
        objectManager.resetForSynchronousActTransition(0);
        player.updateWaterState(player.getCentreY() - 1);
        assertTrue(player.isInWater());
        assertFalse(player.hasShield());
    }

    @Test
    void shortInvincibleSwimKeepsTheShieldAfterSurfacing() {
        for (var type : List.of(ShieldType.FIRE, ShieldType.LIGHTNING)) {
            player.setAnimationId(0);
            player.setInvincibleFrames(8);
            player.giveShield(type);
            var shield = assertInstanceOf(com.openggf.level.objects.ShieldObjectInstance.class,
                    player.getShieldObject());
            player.updateWaterState(player.getCentreY() - 1);
            shield.update(1, player);
            player.updateWaterState(player.getCentreY() + 1);
            player.setInvincibleFrames(0);
            shield.update(2, player);
            assertFalse(player.isInWater());
            assertSame(shield, player.getShieldObject());
            assertEquals(type, player.getShieldType());
        }
    }

    @Test
    void continuationCarryShieldSurvivesSynchronousResetAndInitCamera() {
        level.writeCurrentZone(0x16);
        level.writeCurrentAct(0);
        LevelContinuationCarry.request(level, 0x16, 0, 50, 1200L, ShieldType.FIRE);
        LevelContinuationCarry.beginLoad(level.getTransitions(), 0x16, 0);

        LevelLoadContext ctx = new LevelLoadContext();
        ctx.setSpawnY(0x200);
        player.setCentreX((short) 0x900);
        player.setCentreY((short) 0x200);

        // Ordinary synchronous post-load order: Step 16 ResetPlayerState -> Step 17 InitCamera.
        level.resetPlayerForLevelStart(ctx);
        FireShieldObjectInstance shield = assertInstanceOf(FireShieldObjectInstance.class, player.getShieldObject());
        assertTrue(objectManager.getActiveObjects().contains(shield));
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex());

        level.initCameraForLevel();

        assertTrue(player.hasShield());
        assertEquals(ShieldType.FIRE, player.getShieldType());
        assertSame(shield, player.getShieldObject());
        assertTrue(objectManager.getActiveObjects().contains(shield),
                "Step 17 InitCamera must keep the shield granted by Step 16 LevelContinuationCarry.restoreShield");
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex());

        player.setCentreX((short) 0x1200);
        LevelCameraInitialization.recenterPositionedEntry(level);
        assertTrue(objectManager.getActiveObjects().contains(shield),
                "positioned camera recenter must also preserve the live carried shield");
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex());
    }

    @Test
    void positionedNativeStartRetainsTitleObjectAndCarriedShieldOnly() throws Exception {
        armPendingInitialProcessSpritesPass(LevelEntryProvenance.NATIVE_LEVEL_START);

        RetainedTitleStub titleOwner = new RetainedTitleStub();
        objectManager.addDynamicObjectAtSlot(titleOwner, 8);
        player.giveShield(ShieldType.LIGHTNING);
        LightningShieldObjectInstance shield =
                assertInstanceOf(LightningShieldObjectInstance.class, player.getShieldObject());
        ArbitraryDynamicObject unrelated = new ArbitraryDynamicObject();
        objectManager.addDynamicObject(unrelated);

        player.setCentreX((short) 0x1400);
        LevelCameraInitialization.recenterPositionedEntry(level);

        assertTrue(objectManager.getActiveObjects().contains(titleOwner),
                "positioned native start must still retain PositionedEntryRetainedObject");
        assertEquals(8, titleOwner.getSlotIndex());
        assertTrue(objectManager.getActiveObjects().contains(shield),
                "positioned native start must also retain the live carried shield");
        assertEquals(S3K_SHIELD_FIXED_SLOT, shield.getSlotIndex());
        assertFalse(objectManager.getActiveObjects().contains(unrelated),
                "unrelated dynamic objects must still be cleared");
    }

    @Test
    void fullObjectManagerResetStillClearsShieldAndCameraInitNeverResurrectsStaleOrDestroyedShield() {
        player.giveShield(ShieldType.FIRE);
        FireShieldObjectInstance evicted = assertInstanceOf(FireShieldObjectInstance.class, player.getShieldObject());
        assertTrue(objectManager.getActiveObjects().contains(evicted));

        // Real full clear (e.g. synchronous act transition / InitObjectSystem) clears everything.
        objectManager.resetForSynchronousActTransition(0);
        assertFalse(objectManager.getActiveObjects().contains(evicted),
                "full ObjectManager reset must still clear all dynamic occupants including slot 100");

        // Camera init must NOT resurrect a shield that was not live in this manager before relocation.
        player.setCentreX((short) 0xA00);
        level.initCameraForLevel();
        assertFalse(objectManager.getActiveObjects().contains(evicted),
                "placement reset must not resurrect a shield already absent from the active manager");

        // Destroyed shield must not be retained.
        player.giveShield(ShieldType.BUBBLE);
        BubbleShieldObjectInstance destroyedShield =
                assertInstanceOf(BubbleShieldObjectInstance.class, player.getShieldObject());
        destroyedShield.destroy();
        player.setCentreX((short) 0xC00);
        level.initCameraForLevel();
        assertFalse(objectManager.getActiveObjects().contains(destroyedShield),
                "placement reset must not retain a destroyed shield object");

        // Removed shield must not be retained.
        player.giveShield(ShieldType.LIGHTNING);
        LightningShieldObjectInstance removedShield =
                assertInstanceOf(LightningShieldObjectInstance.class, player.getShieldObject());
        player.removeShield();
        player.setCentreX((short) 0xE00);
        level.initCameraForLevel();
        assertFalse(objectManager.getActiveObjects().contains(removedShield),
                "placement reset must not retain a removed shield");
    }

    private void armPendingInitialProcessSpritesPass(LevelEntryProvenance provenance) throws Exception {
        LevelEntryInitialization.declareNextLoad(level, provenance);
        LevelLoadContext ctx = new LevelLoadContext();
        ctx.setIncludePostLoadAssembly(true);
        ctx.setAssemblyKind(LevelAssemblyKind.FRESH_LEVEL_ASSEMBLY);
        level.loadLevel(0, LevelLoadMode.FULL, ctx);
        assertTrue(level.hasPendingInitialProcessSpritesPass());
    }

    private static final LevelInitProfile REQUESTING_PROFILE = new LevelInitProfile() {
        @Override
        public List<InitStep> levelLoadSteps(LevelLoadContext context) {
            return List.of(new InitStep("RequestInitialProcessSprites", "test",
                    () -> context.requestInitialProcessSpritesFromProfile(
                            InitialProcessSpritesLifecycle.LOAD_THEN_PROCESS_ONCE)));
        }

        @Override
        public List<InitStep> levelTeardownSteps() {
            return List.of();
        }

        @Override
        public List<InitStep> perTestResetSteps() {
            return List.of();
        }

        @Override
        public List<StaticFixup> postTeardownFixups() {
            return List.of();
        }
    };

    private static final ObjectRegistry EMPTY_S3K_REGISTRY = new ObjectRegistry() {
        @Override
        public ObjectInstance create(ObjectSpawn spawn) {
            return null;
        }

        @Override
        public void reportCoverage(List<ObjectSpawn> spawns) {
        }

        @Override
        public String getPrimaryName(int objectId) {
            return "empty";
        }

        @Override
        public ObjectSlotLayout objectSlotLayout() {
            return ObjectSlotLayout.SONIC_3K;
        }
    };

    private static final class ArbitraryDynamicObject extends AbstractObjectInstance {
        ArbitraryDynamicObject() {
            super(null, "ArbitraryDynamic");
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class RetainedTitleStub extends AbstractObjectInstance
            implements PositionedEntryRetainedObject {
        RetainedTitleStub() {
            super(null, "RetainedTitleStub");
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }

    private static final class WideEmptyTerrain extends AbstractLevel {
        WideEmptyTerrain() {
            super(0);
            palettes = new Palette[PALETTE_COUNT];
            java.util.Arrays.setAll(palettes, ignored -> new Palette());
            patterns = new Pattern[]{new Pattern()};
            chunks = new Chunk[]{new Chunk()};
            blocks = new Block[]{new Block()};
            solidTiles = new SolidTile[]{new SolidTile(0, new byte[16], new byte[16], (byte) 0)};
            patternCount = chunkCount = blockCount = solidTileCount = 1;
            map = new Map(2, 64, 16);
            minX = 0;
            maxX = 0x3000;
            minY = 0;
            maxY = 0x1000;
            objects = List.of();
            rings = List.of();
        }
    }
}
