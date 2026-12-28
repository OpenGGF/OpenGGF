package com.openggf.mods.scene.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import com.openggf.audio.AudioManager;
import com.openggf.audio.StreamedMusicPort;

import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.TouchMenuPointer;
import com.openggf.platform.HostWindow.TouchAction;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameModule;
import com.openggf.game.patch.PatchContext;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModBackedGamePatch;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.ModRegistrationException;
import com.openggf.mods.code.ModRegistrationPlan;
import com.openggf.mods.code.OwnedSceneFactory;
import com.openggf.mods.scene.DebuggableScene;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.ModSceneFactory;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneMouse;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Mod scenes: registration, fault boundary, host lifecycle, canvas recording, storage, rasteriser. */
class TestModSceneHost {
    @Test
    void sceneImageSizeIsCheckedBeforeDecompression() {
        var header = java.nio.ByteBuffer.allocate(33);
        header.putLong(0x89504E470D0A1A0AL).putInt(13).putInt(0x49484452);
        header.putInt(4097).putInt(1).put((byte) 8).put((byte) 6);
        var error = assertThrows(IllegalArgumentException.class, () -> ScenePng.decode(header.array()));
        assertTrue(error.getMessage().contains("4097x1"), error.getMessage());
    }

    @TempDir
    Path temp;

    @Test void actSuspensionRetainsVisitAndDeliversResultOnce() {
        var host = new ModSceneHost();
        var contexts = new ArrayList<SceneContext>();
        var calls = new ArrayList<String>();
        var launch = new com.openggf.mods.scene.ActLaunch(new com.openggf.game.ZoneKey.Mod("cards", "garden"),
            0, com.openggf.game.CharacterKey.TAILS, List.of(), java.util.OptionalInt.of(440),
            java.util.OptionalInt.of(173), 7, Map.of("visit", "1"));
        var result = new com.openggf.mods.scene.ActResult(launch.destination(),
            com.openggf.game.ActExit.LEFT, 3, 40, Map.of("door", "inn"));
        host.open(owned(() -> new ModScene() {
            public void enter(SceneContext ctx) { contexts.add(ctx); calls.add("enter"); }
            public void update(SceneContext ctx) { calls.add("update"); ctx.startAct(launch); ctx.startAct(launch); }
            public void draw(SceneContext ctx, SceneCanvas canvas) { calls.add("draw"); }
            public void resume(SceneContext ctx, com.openggf.mods.scene.ActResult actual) {
                contexts.add(ctx); assertEquals(result, actual); calls.add("resume");
                assertEquals(0, ctx.input().player1().heldMask());
            }
            public void exit(SceneContext ctx) { calls.add("exit"); }
        }), services(new ArrayList<>()), 320, 224);
        host.update(new InputHandler());
        assertSame(launch, host.consumeActLaunch()); assertNull(host.consumeActLaunch());
        host.suspend(); host.update(new InputHandler()); host.draw(null, null);
        assertTrue(host.isOpen()); assertTrue(host.isSuspended());
        assertEquals(List.of("enter", "update"), calls);
        host.resume(result);
        assertSame(contexts.getFirst(), contexts.getLast());
        assertThrows(IllegalStateException.class, () -> host.resume(result));
        host.close(); assertEquals(List.of("enter", "update", "resume", "exit"), calls);
    }

    @Test void resumeFaultIsBoundedAndClosesTheRetainedVisit() {
        var host = new ModSceneHost(); var findings = new ModRuntimeFindingStore();
        host.open(ModContextTestAccess.ownedScene("cards", () -> new ModScene() {
            public void enter(SceneContext ctx) {}
            public void update(SceneContext ctx) {}
            public void draw(SceneContext ctx, SceneCanvas canvas) {}
            public void resume(SceneContext ctx, com.openggf.mods.scene.ActResult result) {
                throw new IllegalStateException("bad return");
            }
        }, boundary(findings)), services(new ArrayList<>()), 320, 224);
        host.suspend();
        assertThrows(ModFaultBoundary.CallbackAborted.class, () -> host.resume(new com.openggf.mods.scene.ActResult(
            new com.openggf.game.ZoneKey.Mod("cards", "garden"), com.openggf.game.ActExit.LEFT, 0, 0, Map.of())));
        assertFalse(host.isOpen()); assertTrue(findings.snapshot().containsKey("cards"));
    }

    @Test void sceneCannotForgeAnotherOwnersActLaunch() {
        var host = new ModSceneHost(); var findings = new ModRuntimeFindingStore();
        host.open(ModContextTestAccess.ownedScene("cards", () -> new ModScene() {
            public void enter(SceneContext ctx) {}
            public void update(SceneContext ctx) {
                ctx.startAct(new com.openggf.mods.scene.ActLaunch(new com.openggf.game.ZoneKey.Mod("other", "garden"),
                    0, com.openggf.game.CharacterKey.SONIC, List.of(), java.util.OptionalInt.empty(),
                    java.util.OptionalInt.empty(), 0, Map.of()));
            }
            public void draw(SceneContext ctx, SceneCanvas canvas) {}
        }, boundary(findings)), services(new ArrayList<>()), 320, 224);
        assertThrows(ModFaultBoundary.CallbackAborted.class, () -> host.update(null));
        assertFalse(host.isOpen()); assertTrue(findings.snapshot().containsKey("cards"));
    }

    /** A scene that counts ticks, draws a little, and can be told to fail or leave. */
    static final class ProbeScene implements ModScene {
        final List<String> calls = new ArrayList<>();
        boolean failOnUpdate;
        boolean leaveOnUpdate;
        String stored;

        @Override
        public void enter(SceneContext ctx) {
            calls.add("enter");
            ctx.storage().write("progress.txt", "level=3");
            stored = ctx.storage().read("progress.txt").orElse(null);
        }

        @Override
        public void update(SceneContext ctx) {
            calls.add("update:" + ctx.ticks());
            if (failOnUpdate) {
                throw new IllegalStateException("boom");
            }
            if (leaveOnUpdate) {
                ctx.exitToGameTitle();
            }
        }

        @Override
        public void draw(SceneContext ctx, SceneCanvas canvas) {
            canvas.clear(0x102040);
            canvas.fill(10, 10, 20, 5, 0x80FF0000);
            canvas.text("Hi!", 4, 4, 0xFFFFFFFF);
            canvas.draw(new SceneImage(2, 1, new int[] {0xFFFF0000, 0x00000000}), 50, 50,
                    SceneDraw.plain().withFlipX(true).withScale(2));
        }

        @Override
        public void exit(SceneContext ctx) {
            calls.add("exit");
        }
    }

    private static ModFaultBoundary boundary(ModRuntimeFindingStore findings) {
        return new ModFaultBoundary(Map.of(), findings, owners -> new ModStateSaveResult.Saved(), owners -> { });
    }

    private static OwnedSceneFactory owned(ModSceneFactory factory) {
        return ModContextTestAccess.ownedScene("cards", factory, boundary(new ModRuntimeFindingStore()));
    }

    private SceneServices services(List<String> exits) {
        return new SceneServices(null, null, temp, null, () -> exits.add("game"), () -> exits.add("master"));
    }

    private static InputHandler input() {
        InputHandler input = mock(InputHandler.class);
        when(input.capturePhysicalInput()).thenReturn(com.openggf.control.PhysicalInput.neutral());
        when(input.logical()).thenReturn(LogicalInputSnapshot.neutral());
        return input;
    }

    @Test
    void sceneSfxUsesTheHostOwnerAndCannotOutliveItsContext() {
        AudioManager audio = mock(AudioManager.class);
        var ref = new StreamedMusicPort.SfxRef("cards", "voice-alert");
        when(audio.playNamespacedSfx(ref)).thenReturn(true);
        SceneContext[] retained = new SceneContext[1];
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx; }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), new SceneServices(audio, null, temp, null, () -> { }, () -> { }), 320, 224);
        assertTrue(retained[0].audio().playSfx("voice-alert"));
        assertFalse(retained[0].audio().playSfx("missing"));
        assertThrows(IllegalArgumentException.class,
                () -> retained[0].audio().playSfx("other-mod:voice-alert"));
        verify(audio).playNamespacedSfx(ref);
        host.close();
        assertFalse(retained[0].audio().playSfx("after-close"));
        verify(audio, never()).playNamespacedSfx(new StreamedMusicPort.SfxRef("cards", "after-close"));
    }

    @Test
    void sceneSfxWithoutAnAudioBackendIsSilentButStillValidatesNames() {
        SceneContext[] retained = new SceneContext[1];
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx; }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        assertFalse(retained[0].audio().playSfx("voice-alert"));
        var audio = retained[0].audio();
        assertFalse(audio.playGeneratedSfx(8000, new short[4000]));
        assertThrows(IllegalArgumentException.class, () -> audio.playGeneratedSfx(8000, new short[4001]));
        assertThrows(IllegalArgumentException.class, () -> audio.playGeneratedSfx(7999, new short[1]));
        assertThrows(IllegalArgumentException.class, () -> audio.playGeneratedSfx(48001, new short[1]));
        assertThrows(IllegalArgumentException.class, () -> audio.playGeneratedSfx(24000, new short[0]));
        assertThrows(IllegalArgumentException.class, () -> audio.playGeneratedSfx(24000, null));
        assertTrue(audio.playSample(8000, new short[80_000], 1, -1).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> audio.playSample(8000, new short[80_001], 1, 0));
        assertThrows(IllegalArgumentException.class, () -> audio.playSample(48001, new short[1], 1, 0));
        assertThrows(IllegalArgumentException.class, () -> audio.playSample(24000, new short[1], 1.1f, 0));
        assertThrows(IllegalArgumentException.class, () -> audio.playSample(24000, new short[1], 1, Float.NaN));
        assertFalse(audio.playSfx("s2", 0xB5));
        assertFalse(audio.playMusic(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> retained[0].audio().playSfx("../alert"));
        host.close();
    }

    @Test
    void registeredStartupSceneIsServedOnlyUnderTheEngineKey() {
        ProbeScene probe = new ProbeScene();
        ModRegistrationPlan plan = ModContextTestAccess.freezeWithStartupScene("cards", "s3k", () -> probe);
        GameModule base = mock(GameModule.class);
        GameModule module = new ModBackedGamePatch(plan, boundary(new ModRuntimeFindingStore()))
                .apply(base, mock(PatchContext.class));
        OwnedSceneFactory factory = assertInstanceOf(OwnedSceneFactory.class,
                module.getGameService(OwnedSceneFactory.class));
        assertEquals("cards", factory.ownerModId());
        assertSame(probe, OwnedSceneFactory.unwrap(factory.create()), "the creator's scene, wrapped");
        assertNull(module.getGameService(ModSceneFactory.class),
                "the creator's raw factory is not served; only the owned wrapper opens");
    }

    @Test
    void aFailingSceneFactoryIsCaughtByTheFaultBoundary() {
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        OwnedSceneFactory factory = ModContextTestAccess.ownedScene("cards", () -> {
            throw new IllegalStateException("no scene today");
        }, boundary(findings));
        assertThrows(ModFaultBoundary.CallbackAborted.class, factory::create);
        assertTrue(findings.snapshot().containsKey("cards"), "the failure is recorded against the owner");
    }

    @Test
    void aNullReturningSceneFactoryDisablesItsOwnerAndDependentsAndLeavesHostClosed() {
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        List<Set<String>> saved = new ArrayList<>();
        List<Set<String>> disabled = new ArrayList<>();
        ModFaultBoundary boundary = new ModFaultBoundary(Map.of("dependent", Set.of("cards")), findings,
                owners -> {
                    saved.add(owners);
                    return new ModStateSaveResult.Saved();
                }, disabled::add);
        OwnedSceneFactory factory = ModContextTestAccess.ownedScene("cards", () -> null, boundary);
        ModSceneHost host = new ModSceneHost();

        ModFaultBoundary.CallbackAborted failure = assertThrows(ModFaultBoundary.CallbackAborted.class,
                () -> host.open(factory, services(new ArrayList<>()), 320, 224));

        assertInstanceOf(NullPointerException.class, failure.getCause());
        assertEquals("cards", failure.owner());
        assertEquals(Set.of("cards", "dependent"), failure.disabledOwners());
        assertEquals(List.of(failure.disabledOwners()), disabled);
        assertEquals(disabled, saved, "the same owners are disabled in process and persisted");
        assertEquals(List.of("MOD_CALLBACK_FAILED"),
                findings.findingsFor("cards").stream().map(finding -> finding.code()).toList());
        assertFalse(host.isOpen());
        host.close();
    }

    @Test
    void legacyServicesKeepRunningRomAvailableThroughNewArtMethods() {
        SceneRomArt running = mock(SceneRomArt.class);
        when(running.gameId()).thenReturn("s2");
        SceneArt[] observed = new SceneArt[1];
        ModSceneFactory factory = () -> new ProbeSceneBase() {
            @Override
            public void enter(SceneContext ctx) {
                observed[0] = ctx.art();
            }
        };
        ModSceneHost host = new ModSceneHost();
        try {
            host.open(owned(factory), new SceneServices(null, running, temp, null, () -> { }, () -> { }),
                    320, 224);
            assertSame(running, observed[0].rom());
            assertEquals(List.of("s2"), observed[0].availableGames());
            assertSame(running, observed[0].rom("s2"));
            assertNull(observed[0].rom("s1"));
            assertThrows(IllegalArgumentException.class, () -> observed[0].rom("bogus"));
            assertThrows(IllegalArgumentException.class, () -> observed[0].rom(null));

            host.open(owned(factory), services(new ArrayList<>()), 320, 224);
            assertEquals(List.of(), observed[0].availableGames());
            assertNull(observed[0].rom("s2"));
            assertThrows(IllegalArgumentException.class, () -> observed[0].rom("bogus"),
                    "game-code validation applies even when no ROM art is available");
        } finally {
            host.close();
        }
    }

    @Test
    void aRequiredDisplayWidthBecomesTheModulesAspect() {
        GameModule base = mock(GameModule.class);
        when(base.requiredDisplayAspect()).thenReturn("SUPER_32_9");
        ModFaultBoundary boundary = boundary(new ModRuntimeFindingStore());
        GameModule wide = new ModBackedGamePatch(ModContextTestAccess.freezeWithDisplayWidth("cards", "s3k", 400),
                boundary).apply(base, mock(PatchContext.class));
        assertEquals("WIDE_16_9", wide.requiredDisplayAspect());
        GameModule plain = new ModBackedGamePatch(ModContextTestAccess.freezeWithStartupScene("cards", "s3k",
                ProbeScene::new), boundary).apply(base, mock(PatchContext.class));
        assertEquals("SUPER_32_9", plain.requiredDisplayAspect(), "without a request the base module decides");
        assertThrows(ModRegistrationException.class,
                () -> ModContextTestAccess.freezeWithDisplayWidth("cards", "s3k", 401), "only the presets");
        assertThrows(ModRegistrationException.class,
                () -> ModContextTestAccess.freezeStandaloneWithDisplayWidth("solo", 400), "patch mods only");
    }

    @Test
    void debugJumpsReachADebuggableSceneInsideItsFaultBoundary() {
        final class Debuggable extends ProbeSceneBase implements DebuggableScene {
            final List<String> jumps = new ArrayList<>();

            @Override
            public boolean debugJump(String command) {
                if (command.equals("boom")) {
                    throw new IllegalStateException("bad jump");
                }
                jumps.add(command);
                return command.startsWith("go:");
            }
        }
        Debuggable scene = new Debuggable();
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        ModSceneHost host = new ModSceneHost();
        assertFalse(host.debugJump("go:shop"), "no scene open");
        host.open(ModContextTestAccess.ownedScene("cards", () -> scene, boundary(findings)),
                services(new ArrayList<>()), 320, 224);
        assertTrue(host.debugJump("go:shop"));
        assertFalse(host.debugJump("nonsense"), "the scene says it did not understand");
        assertEquals(List.of("go:shop", "nonsense"), scene.jumps);
        assertThrows(ModFaultBoundary.CallbackAborted.class, () -> host.debugJump("boom"));
        assertTrue(findings.snapshot().containsKey("cards"), "a throwing jump is a mod fault like any other");
        host.close();

        ModSceneHost plain = new ModSceneHost();
        plain.open(owned(ProbeScene::new), services(new ArrayList<>()), 320, 224);
        assertFalse(plain.debugJump("go:shop"), "a scene without the interface has no debug entry");
        plain.close();
    }

    /** A do-nothing scene to extend in tests. */
    abstract static class ProbeSceneBase implements ModScene {
        @Override
        public void enter(SceneContext ctx) {
        }

        @Override
        public void update(SceneContext ctx) {
        }

        @Override
        public void draw(SceneContext ctx, SceneCanvas canvas) {
        }
    }

    @Test
    void standaloneModsCannotRegisterAStartupScene() {
        assertThrows(ModRegistrationException.class,
                () -> ModContextTestAccess.freezeStandaloneWithStartupScene("solo", () -> new ProbeScene()));
    }

    @Test
    void hostRunsTheSceneLifecycleAndRecordsDrawing() {
        ProbeScene probe = new ProbeScene();
        List<String> exits = new ArrayList<>();
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> probe), services(exits), 400, 224);
        assertEquals("level=3", probe.stored);
        assertTrue(temp.resolve("mods/cards/progress.txt").toFile().isFile());

        host.update(input());
        host.update(input());
        host.draw(null, null);
        assertEquals(List.of("enter", "update:0", "update:1"), probe.calls);
        List<SceneDrawOp> ops = host.lastFrame();
        assertEquals(400f, ops.get(0).x1(), "clear fills the logical width");
        assertTrue(ops.size() >= 5, "clear, fill, three glyphs and an image were recorded");
        SceneDrawOp image = ops.get(ops.size() - 1);
        assertEquals(2f, image.u0(), "flipX swaps the source columns");
        assertEquals(54f, image.x1(), "scale 2 doubles the width");

        probe.leaveOnUpdate = true;
        host.update(input());
        host.update(input());
        assertEquals(List.of("game"), exits, "exit requested once; later ticks are ignored");

        host.close();
        assertFalse(host.isOpen());
        assertEquals("exit", probe.calls.get(probe.calls.size() - 1));
    }

    @Test
    void sceneFailuresDisableTheModInsteadOfCrashing() {
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        ModFaultBoundary boundary = boundary(findings);
        ProbeScene probe = new ProbeScene();
        probe.failOnUpdate = true;
        ModSceneHost host = new ModSceneHost();
        host.open(ModContextTestAccess.ownedScene("cards", () -> probe, boundary), services(new ArrayList<>()), 320,
                224);
        assertThrows(ModFaultBoundary.CallbackAborted.class, () -> host.update(input()));
        host.close();
    }

    @Test
    void engineShutdownRunsTheOpenScenesExit() {
        ProbeScene probe = new ProbeScene();
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> probe), services(new ArrayList<>()), 320, 224);
        host.update(input());
        host.cleanup();
        assertFalse(host.isOpen());
        assertEquals(List.of("enter", "update:0", "exit"), probe.calls, "exit runs once, at shutdown");
        host.cleanup();
        assertEquals(3, probe.calls.size(), "a second cleanup has nothing left to close");
    }

    @Test
    void theMouseReportsBothButtonsEdgesAndWhetherItWasTheLastInput() {
        List<SceneMouse> seen = new ArrayList<>();
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override
            public void enter(SceneContext ctx) {
            }

            @Override
            public void update(SceneContext ctx) {
                seen.add(ctx.mouse());
            }

            @Override
            public void draw(SceneContext ctx, SceneCanvas canvas) {
            }
        }), new SceneServices(null, null, temp, (x, y) -> new int[] {(int) x / 2, (int) y / 2, 1}, () -> { },
                () -> { }), 320, 224);
        InputHandler input = new InputHandler();
        Runnable tick = () -> {
            input.refreshLogicalSnapshot();
            host.update(input);
            input.update();
        };
        input.handleMouseMove(100, 60);
        tick.run();
        input.handleMouseButton(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        tick.run();
        tick.run();
        input.handleMouseButton(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        tick.run();
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_E, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        tick.run();

        SceneMouse moved = seen.get(0);
        assertEquals(50, moved.x(), "mapped to logical pixels");
        assertTrue(moved.moved() && moved.inside() && moved.lastInputWasMouse());
        assertTrue(seen.get(1).rightPressed() && seen.get(1).rightDown());
        assertTrue(seen.get(2).rightDown() && !seen.get(2).rightPressed(), "held, not pressed again");
        assertTrue(seen.get(3).rightReleased() && !seen.get(3).rightDown());
        assertFalse(seen.get(4).lastInputWasMouse(), "a key press hands the last input back to the keyboard");

        var touch = new TouchMenuPointer();
        touch.touchScene(input, 1, TouchAction.DOWN, 200, 80);
        touch.touchScene(input, 1, TouchAction.UP, 200, 80);
        tick.run();
        tick.run();
        assertTrue(seen.get(5).leftPressed() && seen.get(5).leftDown(), "quick taps survive until the scene tick");
        assertTrue(seen.get(6).leftReleased());
        touch.touchScene(input, 2, TouchAction.DOWN, 100, 80);
        tick.run();
        touch.touchScene(input, 2, TouchAction.MOVE, 160, 80);
        tick.run();
        assertEquals(80, seen.get(8).x());
        assertTrue(seen.get(8).leftDown() && !seen.get(8).leftPressed());
        touch.cancel();
        tick.run();
        assertTrue(seen.get(9).leftReleased());
        host.close();
    }

    @Test
    void aSceneThatReadsTheStartKeyItselfOwnsItAndPadsStillSendStart() {
        // Enter is Player 1 Start by default; a scene that reads Enter as "confirm" must not
        // also see Start on the same press (Starfall Frontier closed its panels on Enter).
        InputHandler input = new InputHandler();
        int startKey = com.openggf.control.InputHandlerInternalAccess.player1StartKey(input);
        assertTrue(startKey >= 0, "Player 1 Start has a keyboard binding");
        List<String> owner = new ArrayList<>();
        List<String> other = new ArrayList<>();
        ModSceneHost readsKey = new ModSceneHost();
        readsKey.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { }
            @Override public void update(SceneContext ctx) {
                owner.add((ctx.keyPressed(startKey) ? "key " : "") + (ctx.buttonPressed(SceneButtons.START) ? "start" : ""));
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        ModSceneHost buttonsOnly = new ModSceneHost();
        buttonsOnly.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { }
            @Override public void update(SceneContext ctx) {
                other.add(ctx.buttonPressed(SceneButtons.START) ? "start" : "");
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        Runnable tick = () -> {
            input.refreshLogicalSnapshot();
            readsKey.update(input);
            buttonsOnly.update(input);
            input.update();
        };
        tick.run();
        input.handleKeyEvent(startKey, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        tick.run();
        input.handleKeyEvent(startKey, org.lwjgl.glfw.GLFW.GLFW_RELEASE);
        tick.run();
        assertEquals("key", owner.get(1).trim(), "the key the scene reads is only a key");
        assertEquals("start", other.get(1), "a scene that never reads the key still gets Start from it");
        readsKey.close();
        buttonsOnly.close();

        // A pad's Start still reaches the owning scene.
        List<String> padSeen = new ArrayList<>();
        ModSceneHost padHost = new ModSceneHost();
        padHost.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { }
            @Override public void update(SceneContext ctx) {
                ctx.keyPressed(startKey);
                padSeen.add(ctx.buttonPressed(SceneButtons.START) ? "start" : "");
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        InputHandler pad = mock(InputHandler.class);
        when(pad.capturePhysicalInput()).thenReturn(com.openggf.control.PhysicalInput.neutral());
        PlayerInputState start = PlayerInputState.of(0, 0, 0, 0, true, true);
        when(pad.logical()).thenReturn(LogicalInputSnapshot.ofPlayers(start, PlayerInputState.neutral()));
        padHost.update(pad);
        padHost.update(pad);
        assertEquals("start", padSeen.get(1), "without a keyboard binding in play, Start still arrives");
        padHost.close();
    }

    @Test
    void extraButtonsRepeatIndependentlyWithoutActivatingLegacyActionsOrMenus() {
        var input = new InputHandler();
        var host = new ModSceneHost();
        List<Integer> pressed = new ArrayList<>();
        List<Integer> held = new ArrayList<>();
        List<Integer> repeated = new ArrayList<>();
        host.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
            @Override public void update(SceneContext ctx) {
                int edges = 0, down = 0, pulses = 0;
                for (int bit : new int[]{SceneButtons.X, SceneButtons.Y, SceneButtons.Z}) {
                    if (ctx.buttonPressed(bit)) edges |= bit;
                    if (ctx.buttonDown(bit)) down |= bit;
                    if (ctx.buttonRepeated(bit)) pulses |= bit;
                }
                assertFalse(ctx.buttonDown(SceneButtons.ACTIONS | SceneButtons.START));
                assertTrue(ctx.buttonDown(SceneButtons.ALL_ACTIONS));
                assertFalse(ctx.input().menuAccept() || ctx.input().menuBack());
                pressed.add(edges);
                held.add(down);
                repeated.add(pulses);
            }
        }), services(new ArrayList<>()), 320, 224);
        for (int tick = 0; tick <= MenuRepeatTimings.DELAY; tick++) {
            var pad = PlayerInputState.of(0, 0, tick == 0 ? InputActionMasks.ACTION_XYZ : InputActionMasks.ACTION_Z,
                    tick == 0 ? InputActionMasks.ACTION_XYZ : 0, false, false);
            input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(pad, PlayerInputState.neutral()));
            host.update(input);
        }
        assertEquals(SceneButtons.EXTRA_ACTIONS, pressed.getFirst());
        assertEquals(SceneButtons.EXTRA_ACTIONS, repeated.getFirst());
        assertEquals(0, pressed.getLast());
        assertEquals(SceneButtons.Z, held.getLast());
        assertEquals(0, repeated.get(1));
        assertEquals(SceneButtons.Z, repeated.getLast());
        host.close();
    }

    @Test
    void buttonsRepeatLikeTheEngineMenusAndBGoesBack() {
        List<String> seen = new ArrayList<>();
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override
            public void enter(SceneContext ctx) {
            }

            @Override
            public void update(SceneContext ctx) {
                String tick = ctx.ticks() + ":";
                if (ctx.buttonPressed(SceneButtons.DOWN)) tick += "pressed ";
                if (ctx.buttonRepeated(SceneButtons.DOWN)) tick += "repeat ";
                if (ctx.buttonDown(SceneButtons.DOWN | SceneButtons.UP)) tick += "held ";
                if (ctx.input().menuBack()) tick += "back ";
                if (ctx.input().menuAccept()) tick += "accept ";
                seen.add(tick.trim());
            }

            @Override
            public void draw(SceneContext ctx, SceneCanvas canvas) {
            }
        }), services(new ArrayList<>()), 320, 224);
        InputHandler input = mock(InputHandler.class);
        when(input.capturePhysicalInput()).thenReturn(com.openggf.control.PhysicalInput.neutral());
        int down = com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
        for (int tick = 0; tick < 30; tick++) {
            PlayerInputState pad = PlayerInputState.of(down, tick == 0 ? down : 0, 0, 0, false, false);
            when(input.logical()).thenReturn(LogicalInputSnapshot.ofPlayers(pad, PlayerInputState.neutral()));
            host.update(input);
        }
        assertEquals("0:pressed repeat held", seen.get(0));
        assertEquals("1:held", seen.get(1));
        assertEquals("24:repeat held", seen.get(MenuRepeatTimings.DELAY), "repeats after the engine's menu delay");
        assertEquals("28:repeat held", seen.get(MenuRepeatTimings.DELAY + MenuRepeatTimings.INTERVAL));
        assertEquals("25:held", seen.get(25));

        PlayerInputState b = PlayerInputState.of(0, 0, com.openggf.control.InputActionMasks.ACTION_B,
                com.openggf.control.InputActionMasks.ACTION_B, false, false);
        when(input.logical()).thenReturn(LogicalInputSnapshot.ofPlayers(b, PlayerInputState.neutral()));
        host.update(input);
        assertEquals("30:back", seen.get(30), "in a scene B is back and not accept");
        PlayerInputState c = PlayerInputState.of(0, 0, com.openggf.control.InputActionMasks.ACTION_C,
                com.openggf.control.InputActionMasks.ACTION_C, false, false);
        when(input.logical()).thenReturn(LogicalInputSnapshot.ofPlayers(c, PlayerInputState.neutral()));
        host.update(input);
        assertEquals("31:accept", seen.get(31), "C confirms");
        host.close();
    }

    /** The engine's shared menu repeat timings. */
    private static final class MenuRepeatTimings {
        static final int DELAY = com.openggf.control.MenuRepeat.DELAY;
        static final int INTERVAL = com.openggf.control.MenuRepeat.INTERVAL;
    }

    @Test
    void storageRejectsUnsafeNamesAndListsFiles() {
        FileSceneStorage storage = new FileSceneStorage(temp.resolve("mods/x"));
        assertTrue(storage.list().isEmpty());
        assertTrue(storage.write("save.txt", "hello"));
        assertEquals(Optional.of("hello"), storage.read("save.txt"));
        assertEquals(List.of("save.txt"), storage.list());
        assertThrows(IllegalArgumentException.class, () -> storage.write("../escape.txt", "x"));
        assertThrows(IllegalArgumentException.class, () -> storage.read("Upper.txt"));
        assertTrue(storage.delete("save.txt"));
        assertEquals(Optional.empty(), storage.read("save.txt"));
    }

    @Test
    void rasteriserLaysOutTilesColumnMajorWithFlipsAndTransparency() {
        Pattern a = new Pattern();
        Pattern b = new Pattern();
        a.setPixel(0, 0, (byte) 1);
        b.setPixel(7, 7, (byte) 2);
        int[] palette = new int[64];
        palette[16 + 1] = 0xFF112233;
        palette[16 + 2] = 0xFF445566;
        // One piece, 1 tile wide and 2 tall: tile 0 on top, tile 1 below; palette line 1.
        SpriteMappingFrame frame = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(-4, -8, 1, 2, 0, false, false, 0)));
        SceneSprite sprite = SpriteRasterizer.rasterize(frame, new Pattern[] {a, b}, palette, 1, 0);
        assertEquals(8, sprite.width());
        assertEquals(16, sprite.height());
        assertEquals(4, sprite.originX());
        assertEquals(8, sprite.originY());
        assertEquals(0xFF112233, sprite.image().pixel(0, 0));
        assertEquals(0xFF445566, sprite.image().pixel(7, 15));
        assertEquals(0, sprite.image().pixel(1, 0), "colour 0 is transparent");

        SpriteMappingFrame flipped = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 2, 0, true, true, 0)));
        SceneSprite f = SpriteRasterizer.rasterize(flipped, new Pattern[] {a, b}, palette, 1, 0);
        assertEquals(0xFF112233, f.image().pixel(7, 15), "both flips move tile 0's corner pixel");
        assertEquals(0xFF445566, f.image().pixel(0, 0));
    }

    @Test
    void megaDriveColoursDecode() {
        int[] colours = SpriteRasterizer.colors(new byte[] {0x0E, (byte) 0xEE, 0x00, 0x00});
        assertEquals(0xFFFFFFFF, colours[0]);
        assertEquals(0xFF000000, colours[1]);
    }

    @Test
    void emptyFramesBecomeATransparentPixel() {
        SceneSprite empty = SpriteRasterizer.rasterize(null, new Pattern[0], new int[64], 0, 0);
        assertEquals(1, empty.width());
        assertEquals(0, empty.image().pixel(0, 0));
    }

    @Test
    void stockActAndRelaunchRequestsRunTheNavigatorsTransitionOnceAndRefuseWhenItDeclines() {
        List<String> transitions = new ArrayList<>();
        var running = new com.openggf.mods.scene.SceneLaunch("s2", "sonic", List.of("tails"));
        SceneNavigator navigator = new SceneNavigator() {
            @Override public Runnable prepareStockAct(int zone, int act) {
                return zone == 99 ? null : () -> transitions.add("act " + zone + "/" + act);
            }
            @Override public com.openggf.mods.scene.SceneLaunch currentLaunch() { return running; }
            @Override public Runnable prepareRelaunch(com.openggf.mods.scene.SceneLaunch launch) {
                return "s1".equals(launch.gameId()) ? null : () -> transitions.add("relaunch " + launch.gameId());
            }
        };
        SceneContext[] retained = new SceneContext[1];
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx; }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), new SceneServices(null, null, temp, null, () -> { }, () -> { }, null, navigator), 320, 224);
        assertSame(running, retained[0].currentLaunch());
        assertFalse(retained[0].startStockAct(99, 0), "a refused act leaves the scene open");
        assertFalse(retained[0].relaunch(new com.openggf.mods.scene.SceneLaunch("s1", "sonic", List.of())));
        assertTrue(retained[0].startStockAct(4, 1));
        assertFalse(retained[0].relaunch(new com.openggf.mods.scene.SceneLaunch("s3k", "sonic", List.of())),
                "only one exit transition per visit");
        assertEquals(List.of("act 4/1"), transitions);
        host.close();
    }

    @Test
    void retainedNavigationCannotRetireAReopenedVisit() {
        var navigator = new NavigationProbe();
        var first = new NavigationScene();
        var second = new NavigationScene();
        var host = new ModSceneHost();
        try {
            host.open(owned(() -> first), navigationServices(navigator), 320, 224);
            first.context.exitToMasterTitle();
            host.open(owned(() -> second), navigationServices(navigator), 320, 224);

            assertThrows(IllegalStateException.class, () -> first.context.startStockAct(4, 1));
            assertThrows(IllegalStateException.class, first.context::currentLaunch);
            assertThrows(IllegalStateException.class, () -> first.context.relaunch(navigator.running));
            assertTrue(navigator.calls.isEmpty(), "the departed visit cannot even prepare navigation");
            assertEquals(List.of("s2"), second.context.gameplay().availableGames(),
                    "stale navigation must not retire the new visit's capabilities");
            host.update(null);
            assertEquals(1, second.updates, "stale navigation must not start exiting the new scene");
            assertTrue(second.context.startStockAct(4, 1));
            assertEquals(List.of("prepare act 4/1", "act 4/1"), navigator.calls);
        } finally {
            host.close();
        }
    }

    @Test
    void navigationRejectsWorkerThreadsWithoutAffectingTheActiveVisit() throws Exception {
        var navigator = new NavigationProbe();
        var scene = new NavigationScene();
        var host = new ModSceneHost();
        try {
            host.open(owned(() -> scene), navigationServices(navigator), 320, 224);
            var failures = new ArrayList<Throwable>();
            List<Runnable> commands = List.of(() -> scene.context.startStockAct(4, 1),
                    () -> scene.context.currentLaunch(), () -> scene.context.relaunch(navigator.running));
            Thread worker = Thread.ofVirtual().start(() -> {
                for (Runnable command : commands) {
                    try { command.run(); }
                    catch (Throwable failure) { failures.add(failure); }
                }
            });
            worker.join();
            assertEquals(3, failures.size());
            failures.forEach(failure -> assertInstanceOf(IllegalStateException.class, failure));
            assertTrue(navigator.calls.isEmpty(), "workers must not reach the navigator");
            assertEquals(List.of("s2"), scene.context.gameplay().availableGames());
            host.update(null);
            assertEquals(1, scene.updates);
            assertSame(navigator.running, scene.context.currentLaunch());
            assertTrue(scene.context.relaunch(navigator.running));
            assertFalse(scene.context.startStockAct(4, 1), "the admitted transition remains one-shot");
            assertNull(scene.context.currentLaunch(), "retired visits cannot query the navigator");
            assertEquals(List.of("current", "prepare relaunch s2", "relaunch s2"), navigator.calls);
        } finally {
            host.close();
        }
    }

    @Test
    void closedNavigationCannotReachItsFormerNavigator() {
        var navigator = new NavigationProbe();
        var scene = new NavigationScene();
        var host = new ModSceneHost();
        host.open(owned(() -> scene), navigationServices(navigator), 320, 224);
        host.close();
        assertThrows(IllegalStateException.class, () -> scene.context.startStockAct(4, 1));
        assertThrows(IllegalStateException.class, scene.context::currentLaunch);
        assertThrows(IllegalStateException.class, () -> scene.context.relaunch(navigator.running));
        assertTrue(navigator.calls.isEmpty());
    }

    @Test
    void suspendedVisitCannotNavigateUntilItResumes() {
        var navigator = new NavigationProbe();
        var scene = new NavigationScene();
        var host = new ModSceneHost();
        try {
            host.open(owned(() -> scene), navigationServices(navigator), 320, 224);
            host.suspend();
            assertFalse(scene.context.startStockAct(4, 1));
            assertNull(scene.context.currentLaunch());
            assertFalse(scene.context.relaunch(navigator.running));
            assertTrue(navigator.calls.isEmpty());
            host.resume(new com.openggf.mods.scene.ActResult(new com.openggf.game.ZoneKey.Mod("cards", "garden"),
                    com.openggf.game.ActExit.LEFT, 0, 0, Map.of()));
            assertTrue(scene.context.startStockAct(4, 1));
            assertEquals(List.of("prepare act 4/1", "act 4/1"), navigator.calls);
        } finally {
            host.close();
        }
    }

    private SceneServices navigationServices(NavigationProbe navigator) {
        var gameplay = new com.openggf.mods.scene.SceneGameplay() {
            @Override public List<String> availableGames() { return List.of("s2"); }
            @Override public com.openggf.mods.run.RunHandle launch(com.openggf.mods.run.RunSpec spec,
                    com.openggf.mods.run.RunHost host) { throw new AssertionError("Unexpected run launch"); }
        };
        return new SceneServices(null, null, temp, null, () -> { }, () -> { }, null, null, gameplay, navigator);
    }

    private static final class NavigationScene extends ProbeSceneBase {
        SceneContext context;
        int updates;
        @Override public void enter(SceneContext ctx) { context = ctx; }
        @Override public void update(SceneContext ctx) { updates++; }
    }

    private static final class NavigationProbe implements SceneNavigator {
        final List<String> calls = new ArrayList<>();
        final com.openggf.mods.scene.SceneLaunch running =
                new com.openggf.mods.scene.SceneLaunch("s2", "sonic", List.of("tails"));
        @Override public Runnable prepareStockAct(int zone, int act) {
            calls.add("prepare act " + zone + "/" + act);
            return () -> calls.add("act " + zone + "/" + act);
        }
        @Override public com.openggf.mods.scene.SceneLaunch currentLaunch() {
            calls.add("current");
            return running;
        }
        @Override public Runnable prepareRelaunch(com.openggf.mods.scene.SceneLaunch launch) {
            calls.add("prepare relaunch " + launch.gameId());
            return () -> calls.add("relaunch " + launch.gameId());
        }
    }

    @Test
    void scenesWithoutANavigatorCannotStartGameplay() {
        SceneContext[] retained = new SceneContext[1];
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx; }
            @Override public void update(SceneContext ctx) { }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        assertFalse(retained[0].startStockAct(0, 0));
        assertNull(retained[0].currentLaunch());
        host.close();
    }

    @Test
    void aNewSceneCannotConsumeThePreviousCoursesPendingCommit() {
        var input = new InputHandler();
        var session = com.openggf.control.InputHandlerInternalAccess.textInput(input);
        Object previousCourse = new Object();
        com.openggf.control.InputHandlerInternalAccess.captureKeyboardText(input, previousCourse);
        session.preedit(com.openggf.platform.text.Composition.fromCodepoints("古".codePoints().toArray(), new int[] {1}, 0, 1));
        session.preedit(com.openggf.platform.text.Composition.EMPTY);
        com.openggf.control.MenuInput.handleCharEvent(input, '古');
        var typed = new ArrayList<String>();
        var host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            public void enter(SceneContext context) { }
            public void update(SceneContext context) { context.captureKeyboardText(); typed.add(context.typedText()); }
            public void draw(SceneContext context, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        try {
            host.update(input);
            assertEquals(List.of(""), typed);
            input.update();
            com.openggf.control.MenuInput.handleCharEvent(input, '新');
            host.update(input);
            assertEquals(List.of("", "新"), typed);
        } finally { host.close(); }
    }

    @Test
    void typedTextAndKeyboardCaptureReachTheScene() {
        InputHandler input = new InputHandler();
        SceneContext[] retained = new SceneContext[1];
        List<String> typed = new ArrayList<>();
        ModSceneHost host = new ModSceneHost();
        host.open(owned(() -> new ModScene() {
            @Override public void enter(SceneContext ctx) { retained[0] = ctx; }
            @Override public void update(SceneContext ctx) {
                ctx.captureKeyboardText();
                typed.add(ctx.typedText() + "|" + ctx.keyDown(com.openggf.mods.scene.SceneKeys.A));
            }
            @Override public void draw(SceneContext ctx, SceneCanvas canvas) { }
        }), services(new ArrayList<>()), 320, 224);
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_A, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        com.openggf.control.MenuInput.handleCharEvent(input, 'a');
        host.update(input);
        assertEquals(List.of("a|true"), typed);
        assertFalse(input.isKeyDown(org.lwjgl.glfw.GLFW.GLFW_KEY_A), "the scene's claim hides A from host shortcuts");
        host.close();
    }
}
