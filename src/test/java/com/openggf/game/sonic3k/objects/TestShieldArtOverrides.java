package com.openggf.game.sonic3k.objects;

import com.openggf.game.BonusStageType;
import com.openggf.game.GameModule;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.internal.CarriedShieldAnimation;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.LevelManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.ShieldObjectInstance;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.managers.SpindashDustController;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.Tails;
import com.openggf.sprites.render.PlayerSpriteRenderer;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A mod's {@code artOverrides} entry for an S3&K shield key reaches the real shield objects. */
@ExtendWith(SingletonResetExtension.class)
@FullReset
@Isolated
class TestShieldArtOverrides {
    private static final int NATIVE_FRAMES = 0x18;
    private static final int NATIVE_BANK = PatternAtlasRange.TRANSIENT_EFFECTS.base() + 0x200;
    private static final int BASE_OBJECT_TILES = 5;
    private static final int OVERLAY_BASE = PatternAtlasRange.OBJECTS.base() + BASE_OBJECT_TILES;
    private static final byte NATIVE_PIXEL = 3;

    enum Shield {
        FIRE(Sonic3kObjectArtKeys.FIRE_SHIELD, FireShieldObjectInstance::new),
        LIGHTNING(Sonic3kObjectArtKeys.LIGHTNING_SHIELD, LightningShieldObjectInstance::new),
        BUBBLE(Sonic3kObjectArtKeys.BUBBLE_SHIELD, BubbleShieldObjectInstance::new),
        INSTA(Sonic3kObjectArtKeys.INSTA_SHIELD, InstaShieldObjectInstance::new);

        final String key;
        final Function<AbstractPlayableSprite, ShieldObjectInstance> factory;

        Shield(String key, Function<AbstractPlayableSprite, ShieldObjectInstance> factory) {
            this.key = key;
            this.factory = factory;
        }
    }

    private GraphicsManager graphics;
    private int nextNativeBank;

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(new Sonic3kGameModule());
        graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        nextNativeBank = NATIVE_BANK;
    }

    @ParameterizedTest
    @EnumSource(Shield.class)
    void overriddenShieldDrawsTheReplacementSheet(Shield shield) {
        var provider = overlay(shield.key, sheet(NATIVE_FRAMES, 1));
        var sonic = player(new Sonic("sonic", (short) 0x120, (short) 0x140));
        var object = activate(shield, sonic, provider);

        var tiles = draw(object);

        assertEquals(1, tiles.size(), "one replacement piece");
        assertEquals(OVERLAY_BASE + mappingFrame(object), tiles.getFirst().patternId());
        assertEquals(sonic.getCentreX(), Math.round(tiles.getFirst().x()));
    }

    @ParameterizedTest
    @EnumSource(Shield.class)
    void aPackThatOverridesNothingHereKeepsTheRomBank(Shield shield) {
        var stock = activate(shield, player(new Sonic("sonic", (short) 0x120, (short) 0x140)), nativeProvider());
        nextNativeBank = NATIVE_BANK;
        var other = activate(shield, player(new Sonic("sonic", (short) 0x120, (short) 0x140)),
                overlay("unrelated", sheet(NATIVE_FRAMES, 1)));

        var expected = draw(stock);
        assertEquals(NATIVE_BANK, expected.getFirst().patternId());
        assertEquals(expected, draw(other));
    }

    @ParameterizedTest
    @EnumSource(Shield.class)
    void everyTeamMemberHoldingTheShieldShowsTheReplacement(Shield shield) {
        var provider = overlay(shield.key, sheet(NATIVE_FRAMES, 1));
        var tails = player(new Tails("tails", (short) 0x80, (short) 0x140));
        tails.setCpuControlled(true);
        for (var holder : List.of(player(new Sonic("sonic", (short) 0x120, (short) 0x140)), tails)) {
            var object = activate(shield, holder, provider);
            var tiles = draw(object);
            assertEquals(List.of(OVERLAY_BASE + mappingFrame(object)), ids(tiles), holder.getCode());
            assertEquals(holder.getCentreX(), Math.round(tiles.getFirst().x()));
        }
    }

    @ParameterizedTest
    @EnumSource(Shield.class)
    void aReplacementFrameMayUseMoreTilesThanTheRomShieldBank(Shield shield) {
        var object = activate(shield, player(new Sonic("sonic", (short) 0x120, (short) 0x140)),
                overlay(shield.key, sheet(NATIVE_FRAMES, 48)));
        int first = OVERLAY_BASE + mappingFrame(object) * 48;
        assertEquals(IntStream.range(first, first + 48).boxed().toList(),
                ids(draw(object)).stream().sorted().toList());
    }

    @ParameterizedTest
    @EnumSource(Shield.class)
    void framesTheReplacementLeavesOutDrawNothing(Shield shield) {
        var object = activate(shield, player(new Sonic("sonic", (short) 0x120, (short) 0x140)),
                overlay(shield.key, sheet(0, 1)));
        assertTrue(draw(object).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Shield.class, names = "INSTA", mode = EnumSource.Mode.EXCLUDE)
    void detachedShieldPicturesUseTheReplacement(Shield shield) {
        int frames = 2;
        var object = activate(shield, player(new Sonic("sonic", (short) 0x120, (short) 0x140)),
                overlay(shield.key, sheet(frames, 48)));
        var animated = (CarriedShieldAnimation) object;

        var pose = animated.shieldPose();
        assertSame(pose.art(), animated.shieldPose().art(), "one streamed set per shield");
        assertReplacement(pose, frames);

        var playback = animated.detachedPlayback();
        for (int step = 0; step < NATIVE_FRAMES; step++) assertReplacement(playback.step(false), frames);
    }

    @Test
    void lightningSparksUseTheirOwnReplacement() {
        var provider = overlay(Sonic3kObjectArtKeys.LIGHTNING_SPARK, sheet(3, 1));
        var spark = ObjectConstructionContext.construct(services(provider),
                () -> new LightningSparkObjectInstance(0x100, 0x100, 0, 0, scripts(), new Pattern[]{
                        pixel(NATIVE_PIXEL), pixel(NATIVE_PIXEL), pixel(NATIVE_PIXEL), pixel(NATIVE_PIXEL),
                        pixel(NATIVE_PIXEL)}));
        spark.setServices(services(provider));
        assertEquals(List.of(OVERLAY_BASE), ids(draw(spark)));
    }

    /** The LBZ1 start hands each player's dust controller the splash that plays at the surface. */
    @Test
    void surfaceSplashUsesItsReplacement() {
        // SpindashDustController plays Ani_DashSplashDrown frames $16-$1D.
        var provider = overlay(Sonic3kObjectArtKeys.SURFACE_SPLASH, sheet(0x1E, 48));
        var sonic = player(new Sonic("sonic", (short) 0x120, (short) 0x600));
        var dust = new SpindashDustController(sonic, null);
        sonic.setSpindashDustController(dust);
        var level = mock(LevelManager.class);
        var frame = new AtomicInteger();
        when(level.getFrameCounter()).thenAnswer(call -> frame.incrementAndGet());
        var services = new TestObjectServices() {
            @Override public ObjectPlayerQuery playerQuery() {
                return new ObjectPlayerQuery(() -> sonic, List::of);
            }
        };
        var module = module(provider);
        services.withGameModule(module).withGraphicsManager(graphics).withLevelManager(level);
        var launch = ObjectConstructionContext.construct(services,
                () -> new Lbz1GroundLaunchIntroInstance(new ObjectSpawn(0x120, 0x600, 0, 0, 0, false, 0)));
        launch.setServices(services);
        launch.applyInitialHoldForLevelStart();
        for (int i = 0; i < 90 && !dust.isSurfaceSplashActive(); i++) launch.update(i, sonic);
        assertTrue(dust.isSurfaceSplashActive(), "the launch reached the surface");

        assertEquals(48, prepare(dust::draw).tiles().size());
    }

    /** The authored bonus invitation shows its star family over an unused star post. */
    @Test
    void starPostInvitationUsesItsReplacement() {
        var base = nativeProvider();
        when(base.tryQueueStarPostInvitationArt(anyInt())).thenReturn(true);
        var provider = overlay(base, Map.of(ObjectArtKeys.CHECKPOINT, sheet(5, 1),
                ObjectArtKeys.CHECKPOINT_STAR_YELLOW, sheet(3, 1)));
        var level = mock(LevelManager.class);
        when(level.getObjectRenderManager()).thenReturn(new ObjectRenderManager(provider));
        var services = services(provider).withLevelManager(level);
        var post = ObjectConstructionContext.construct(services, () -> Sonic3kStarPostObjectInstance.withInvitation(
                new ObjectSpawn(0x100, 0x100, Sonic3kObjectIds.STAR_POST, 1, 0, false, 0), BonusStageType.GUMBALL));
        post.setServices(services);
        post.setSlotIndex(4);
        post.update(0, null);

        int star = provider.getRenderer(ObjectArtKeys.CHECKPOINT_STAR_YELLOW).getPatternBase() + 1;
        assertEquals(List.of(star, star), ids(draw(post)).stream().filter(id -> id == star).toList());
    }

    /** Boss and transformation art registers on the game's own provider, under the overlay. */
    @ParameterizedTest
    @EnumSource(Shield.class)
    void replacementSurvivesObjectArtLoadedDuringTheAct(Shield shield) {
        var base = nativeProvider();
        var provider = overlay(base, shield.key, sheet(NATIVE_FRAMES, 1));
        var object = activate(shield, player(new Sonic("sonic", (short) 0x120, (short) 0x140)), provider);
        draw(object);

        int late = 64;
        when(base.getRegularPatternCount()).thenReturn(BASE_OBJECT_TILES + late);
        when(base.ensurePatternsCached(any(), anyInt()))
                .thenAnswer(call -> (int) call.getArgument(1) + BASE_OBJECT_TILES + late);

        assertEquals(List.of(OVERLAY_BASE + late + mappingFrame(object)), ids(draw(object)));
    }

    private void assertReplacement(CarriedShieldAnimation.Pose pose, int frames) {
        assertNotNull(pose);
        assertTrue(pose.mappingFrame() < pose.art().mappingFrames().size(), "native scripts stay in range");
        if (pose.mappingFrame() >= frames) {
            assertTrue(pose.art().mappingFrames().get(pose.mappingFrame()).pieces().isEmpty());
            return;
        }
        int[] resident = resident(pose.art(), pose.mappingFrame());
        for (int i = 0; i < 48; i++) assertEquals(tileValue(pose.mappingFrame() * 48 + i), resident[i]);
    }

    /** First pixel of every tile the frame's mapping shows, after its own tile load. */
    private static int[] resident(SpriteArtSet art, int frame) {
        var bank = new com.openggf.level.render.DynamicPatternBank(0, art.bankSize());
        bank.applyRequests(art.dplcFrames().get(frame).requests(), art.artTiles());
        return art.mappingFrames().get(frame).pieces().stream()
                .flatMapToInt(piece -> IntStream.range(piece.tileIndex(),
                        piece.tileIndex() + piece.widthTiles() * piece.heightTiles()))
                .map(tile -> bank.getPatterns()[tile].getPixel(0, 0)).toArray();
    }

    private ShieldObjectInstance activate(Shield shield, AbstractPlayableSprite holder, ObjectArtProvider provider) {
        var services = services(provider);
        var object = ObjectConstructionContext.construct(services, () -> shield.factory.apply(holder));
        object.setServices(services);
        if (object instanceof InstaShieldObjectInstance insta) insta.triggerAttack();
        for (int frame = 0; frame < 3; frame++) object.update(frame, holder);
        return object;
    }

    private static int mappingFrame(ShieldObjectInstance shield) {
        // Three updates play the scripts' first three frames, 0, 1, 2.
        assertFalse(shield.isDestroyed());
        return 2;
    }

    private TestObjectServices services(ObjectArtProvider provider) {
        return new TestObjectServices().withGameModule(module(provider)).withGraphicsManager(graphics);
    }

    private static GameModule module(ObjectArtProvider provider) {
        var module = mock(GameModule.class);
        when(module.getObjectArtProvider()).thenReturn(provider);
        return module;
    }

    private ObjectArtOverlayProvider overlay(String key, ObjectSpriteSheet sheet) {
        return overlay(nativeProvider(), key, sheet);
    }

    private ObjectArtOverlayProvider overlay(Sonic3kObjectArtProvider base, String key, ObjectSpriteSheet sheet) {
        return overlay(base, Map.of(key, sheet));
    }

    private ObjectArtOverlayProvider overlay(Sonic3kObjectArtProvider base, Map<String, ObjectSpriteSheet> sheets) {
        // Stacked, as two enabled packs are.
        var inner = new ObjectArtOverlayProvider(base, sheets);
        var outer = new ObjectArtOverlayProvider(inner, Map.of());
        outer.ensurePatternsCached(graphics, PatternAtlasRange.OBJECTS.base());
        return outer;
    }

    /** The parts of the S3K provider the shield objects read, with synthetic streamed ROM art. */
    private Sonic3kObjectArtProvider nativeProvider() {
        var provider = mock(Sonic3kObjectArtProvider.class);
        var mapping = new SpriteMappingFrame(List.of(new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0)));
        var dplc = new SpriteDplcFrame(List.of(new TileLoadRequest(0, 1)));
        Function<Integer, SpriteArtSet> art = base -> new SpriteArtSet(new Pattern[]{pixel(NATIVE_PIXEL)},
                Collections.nCopies(NATIVE_FRAMES, mapping), Collections.nCopies(NATIVE_FRAMES, dplc),
                0, base, 1, 1, null, scripts());
        when(provider.getShieldArtSet(anyString())).thenReturn(art.apply(NATIVE_BANK));
        when(provider.getShieldDplcRenderer(anyString(), any()))
                .thenAnswer(call -> new PlayerSpriteRenderer(art.apply(nextNativeBank), graphics));
        when(provider.getSurfaceSplashRenderer()).thenReturn(new PlayerSpriteRenderer(art.apply(NATIVE_BANK), graphics));
        when(provider.getRegularPatternCount()).thenReturn(BASE_OBJECT_TILES);
        when(provider.ensurePatternsCached(any(), anyInt()))
                .thenAnswer(call -> (int) call.getArgument(1) + BASE_OBJECT_TILES);
        return provider;
    }

    /** Script 0 and the insta-shield's attack script 1 both count up through the frames. */
    private static SpriteAnimationSet scripts() {
        var set = new SpriteAnimationSet();
        var frames = IntStream.range(0, 6).boxed().toList();
        set.addScript(0, new SpriteAnimationScript(0, frames, SpriteAnimationEndAction.LOOP, 0));
        set.addScript(1, new SpriteAnimationScript(0, frames, SpriteAnimationEndAction.LOOP, 0));
        return set;
    }

    /** Every frame is one row of its own consecutive 1x1 tiles, each tile a known colour. */
    private static ObjectSpriteSheet sheet(int frames, int tilesPerFrame) {
        var patterns = IntStream.range(0, Math.max(1, frames * tilesPerFrame))
                .mapToObj(i -> pixel(tileValue(i))).toArray(Pattern[]::new);
        var mappings = new ArrayList<SpriteMappingFrame>();
        for (int frame = 0; frame < frames; frame++) {
            var pieces = new ArrayList<SpriteMappingPiece>();
            for (int i = 0; i < tilesPerFrame; i++) {
                pieces.add(new SpriteMappingPiece(i * 8, 0, 1, 1, frame * tilesPerFrame + i, false, false, 0));
            }
            mappings.add(new SpriteMappingFrame(pieces));
        }
        return new ObjectSpriteSheet(patterns, mappings, 0, 0);
    }

    private static byte tileValue(int tile) {
        return (byte) (1 + tile % 13);
    }

    private static Pattern pixel(byte value) {
        var pattern = new Pattern();
        pattern.setPixel(0, 0, value);
        return pattern;
    }

    private <T extends AbstractPlayableSprite> T player(T sprite) {
        sprite.setMappingFrame(0);
        return sprite;
    }

    private List<SpritePresentation.Tile> draw(com.openggf.level.objects.ObjectInstance object) {
        return prepare(() -> object.appendRenderCommands(new ArrayList<>())).tiles();
    }

    private SpritePresentation.Frame prepare(Runnable draw) {
        return SpritePresentationRenderer.prepare(graphics, 0, 0, () -> {
            SpritePresentation.layer(graphics, SpritePresentation.Layer.OBJECT);
            draw.run();
        });
    }

    private static List<Integer> ids(List<SpritePresentation.Tile> tiles) {
        return tiles.stream().map(SpritePresentation.Tile::patternId).toList();
    }
}
