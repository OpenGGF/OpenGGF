package com.openggf.sprites.render;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.S3kFormTier;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kPlayerArt;
import com.openggf.game.sonic3k.Sonic3kSuperStateController;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.SpritePresentation;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.SuperState;
import com.openggf.tests.FullReset;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S3K followers after the first sidekick that draw shared art: Super Sonic through
 * transformation, rewind and reversion draws exactly what a private-bank follower draws, and
 * head-scaled followers reuse their head companion banks across team admissions.
 */
@ExtendWith(SingletonResetExtension.class)
@FullReset
@RequiresRom(SonicGame.SONIC_3K)
class TestSharedFollowerFormsRom {
    private RomByteReader reader;
    private SpriteArtSet sonic;

    @BeforeEach
    void setup() throws Exception {
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        TestEnvironment.activeGameplayMode();
        GameServices.graphics().initHeadless();
        GameServices.level().resetLevelGamestate(GameModuleRegistry.getCurrent().createLevelState());
        GameServices.sprites().clearAllSprites();
        for (int i = 0; i < 7; i++) GameServices.gameState().markEmeraldCollected(i);
        reader = RomByteReader.fromRom(TestEnvironment.currentRom());
        sonic = new Sonic3kPlayerArt(reader).loadFormArtSet("sonic", S3kFormTier.NORMAL);
    }

    @Test
    void sharedSuperSonicFollowerMatchesAPrivateBankThroughTransformRewindAndRevert() throws Exception {
        Sonic main = new Sonic("sonic", (short) 0, (short) 0);
        GameServices.sprites().addSprite(main, "sonic");
        main.setSpriteRenderer(new PlayerSpriteRenderer(sonic));
        // The reference follower has a private bank, as the first sidekick does.
        Sonic reference = follower("sonic_p2");
        int base = GameServices.level().reserveSidekickPatternBank(sonic.bankSize());
        reference.setSpriteRenderer(new PlayerSpriteRenderer(shift(sonic, base)));
        // The shared follower draws the admitted team's pool, as sidekick 2 onwards do.
        Sonic follower = follower("sonic_p3");
        var pool = new SharedPlayableArt(GameServices.level()::reserveSidekickPatternBank);
        pool.place(sonic);
        pool.seal();
        follower.setSpriteRenderer(pool.renderer(sonic, GameServices.graphics()));
        int reservedBeforeSuper = GameServices.level().reserveSidekickPatternBank(0);

        var referenceNormal = reference.getSpriteRenderer();
        var followerNormal = follower.getSpriteRenderer();
        assertTrue(SharedPlayableArt.isShared(followerNormal));
        compare(referenceNormal, followerNormal, sonic, 1, "normal");

        var referenceController = controller(reference);
        var followerController = controller(follower);
        activate(referenceController);
        activate(followerController);
        var referenceSuper = reference.getSpriteRenderer();
        var followerSuper = follower.getSpriteRenderer();
        assertNotSame(followerNormal, followerSuper);
        SpriteArtSet superArt = new Sonic3kPlayerArt(reader).loadFormArtSet("sonic", S3kFormTier.SUPER);
        // Super Sonic's art is drawable from resident tiles and its tiles are Sonic's, so the
        // follower's Super form reserves nothing more: it draws the same pool.
        assertTrue(SharedPlayableArt.drawsWithoutComposites(superArt));
        assertTrue(SharedPlayableArt.samePool(followerNormal, followerSuper));
        assertFalse(SharedPlayableArt.isShared(referenceSuper));
        assertEquals(reservedBeforeSuper + superArt.bankSize(), GameServices.level().reserveSidekickPatternBank(0),
                "only the private reference reserved a Super bank");
        compare(referenceSuper, followerSuper, superArt, 2, "super");

        var referenceSnapshot = reference.captureRewindState();
        var followerSnapshot = follower.captureRewindState();
        referenceController.debugDeactivate();
        followerController.debugDeactivate();
        assertSame(referenceNormal, reference.getSpriteRenderer());
        assertSame(followerNormal, follower.getSpriteRenderer());
        compare(referenceNormal, followerNormal, sonic, 3, "reverted");

        reference.restoreRewindState(referenceSnapshot);
        follower.restoreRewindState(followerSnapshot);
        assertSame(referenceSuper, reference.getSpriteRenderer());
        assertSame(followerSuper, follower.getSpriteRenderer(), "rewind restores the follower's shared Super form");
        compare(referenceSuper, followerSuper, superArt, 4, "rewound");

        referenceController.debugDeactivate();
        followerController.debugDeactivate();
        assertSame(followerNormal, follower.getSpriteRenderer());
        compare(referenceNormal, followerNormal, sonic, 5, "reverted after rewind");
        reference.setRingCount(50);
        follower.setRingCount(50);
        reference.setInvincibleFrames(0);
        follower.setInvincibleFrames(0);
        activate(referenceController);
        activate(followerController);
        assertSame(followerSuper, follower.getSpriteRenderer(), "repeated activation keeps the shared Super form");
        compare(referenceSuper, followerSuper, superArt, 6, "super again");
    }

    @Test
    void headScaledSharedFollowersReuseTheirCompanionBanksAcrossAdmissions() {
        var graphics = new GraphicsManager();
        graphics.setHeadlessMode(true);
        int frame = maskedHeadFrame(new PlayerSpriteRenderer(sonic, graphics));
        var scaled = new SpritePresentation.Subject("follower", SpritePresentation.Part.BODY, false, 125);
        int followers = 4;
        // More admissions than the companion namespace has banks: a key per new renderer
        // would exhaust it.
        int banks = PatternAtlasRange.PLAYER_PRESENTATION.size() / 256;
        for (int admission = 0; admission <= banks + 44; admission++) {
            var pool = new SharedPlayableArt(TestSharedPlayableArt.allocator());
            pool.place(sonic);
            pool.seal();
            List<PlayerSpriteRenderer> team = new ArrayList<>();
            for (int i = 0; i < followers; i++) team.add(pool.renderer(sonic, graphics));
            SpritePresentation.withSubject(graphics, scaled,
                    () -> team.forEach(renderer -> renderer.drawFrame(frame, 160, 112, false, false)));
        }
        // The draws took exactly one companion bank per follower; the next key takes the next.
        assertEquals(PatternAtlasRange.PLAYER_PRESENTATION.base() + followers * 256,
                graphics.playerHeadFragmentBase(Integer.MIN_VALUE));
    }

    /** A frame of the stock S3K Sonic profile whose head the presentation masks. */
    private static int maskedHeadFrame(PlayerSpriteRenderer renderer) {
        for (int frame = 1; frame < 0x100; frame++) {
            if (renderer.getFrameBounds(frame, false, false).width() > 0
                    && renderer.headPresentationReason(frame).isEmpty()) return frame;
        }
        throw new AssertionError("no masked head frame in the stock S3K Sonic profile");
    }

    private static void compare(PlayerSpriteRenderer expected, PlayerSpriteRenderer actual, SpriteArtSet art,
                                long seed, String name) {
        SharedArtTestAccess.assertSameTiles(expected, actual, art.mappingFrames().size(), seed, name);
    }

    private static SpriteArtSet shift(SpriteArtSet art, int base) {
        return new SpriteArtSet(art.artTiles(), art.mappingFrames(), art.dplcFrames(), art.paletteIndex(), base,
                art.frameDelay(), art.bankSize(), art.animationProfile(), art.animationSet());
    }

    private static Sonic follower(String name) {
        Sonic player = new Sonic(name, (short) 0, (short) 0);
        player.setCpuControlled(true);
        return player;
    }

    private Sonic3kSuperStateController controller(AbstractPlayableSprite player) {
        player.setRingCount(50);
        var controller = new Sonic3kSuperStateController(player);
        player.setSuperStateController(controller);
        controller.loadRomData(reader);
        return controller;
    }

    private static void activate(Sonic3kSuperStateController controller) {
        assertTrue(controller.activateFromAirAbility());
        for (int i = 0; i < 30; i++) controller.update();
        assertEquals(SuperState.SUPER, controller.getState());
    }
}
