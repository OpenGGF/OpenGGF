package com.openggf.game.session;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteWriteSupport;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Palette;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Heroes mode team Super on S3K Angel Island 1 with a Sonic, Tails and Knuckles team: every member
 * transforms under its own form rules, each member's Super palette cycle writes its own palette
 * (the main's line 0, or a sidekick's own palette context), and a member without a form shows the
 * gold team shield without any change to its real shield state.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestHeroesModeTeamSuper {
    private HeadlessTestFixture fixture;
    private HeroesModeRuntime heroes;
    private SpriteManager sprites;

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    private void boot() {
        boot(true);
    }

    private void boot(boolean heroesMode) {
        SonicConfigurationService config = SonicConfigurationService.getInstance();
        config.setConfigValue(SonicConfiguration.S3K_SKIP_INTROS, true);
        config.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "tails,knuckles");
        config.setConfigValue(SonicConfiguration.HEROES_MODE, heroesMode);
        fixture = HeadlessTestFixture.builder().withZoneAndAct(0, 0).build();
        heroes = TestEnvironment.activeGameplayMode().getHeroesMode();
        sprites = GameServices.sprites();
        fixture.stepIdleFrames(90);
        assertEquals(heroesMode, heroes.active(), "Heroes mode active");
    }

    /** Super Knuckles colours that Super Sonic's cycle and Sonic's normal colours never use. */
    private static Set<Integer> knucklesOnlyColours(Palette line0, Palette knucklesPalette) throws Exception {
        Set<Integer> superKnuckles = cycleWords(Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_ADDR, 10);
        superKnuckles.addAll(words(knucklesPalette, 2, 3, 4));
        Set<Integer> superSonic = cycleWords(Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ADDR, 10);
        superSonic.addAll(words(line0, 2, 3, 4));
        superKnuckles.removeAll(superSonic);
        return superKnuckles;
    }

    private AbstractPlayableSprite body(String code) {
        return (AbstractPlayableSprite) sprites.getSprite(code);
    }

    private void switchTo(AbstractPlayableSprite leader, int direction) {
        for (int attempt = 0; attempt < 3 && sprites.getMainPlayable() != leader; attempt++) {
            heroes.requestSwitch(direction);
            for (int frame = 0; frame <= HeroesModeRuntime.BUFFER_FRAMES + 1; frame++) {
                fixture.stepIdleFrames(1);
                var outcome = heroes.lastOutcome();
                if (outcome != null && outcome.kind() != HeroesModeRuntime.OutcomeKind.WAITING) break;
            }
        }
        assertSame(leader, sprites.getMainPlayable(), "leader after switching");
    }

    /** Words of a ROM palette cycle table: {@code frames} frames of three words each. */
    private static Set<Integer> cycleWords(int address, int frames) throws Exception {
        RomByteReader reader = RomByteReader.fromRom(GameServices.rom().getRom());
        Set<Integer> words = new HashSet<>();
        for (int i = 0; i < frames * 3; i++) words.add(reader.readU16BE(address + i * 2));
        return words;
    }

    private static int word(Palette palette, int index) {
        return PaletteWriteSupport.segaWordFromColor(palette.getColor(index));
    }

    private static List<Integer> words(Palette palette, int... indices) {
        return java.util.Arrays.stream(indices).mapToObj(i -> word(palette, i)).toList();
    }

    private static Palette ownPalette(AbstractPlayableSprite body) {
        var renderer = body.getSpriteRenderer();
        RenderContext context = renderer.getRenderContext();
        assertNotNull(context, body.getCode() + " renders through its own palette context");
        return context.getPalette(renderer.paletteLine());
    }

    @Test
    void everyMemberTransformsAndCyclesItsOwnPalette() throws Exception {
        boot();
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite tails = body("tails_p2");
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        sonic.addRings(60);
        switchTo(knuckles, -1);

        Palette line0 = GameServices.level().getCurrentLevel().getPalette(0);
        Palette knucklesPalette = ownPalette(knuckles);
        assertNotSame(line0, knucklesPalette, "Knuckles has a palette of its own");
        List<Integer> knucklesNormal = words(knucklesPalette, 2, 3, 4);
        List<Integer> sonicNormal = words(line0, 2, 3, 4);
        Set<Integer> superSonic = cycleWords(Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ADDR, 10);
        Set<Integer> superKnuckles = cycleWords(Sonic3kConstants.PAL_CYCLE_SUPER_KNUCKLES_ADDR, 10);
        superKnuckles.addAll(knucklesNormal);
        superSonic.addAll(sonicNormal);
        Set<Integer> knucklesOnly = new HashSet<>(superKnuckles);
        knucklesOnly.removeAll(superSonic);

        // The switched-in leader's double jump starts the team's Super state.
        knuckles.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(2);
        assertTrue(knuckles.getSuperStateController().isSuper(), "the leader takes Super Knuckles");
        assertTrue(sonic.getSuperStateController().isSuper(), "Sonic takes Super Sonic");
        assertTrue(tails.isSuperSonic() && !tails.getSuperStateController().isSuper(),
                "Tails with only the Chaos Emeralds has Super invincibility without a form");

        for (int frame = 0; frame < 120; frame++) {
            fixture.stepIdleFrames(1);
            for (int index = 2; index <= 4; index++) {
                int main = word(line0, index);
                assertFalse(knucklesOnly.contains(main), "frame " + frame + ": line 0 entry " + index
                        + " took Knuckles's colour $" + Integer.toHexString(main));
                assertTrue(superSonic.contains(main), "frame " + frame + ": line 0 entry " + index
                        + " $" + Integer.toHexString(main) + " is a Super Sonic colour");
                int own = word(knucklesPalette, index);
                assertTrue(superKnuckles.contains(own), "frame " + frame + ": Knuckles entry " + index
                        + " $" + Integer.toHexString(own) + " is a Super Knuckles colour");
            }
        }
        assertFalse(knucklesNormal.equals(words(knucklesPalette, 2, 3, 4)), "Knuckles's own palette cycles");
        assertFalse(sonicNormal.equals(words(line0, 2, 3, 4)), "the main's line 0 cycles Super Sonic");

        // One drain for the team, then everyone reverts together.
        int rings = sonic.getRingCount();
        fixture.stepIdleFrames(122);
        assertEquals(rings - 2, sonic.getRingCount(), "one ring a second for the whole team");
        sonic.setRingCount(0);
        fixture.stepIdleFrames(3);
        for (AbstractPlayableSprite member : List.of(sonic, tails, knuckles)) {
            assertFalse(member.isSuperSonic(), member.getCode() + " reverted");
        }
    }

    @Test
    void superEmeraldsGiveHyperFormsAndSuperTailsWhoeverLeads() throws Exception {
        boot();
        for (int emerald = 0; emerald < 7; emerald++) {
            GameServices.gameState().markEmeraldCollected(emerald);
            GameServices.gameState().markSuperEmeraldCollected(emerald);
        }
        assertTrue(GameServices.gameState().hasAllSuperEmeralds());
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite tails = body("tails_p2");
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        sonic.addRings(60);
        assertSame(sonic, sprites.getMainPlayable(), "Sonic leads; Tails follows");
        Palette line0 = GameServices.level().getCurrentLevel().getPalette(0);
        Set<Integer> superTails = cycleWords(Sonic3kConstants.PAL_CYCLE_SUPER_TAILS_ADDR,
                Sonic3kConstants.PAL_CYCLE_SUPER_TAILS_FRAME_COUNT);
        List<Integer> tailsNormal = words(line0, 8, 9, 11);
        superTails.addAll(tailsNormal);

        sonic.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(90);
        assertTrue(sonic.getSuperStateController().isHyperFormActive(), "Hyper Sonic");
        assertTrue(knuckles.getSuperStateController().isHyperFormActive(), "Hyper Knuckles");
        assertTrue(tails.getSuperStateController().isSuperTailsFormActive(), "the following Tails is Super Tails");
        // Tails shares the main's line 0 (Pal_SonicTails) and cycles only its own entries there.
        boolean cycled = false;
        for (int frame = 0; frame < 60; frame++) {
            fixture.stepIdleFrames(1);
            for (int index : new int[] {8, 9, 11}) {
                assertTrue(superTails.contains(word(line0, index)), "Tails entry " + index + " is a Super Tails colour");
            }
            cycled |= !tailsNormal.equals(words(line0, 8, 9, 11));
        }
        assertTrue(cycled, "Tails's entries cycle");
    }

    @Test
    void aMemberWithoutAFormShowsTheGoldShieldAndKeepsItsRealShield() throws Exception {
        boot();
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite tails = body("tails_p2");
        sonic.addRings(60);
        boolean hadShield = tails.hasShield();
        var shieldType = tails.getShieldType();
        Palette line0 = GameServices.level().getCurrentLevel().getPalette(0);
        List<Integer> line0Before = words(line0, 1, 12, 13);

        sonic.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(2);
        assertTrue(HeroesModeRuntime.joinedWithoutForm(tails), "Tails joins without a form");
        boolean[] bodyDrawn = {false};
        heroes.drawMember(tails, () -> bodyDrawn[0] = true);
        assertTrue(bodyDrawn[0], "the body still draws");

        var shieldLine = heroes.teamShieldPaletteForTest();
        assertNotNull(shieldLine, "the gold shield composed its palette");
        RomByteReader reader = RomByteReader.fromRom(GameServices.rom().getRom());
        int gold = Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ADDR + 8 * Sonic3kConstants.PAL_CYCLE_SUPER_SONIC_ENTRY_SIZE;
        Palette expected = new Palette();
        expected.getColor(12).fromSegaFormat(reader.readU16BE(gold));
        expected.getColor(13).fromSegaFormat(reader.readU16BE(gold + 2));
        for (int index : new int[] {12, 13}) {
            assertEquals(expected.red(index), shieldLine.red(index), "entry " + index + " red");
            assertEquals(expected.green(index), shieldLine.green(index), "entry " + index + " green");
            assertEquals(expected.blue(index), shieldLine.blue(index), "entry " + index + " blue");
        }
        assertEquals(hadShield, tails.hasShield(), "real shield flag unchanged");
        assertEquals(shieldType, tails.getShieldType(), "real shield type unchanged");
        assertEquals(line0Before, words(line0, 1, 12, 13), "line 0's shield entries untouched");

        // A member in its own form draws no team shield.
        assertFalse(HeroesModeRuntime.joinedWithoutForm(sonic));
    }

    /**
     * With Heroes mode off, a CPU Knuckles that transforms (here through the S3K Super monitor's
     * entry point) cycles its own palette context. Before the fix the cycle wrote line 0 and
     * recoloured Sonic.
     */
    @Test
    void offModeCpuKnucklesSuperLeavesTheMainsLine0Alone() throws Exception {
        boot(false);
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        sonic.addRings(60);
        assertTrue(knuckles.isCpuControlled(), "Knuckles follows as a CPU sidekick");
        Palette line0 = GameServices.level().getCurrentLevel().getPalette(0);
        Palette knucklesPalette = ownPalette(knuckles);
        List<Integer> sonicNormal = words(line0, 2, 3, 4);
        List<Integer> knucklesNormal = words(knucklesPalette, 2, 3, 4);

        assertTrue(knuckles.getSuperStateController().activateFromMonitor(), "CPU Knuckles transforms");
        boolean cycled = false;
        for (int frame = 0; frame < 120; frame++) {
            fixture.stepIdleFrames(1);
            assertEquals(sonicNormal, words(line0, 2, 3, 4), "frame " + frame + ": the main's line 0 is untouched");
            cycled |= !knucklesNormal.equals(words(knucklesPalette, 2, 3, 4));
        }
        assertTrue(knuckles.getSuperStateController().isSuper(), "Super Knuckles");
        assertFalse(sonic.isSuperSonic(), "Heroes mode off: no team Super");
        assertTrue(cycled, "Knuckles's own palette cycles");
    }

    @Test
    void onlyTheControlledLeaderStartsTheTeamsSuper() throws Exception {
        boot();
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        sonic.addRings(60);
        assertFalse(knuckles.getSuperStateController().activateFromMonitor(),
                "a CPU follower's Super monitor does not transform it");
        assertFalse(knuckles.getSuperStateController().activateFromAirAbility(),
                "a CPU follower's air ability does not transform it");
        fixture.stepIdleFrames(2);
        for (AbstractPlayableSprite member : List.of(sonic, body("tails_p2"), knuckles)) {
            assertFalse(member.isSuperSonic(), member.getCode() + " stays normal");
        }
        switchTo(knuckles, -1);
        assertTrue(knuckles.getSuperStateController().activateFromMonitor(), "the controlled leader transforms");
        fixture.stepIdleFrames(2);
        assertTrue(sonic.getSuperStateController().isSuper(), "the team follows its leader into Super");
    }

    @Test
    void teamSuperGrantsEndWhenSwitchingBecomesUnavailable() throws Exception {
        boot();
        for (int emerald = 0; emerald < 7; emerald++) GameServices.gameState().markEmeraldCollected(emerald);
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite tails = body("tails_p2");
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        sonic.addRings(60);
        sonic.getSuperStateController().debugActivate();
        fixture.stepIdleFrames(2);
        assertTrue(HeroesModeRuntime.joinedWithoutForm(tails), "Tails has the team's invincibility");
        assertTrue(knuckles.getSuperStateController().isSuper(), "Knuckles joined the team's Super");
        heroes.drawMember(tails, () -> { });
        assertTrue(heroes.teamShieldHoldsRowsForTest(), "the gold shield holds its palette rows");

        // A recording starts: live input is protected and switching stops.
        com.openggf.sprites.managers.SpriteManagerInternalAccess.suppressLiveDebugInput(sprites, true);
        fixture.stepIdleFrames(2);
        assertFalse(heroes.active(), "switching unavailable");
        assertFalse(tails.isSuperSonic(), "Tails's team invincibility ends");
        assertFalse(knuckles.isSuperSonic(), "Knuckles leaves the form the team gave it");
        assertFalse(heroes.teamShieldHoldsRowsForTest(), "the gold shield returned its palette rows");
        assertTrue(sonic.getSuperStateController().isSuper(), "the leader keeps its own form");

        // The leader now drains the rings itself and reverts when they run out.
        int rings = sonic.getRingCount();
        fixture.stepIdleFrames(122);
        assertEquals(rings - 2, sonic.getRingCount(), "the leader drains one ring a second");
        sonic.setRingCount(1);
        fixture.stepIdleFrames(62);
        for (AbstractPlayableSprite member : List.of(sonic, tails, knuckles)) {
            assertFalse(member.isSuperSonic(), member.getCode() + " is back to normal");
        }
    }
}
