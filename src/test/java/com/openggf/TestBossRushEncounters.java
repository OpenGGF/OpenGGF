package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.audio.NullAudioBackend;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.data.RomManager;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.debug.PerformanceProfiler;
import com.openggf.debug.playback.PlaybackDebugManager;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.RomDetectionService;
import com.openggf.game.ShieldType;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.objects.bosses.Sonic2ARZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2CNZBossInstance;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelHudCoverAccess;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.HudProfileAccess;
import com.openggf.level.objects.HudRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.OwnedTitleEntry;
import com.openggf.mods.run.RunEndReason;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import openggf.bossrush.BossRushTestDriver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

@RequiresRom(SonicGame.SONIC_2)
class TestBossRushEncounters {
    @TempDir Path temp;
    private GameLoop loop;
    private Engine engine;
    private InputHandler input;
    private int right;
    private int jump;
    private BossRushTestDriver driver;

    @AfterEach
    void close() {
        if (loop != null) {
            loop.modSceneHost.cleanup();
            loop.closePresence();
        }
        SessionManager.clear();
        Engine.clearGlobalInstance();
        AudioManager.getInstance().destroy();
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
    }

    @ParameterizedTest(name = "{0}, cold and retry")
    @CsvSource({
            "EHZ, 0, 0x28F0, 0x2940",
            "CPZ, 1, 0x2A20, 0x2A20",
            "ARZ, 2, 0x2A40, 0x2A40",
            "CNZ, 3, 0x2860, 0x28E0",
            "HTZ, 4, 0x2EE0, 0x2F5E",
            "MCZ, 5, 0x20F0, 0x20F0",
            "OOZ, 6, 0x2880, 0x28C0",
            "MTZ, 7, 0x2AB0, 0x2AB0"
    })
    void qualifiesColdAndAfterNativeDeathRetry(String id, int zone, int min, int max) throws Exception {
        boot();
        open(new BossRushTestDriver(3, 3, false, false, zone));
        assertEntry(zone, false, 0);
        approach(min, max, 0);
        defeat(0);
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "cold finish returns through a fade");

        open(new BossRushTestDriver(3, 3, false, false, zone));
        assertEntry(zone, false, 0);
        approach(min, max, 0);
        killPlayer();
        int failedFrames = loop.hostedRuns.hudTimeFrames();
        assertTrue(failedFrames > 0, "the failed fight costs time");
        for (int i = 0; i < 12; i++) {
            tick();
            assertEquals(failedFrames, loop.hostedRuns.hudTimeFrames(), "death animation pauses the clock");
        }
        advanceUntil(() -> driver.loads == 2, 650, "native fast death reload");
        assertEntry(zone, true, failedFrames);
        assertEquals(3, driver.handle.playerRings(), "the retry restores entry supplies");
        approach(min, max, failedFrames);
        defeat(failedFrames);
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "retry finish returns through a fade");
    }

    @Test
    void carryAndRestartRunUseTheRealLauncherFades() throws Exception {
        boot();
        open(new BossRushTestDriver(3, 2, true, true, 0, 1));
        assertEntry(0, false, 0);
        assertEquals("tails", driver.ready.spec().character());
        // Isolate the handoff from native shield loss and deferred ring spills in the first fight.
        player().setInvulnerableFrames(1_200);
        approach(0x28F0, 0x2940, 0);
        driver.handle.setPlayerLoadout(17, ShieldType.BASIC);
        var firstWorld = SessionManager.getCurrentGameplayMode();
        int firstSplit = defeat(0);
        assertEquals(17, driver.handle.playerRings());
        assertEquals(ShieldType.BASIC, driver.handle.playerShield(), "shield at the killing hit");
        tick();
        assertEquals(FadeManager.FadeState.FADING_TO_BLACK, loop.resolveFadeManager().getState());
        var outgoingHud = (HudRenderManager) LevelHudCoverAccess.hudIdentity(GameServices.level());
        assertEquals(firstSplit, HudProfileAccess.hostTimeFrames(outgoingHud), "the outgoing HUD holds the split");
        for (int i = 0; i < 4; i++) {
            tick();
            assertEquals(firstSplit, HudProfileAccess.hostTimeFrames(outgoingHud));
        }
        advanceUntil(() -> driver.loads == 2, 120, "next encounter launches behind black");
        assertNotSame(firstWorld, SessionManager.getCurrentGameplayMode());
        assertEntry(1, false, firstSplit);
        assertEquals(17, driver.handle.playerRings());
        assertEquals(ShieldType.BASIC, driver.handle.playerShield());

        approach(0x2A20, 0x2A20, firstSplit);
        killPlayer();
        int beforeRestart = loop.hostedRuns.hudTimeFrames();
        assertTrue(beforeRestart > firstSplit);
        advanceUntil(() -> driver.loads == 3, 120, "restart run launches the first encounter");
        assertEntry(0, false, beforeRestart);
        assertEquals(3, driver.handle.playerRings());
        assertNull(driver.handle.playerShield());
        assertEquals(List.of(), driver.splitFrames());
        approach(0x28F0, 0x2940, beforeRestart);
        killPlayer();
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "the last life ends the run");
        assertEquals(3, driver.loads, "restarting a run did not replenish lives");
    }

    @Test
    void noLivesEndsOnTheFirstNativeDeath() throws Exception {
        boot();
        open(new BossRushTestDriver(0, 0, false, false, 0));
        assertEntry(0, false, 0);
        approach(0x28F0, 0x2940, 0);
        killPlayer();
        advanceUntil(() -> driver.ended == RunEndReason.LEFT, 120, "one attempt with no lives");
        assertEquals(1, driver.loads);
        assertEquals(List.of(), driver.splitFrames());
    }

    private void boot() {
        // The ROM extension supplies the verified ROM, but this title entry starts without a world.
        var roms = RomManager.getInstance();
        SessionManager.clear();
        var config = SonicConfigurationService.createStandalone(temp);
        config.setConfigValue(SonicConfiguration.AUDIO_ENABLED, false);
        var graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        var audio = AudioManager.getInstance();
        audio.setBackend(new NullAudioBackend());
        var context = new EngineContext(config, graphics, audio, roms,
                PerformanceProfiler.getInstance(), DebugOverlayManager.getInstance(),
                PlaybackDebugManager.getInstance(), RomDetectionService.getInstance(), CrossGameFeatureProvider.getInstance());
        EngineServices.configure(context);
        engine = new Engine(context);
        loop = engine.getGameLoop();
        input = new InputHandler(InputBindingFactory.supplier(config));
        loop.setInputHandler(input);
        right = config.getInt(SonicConfiguration.RIGHT);
        jump = config.getInt(SonicConfiguration.JUMP);
    }

    private void open(BossRushTestDriver scene) throws Exception {
        if (driver != null) loop.modSceneHost.cleanup();
        driver = scene;
        var boundary = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                ignored -> new ModStateSaveResult.Saved(), ignored -> { });
        var owned = ModContextTestAccess.ownedScene("boss-rush-test", () -> scene, boundary);
        engine.openTitleEntryScene(new OwnedTitleEntry("boss-rush-test", "Boss Rush", owned), List.of("s2"));
        advanceUntil(() -> scene.loads == 1, 150, "cold hosted launch");
    }

    private void assertEntry(int zone, boolean retry, int elapsed) {
        var start = driver.ready;
        assertEquals(zone, start.spec().zone());
        assertEquals(retry, start.deathRestart());
        assertFalse(start.spec().policy().zoneIntros());
        assertFalse(start.spec().area().cameraFenced());
        assertEquals(start.spec().area().spawnX(), player().getCentreX());
        // Initial floor contact can lower Tails by the difference in standing radii.
        int spawnY = start.spec().area().spawnY();
        int centreY = player().getCentreY();
        int standingOffset = 0x13 - player().getStandYRadius();
        assertTrue(centreY >= spawnY && centreY <= spawnY + standingOffset,
                () -> "spawn Y after initial floor contact: " + centreY + " (requested " + spawnY + ")");
        assertEquals(Direction.RIGHT, player().getDirection());
        assertFalse(GameServices.gameState().isBossFightActive(), "entry precedes the native flag");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
    }

    private void approach(int min, int max, int elapsed) throws Exception {
        tick();
        assertFalse(driver.step != null && driver.step.bossArenaActive(), "one idle step before the trigger");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames());
        input.handleKeyEvent(right, GLFW_PRESS);
        int jumpFrom = switch (driver.ready.spec().zone()) {
            case 4 -> 0x2EF0; // Hill Top lava trench
            case 6 -> 0x28EE; // Oil Ocean ledge
            default -> -1;
        };
        if (jumpFrom >= 0) {
            advanceUntil(() -> player().getCentreX() >= jumpFrom, 140, "reach the approach ledge");
            input.handleKeyEvent(jump, GLFW_PRESS);
        }
        advanceUntil(() -> driver.arenaStep >= 0, 260, "native arena flag rises");
        assertEquals(elapsed, loop.hostedRuns.hudTimeFrames(), "the trigger is the clock's zero point");
        advanceUntil(() -> GameServices.camera().getMinX() == min && GameServices.camera().getMaxX() == max,
                260, "native camera locks");
        if (jumpFrom >= 0) {
            for (int i = 0; i < 26; i++) tick();
            input.handleKeyEvent(jump, GLFW_RELEASE);
        }
        input.handleKeyEvent(right, GLFW_RELEASE);
        for (int i = 0; i < 4; i++) tick();
        assertEquals(min, GameServices.camera().getMinX());
        assertEquals(max, GameServices.camera().getMaxX());
        assertFalse(player().getDead());
    }

    private int defeat(int elapsed) throws Exception {
        advanceUntil(() -> vulnerableBoss() != null, 700, "boss spawns and opens a hit window");
        var boss = vulnerableBoss();
        if (boss instanceof Sonic2CNZBossInstance && boss.getState().invulnerabilityTimer != 0) {
            // Obj51's shipped first-hit path starts its inherited timer before normal defeat handling.
            int startingHealth = boss.getState().hitCount;
            hitDuringObjectPass(boss, false);
            advanceUntil(() -> boss.getState().hitCount == startingHealth - 1
                            && boss.getState().invulnerabilityTimer == 0 && hasAttackableBody(boss),
                    150, "Casino Night's native first hit and recovery");
        }
        assertFalse(driver.step.bossDefeated());
        hitDuringObjectPass(boss, true);
        advanceUntil(() -> driver.step.bossDefeated(), 12, "the production final-hit path confirms defeat");
        assertFalse(driver.step.actComplete(), "the split is earlier than the prison");
        int split = Math.toIntExact(driver.step.ordinal() - driver.arenaStep);
        assertTrue(split > 0);
        assertEquals(split, driver.splitFrames().getLast());
        assertEquals(elapsed + split, loop.hostedRuns.hudTimeFrames());
        return split;
    }

    private void hitDuringObjectPass(AbstractBossInstance boss, boolean finalHit) {
        // Admit a native hit callback during the object pass. The boss itself confirms
        // defeat (including delayed confirmation in its own routine where applicable).
        GameServices.level().getObjectManager().addDynamicObject(new AbstractObjectInstance(
                new ObjectSpawn(player().getCentreX(), player().getCentreY(), 0, 0, 0, false, 0), "Boss hit") {
            @Override public void appendRenderCommands(List<com.openggf.graphics.GLCommand> commands) { }

            @Override public void update(int frameCounter, com.openggf.game.PlayableEntity actor) {
                if (finalHit) boss.collapseToFinalHit();
                boss.onPlayerAttack(actor, null);
                setDestroyed(true);
            }
        });
    }

    private static AbstractBossInstance vulnerableBoss() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(AbstractBossInstance.class::isInstance).map(AbstractBossInstance.class::cast)
                .filter(TestBossRushEncounters::hasAttackableBody)
                .findFirst().orElse(null);
    }

    private static boolean hasAttackableBody(AbstractBossInstance boss) {
        int flags = boss.getCollisionFlags();
        if (flags == 0 || boss.getState().hitCount <= 0 || boss.getState().defeated) return false;
        if (boss instanceof Sonic2CNZBossInstance) {
            // Obj51's raw collision byte describes the body. The electric field is a separate region.
            return true;
        }
        if (boss instanceof Sonic2ARZBossInstance) {
            // Obj89 confirms a final hit in its own hover routine after descending between the pillars.
            return boss.getState().routine == 2;
        }
        return (flags & 0xC0) == 0xC0;
    }

    private void killPlayer() throws Exception {
        driver.handle.setPlayerLoadout(0, null);
        assertTrue(player().applyHurtOrDeathIgnoringIFrames(player().getCentreX(), false, false));
        advanceUntil(() -> driver.step.playerDead(), 10, "native zero-ring damage becomes death");
    }

    private static AbstractPlayableSprite player() {
        return (AbstractPlayableSprite) GameServices.camera().getFocusedSprite();
    }

    private void tick() {
        if (!loop.ownsGameplayFadeLifecycle()) loop.resolveFadeManager().update();
        loop.step();
    }

    private void advanceUntil(BooleanSupplier done, int limit, String phase) throws Exception {
        for (int i = 0; i < limit && !done.getAsBoolean(); i++) tick();
        assertTrue(done.getAsBoolean(), () -> phase + " after " + limit + " frames"
                + (driver.step == null ? "" : ", last step " + driver.step)
                + (GameServices.cameraOrNull() == null ? "" : ", camera %04X/%04X".formatted(
                        (int) GameServices.camera().getX(), (int) GameServices.camera().getY())));
    }
}
