package com.openggf.level;

import com.openggf.audio.AudioRules;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.*;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SecondaryAbility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.data.RomByteReader;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.withSettings;

class TestLevelPlayableArtInitializerModArt {
    @AfterEach void resetContexts() { RenderContext.reset(); }

    @Test
    void authoredModWaterIsInstalledAndPreventsEqualDryPaletteSharing() throws Exception {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        Palette dry = new Palette(), mainWater = new Palette(), sideWater = new Palette();
        mainWater.colors[2].b = (byte) 146;
        sideWater.colors[2].r = (byte) 73;
        var main = definition(mainKey, code -> art(4), code -> dry);
        var side = definition(sideKey, code -> art(4), code -> dry);
        var registry = PlayableCharacterRegistry.empty()
                .register(mainKey, withWater(main, mainWater)).register(sideKey, withWater(side, sideWater));
        var follower = sprite(sideKey, sideKey.persisted());
        var fixture = fixture(registry, mainKey, List.of(follower));
        fixture.initializer().initialize();
        var mainContext = capturedRenderer(fixture.main()).getRenderContext();
        var sideContext = capturedRenderer(follower).getRenderContext();
        org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        org.junit.jupiter.api.Assertions.assertSame(mainWater, mainContext.getUnderwaterPalette(0));
        org.junit.jupiter.api.Assertions.assertSame(sideWater, sideContext.getUnderwaterPalette(0));
    }

    @Test
    void sharedAtlasSpaceIsCheckedBeforePublishingAnyModTeamRenderer() {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        var registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(1)))
                .register(sideKey, definition(sideKey, code -> art(3)));
        var follower = sprite(sideKey, sideKey.persisted());

        // A two-page atlas with four physical slots, one already taken by scene art.
        var atlas = new com.openggf.graphics.PatternAtlas(16, 8);
        atlas.cachePatternHeadless(new Pattern(), 0);
        var graphics = mock(GraphicsManager.class);
        when(graphics.getPatternAtlas()).thenReturn(atlas);
        var fixture = fixture(registry, mainKey, List.of(follower), graphics);

        var rejected = org.junit.jupiter.api.Assertions.assertThrows(RuntimeException.class,
                fixture.initializer()::initialize);
        org.junit.jupiter.api.Assertions.assertTrue(rejected.getMessage().contains(
                "requires 4 additional atlas slots, with 3 available"));
        verify(fixture.main(), never()).setSpriteRenderer(any());
        verify(follower, never()).setSpriteRenderer(any());
    }

    @Test
    void manyFollowersWithEqualArtShareItAfterTheFirstSidekicksPrivateBank() {
        // 39 later followers' one-tile banks cost more than one resident tile and its blank run.
        var team = equalArtTeam(40);
        team.fixture().initializer().initialize();

        var first = capturedRenderer(team.followers().getFirst());
        org.junit.jupiter.api.Assertions.assertFalse(com.openggf.sprites.render.SharedPlayableArt.isShared(first));
        assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 1, first.patternBankBase(),
                "the first sidekick's private bank follows the mod main's");
        for (var follower : team.followers().subList(1, team.followers().size())) {
            var renderer = capturedRenderer(follower);
            org.junit.jupiter.api.Assertions.assertTrue(com.openggf.sprites.render.SharedPlayableArt.isShared(renderer));
            assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 2, renderer.patternBankBase());
        }
    }

    @Test
    void followersKeepPrivateBanksWhereSharedArtWouldCostMore() {
        // Nine later followers' one-tile banks cost less than a resident tile and blank run.
        var few = equalArtTeam(10);
        few.fixture().initializer().initialize();
        for (int i = 0; i < few.followers().size(); i++) {
            var renderer = capturedRenderer(few.followers().get(i));
            org.junit.jupiter.api.Assertions.assertFalse(com.openggf.sprites.render.SharedPlayableArt.isShared(renderer));
            assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 1 + i, renderer.patternBankBase());
        }

        // Distinct 9,000-tile sheets with one-tile banks: shared, four of them would exceed the
        // 32,768 IDs of the sidekick range; with private banks the team launches as before.
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        var registry = PlayableCharacterRegistry.empty().register(mainKey, definition(mainKey, code -> art(1)));
        List<AbstractPlayableSprite> followers = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            CharacterKey key = CharacterKey.mod("owner", "side" + i);
            int seed = i;
            registry = registry.register(key, definition(key, code -> distinctArt(9000, seed)));
            followers.add(sprite(key, key.persisted()));
        }
        var fixture = fixture(registry, mainKey, followers);
        fixture.initializer().initialize();
        for (int i = 0; i < followers.size(); i++) {
            var renderer = capturedRenderer(followers.get(i));
            org.junit.jupiter.api.Assertions.assertFalse(com.openggf.sprites.render.SharedPlayableArt.isShared(renderer));
            assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 1 + i, renderer.patternBankBase());
        }
    }

    @Test
    void theSidekicksARefusedTeamIsOfferedAreAdmittedWithTheirOwnSharing() {
        // A 32,700-tile first sidekick, then twelve followers whose 100 shared tiles (+16 blank)
        // beat their 10-tile banks only from twelve of them. The full team needs 32,817 IDs.
        // Shorter teams keep private banks, so the offer must count those, not the shared tiles.
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey bigKey = CharacterKey.mod("owner", "big");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        var registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(1)))
                .register(bigKey, definition(bigKey, code -> art(32700)))
                .register(sideKey, definition(sideKey, code -> distinctArt(100, 7, 10)));
        List<AbstractPlayableSprite> team = new java.util.ArrayList<>();
        team.add(sprite(bigKey, bigKey.persisted()));
        for (int i = 0; i < 12; i++) team.add(sprite(sideKey, sideKey.persisted()));

        var rejected = org.junit.jupiter.api.Assertions.assertThrows(TeamArtCapacityRejection.class,
                fixture(registry, mainKey, team).initializer()::initialize);
        org.junit.jupiter.api.Assertions.assertTrue(rejected.getMessage().contains("virtual pattern IDs"),
                rejected.getMessage());
        // 1 + 32,700 + 10 per private follower fits 32,768: six followers.
        assertEquals(7, rejected.fittingSidekicks());

        List<AbstractPlayableSprite> reduced = new java.util.ArrayList<>();
        reduced.add(sprite(bigKey, bigKey.persisted()));
        for (int i = 1; i < rejected.fittingSidekicks(); i++) reduced.add(sprite(sideKey, sideKey.persisted()));
        fixture(registry, mainKey, reduced).initializer().initialize();
        verify(reduced.getLast()).setSpriteRenderer(any(com.openggf.sprites.render.PlayerSpriteRenderer.class));
    }

    private ShieldTeam equalArtTeam(int sidekicks) {
        return shieldTeam(sidekicks, i -> SecondaryAbility.FLY);
    }

    /** {@code tiles} tiles distinct from each other and from every other seed's. */
    private static SpriteArtSet distinctArt(int tiles, int seed) {
        return distinctArt(tiles, seed, 1);
    }

    private static SpriteArtSet distinctArt(int tiles, int seed, int bankSize) {
        Pattern[] patterns = new Pattern[tiles];
        for (int i = 0; i < tiles; i++) {
            patterns[i] = new Pattern();
            int value = seed * tiles + i;
            for (int bit = 0; bit < 32; bit++) patterns[i].setPixel(bit % 8, bit / 8, (byte) ((value >>> bit) & 1));
            patterns[i].setPixel(0, 7, (byte) 1);
        }
        return new SpriteArtSet(patterns, List.of(new SpriteMappingFrame(List.of())),
                List.of(new SpriteDplcFrame(List.of(new TileLoadRequest(0, 1, 0)))), 0, 0, 1, bankSize, null, null);
    }

    @Test
    void instaShieldSidekicksPastTheOwnerBanksAreRefusedBeforePublishingAnyRenderer() {
        int capacity = com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY;
        var team = shieldTeam(capacity + 1, i -> SecondaryAbility.INSTA_SHIELD);

        var rejected = org.junit.jupiter.api.Assertions.assertThrows(TeamArtCapacityRejection.class,
                team.fixture().initializer()::initialize);

        org.junit.jupiter.api.Assertions.assertTrue(rejected.getMessage().contains(
                "requires 114 shield owner banks, with 113 available"), rejected.getMessage());
        assertEquals(capacity, rejected.fittingSidekicks());
        verify(team.fixture().main(), never()).setSpriteRenderer(any());
        for (var follower : team.followers()) verify(follower, never()).setSpriteRenderer(any());
    }

    @Test
    void instaShieldSidekicksExactlyAtTheOwnerBanksLaunch() {
        var team = shieldTeam(com.openggf.sprites.render.ShieldPatternBanks.OWNER_BANK_CAPACITY,
                i -> SecondaryAbility.INSTA_SHIELD);
        team.fixture().initializer().initialize();
        verify(team.followers().getLast()).setSpriteRenderer(any(com.openggf.sprites.render.PlayerSpriteRenderer.class));
    }

    @Test
    void sidekicksWithoutTheInstaShieldNeedNoShieldOwnerBanks() {
        // Flying and gliding followers never hold a shield, however many there are.
        var team = shieldTeam(300, i -> i % 2 == 0 ? SecondaryAbility.FLY : SecondaryAbility.GLIDE);
        team.fixture().initializer().initialize();
        verify(team.followers().getLast()).setSpriteRenderer(any(com.openggf.sprites.render.PlayerSpriteRenderer.class));
    }

    @Test
    void mixedTeamFitsUpToTheLastSidekickBeforeTheHundredAndFourteenthInstaShield() {
        // tails, knuckles, sonic repeated: the 114th Sonic is sidekick 342, so the
        // longest fitting prefix is 341 sidekicks (113 Sonics, then Tails and Knuckles).
        SecondaryAbility[] cycle = {SecondaryAbility.FLY, SecondaryAbility.GLIDE, SecondaryAbility.INSTA_SHIELD};
        var team = shieldTeam(360, i -> cycle[i % 3]);
        var rejected = org.junit.jupiter.api.Assertions.assertThrows(TeamArtCapacityRejection.class,
                team.fixture().initializer()::initialize);
        org.junit.jupiter.api.Assertions.assertTrue(rejected.getMessage().contains("shield owner banks"));
        assertEquals(341, rejected.fittingSidekicks());
    }

    /** A mod-art team whose game is S3K: its real object-art provider supplies the shield demand. */
    private ShieldTeam shieldTeam(int sidekicks, java.util.function.IntFunction<SecondaryAbility> ability) {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        var registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(1)))
                .register(sideKey, definition(sideKey, code -> art(1)));
        List<AbstractPlayableSprite> followers = new java.util.ArrayList<>();
        for (int i = 0; i < sidekicks; i++) {
            var follower = sprite(sideKey, sideKey.persisted());
            when(follower.isCpuControlled()).thenReturn(true);
            when(follower.getSecondaryAbility()).thenReturn(ability.apply(i));
            followers.add(follower);
        }
        var fixture = fixture(registry, mainKey, followers);
        when(fixture.main().getSecondaryAbility()).thenReturn(SecondaryAbility.INSTA_SHIELD);
        GameModule module = mock(GameModule.class);
        when(module.getObjectArtProvider()).thenReturn(new com.openggf.game.sonic3k.Sonic3kObjectArtProvider());
        when(fixture.level().activeGameModule()).thenReturn(module);
        return new ShieldTeam(fixture, followers);
    }

    private record ShieldTeam(Fixture fixture, List<AbstractPlayableSprite> followers) { }

    private static CharacterDefinition withWater(CharacterDefinition d, Palette water) {
        return new CharacterDefinition(d.key(), d.displayName(), d.spriteFactory(), d.respawnStrategyFactory(),
                d.behavesLike(), d.secondaryAbility(), false, d.artSupplier(), d.paletteSupplier(),
                d.movementAbilities(), code -> water);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void equalNormalModMainKeepsDerivedWaterBesideDonatedSonic() throws Exception {
        var source = new com.openggf.game.sonic1.Sonic1GameModule().getCrossGameDonorProvider();
        var reader = RomByteReader.fromRom(TestEnvironment.currentRom());
        Palette normal = source.loadCharacterPalette(reader, "sonic");
        Palette nativeWater = source.loadUnderwaterCharacterPalette(reader, "sonic");
        org.junit.jupiter.api.Assertions.assertFalse(normal.dataEquals(nativeWater));
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty().register(mainKey,
                definition(mainKey, code -> art(4), code -> normal));
        AbstractPlayableSprite sonic = sprite(CharacterKey.SONIC, "sonic_p2");
        Fixture fixture = fixture(registry, mainKey, List.of(sonic));
        fixture.level().gameModule = new com.openggf.game.sonic2.Sonic2GameModule();
        CrossGameFeatureProvider donor = mock(CrossGameFeatureProvider.class);
        when(donor.loadPlayerSpriteArt(anyString())).thenReturn(
                source.createPlayerArtProvider(reader).loadPlayerSpriteArt("sonic"));
        when(donor.loadCharacterPalette("sonic")).thenReturn(normal);
        when(donor.loadUnderwaterCharacterPalette("sonic")).thenReturn(nativeWater);
        when(donor.getDonorRenderContext()).thenReturn(RenderContext.getOrCreateDonor(GameId.S1));

        initializeDonated(fixture, donor);

        RenderContext mainContext = capturedRenderer(fixture.main()).getRenderContext();
        RenderContext sideContext = capturedRenderer(sonic).getRenderContext();
        org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        org.junit.jupiter.api.Assertions.assertNull(mainContext.getUnderwaterPalette(0),
                "the mod main keeps host-derived water");
        org.junit.jupiter.api.Assertions.assertSame(nativeWater, sideContext.getUnderwaterPalette(0));
        assertEquals(normal, mainContext.getPalette(0));
        assertEquals(normal, sideContext.getPalette(0));
    }

    @Test
    void equalNormalModFollowerKeepsDerivedWaterBesideDonatedMain() throws Exception {
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        Palette normal = new Palette();
        normal.colors[2].b = (byte) 255;
        Palette nativeWater = new Palette();
        nativeWater.colors[2].r = (byte) 146;
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty().register(sideKey,
                definition(sideKey, code -> art(4), code -> normal));
        AbstractPlayableSprite side = sprite(sideKey, sideKey.persisted());
        Fixture fixture = fixture(registry, CharacterKey.SONIC, List.of(side));
        CrossGameFeatureProvider donor = mock(CrossGameFeatureProvider.class);
        RenderContext shared = RenderContext.getOrCreateDonor(GameId.S1);
        shared.setPalette(0, normal);
        shared.setUnderwaterPalette(0, nativeWater);
        when(donor.getDonorRenderContext()).thenReturn(shared);
        when(donor.loadPlayerSpriteArt("sonic")).thenReturn(art(4));
        when(donor.loadCharacterPalette("sonic")).thenReturn(normal);
        when(donor.loadUnderwaterCharacterPalette("sonic")).thenReturn(nativeWater);

        initializeDonated(fixture, donor);

        RenderContext mainContext = capturedRenderer(fixture.main()).getRenderContext();
        RenderContext sideContext = capturedRenderer(side).getRenderContext();
        org.junit.jupiter.api.Assertions.assertSame(shared, mainContext);
        org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        org.junit.jupiter.api.Assertions.assertSame(nativeWater, mainContext.getUnderwaterPalette(0));
        org.junit.jupiter.api.Assertions.assertNull(sideContext.getUnderwaterPalette(0));
        assertEquals(normal, sideContext.getPalette(0));
    }

    @ParameterizedTest(name = "prepared={0}, equal water={1}")
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void equalNormalBuiltinSharingRequiresEqualWaterInBothRoutes(boolean prepared, boolean equalWater)
            throws Exception {
        CharacterKey extraKey = CharacterKey.mod("owner", "extra");
        PlayableCharacterRegistry registry = prepared
                ? PlayableCharacterRegistry.empty().register(extraKey, definition(extraKey, code -> art(4)))
                : PlayableCharacterRegistry.empty();
        AbstractPlayableSprite side = sprite(CharacterKey.KNUCKLES, "knuckles_p2");
        Fixture fixture = fixture(registry, CharacterKey.SONIC, prepared
                ? List.of(side, sprite(extraKey, extraKey.persisted())) : List.of(side));
        CrossGameFeatureProvider donor = mock(CrossGameFeatureProvider.class);
        Palette normal = new Palette();
        normal.colors[2].b = (byte) 255;
        Palette mainWater = new Palette();
        mainWater.colors[2].r = (byte) 146;
        Palette sideWater = new Palette();
        if (equalWater) sideWater.colors[2].r = (byte) 146;
        else sideWater.colors[2].b = (byte) 73;
        RenderContext shared = RenderContext.getOrCreateDonor(GameId.S3K);
        when(donor.getDonorRenderContext()).thenReturn(shared);
        when(donor.loadPlayerSpriteArt(anyString())).thenReturn(art(4));
        when(donor.loadCharacterPalette(anyString())).thenReturn(normal);
        when(donor.loadUnderwaterCharacterPalette("sonic")).thenReturn(mainWater);
        when(donor.loadUnderwaterCharacterPalette("knuckles")).thenReturn(sideWater);

        initializeDonated(fixture, donor);

        RenderContext mainContext = capturedRenderer(fixture.main()).getRenderContext();
        RenderContext sideContext = capturedRenderer(side).getRenderContext();
        if (equalWater) org.junit.jupiter.api.Assertions.assertSame(mainContext, sideContext);
        else org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        assertEquals(146, mainContext.getUnderwaterPalette(0).red(2) & 255);
        assertEquals(equalWater ? 146 : 0, sideContext.getUnderwaterPalette(0).red(2) & 255);
        assertEquals(equalWater ? 0 : 73, sideContext.getUnderwaterPalette(0).blue(2) & 255);
    }

    private static void initializeDonated(Fixture fixture, CrossGameFeatureProvider donor) {
        try (var active = mockStatic(CrossGameFeatureProvider.class);
             var roster = mockStatic(CrossGameFeatureInternalAccess.class)) {
            // This fixture supplies built-in donor sheets; declare their ownership as production does.
            roster.when(() -> CrossGameFeatureInternalAccess.suppliesCharacter(any(), any())).thenReturn(true);
            active.when(CrossGameFeatureProvider::isActive).thenReturn(true);
            new LevelPlayableArtInitializer(fixture.level(), fixture.sprites(), mock(GraphicsManager.class),
                    fixture.config(), donor).initialize();
        }
    }

    @ParameterizedTest(name = "native follower, prepared={0}")
    @ValueSource(booleans = {false, true})
    void equalNormalNativeScriptedFollowerKeepsHostBindingInBothRoutes(boolean prepared) throws Exception {
        CharacterKey extraKey = CharacterKey.mod("owner", "extra");
        PlayableCharacterRegistry registry = prepared
                ? PlayableCharacterRegistry.empty().register(extraKey, definition(extraKey, code -> art(4)))
                : PlayableCharacterRegistry.empty();
        AbstractPlayableSprite nativeSide = sprite(CharacterKey.SONIC, "sonic_p2");
        Fixture fixture = fixture(registry, CharacterKey.SONIC, prepared
                ? List.of(nativeSide, sprite(extraKey, extraKey.persisted())) : List.of(nativeSide));
        com.openggf.game.Game host = mock(com.openggf.game.Game.class,
                withSettings().extraInterfaces(com.openggf.sprites.art.PlayerSpriteArtProvider.class));
        fixture.level().game = host;
        var hostArt = (com.openggf.sprites.art.PlayerSpriteArtProvider) host;
        Palette normal = new Palette();
        Palette nativeWater = new Palette();
        nativeWater.colors[2].r = (byte) 146;
        when(hostArt.loadPlayerSpriteArt(anyString())).thenReturn(art(4));
        when(hostArt.loadCharacterPalette(anyString())).thenReturn(normal);
        CrossGameFeatureProvider donor = mock(CrossGameFeatureProvider.class);
        RenderContext shared = RenderContext.getOrCreateDonor(GameId.S1);
        when(donor.getDonorRenderContext()).thenReturn(shared);
        when(donor.loadPlayerSpriteArt(anyString())).thenReturn(art(4));
        when(donor.loadCharacterPalette(anyString())).thenReturn(normal);
        when(donor.loadUnderwaterCharacterPalette("sonic")).thenReturn(nativeWater);
        try (var nativeBinding = mockStatic(SpriteManagerInternalAccess.class)) {
            nativeBinding.when(() -> SpriteManagerInternalAccess.usesNativeScriptedArt(
                    fixture.sprites(), nativeSide)).thenReturn(true);
            // The static mock replaces the team-order lookup too; without Heroes mode it is the sidekick list.
            List<AbstractPlayableSprite> sidekicks = fixture.sprites().getSidekicks();
            nativeBinding.when(() -> SpriteManagerInternalAccess.sidekicksInTeamOrder(fixture.sprites()))
                    .thenReturn(sidekicks);
            initializeDonated(fixture, donor);
        }
        org.junit.jupiter.api.Assertions.assertNull(capturedRenderer(nativeSide).getRenderContext(),
                "a native-scripted follower still uses the host's base palette binding");
        org.junit.jupiter.api.Assertions.assertSame(nativeWater, shared.getUnderwaterPalette(0));
        // Both routes ask the host for the character; the slot code sonic_p2 names no art bank.
        verify(hostArt).loadPlayerSpriteArt("sonic");
    }

    @ParameterizedTest(name = "prepared team: {0}")
    @ValueSource(booleans = {false, true})
    void donatedTeamPublishesMainNormalAndEachCharactersNativeWater(boolean prepared) throws Exception {
        CharacterKey extraKey = CharacterKey.mod("owner", "extra");
        PlayableCharacterRegistry registry = prepared
                ? PlayableCharacterRegistry.empty().register(extraKey, definition(extraKey, code -> art(4)))
                : PlayableCharacterRegistry.empty();
        AbstractPlayableSprite knuckles = sprite(CharacterKey.KNUCKLES, "knuckles_p2");
        List<AbstractPlayableSprite> sidekicks = prepared
                ? List.of(knuckles, sprite(extraKey, extraKey.persisted())) : List.of(knuckles);
        Fixture fixture = fixture(registry, CharacterKey.SONIC, sidekicks);
        CrossGameFeatureProvider donor = mock(CrossGameFeatureProvider.class);
        GraphicsManager graphics = mock(GraphicsManager.class);
        RenderContext shared = RenderContext.getOrCreateDonor(GameId.S3K);
        Palette sonic = new Palette();
        sonic.colors[2].b = (byte) 255;
        Palette knux = new Palette();
        knux.colors[2].r = (byte) 255;
        Palette sonicWater = new Palette();
        sonicWater.colors[2].g = (byte) 73;
        Palette knuxWater = new Palette();
        knuxWater.colors[2].r = (byte) 146;
        when(donor.getDonorRenderContext()).thenReturn(shared);
        when(donor.loadCharacterPalette("sonic")).thenReturn(sonic);
        when(donor.loadCharacterPalette("knuckles")).thenReturn(knux);
        when(donor.loadUnderwaterCharacterPalette("sonic")).thenReturn(sonicWater);
        when(donor.loadUnderwaterCharacterPalette("knuckles")).thenReturn(knuxWater);
        when(donor.loadPlayerSpriteArt(anyString())).thenAnswer(invocation -> {
            boolean isKnuckles = invocation.<String>getArgument(0).startsWith("knuckles");
            // Reproduce the provider's existing standalone refresh contract.
            shared.setPalette(0, isKnuckles ? knux : sonic);
            shared.setUnderwaterPalette(0, isKnuckles ? knuxWater : sonicWater);
            return art(8);
        });
        try (var active = mockStatic(CrossGameFeatureProvider.class);
             var roster = mockStatic(CrossGameFeatureInternalAccess.class)) {
            // This fixture supplies built-in donor sheets; declare their ownership as production does.
            roster.when(() -> CrossGameFeatureInternalAccess.suppliesCharacter(any(), any())).thenReturn(true);
            active.when(CrossGameFeatureProvider::isActive).thenReturn(true);
            new LevelPlayableArtInitializer(fixture.level(), fixture.sprites(), graphics,
                    fixture.config(), donor).initialize();
        }
        RenderContext mainContext = capturedRenderer(fixture.main()).getRenderContext();
        RenderContext sideContext = capturedRenderer(knuckles).getRenderContext();
        org.junit.jupiter.api.Assertions.assertSame(shared, mainContext);
        org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> assertEquals(255, mainContext.getPalette(0).blue(2) & 255),
                () -> assertEquals(255, sideContext.getPalette(0).red(2) & 255),
                () -> org.junit.jupiter.api.Assertions.assertNotNull(mainContext.getUnderwaterPalette(0)),
                () -> org.junit.jupiter.api.Assertions.assertNotNull(sideContext.getUnderwaterPalette(0)));
        assertEquals(73, mainContext.getUnderwaterPalette(0).green(2) & 255);
        assertEquals(146, sideContext.getUnderwaterPalette(0).red(2) & 255);
        verify(graphics).cachePaletteTexture(sonic, shared.getEffectivePaletteLine(0));
        verify(graphics).cachePaletteTexture(knux, sideContext.getEffectivePaletteLine(0));
    }

    @Test
    void supplierFailureLeavesExistingRendererAndPaletteContextsUntouched() throws Exception {
        CharacterKey key = CharacterKey.mod("owner", "main");
        CharacterDefinition definition = definition(key, code -> { throw new IOException("bad"); });
        Fixture fixture = fixture(PlayableCharacterRegistry.empty().register(key, definition), key, List.of());
        Object existing = fixture.main().getSpriteRenderer();
        RenderContext.createSidekickContext(GameId.S2);
        int paletteLines = RenderContext.getTotalPaletteLines();

        fixture.initializer().initialize();

        verify(fixture.main(), never()).setSpriteRenderer(any());
        assertEquals(existing, fixture.main().getSpriteRenderer());
        assertEquals(paletteLines, RenderContext.getTotalPaletteLines());
    }

    @Test
    void sidekickCapacityOverflowPublishesNoMainOrSidekickRenderer() {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey oneKey = CharacterKey.mod("owner", "one");
        CharacterKey twoKey = CharacterKey.mod("owner", "two");
        int capacity = com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size();
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(1)))
                .register(oneKey, definition(oneKey, code -> art(capacity - 1)))
                .register(twoKey, definition(twoKey, code -> art(1)));
        AbstractPlayableSprite one = sprite(oneKey, "owner:one");
        AbstractPlayableSprite two = sprite(twoKey, "owner:two");
        Fixture fixture = fixture(registry, mainKey, List.of(one, two));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> fixture.initializer().initialize());

        verify(fixture.main(), never()).setSpriteRenderer(any());
        verify(one, never()).setSpriteRenderer(any());
        verify(two, never()).setSpriteRenderer(any());
    }

    @Test
    void builtinRegistryMissFallsThroughToGameProviderWithoutChangingArt() throws Exception {
        Fixture fixture = fixture(PlayableCharacterRegistry.empty(), CharacterKey.SONIC, List.of());
        com.openggf.game.Game game = mock(com.openggf.game.Game.class,
                withSettings().extraInterfaces(com.openggf.sprites.art.PlayerSpriteArtProvider.class));
        fixture.level().game = game;
        SpriteArtSet stock = art(8);
        when(((com.openggf.sprites.art.PlayerSpriteArtProvider) game).loadPlayerSpriteArt("sonic"))
                .thenReturn(stock);

        fixture.initializer().initialize();

        verify((com.openggf.sprites.art.PlayerSpriteArtProvider) game).loadPlayerSpriteArt("sonic");
        assertEquals(stock, rendererArt(capturedRenderer(fixture.main())));
    }

    @Test
    void builtinSharedTailsArtRetainsDedicatedTailVramBaseAndNoAnimationProfile() throws Exception {
        LevelManager level = mock(LevelManager.class);
        when(level.playableCharacterRegistry()).thenReturn(PlayableCharacterRegistry.empty());
        GameModule module = mock(GameModule.class);
        when(module.hasSeparateTailsTailArt()).thenReturn(false);
        when(module.getTailsTailVramBase()).thenReturn(0x3456);
        level.gameModule = module;

        com.openggf.game.Game game = mock(com.openggf.game.Game.class,
                withSettings().extraInterfaces(com.openggf.sprites.art.PlayerSpriteArtProvider.class));
        level.game = game;
        SpriteArtSet stock = art(8, 0, 0x1234);
        when(((com.openggf.sprites.art.PlayerSpriteArtProvider) game).loadPlayerSpriteArt("tails"))
                .thenReturn(stock);

        SpriteManager sprites = mock(SpriteManager.class);
        com.openggf.sprites.playable.Tails tails = mock(com.openggf.sprites.playable.Tails.class);
        when(tails.characterKey()).thenReturn(CharacterKey.TAILS);
        when(tails.getCode()).thenReturn("tails");
        when(sprites.getSprite("tails")).thenReturn(tails);
        when(sprites.getSidekicks()).thenReturn(List.of());
        SonicConfigurationService config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.MAIN_CHARACTER_CODE)).thenReturn("tails");
        when(level.resolveMainCharacterCode()).thenReturn("tails");
        LevelPlayableArtInitializer initializer = new LevelPlayableArtInitializer(level, sprites,
                mock(GraphicsManager.class), config, mock(CrossGameFeatureProvider.class));

        initializer.initialize();

        ArgumentCaptor<com.openggf.sprites.managers.TailsTailsController> captor =
                ArgumentCaptor.forClass(com.openggf.sprites.managers.TailsTailsController.class);
        verify(tails).setTailsTailsController(captor.capture());
        SpriteArtSet tailArt = rendererArt(captor.getValue().getRenderer());
        assertEquals(0x3456, tailArt.basePatternIndex());
        org.junit.jupiter.api.Assertions.assertNull(tailArt.animationProfile());
    }

    @Test
    void duplicateModSidekicksPublishDistinctPreflightedBanks() {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey duplicateKey = CharacterKey.mod("owner", "duplicate");
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(4)))
                .register(duplicateKey, definition(duplicateKey, code -> art(8)));
        AbstractPlayableSprite first = sprite(duplicateKey, duplicateKey.persisted());
        AbstractPlayableSprite second = sprite(duplicateKey, duplicateKey.persisted());
        Fixture fixture = fixture(registry, mainKey, List.of(first, second));

        fixture.initializer().initialize();

        verify(fixture.main()).setSpriteRenderer(any(com.openggf.sprites.render.PlayerSpriteRenderer.class));
        verify(first).setSpriteRenderer(any(com.openggf.sprites.render.PlayerSpriteRenderer.class));
        verify(second).setSpriteRenderer(any(com.openggf.sprites.render.PlayerSpriteRenderer.class));
        try {
            assertEquals(LevelManager.SIDEKICK_PATTERN_BASE,
                    rendererArt(capturedRenderer(fixture.main())).basePatternIndex());
            assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 4,
                    rendererArt(capturedRenderer(first)).basePatternIndex());
            assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 12,
                    rendererArt(capturedRenderer(second)).basePatternIndex());
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    @Test
    void modMainCapacityOverflowPublishesNothing() {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        int capacity = com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size();
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(capacity + 1)));
        Fixture fixture = fixture(registry, mainKey, List.of());

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> fixture.initializer().initialize());

        verify(fixture.main(), never()).setSpriteRenderer(any());
    }

    @Test
    void modMainForeignMetaBaseIsIgnoredAndRebasedInsideOwnedRange() throws Exception {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        SpriteArtSet foreign = art(4, 0, 0x7000_0000);
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> foreign));
        Fixture fixture = fixture(registry, mainKey, List.of());

        fixture.initializer().initialize();

        assertEquals(LevelManager.SIDEKICK_PATTERN_BASE,
                rendererArt(capturedRenderer(fixture.main())).basePatternIndex());
    }

    @Test
    void duplicateDustOverflowAfterCharacterBanksStillPublishesNothing() throws Exception {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        int capacity = com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size();
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(1)))
                .register(sideKey, definition(sideKey, code -> art(capacity - 1)));
        AbstractPlayableSprite sidekick = sprite(sideKey, sideKey.persisted());
        Fixture fixture = fixture(registry, mainKey, List.of(sidekick));
        com.openggf.game.Game game = mock(com.openggf.game.Game.class,
                withSettings().extraInterfaces(com.openggf.sprites.art.SpindashDustArtProvider.class));
        fixture.level().game = game;
        when(((com.openggf.sprites.art.SpindashDustArtProvider) game).loadSpindashDustArt(anyString()))
                .thenReturn(art(1));

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> fixture.initializer().initialize());

        verify(fixture.main(), never()).setSpriteRenderer(any());
        verify(sidekick, never()).setSpriteRenderer(any());
    }

    @Test
    void modSidekickDustKeepsHostPaletteInsteadOfTheCharacterSheetPalette() throws Exception {
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        Palette sheetPalette = new Palette();
        sheetPalette.colors[1].r = sheetPalette.colors[1].g = sheetPalette.colors[1].b = (byte) 36;
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(sideKey, definition(sideKey, code -> art(4), code -> sheetPalette));
        AbstractPlayableSprite sidekick = sprite(sideKey, sideKey.persisted());
        Fixture fixture = fixture(registry, CharacterKey.SONIC, List.of(sidekick));
        com.openggf.game.Game game = mock(com.openggf.game.Game.class, withSettings().extraInterfaces(
                com.openggf.sprites.art.PlayerSpriteArtProvider.class,
                com.openggf.sprites.art.SpindashDustArtProvider.class));
        fixture.level().game = game;
        when(((com.openggf.sprites.art.PlayerSpriteArtProvider) game).loadPlayerSpriteArt("sonic"))
                .thenReturn(art(4));
        when(((com.openggf.sprites.art.SpindashDustArtProvider) game).loadSpindashDustArt("sonic"))
                .thenReturn(art(1));
        var dust = new java.util.concurrent.atomic.AtomicReference<
                com.openggf.sprites.managers.SpindashDustController>();
        doAnswer(call -> { dust.set(call.getArgument(0)); return null; })
                .when(sidekick).setSpindashDustController(any());
        when(sidekick.getSpindashDustController()).thenAnswer(call -> dust.get());

        fixture.initializer().initialize();

        RenderContext sideContext = rendererContext(capturedRenderer(sidekick));
        assertEquals(sheetPalette, sideContext.getPalette(0));
        org.junit.jupiter.api.Assertions.assertNotNull(dust.get(), "the sidekick has spin dash dust");
        // The dust is the host's Sonic dust: drawn on the sheet palette, its white turned near black.
        org.junit.jupiter.api.Assertions.assertNull(rendererContext(dust.get().getRenderer()));
    }

    @Test
    void rejectedDirectReservationDoesNotAdvanceCursor() {
        Fixture fixture = fixture(PlayableCharacterRegistry.empty(), CharacterKey.SONIC, List.of());
        int capacity = com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size();

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> fixture.initializer().reserveSidekickPatternBank(capacity + 1));

        assertEquals(LevelManager.SIDEKICK_PATTERN_BASE,
                fixture.initializer().reserveSidekickPatternBank(1));
    }

    @Test
    void suppliedPaletteUsesThePlayableSheetsNonzeroPaletteLine() throws Exception {
        CharacterKey key = CharacterKey.mod("owner", "main");
        Palette palette = new Palette();
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(key, definition(key, code -> art(4, 2), code -> palette));
        Fixture fixture = fixture(registry, key, List.of());

        fixture.initializer().initialize();

        com.openggf.sprites.render.PlayerSpriteRenderer renderer = capturedRenderer(fixture.main());
        RenderContext context = rendererContext(renderer);
        assertEquals(palette, context.getPalette(2));
        assertEquals(context.getPaletteLineBase() + 2, context.getEffectivePaletteLine(2));
    }

    @Test
    void missingSidekickManagerNameUsesPersistedKeyInsteadOfGlobalConfig() throws Exception {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        Palette mainPalette = new Palette();
        Palette sidePalette = new Palette();
        sidePalette.colors[0].r = 1;
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(4), code -> mainPalette))
                .register(sideKey, definition(sideKey, code -> art(4), code -> sidePalette));
        AbstractPlayableSprite sidekick = sprite(sideKey, sideKey.persisted());
        Fixture fixture = fixture(registry, mainKey, List.of(sidekick));
        when(fixture.sprites().getSidekickCharacterName(sidekick)).thenReturn(null);
        when(fixture.config().getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE))
                .thenReturn(mainKey.persisted());

        fixture.initializer().initialize();

        RenderContext mainContext = rendererContext(capturedRenderer(fixture.main()));
        RenderContext sideContext = rendererContext(capturedRenderer(sidekick));
        org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        assertEquals(sidePalette, sideContext.getPalette(0));
    }

    @Test
    void sameKeyAndDifferentKeySidekicksWithMainPaletteReuseMainContext() throws Exception {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey otherKey = CharacterKey.mod("owner", "other");
        Palette sharedPalette = new Palette();
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(4, 1), code -> sharedPalette))
                .register(otherKey, definition(otherKey, code -> art(4, 1), code -> sharedPalette));
        AbstractPlayableSprite duplicate = sprite(mainKey, mainKey.persisted());
        AbstractPlayableSprite equalPalette = sprite(otherKey, otherKey.persisted());
        Fixture fixture = fixture(registry, mainKey, List.of(duplicate, equalPalette));

        fixture.initializer().initialize();

        RenderContext mainContext = rendererContext(capturedRenderer(fixture.main()));
        org.junit.jupiter.api.Assertions.assertSame(mainContext,
                rendererContext(capturedRenderer(duplicate)));
        org.junit.jupiter.api.Assertions.assertSame(mainContext,
                rendererContext(capturedRenderer(equalPalette)));
    }

    @Test
    void equalPaletteOnDifferentLogicalLineDoesNotReuseAnEmptyMainContextSlot() throws Exception {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        Palette sharedPalette = new Palette();
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey, code -> art(4, 2), code -> sharedPalette))
                .register(sideKey, definition(sideKey, code -> art(4, 1), code -> sharedPalette));
        AbstractPlayableSprite sidekick = sprite(sideKey, sideKey.persisted());
        Fixture fixture = fixture(registry, mainKey, List.of(sidekick));

        fixture.initializer().initialize();

        RenderContext mainContext = rendererContext(capturedRenderer(fixture.main()));
        RenderContext sideContext = rendererContext(capturedRenderer(sidekick));
        org.junit.jupiter.api.Assertions.assertNotSame(mainContext, sideContext);
        assertEquals(sharedPalette, sideContext.getPalette(1));
    }

    @Test
    void builtinSidekicksBesideAModSidekickLoadArtByCharacterNameNotSlotCode() throws Exception {
        CharacterKey modKey = CharacterKey.mod("owner", "side");
        PlayableCharacterRegistry registry = PlayableCharacterRegistry.empty()
                .register(modKey, definition(modKey, code -> art(8)));
        // GameplayTeamBootstrap names a sidekick's sprite by its slot: tails_p2, knuckles_p3.
        AbstractPlayableSprite tails = sprite(CharacterKey.TAILS, "tails_p2");
        AbstractPlayableSprite knuckles = sprite(CharacterKey.KNUCKLES, "knuckles_p3");
        AbstractPlayableSprite mod = sprite(modKey, modKey.persisted() + "_p4");
        Fixture fixture = fixture(registry, CharacterKey.SONIC, List.of(tails, knuckles, mod));
        com.openggf.game.Game game = mock(com.openggf.game.Game.class,
                withSettings().extraInterfaces(com.openggf.sprites.art.PlayerSpriteArtProvider.class));
        fixture.level().game = game;
        var provider = (com.openggf.sprites.art.PlayerSpriteArtProvider) game;
        // The ROM has art banks for characters, and none for slot codes.
        when(provider.loadPlayerSpriteArt("sonic")).thenReturn(art(4));
        when(provider.loadPlayerSpriteArt("tails")).thenReturn(art(4));
        when(provider.loadPlayerSpriteArt("knuckles")).thenReturn(art(4));

        fixture.initializer().initialize();

        verify(provider, never()).loadPlayerSpriteArt("tails_p2");
        verify(provider, never()).loadPlayerSpriteArt("knuckles_p3");
        capturedRenderer(fixture.main());
        assertEquals(LevelManager.SIDEKICK_PATTERN_BASE, rendererArt(capturedRenderer(tails)).basePatternIndex());
        assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 4,
                rendererArt(capturedRenderer(knuckles)).basePatternIndex());
        assertEquals(LevelManager.SIDEKICK_PATTERN_BASE + 8, rendererArt(capturedRenderer(mod)).basePatternIndex());
    }

    @Test
    void sidekickRuntimeCodeStillSubmitsItsCharacterDplcBank() throws Exception {
        AbstractPlayableSprite tails = sprite(CharacterKey.TAILS, "tails_p2");
        Fixture fixture = fixture(PlayableCharacterRegistry.empty(), CharacterKey.SONIC, List.of(tails));
        GameModule module = mock(GameModule.class);
        var rules = mock(com.openggf.game.rules.GameRules.class);
        when(module.getPolicies()).thenReturn(new com.openggf.game.rules.GamePolicies(rules, AudioRules.DEFAULT));
        when(module.getGameId()).thenReturn(GameId.S2);
        when(module.getGameService(com.openggf.game.resources.PlayerArtTransferPlan.class))
                .thenReturn(new com.openggf.game.sonic2.Sonic2GameModule()
                        .getGameService(com.openggf.game.resources.PlayerArtTransferPlan.class));
        when(rules.dynamicArtDmaService()).thenReturn(com.openggf.game.rules.DynamicArtDmaServiceModel.SONIC_2_PROCESS_DMA_QUEUE);
        fixture.level().gameModule = module;
        com.openggf.game.Game game = mock(com.openggf.game.Game.class,
                withSettings().extraInterfaces(com.openggf.sprites.art.PlayerSpriteArtProvider.class));
        fixture.level().game = game;
        when(((com.openggf.sprites.art.PlayerSpriteArtProvider) game).loadPlayerSpriteArt(anyString()))
                .thenReturn(art(8));
        var animation = mock(com.openggf.sprites.managers.PlayableSpriteAnimation.class);
        when(tails.getAnimationManager()).thenReturn(animation);
        var lifecycle = mock(com.openggf.game.resources.DynamicArtLifecycleService.class);
        when(lifecycle.isRunActive()).thenReturn(true);
        when(lifecycle.observePlayerDplc(anyString(), anyInt(), any(), any()))
                .thenReturn(new com.openggf.game.resources.DynamicArtLifecycleService.ArtUpdate(false, -1, List.of()));

        try (var services = mockStatic(GameServices.class)) {
            services.when(GameServices::dynamicArtLifecycleOrNull).thenReturn(lifecycle);
            services.when(GameServices::graphics).thenReturn(mock(GraphicsManager.class));
            fixture.initializer().initialize();
        }
        var owner = ArgumentCaptor.forClass(com.openggf.game.resources.DynamicArtDecisionOwner.class);
        verify(animation).setDynamicArtDecisionOwner(owner.capture());
        org.junit.jupiter.api.Assertions.assertNotNull(owner.getValue());
        owner.getValue().observe(0);
        verify(lifecycle).observePlayerDplc(eq("tails"), eq(0), any(),
                eq(com.openggf.game.resources.DynamicArtLifecycleService.DecisionKind.NORMAL_OBJECT));
    }

    private static Fixture fixture(PlayableCharacterRegistry registry, CharacterKey mainKey,
                                   List<AbstractPlayableSprite> sidekicks) {
        return fixture(registry, mainKey, sidekicks, mock(GraphicsManager.class));
    }

    private static Fixture fixture(PlayableCharacterRegistry registry, CharacterKey mainKey,
                                   List<AbstractPlayableSprite> sidekicks, GraphicsManager graphics) {
        LevelManager level = mock(LevelManager.class);
        when(level.playableCharacterRegistry()).thenReturn(registry);
        SpriteManager sprites = mock(SpriteManager.class);
        AbstractPlayableSprite main = sprite(mainKey, mainKey.persisted());
        when(sprites.getSprite(mainKey.persisted())).thenReturn(main);
        when(sprites.getSidekicks()).thenReturn(sidekicks);
        for (AbstractPlayableSprite sidekick : sidekicks) {
            String persisted = sidekick.characterKey().persisted();
            when(sprites.getSidekickCharacterName(sidekick)).thenReturn(persisted);
        }
        SonicConfigurationService config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.MAIN_CHARACTER_CODE)).thenReturn(mainKey.persisted());
        when(level.resolveMainCharacterCode()).thenReturn(mainKey.persisted());
        return new Fixture(new LevelPlayableArtInitializer(level, sprites,
                graphics, config, mock(CrossGameFeatureProvider.class)),
                main, level, sprites, config);
    }

    private static AbstractPlayableSprite sprite(CharacterKey key, String code) {
        AbstractPlayableSprite sprite = mock(AbstractPlayableSprite.class);
        when(sprite.characterKey()).thenReturn(key);
        when(sprite.getCode()).thenReturn(code);
        com.openggf.sprites.render.PlayerSpriteRenderer renderer =
                mock(com.openggf.sprites.render.PlayerSpriteRenderer.class);
        when(sprite.getSpriteRenderer()).thenReturn(renderer);
        return sprite;
    }

    private static CharacterDefinition definition(CharacterKey key,
                                                  CharacterDefinition.ArtSupplier supplier) {
        return new CharacterDefinition(key, key.persisted(), (code, x, y) -> null, null,
                PlayerCharacter.SONIC_ALONE, SecondaryAbility.NONE, false, supplier);
    }

    private static CharacterDefinition definition(CharacterKey key,
                                                  CharacterDefinition.ArtSupplier supplier,
                                                  CharacterDefinition.PaletteSupplier paletteSupplier) {
        return new CharacterDefinition(key, key.persisted(), (code, x, y) -> null, null,
                PlayerCharacter.SONIC_ALONE, SecondaryAbility.NONE, false, supplier, paletteSupplier);
    }

    private static SpriteArtSet art(int bankSize) {
        return art(bankSize, 0);
    }

    private static SpriteArtSet art(int bankSize, int paletteIndex) {
        return art(bankSize, paletteIndex, 0);
    }

    private static SpriteArtSet art(int bankSize, int paletteIndex, int basePatternIndex) {
        return new SpriteArtSet(new Pattern[]{new Pattern()},
                List.of(new SpriteMappingFrame(List.of())),
                List.of(new SpriteDplcFrame(List.of(new TileLoadRequest(0, 1, 0)))),
                paletteIndex, basePatternIndex, 1, bankSize, null, null);
    }

    private static com.openggf.sprites.render.PlayerSpriteRenderer capturedRenderer(
            AbstractPlayableSprite playable) {
        ArgumentCaptor<com.openggf.sprites.render.PlayerSpriteRenderer> captor =
                ArgumentCaptor.forClass(com.openggf.sprites.render.PlayerSpriteRenderer.class);
        verify(playable).setSpriteRenderer(captor.capture());
        return captor.getValue();
    }

    private static RenderContext rendererContext(
            com.openggf.sprites.render.PlayerSpriteRenderer renderer) throws Exception {
        var field = com.openggf.sprites.render.PlayerSpriteRenderer.class
                .getDeclaredField("renderContext");
        field.setAccessible(true);
        return (RenderContext) field.get(renderer);
    }

    private static SpriteArtSet rendererArt(
            com.openggf.sprites.render.PlayerSpriteRenderer renderer)
            throws ReflectiveOperationException {
        var field = com.openggf.sprites.render.PlayerSpriteRenderer.class.getDeclaredField("artSet");
        field.setAccessible(true);
        return (SpriteArtSet) field.get(renderer);
    }

    private record Fixture(LevelPlayableArtInitializer initializer,
                           AbstractPlayableSprite main, LevelManager level,
                           SpriteManager sprites, SonicConfigurationService config) { }
}
