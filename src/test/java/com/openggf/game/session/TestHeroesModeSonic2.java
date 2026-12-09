package com.openggf.game.session;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.level.LevelHudCoverAccess;
import com.openggf.level.Palette;
import com.openggf.level.objects.HudStaticArt;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Heroes mode on S2 Emerald Hill 1 with Sonic and Tails: the HUD's life icon follows the leader
 * (the ROM has Sonic's and Tails's), and Tails, who has no Super form in S2, shows Obj38's shield
 * in CyclingPal_SSTransformation gold while Sonic is Super.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestHeroesModeSonic2 {
    private HeadlessTestFixture fixture;
    private HeroesModeRuntime heroes;
    private SpriteManager sprites;

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    private void boot() {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails");
        config.setConfigValue(SonicConfiguration.HEROES_MODE, true);
        fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        heroes = TestEnvironment.activeGameplayMode().getHeroesMode();
        sprites = GameServices.sprites();
        fixture.stepIdleFrames(90);
        assertTrue(heroes.active(), "Heroes mode active");
    }

    private AbstractPlayableSprite tails() {
        return sprites.getRegisteredSidekicks().getFirst();
    }

    private void switchOnce() {
        heroes.requestSwitch(1);
        for (int frame = 0; frame <= HeroesModeRuntime.BUFFER_FRAMES + 1; frame++) {
            fixture.stepIdleFrames(1);
            var outcome = heroes.lastOutcome();
            if (outcome != null && outcome.kind() != HeroesModeRuntime.OutcomeKind.WAITING) break;
        }
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, heroes.lastOutcome().kind());
    }

    @Test
    void lifeIconShowsTailsWhileTailsLeads() {
        boot();
        var level = GameServices.level();
        HudStaticArt start = LevelHudCoverAccess.staticArt(level);
        assertNotNull(start, "the level load cached a HUD");
        AbstractPlayableSprite tails = tails();
        HudStaticArt tailsArt = ((com.openggf.game.internal.TeamLifeIconArt) level.getGameModule()
                .getObjectArtProvider()).hudStaticArtForLifeIcon("tails");
        assertNotNull(tailsArt, "S2 has Tails's life icon");
        switchOnce();
        assertSame(tails, sprites.getMainPlayable());
        fixture.stepIdleFrames(1);
        HudStaticArt shown = LevelHudCoverAccess.staticArt(level);
        byte[] want = new byte[com.openggf.level.Pattern.PATTERN_SIZE_IN_MEM];
        byte[] got = new byte[com.openggf.level.Pattern.PATTERN_SIZE_IN_MEM];
        assertEquals(tailsArt.patterns().length, shown.patterns().length);
        for (int i = 0; i < tailsArt.patterns().length; i++) {
            tailsArt.patterns()[i].copyInto(want, 0);
            shown.patterns()[i].copyInto(got, 0);
            assertTrue(java.util.Arrays.equals(want, got), "pattern " + i);
        }
        switchOnce();
        fixture.stepIdleFrames(1);
        assertSame(start, LevelHudCoverAccess.staticArt(level), "Sonic leads again: the start icon");
    }

    @Test
    void tailsWithoutASuperFormShowsTheGoldShield() throws Exception {
        boot();
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        AbstractPlayableSprite sonic = sprites.getMainPlayable();
        AbstractPlayableSprite tails = tails();
        sonic.addRings(60);
        boolean hadShield = tails.hasShield();
        sonic.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(2);
        assertTrue(sonic.getSuperStateController().isSuper(), "Super Sonic");
        assertTrue(HeroesModeRuntime.joinedWithoutForm(tails), "Tails has Super invincibility without a form");
        heroes.drawMember(tails, () -> { });
        var shieldLine = heroes.teamShieldPaletteForTest();
        assertNotNull(shieldLine, "the gold shield composed its palette");
        RomByteReader reader = RomByteReader.fromRom(GameServices.rom().getRom());
        int gold = Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_ADDR + 13 * 8;
        for (int i = 0; i < 4; i++) {
            Palette expected = new Palette();
            expected.getColor(2 + i).fromSegaFormat(reader.readU16BE(gold + i * 2));
            assertEquals(expected.green(2 + i), shieldLine.green(2 + i), "entry " + (2 + i));
            assertEquals(expected.blue(2 + i), shieldLine.blue(2 + i), "entry " + (2 + i));
            assertEquals(expected.red(2 + i), shieldLine.red(2 + i), "entry " + (2 + i));
        }
        assertEquals(hadShield, tails.hasShield(), "real shield flag unchanged");
    }
}
