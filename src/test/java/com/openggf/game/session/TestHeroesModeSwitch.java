package com.openggf.game.session;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.GameLoop;
import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Heroes mode switch mechanics on S3K Angel Island 1 with a Sonic, Tails and Knuckles team:
 * forward and back cycling, the refused-press buffer, rewind round trips across a switch, the
 * press log replay and a death after a switch.
 */
@RequiresRom(SonicGame.SONIC_3K)
class TestHeroesModeSwitch {
    private HeadlessTestFixture fixture;
    private HeroesModeRuntime heroes;
    private SpriteManager sprites;

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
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
        assertNotNull(heroes, "ordinary sessions install the Heroes-mode owner");
        // Followers enter NORMAL follow after their spawn approach.
        fixture.stepIdleFrames(90);
        if (heroesMode) {
            assertTrue(heroes.active(), () -> "Heroes mode inactive: config="
                    + SonicConfigurationService.getInstance().getBoolean(SonicConfiguration.HEROES_MODE)
                    + " policy=" + TestEnvironment.activeGameplayMode().getRunPolicy()
                    + " team=" + heroes.team() + " sidekicks=" + sprites.getRegisteredSidekicks()
                    + " bonus=" + TestEnvironment.activeGameplayMode().getActiveBonusStageProvider());
        }
    }

    private AbstractPlayableSprite body(String code) {
        return (AbstractPlayableSprite) sprites.getSprite(code);
    }

    /** Requests a switch and steps until it commits or drops; returns the outcome. */
    private HeroesModeRuntime.Outcome switchTeam(int direction) {
        heroes.requestSwitch(direction);
        for (int frame = 0; frame <= HeroesModeRuntime.BUFFER_FRAMES + 1; frame++) {
            fixture.stepIdleFrames(1);
            HeroesModeRuntime.Outcome outcome = heroes.lastOutcome();
            if (outcome != null && outcome.kind() != HeroesModeRuntime.OutcomeKind.WAITING) return outcome;
        }
        throw new AssertionError("switch neither committed nor dropped: " + heroes.lastOutcome()
                + " pending=" + com.openggf.sprites.managers.SpriteManagerInternalAccess.pendingSwitchDirection(sprites)
                + " sameSprites=" + (sprites == TestEnvironment.activeGameplayMode().getSpriteManager()));
    }

    private void assertLeads(AbstractPlayableSprite leader, List<AbstractPlayableSprite> followers) {
        assertSame(leader, sprites.getMainPlayable(), "main playable");
        assertSame(leader, GameServices.camera().getFocusedSprite(), "camera focus");
        assertFalse(leader.isCpuControlled(), "leader is human");
        assertNull(leader.getCpuController(), "leader has no CPU controller");
        assertEquals(followers, sprites.getRegisteredSidekicks(), "follower chain");
        AbstractPlayableSprite previous = leader;
        for (AbstractPlayableSprite follower : followers) {
            assertTrue(follower.isCpuControlled(), follower.getCode() + " follows");
            SidekickCpuController controller = follower.getCpuController();
            assertNotNull(controller, follower.getCode() + " controller");
            assertSame(previous, controller.getLeader(), follower.getCode() + " follows the previous body");
            previous = follower;
        }
    }

    @Test
    void offModeIgnoresSwitchRequests() {
        boot(false);
        AbstractPlayableSprite sonic = body("sonic");
        heroes.requestSwitch(1);
        fixture.stepIdleFrames(HeroesModeRuntime.BUFFER_FRAMES + 2);
        assertNull(heroes.lastOutcome());
        assertLeads(sonic, List.of(body("tails_p2"), body("knuckles_p3")));
    }

    @Test
    void cyclesForwardAndBackThroughTheTeam() {
        boot(true);
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite tails = body("tails_p2");
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        assertLeads(sonic, List.of(tails, knuckles));

        HeroesModeRuntime.Outcome first = switchTeam(1);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, first.kind(), String.valueOf(first.refusal()));
        assertLeads(tails, List.of(knuckles, sonic));
        assertEquals(SidekickCpuController.State.NORMAL, sonic.getCpuController().getState());

        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind());
        assertLeads(knuckles, List.of(sonic, tails));

        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind());
        assertLeads(sonic, List.of(tails, knuckles));

        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        assertLeads(knuckles, List.of(sonic, tails));
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        assertLeads(tails, List.of(knuckles, sonic));
    }

    @Test
    void refusedPressWaitsTheBufferThenDrops() {
        boot(true);
        AbstractPlayableSprite sonic = body("sonic");
        sonic.setControlLocked(true);
        heroes.requestSwitch(1);
        fixture.stepIdleFrames(1);
        assertEquals(HeroesModeRuntime.OutcomeKind.WAITING, heroes.lastOutcome().kind());
        assertEquals("leader:control-lock", heroes.lastOutcome().refusal());
        fixture.stepIdleFrames(HeroesModeRuntime.BUFFER_FRAMES - 1);
        assertEquals(HeroesModeRuntime.OutcomeKind.WAITING, heroes.lastOutcome().kind());
        fixture.stepIdleFrames(1);
        assertEquals(HeroesModeRuntime.OutcomeKind.DROPPED, heroes.lastOutcome().kind());
        sonic.setControlLocked(false);
        fixture.stepIdleFrames(5);
        assertSame(sonic, sprites.getMainPlayable(), "a dropped press never commits later");
    }

    @Test
    void bufferedPressCommitsOnceTheBlockClears() {
        boot(true);
        AbstractPlayableSprite sonic = body("sonic");
        sonic.setControlLocked(true);
        heroes.requestSwitch(1);
        fixture.stepIdleFrames(5);
        sonic.setControlLocked(false);
        fixture.stepIdleFrames(1);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, heroes.lastOutcome().kind());
        assertSame(body("tails_p2"), sprites.getMainPlayable());
    }

    @Test
    void rewindRestoresRolesInBothDirections() {
        boot(true);
        RewindRegistry registry = TestEnvironment.activeGameplayMode().getRewindRegistry();
        AbstractPlayableSprite sonic = body("sonic");
        AbstractPlayableSprite tails = body("tails_p2");
        AbstractPlayableSprite knuckles = body("knuckles_p3");

        CompositeSnapshot unswitched = registry.capture();
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind());
        fixture.stepIdleFrames(20);
        CompositeSnapshot switched = registry.capture();
        int tailsX = tails.getCentreX();

        registry.restore(unswitched);
        assertLeads(sonic, List.of(tails, knuckles));

        registry.restore(switched);
        assertLeads(tails, List.of(knuckles, sonic));
        assertEquals(tailsX, tails.getCentreX());
        // The restored world keeps running with the restored roles.
        fixture.stepIdleFrames(10);
        assertLeads(tails, List.of(knuckles, sonic));
    }

    @Test
    void replayedFramesReapplyTheLoggedPress() {
        boot(true);
        RewindRegistry registry = TestEnvironment.activeGameplayMode().getRewindRegistry();
        AbstractPlayableSprite tails = body("tails_p2");
        CompositeSnapshot start = registry.capture();
        HeroesModeRuntime.Outcome outcome = switchTeam(1);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, outcome.kind());
        fixture.stepIdleFrames(30);
        int liveX = tails.getCentreX();
        int liveY = tails.getCentreY();
        int liveFrames = sprites.getFrameCounter();

        registry.restore(start);
        while (sprites.getFrameCounter() < liveFrames) fixture.stepIdleFrames(1);
        assertLeads(tails, List.of(body("knuckles_p3"), body("sonic")));
        assertEquals(liveX, tails.getCentreX());
        assertEquals(liveY, tails.getCentreY());
    }

    @Test
    void switchedLeaderSurvivesDeathAndRespawn() {
        boot(true);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind());
        // The production death path: GameLoop runs the death fall, the fade and the act reload.
        GameLoop loop = new GameLoop(new InputHandler());
        loop.setGameMode(GameMode.LEVEL);
        int lives = GameServices.gameState().getLives();
        assertTrue(body("tails_p2").applyCrushDeath(), "the switched-in leader dies");
        boolean reloaded = false;
        for (int frame = 0; frame < 900 && !reloaded; frame++) {
            loop.step();
            reloaded = GameServices.gameState().getLives() == lives - 1
                    && loop.getCurrentGameMode() == GameMode.LEVEL
                    && !sprites.getMainPlayable().getDead();
        }
        assertTrue(reloaded, "the act reloads after the leader's death");
        assertLeads(body("tails_p2"), List.of(body("knuckles_p3"), body("sonic")));
    }

    @Test
    void switchedInTailsSpindashReleasesWithSpeed() {
        boot(true);
        AbstractPlayableSprite tails = body("tails_p2");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind());
        int guard = 0;
        while (tails.getAir() && guard++ < 600) fixture.stepIdleFrames(1);
        fixture.stepIdleFrames(10);
        for (int i = 0; i < 5; i++) fixture.runner().stepFrame(false, true, false, false, false);
        fixture.runner().stepFrame(false, true, false, false, true);
        boolean charged = false;
        for (int i = 0; i < 10; i++) {
            fixture.runner().stepFrame(false, true, false, false, false);
            charged |= tails.getSpindash();
        }
        assertTrue(charged, "spindash charged");
        int releaseSpeed = 0;
        for (int i = 0; i < 3 && releaseSpeed == 0; i++) {
            fixture.runner().stepFrame(false, false, false, false, false);
            releaseSpeed = tails.getGSpeed();
        }
        assertTrue(Math.abs(releaseSpeed) >= 0x800, "spindash release speed " + releaseSpeed
                + " at x=" + tails.getCentreX() + " pushing=" + tails.getPushing());
    }

    @Test
    void switchedInTailsFliesOnTheJumpRepress() {
        boot(true);
        AbstractPlayableSprite tails = body("tails_p2");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind());
        int guard = 0;
        while (tails.getAir() && guard++ < 600) fixture.stepIdleFrames(1);
        fixture.stepIdleFrames(5);
        // Jump, release, then press again in the air: Tails_Test_For_Flight (sonic3k.asm:28663-28679).
        fixture.runner().stepFrame(false, false, false, false, true);
        for (int i = 0; i < 6; i++) fixture.runner().stepFrame(false, false, false, false, false);
        assertTrue(tails.getAir(), "airborne after the jump");
        fixture.runner().stepFrame(false, false, false, false, true);
        fixture.runner().stepFrame(false, false, false, false, false);
        assertTrue(tails.getTailsFlightController().isActive(), "the switched-in Tails flies");
        assertFalse(tails.isCpuControlled(), "flight comes from the player's press, not the follower AI");
    }

    @Test
    void switchedLeaderSurvivesAnActTransition() throws Exception {
        boot(true);
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        List<AbstractPlayableSprite> followers = List.copyOf(sprites.getRegisteredSidekicks());
        int act = GameServices.level().getCurrentAct();
        GameServices.level().nextAct();
        fixture.stepIdleFrames(90);
        assertEquals(act + 1, GameServices.level().getCurrentAct(), "the next act loaded");
        assertLeads(knuckles, followers);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind(),
                "switching still works in the new act");
    }

    @Test
    void switchedLeaderSurvivesASpecialStageReturn() {
        boot(true);
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        List<AbstractPlayableSprite> followers = List.copyOf(sprites.getRegisteredSidekicks());
        InputHandler input = new InputHandler();
        GameLoop loop = new GameLoop(input);
        loop.setGameMode(GameMode.LEVEL);
        loop.enterSpecialStage();
        for (int i = 0; i < 300 && loop.getCurrentGameMode() != GameMode.SPECIAL_STAGE; i++) loop.step();
        assertEquals(GameMode.SPECIAL_STAGE, loop.getCurrentGameMode());
        for (int i = 0; i < 90; i++) loop.step();
        int completeKey = SonicConfigurationService.getInstance().getInt(SonicConfiguration.SPECIAL_STAGE_COMPLETE_KEY);
        input.handleKeyEvent(completeKey, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        loop.step();
        input.handleKeyEvent(completeKey, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        boolean returned = false;
        for (int i = 0; i < 3000 && !returned; i++) {
            loop.step();
            returned = loop.getCurrentGameMode() == GameMode.LEVEL && sprites.getMainPlayable() != null
                    && !sprites.getMainPlayable().isObjectControlled();
        }
        assertTrue(returned, "back in the level, mode " + loop.getCurrentGameMode());
        for (int i = 0; i < 90; i++) loop.step();
        assertLeads(knuckles, followers);
    }

    @Test
    void switchedLeaderSurvivesABonusStageReturn() {
        boot(true);
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        List<AbstractPlayableSprite> followers = List.copyOf(sprites.getRegisteredSidekicks());
        InputHandler input = new InputHandler();
        GameLoop loop = new GameLoop(input);
        loop.setGameMode(GameMode.LEVEL);
        GameServices.level().requestBonusStageEntry(com.openggf.game.BonusStageType.GUMBALL);
        for (int i = 0; i < 600 && loop.getCurrentGameMode() != GameMode.BONUS_STAGE; i++) loop.step();
        assertEquals(GameMode.BONUS_STAGE, loop.getCurrentGameMode());
        for (int i = 0; i < 90; i++) loop.step();
        assertFalse(heroes.active(), "no switching inside a bonus stage");
        GameServices.bonusStage().requestExit();
        boolean returned = false;
        for (int i = 0; i < 3000 && !returned; i++) {
            loop.step();
            returned = loop.getCurrentGameMode() == GameMode.LEVEL && sprites.getMainPlayable() != null
                    && !sprites.getMainPlayable().isObjectControlled();
        }
        assertTrue(returned, "back in the level, mode " + loop.getCurrentGameMode());
        for (int i = 0; i < 90; i++) loop.step();
        assertLeads(knuckles, followers);
        assertTrue(heroes.active(), "switching is available again");
    }

    @Test
    void theSettingHoldsForTheWholeSession() {
        boot(true);
        AbstractPlayableSprite knuckles = body("knuckles_p3");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        // Settings label Heroes mode "next game": turning it off mid-session changes nothing now.
        SonicConfigurationService.getInstance().setConfigValue(SonicConfiguration.HEROES_MODE, false);
        fixture.stepIdleFrames(5);
        assertTrue(heroes.enabled(), "the session keeps the setting it started with");
        assertSame(knuckles, sprites.getMainPlayable(), "the switched leader keeps control");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(1).kind(),
                "switching back still works in this session");
        assertSame(body("sonic"), sprites.getMainPlayable());
    }

    @Test
    void aSessionStartedWithTheSettingOffKeepsTheBuiltInMain() {
        boot(false);
        AbstractPlayableSprite sonic = body("sonic");
        SonicConfigurationService.getInstance().setConfigValue(SonicConfiguration.HEROES_MODE, true);
        heroes.requestSwitch(1);
        fixture.stepIdleFrames(HeroesModeRuntime.BUFFER_FRAMES + 2);
        assertFalse(heroes.enabled(), "turning the setting on mid-session waits for the next game");
        assertNull(heroes.lastOutcome(), "no switch was attempted");
        assertLeads(sonic, List.of(body("tails_p2"), body("knuckles_p3")));
    }

    @Test
    void theSwitchPressLogBelongsToItsLevel() throws Exception {
        boot(true);
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        assertEquals(1, heroes.loggedPressesForTest(), "the press is logged for replay");
        GameServices.level().nextAct();
        fixture.stepIdleFrames(1);
        // Rewind history restarts at a level load, so no replay can reach the act-1 press.
        assertEquals(0, heroes.loggedPressesForTest(), "the act-1 press log is dropped");
    }

    @Test
    void lifeIconFollowsTheLeaderWhereTheRomHasOne() {
        boot(true);
        var level = GameServices.level();
        var icons = (com.openggf.game.internal.TeamLifeIconArt) level.getGameModule().getObjectArtProvider();
        var start = com.openggf.level.LevelHudCoverAccess.staticArt(level);
        assertNotNull(start, "the level load cached a HUD");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        fixture.stepIdleFrames(1);
        assertSamePatterns(icons.hudStaticArtForLifeIcon("knuckles"),
                com.openggf.level.LevelHudCoverAccess.staticArt(level), "Knuckles leads: Knuckles icon");
        assertNull(heroes.lifeIconRefusal());
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        fixture.stepIdleFrames(1);
        assertSamePatterns(icons.hudStaticArtForLifeIcon("tails"),
                com.openggf.level.LevelHudCoverAccess.staticArt(level), "Tails leads: Tails icon");
        assertEquals(HeroesModeRuntime.OutcomeKind.COMMITTED, switchTeam(-1).kind());
        fixture.stepIdleFrames(1);
        assertSame(start, com.openggf.level.LevelHudCoverAccess.staticArt(level), "Sonic leads: the start icon");
    }

    private static void assertSamePatterns(com.openggf.level.objects.HudStaticArt expected,
                                           com.openggf.level.objects.HudStaticArt actual, String message) {
        assertNotNull(expected, message + " (ROM icon)");
        assertNotNull(actual, message + " (HUD art)");
        assertEquals(expected.patterns().length, actual.patterns().length, message);
        for (int i = 0; i < expected.patterns().length; i++) {
            byte[] want = new byte[com.openggf.level.Pattern.PATTERN_SIZE_IN_MEM];
            byte[] got = new byte[com.openggf.level.Pattern.PATTERN_SIZE_IN_MEM];
            expected.patterns()[i].copyInto(want, 0);
            actual.patterns()[i].copyInto(got, 0);
            assertTrue(java.util.Arrays.equals(want, got), message + " pattern " + i);
        }
    }
}
