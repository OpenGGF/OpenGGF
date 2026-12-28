package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.game.CharacterConstructionScope;
import com.openggf.game.CharacterDefinition;
import com.openggf.game.CharacterKey;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.PlayerCharacter;
import com.openggf.sprites.playable.SecondaryAbility;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.Sonic3kPlayerArt;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.SonicRespawnStrategy;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

/** The plane intro draws a mod character without painting over Angel Island. */
@Isolated
@RequiresRom(SonicGame.SONIC_3K)
class TestS3kAizIntroModCharacterTerrain {
    private static final CharacterKey HERO = CharacterKey.mod("fixture", "hero");

    @Test
    void theIntroDrawsTheSameSceneryForAModCharacterAsForSonic() throws Exception {
        assertArrayEquals(sceneryBehindTheIntro("sonic"), sceneryBehindTheIntro(HERO.persisted()));
    }

    private static int[] sceneryBehindTheIntro(String main) throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, main, "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.decorateModule(TestS3kAizIntroModCharacterTerrain::withHero);
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            session.boot(RomTestUtils.ensureSonic3kRomAvailable().toPath(), 0, 0, settings);
            var events = ((Sonic3kLevelEventManager) GameServices.module().getLevelEventProvider()).getAizEvents();
            assertTrue(events.isIntroSpawned());
            assertEquals(main, session.player().characterKey().persisted());
            for (int i = 0; i < 60; i++) session.step(null);
            var scenery = session.render(false).pixels();
            assertFalse(java.util.Arrays.equals(scenery, session.render().pixels()), "the character is on screen");
            session.step(null);
            return session.render(false).pixels();
        }
    }

    private static GameModule withHero(GameModule module) {
        var hero = new CharacterDefinition(HERO, "Hero", (code, x, y) -> CharacterConstructionScope.call(HERO, () -> new Hero(code, (short) x, (short) y)),
                SonicRespawnStrategy::new, PlayerCharacter.SONIC_ALONE, SecondaryAbility.NONE, false,
                code -> sheetFromTileZero());
        var registry = module.getPlayableCharacterRegistry().register(HERO, hero);
        return new DelegatingGameModule(module, "intro-fixture") {
            @Override public PlayableCharacterRegistry getPlayableCharacterRegistry() { return registry; }
        };
    }

    /** Creator sheets number their tiles from 0; only the ROM's own Sonic starts at ArtTile_Player_1. */
    private static SpriteArtSet sheetFromTileZero() throws IOException {
        var sonic = new Sonic3kPlayerArt(RomByteReader.fromRom(GameServices.rom().getRom())).loadSonic();
        return new SpriteArtSet(sonic.artTiles(), sonic.mappingFrames(), sonic.dplcFrames(), sonic.paletteIndex(),
                0, sonic.frameDelay(), sonic.bankSize(), sonic.animationProfile(), sonic.animationSet());
    }

    private static final class Hero extends Sonic {
        Hero(String code, short x, short y) { super(code, x, y); }
        @Override public CharacterKey characterKey() { return HERO; }
    }
}
