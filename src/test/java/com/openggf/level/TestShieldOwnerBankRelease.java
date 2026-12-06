package com.openggf.level;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterDefinition;
import com.openggf.game.CharacterKey;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.CrossGameShieldArt;
import com.openggf.game.GameModule;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.render.ShieldPatternBanks;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Shield owner banks are keyed by sprite identity. Admission counts only the team being
 * initialized, so every team-art initialization (each level load, team rebuild or art
 * refresh) releases the owners of earlier teams. Owners rebind on their next shield update
 * or draw, because shield objects fetch their renderer from the pool every time.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestShieldOwnerBankRelease {
    private static final int CAPACITY = ShieldPatternBanks.OWNER_BANK_CAPACITY;

    @BeforeEach
    void bootstrap() {
        assertNotNull(TestEnvironment.currentRom());
        TestEnvironment.configureRomFixture(TestEnvironment.currentRom());
        GraphicsManager.getInstance().initHeadless();
    }

    @AfterEach
    void cleanup() {
        SessionManager.clear();
        GraphicsManager.destroyForReinit();
        com.openggf.graphics.RenderContext.reset();
    }

    @Test
    void donorInstaShieldOwnersOfAnEarlierTeamAreReleasedWhenTheNextTeamIsInitialized() throws Exception {
        CrossGameFeatureProvider donor = donorWithInstaShieldArt();
        // Sprites of a team from an earlier session or level load that used the insta-shield.
        fill(owner -> CrossGameShieldArt.renderer(donor, owner));
        assertThrows(IllegalStateException.class, () -> CrossGameShieldArt.renderer(donor, sonic()),
                "a full pool cannot admit another owner");

        initializeTeam(donor, null);

        for (int i = 0; i < CAPACITY; i++) assertNotNull(CrossGameShieldArt.renderer(donor, sonic()));
    }

    @Test
    void s3kShieldOwnersOfAnEarlierTeamAreReleasedWhenTheNextTeamIsInitialized() throws Exception {
        Sonic3kObjectArtProvider provider = providerWithShieldArt();
        fill(owner -> provider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD, owner));
        assertThrows(IllegalStateException.class,
                () -> provider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD, sonic()));

        // A rebuilt team (another session, a reduced team) without an object-art reload.
        initializeTeam(null, provider);

        for (int i = 0; i < CAPACITY; i++) {
            assertNotNull(provider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD, sonic()));
        }
    }

    @Test
    void currentOwnersRebindToAFreshBankAfterTheirTeamIsInitialized() throws Exception {
        // A shield object holding its renderer across the release gets a new owner bank on its
        // next fetch, with its tile cache invalidated, and the pool counts only that rebind.
        Sonic3kObjectArtProvider provider = providerWithShieldArt();
        List<Sonic> team = new ArrayList<>();
        for (int i = 0; i < CAPACITY; i++) team.add(sonic());
        List<Object> before = new ArrayList<>();
        for (Sonic owner : team) before.add(provider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD, owner));

        initializeTeam(null, provider);

        for (int i = 0; i < CAPACITY; i++) {
            var after = provider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD, team.get(i));
            assertNotSame(before.get(i), after, "owner " + i + " must rebind after the release");
        }
        assertThrows(IllegalStateException.class,
                () -> provider.getShieldDplcRenderer(Sonic3kObjectArtKeys.INSTA_SHIELD, sonic()),
                "the rebound team fills the pool exactly");
    }

    private static void fill(Consumer<AbstractPlayableSprite> claim) {
        for (int i = 0; i < CAPACITY; i++) claim.accept(sonic());
    }

    private static Sonic sonic() {
        Sonic sonic = new Sonic("sonic", (short) 60, (short) 60);
        sonic.setCpuControlled(true);
        return sonic;
    }

    /** Runs team-art initialization for a one-sidekick mod team, as each level load does. */
    private static void initializeTeam(CrossGameFeatureProvider donor, Sonic3kObjectArtProvider provider) {
        CharacterKey mainKey = CharacterKey.mod("owner", "main");
        CharacterKey sideKey = CharacterKey.mod("owner", "side");
        var registry = PlayableCharacterRegistry.empty()
                .register(mainKey, definition(mainKey))
                .register(sideKey, definition(sideKey));
        LevelManager level = mock(LevelManager.class);
        when(level.playableCharacterRegistry()).thenReturn(registry);
        if (provider != null) {
            GameModule module = mock(GameModule.class);
            when(module.getObjectArtProvider()).thenReturn(provider);
            when(level.activeGameModule()).thenReturn(module);
        }
        SpriteManager sprites = mock(SpriteManager.class);
        AbstractPlayableSprite main = playable(mainKey, SecondaryAbility.INSTA_SHIELD, false);
        AbstractPlayableSprite side = playable(sideKey, SecondaryAbility.INSTA_SHIELD, true);
        when(sprites.getSprite(mainKey.persisted())).thenReturn(main);
        when(sprites.getSidekicks()).thenReturn(List.of(side));
        when(sprites.getSidekickCharacterName(side)).thenReturn(sideKey.persisted());
        SonicConfigurationService config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.MAIN_CHARACTER_CODE)).thenReturn(mainKey.persisted());
        when(level.resolveMainCharacterCode()).thenReturn(mainKey.persisted());
        new LevelPlayableArtInitializer(level, sprites, mock(GraphicsManager.class), config,
                donor == null ? mock(CrossGameFeatureProvider.class) : donor).initialize();
    }

    private static AbstractPlayableSprite playable(CharacterKey key, SecondaryAbility ability, boolean cpu) {
        AbstractPlayableSprite sprite = mock(AbstractPlayableSprite.class);
        when(sprite.characterKey()).thenReturn(key);
        when(sprite.getCode()).thenReturn(key.persisted());
        when(sprite.getSecondaryAbility()).thenReturn(ability);
        when(sprite.isCpuControlled()).thenReturn(cpu);
        return sprite;
    }

    private static CharacterDefinition definition(CharacterKey key) {
        return new CharacterDefinition(key, key.persisted(), (code, x, y) -> null, null,
                PlayerCharacter.SONIC_ALONE, SecondaryAbility.INSTA_SHIELD, false, code -> art());
    }

    private static SpriteArtSet art() {
        return new SpriteArtSet(new Pattern[]{new Pattern()},
                List.of(new SpriteMappingFrame(List.of())),
                List.of(new SpriteDplcFrame(List.of(new TileLoadRequest(0, 1, 0)))),
                0, 0, 1, 1, null, null);
    }

    private static CrossGameFeatureProvider donorWithInstaShieldArt() throws Exception {
        var ctor = CrossGameFeatureProvider.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        var donor = ctor.newInstance();
        setField(donor, "donorReader", com.openggf.data.RomByteReader.fromRom(TestEnvironment.currentRom()));
        setField(donor, "donorProvider", new com.openggf.game.sonic3k.Sonic3kGameModule().getCrossGameDonorProvider());
        var load = CrossGameFeatureProvider.class.getDeclaredMethod("loadInstaShieldArt");
        load.setAccessible(true);
        load.invoke(donor);
        assertNotNull(donor.getInstaShieldArtSet());
        return donor;
    }

    private static Sonic3kObjectArtProvider providerWithShieldArt() throws Exception {
        var provider = new Sonic3kObjectArtProvider();
        var load = Sonic3kObjectArtProvider.class.getDeclaredMethod("loadShieldArt");
        load.setAccessible(true);
        load.invoke(provider);
        assertNotNull(provider.getShieldArtSet(Sonic3kObjectArtKeys.INSTA_SHIELD));
        return provider;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
