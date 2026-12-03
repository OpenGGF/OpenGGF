package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameRng;
import com.openggf.game.CharacterKey;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestBubblerObjectInstance {

    @Test
    void makerBeginsFirstProductionDispatchBeforeRenderVisibilityRefresh() {
        WaterSystem waterSystem = new WaterSystem() {
            @Override
            public boolean hasWater(int zoneId, int actId) {
                return true;
            }

            @Override
            public int getWaterLevelY(int zoneId, int actId) {
                return 0x0040;
            }
        };
        StubObjectServices services = new StubObjectServices() {
            @Override
            public WaterSystem waterSystem() {
                return waterSystem;
            }
        };
        long seed = 0x14A7ABBBL;
        services.rng().setSeed(seed);
        BubblerObjectInstance maker =
                new BubblerObjectInstance(new ObjectSpawn(0x0190, 0x0080, 0x54, 0x80, 0, false, 0));
        maker.setServices(services);

        maker.update(0, null);

        assertNotEquals(seed, services.rng().getSeed(),
                "SetUp_ObjAttributes render_flags=$84 makes the first maker dispatch production-eligible");
    }

    @Test
    void makerAllocatesThenDrawsPositionAndSubtypeFromOneStream() {
        MakerHarness harness = makerHarness(0x12345678L);
        GameRng expected = new GameRng(GameRng.Flavour.S3K, 0x12345678L);
        BubblerObjectInstance maker = makerAt(harness, 160);

        maker.update(0, null);

        int type;
        do {
            type = expected.nextWord();
        } while ((type & 7) >= 6);
        expected.nextWord();
        int x = 160 + (expected.nextWord() & 0x0F) - 8;
        expected.nextWord();
        if ((type & 7) == 0) {
            expected.nextWord();
        }
        var bubble = harness.manager().activeObjectsOfType(BubblerObjectInstance.class).iterator().next();
        assertEquals(x, bubble.getSpawn().x());
        assertEquals(expected.getSeed(), harness.services().rng().getSeed());
    }

    @Test
    void makerKeepsProducingWithinItsSixteenPixelRenderWidth() {
        MakerHarness harness = makerHarness(0x12345678L);
        BubblerObjectInstance maker = makerAt(harness, 335);
        for (int pass = 0; pass < 700; pass++) maker.update(pass, null);
        long afterFirstBurst = harness.services().rng().getSeed();
        for (int pass = 700; pass < 1200; pass++) maker.update(pass, null);
        assertNotEquals(afterFirstBurst, harness.services().rng().getSeed(),
                "Render_Sprites keeps width_pixels=$10 makers visible at the right edge");
    }

    @Test
    void makerLeavingTheWindowClearsItsRespawnBit() {
        MakerHarness harness = makerHarness(0x12345678L);
        BubblerObjectInstance maker = makerAt(harness, 0x1000);
        maker.update(0, null);
        assertTrue(maker.isDestroyed());
        assertTrue(maker.isDestroyedRespawnable(), "loc_2FB7E");
    }

    @Test
    void risingBubbleIsDeletedBelowTheZeroHeightRenderBound() {
        MakerHarness harness = makerHarness(0x12345678L);
        BubblerObjectInstance bubble =
                new BubblerObjectInstance(new ObjectSpawn(160, 224 + 8, 0x54, 0, 0, false, 0));
        bubble.setServices(harness.services());
        bubble.update(0, null);
        assertTrue(bubble.isDestroyed());
    }

    private record MakerHarness(TestObjectServices services, ObjectManager manager) { }

    private static MakerHarness makerHarness(long seed) {
        AbstractObjectInstance.resetCameraBoundsForTests();
        WaterSystem water = new WaterSystem() {
            @Override
            public boolean hasWater(int zoneId, int actId) {
                return true;
            }

            @Override
            public int getWaterLevelY(int zoneId, int actId) {
                return 0x0020;
            }
        };
        TestObjectServices services = new TestObjectServices() {
            @Override
            public WaterSystem waterSystem() {
                return water;
            }
        };
        services.withRng(new GameRng(GameRng.Flavour.S3K, seed));
        ObjectManager manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                GraphicsManager.getInstance(), null, services);
        services.withDirectObjectManager(manager);
        return new MakerHarness(services, manager);
    }

    private static BubblerObjectInstance makerAt(MakerHarness harness, int x) {
        BubblerObjectInstance maker =
                new BubblerObjectInstance(new ObjectSpawn(x, 112, 0x54, 0x80, 0, false, 0));
        maker.setServices(harness.services());
        return maker;
    }

    @Test
    void childBubbleInitializesWobbleAngleFromSharedRomRng() {
        StubObjectServices services = new StubObjectServices();
        long seed = 0x14A7ABBBL;
        services.rng().setSeed(seed);
        GameRng expected = new GameRng(GameRng.Flavour.S3K, seed);

        BubblerObjectInstance bubble =
                new BubblerObjectInstance(new ObjectSpawn(0x1200, 0x0400, 0x54, 0, 0, false, 0));
        bubble.setServices(services);

        bubble.update(0, null);

        assertEquals(expected.nextByte(), bubble.getWobbleAngleForTest() & 0xFF,
                "Obj_Bubbler initializes angle(a0) from Random_Number, sharing the global S3K RNG stream");
        assertEquals(expected.getSeed(), services.rng().getSeed(),
                "Bubbler must advance the same RNG stream later CNZ balloons use");
    }

    @Test
    void queryOnlySidekickCanCollectLargeBubbleWhenRawSidekickListIsEmpty() {
        TrackingPlayer main = submergedPlayer("sonic", 0x300, 0x300);
        TrackingPlayer sidekick = submergedPlayer("tails", 0x100, 0x100);
        BubblerObjectInstance bubble = largeBubbleAt(0x100, 0x100);
        QueryOnlyPlayerServices services = new QueryOnlyPlayerServices(main, List.of(sidekick));
        bubble.setServices(services);

        updateUntilBubbleCollected(bubble, main, sidekick);

        assertEquals(0, main.replenishAirCalls);
        assertEquals(1, sidekick.replenishAirCalls,
                "Bubbler participation should come from ObjectPlayerQuery, not the raw sidekick list");
        assertEquals(1, services.sfxCalls,
                "The bubble should play its pickup SFX once when the query-only sidekick consumes it");
    }

    @Test
    void firstEligiblePlayerConsumesBubbleAndLaterActorsCannotAlsoConsumeIt() {
        TrackingPlayer main = submergedPlayer("sonic", 0x100, 0x100);
        TrackingPlayer sidekick = submergedPlayer("tails", 0x100, 0x100);
        BubblerObjectInstance bubble = largeBubbleAt(0x100, 0x100);
        QueryOnlyPlayerServices services = new QueryOnlyPlayerServices(main, List.of(sidekick));
        bubble.setServices(services);

        updateUntilBubbleCollected(bubble, main, main, sidekick);

        assertEquals(1, main.replenishAirCalls,
                "The main/update player keeps first pickup priority when multiple actors overlap one bubble");
        assertEquals(0, sidekick.replenishAirCalls,
                "Once a bubble is consumed, later query participants must not consume it in the same update");
        assertEquals(1, services.sfxCalls);
    }

    @Test
    void updatePlayerStillConsumesBeforeQueriedSidekickWhenQueryMainIsUnavailable() {
        TrackingPlayer updatePlayer = submergedPlayer("sonic", 0x100, 0x100);
        TrackingPlayer sidekick = submergedPlayer("tails", 0x100, 0x100);
        BubblerObjectInstance bubble = largeBubbleAt(0x100, 0x100);
        QueryOnlyPlayerServices services = new QueryOnlyPlayerServices(null, List.of(sidekick));
        bubble.setServices(services);

        updateUntilBubbleCollected(bubble, updatePlayer, updatePlayer, sidekick);

        assertEquals(1, updatePlayer.replenishAirCalls,
                "The update(...) player is the observable main participant when ObjectPlayerQuery has no main");
        assertEquals(0, sidekick.replenishAirCalls);
        assertEquals(1, services.sfxCalls);
    }

    @Test
    void largeBubblePreservesNonSonicRollingStatusLikeRetailObjectBranch() {
        TrackingPlayer tails = submergedPlayer("tails", 0x100, 0x100);
        tails.setRolling(true);
        BubblerObjectInstance bubble = largeBubbleAt(0x100, 0x100);
        QueryOnlyPlayerServices services = new QueryOnlyPlayerServices(null, List.of(tails));
        bubble.setServices(services);

        updateUntilBubbleCollected(bubble, tails, tails);

        assertEquals(1, tails.replenishAirCalls);
        assertEquals(true, tails.getRolling(),
                "Obj_Bubbler's non-Obj_Sonic branch restores radii without clearing Status_Roll");
        assertEquals(9, tails.getXRadius(), "loc_2FC5A literal x_radius");
        assertEquals(15, tails.getYRadius(), "loc_2FC5A literal y_radius, not test-double defaults");
    }

    private static BubblerObjectInstance largeBubbleAt(int x, int y) {
        return new BubblerObjectInstance(new ObjectSpawn(x, y, 0x54, 2, 0, false, 0));
    }

    private static TrackingPlayer submergedPlayer(String code, int x, int y) {
        TrackingPlayer player = new TrackingPlayer(code, x, y);
        player.setInWater(true);
        return player;
    }

    private static void updateUntilBubbleCollected(BubblerObjectInstance bubble,
                                                   PlayableEntity updatePlayer,
                                                   TrackingPlayer... overlappingPlayers) {
        for (int frame = 0; frame < 90 && totalReplenishAirCalls(overlappingPlayers) == 0; frame++) {
            for (TrackingPlayer player : overlappingPlayers) {
                player.setCentreX((short) bubble.getX());
                player.setCentreY((short) (bubble.getY() + 1));
            }
            bubble.update(frame, updatePlayer);
        }
    }

    private static int totalReplenishAirCalls(TrackingPlayer... players) {
        int total = 0;
        for (TrackingPlayer player : players) {
            total += player.replenishAirCalls;
        }
        return total;
    }

    private static final class TrackingPlayer extends TestablePlayableSprite {
        private int replenishAirCalls;
        private final CharacterKey character;

        private TrackingPlayer(String code, int x, int y) {
            super(code, (short) x, (short) y);
            character = CharacterKey.builtin(code);
            setCentreX((short) x);
            setCentreY((short) y);
        }

        @Override
        public CharacterKey characterKey() { return character; }

        @Override
        public void replenishAir() {
            replenishAirCalls++;
            super.replenishAir();
        }

        @Override
        public void replenishAirPreservingRollingStatus() {
            replenishAirCalls++;
            super.replenishAirPreservingRollingStatus();
        }
    }

    private static final class QueryOnlyPlayerServices extends TestObjectServices {
        private final PlayableEntity main;
        private final List<? extends PlayableEntity> queriedSidekicks;
        private int sfxCalls;

        private QueryOnlyPlayerServices(PlayableEntity main, List<? extends PlayableEntity> queriedSidekicks) {
            this.main = main;
            this.queriedSidekicks = List.copyOf(queriedSidekicks);
            withWaterSystem(new AlwaysSubmergedWaterSystem());
        }

        @Override
        public ObjectPlayerQuery playerQuery() {
            return new ObjectPlayerQuery(() -> main, () -> queriedSidekicks);
        }

        @Override
        public List<PlayableEntity> sidekicks() {
            return List.of();
        }

        @Override
        public void playSfx(int soundId) {
            sfxCalls++;
        }
    }

    private static final class AlwaysSubmergedWaterSystem extends WaterSystem {
        @Override
        public boolean hasWater(int zoneId, int actId) {
            return true;
        }

        @Override
        public int getWaterLevelY(int zoneId, int actId) {
            return -0x1000;
        }
    }
}
