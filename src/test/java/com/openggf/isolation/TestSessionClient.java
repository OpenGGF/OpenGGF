package com.openggf.isolation;

import com.openggf.InputBindingFactory;
import com.openggf.ModManagerScreenHost.Pointer;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.control.PlayerInputState;
import com.openggf.isolation.multiplayer.LogicalControllerMask;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.platform.HostWindow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_Y;

@Timeout(12)
class TestSessionClient {
    @TempDir Path root;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void workerKeepsPadsIndependentAndDeliversStartOnce(boolean startBound) throws Exception {
        var config = SonicConfigurationService.createStandalone(root);
        if (!startBound) config.setSessionOverride(SonicConfiguration.START, -1);
        var dispatch = new SessionInput.Dispatch(config);
        var worker = new InputHandler(InputBindingFactory.supplier(config), () -> dispatch.pollDevices().stream()
                .map(p -> GamepadStateSource.DeviceState.connected(p.id(), p.name(), p.buttons(), p.axes())).toList());
        var events = new HostWindow.Events() {
            @Override public void key(int key, int action, int modifiers) {
                assertEquals(SceneKeys.ENTER, key, "Only the worker's Start shortcut is a key");
                worker.handleKeyEvent(key, action);
            }
        };
        var first = PlayerInputState.of(8, 0, InputActionMasks.ACTION_X, InputActionMasks.ACTION_Z, false, false);
        var second = PlayerInputState.of(0, 0, InputActionMasks.ACTION_B | InputActionMasks.ACTION_Y,
                InputActionMasks.ACTION_C, true, false);
        var input = SessionInput.NONE.paired(SessionInput.mask(first), SessionInput.mask(second));
        var bytes = new ByteArrayOutputStream();
        input.write(new DataOutputStream(bytes));
        var received = SessionInput.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        assertEquals(input, received);
        dispatch.deliver(events, received);
        worker.refreshLogicalSnapshot();
        var p1 = worker.logical().player1();
        var p2 = worker.logical().player2();
        assertEquals(InputActionMasks.ACTION_X | InputActionMasks.ACTION_Z, p1.actionPressedMask());
        assertEquals(8, p1.heldMask());
        assertFalse(p1.startHeld());
        assertEquals(InputActionMasks.ACTION_B | InputActionMasks.ACTION_C | InputActionMasks.ACTION_Y, p2.actionPressedMask());
        assertTrue(p2.startPressed());
        worker.update();
        // Older scenes read Enter to confirm and use pad Start for a separate action.
        dispatch.deliver(events, SessionInput.NONE.paired(LogicalControllerMask.START | LogicalControllerMask.BUTTON_X, 0));
        worker.refreshLogicalSnapshot();
        assertTrue(worker.logical().player1().startPressed());
        assertTrue(worker.logical().player1().actionHeld(PlayerInputState.Action.X));
        assertEquals(startBound, worker.isKeyPressed(SceneKeys.ENTER));
        assertEquals(!startBound, InputHandlerInternalAccess.player1WithoutKeyboard(worker).startPressed());
        assertFalse(worker.logical().player2().startHeld());
        worker.update();
        dispatch.deliver(events, SessionInput.NONE);
        worker.refreshLogicalSnapshot();
        assertFalse(worker.isKeyDown(SceneKeys.ENTER));
        assertEquals(PlayerInputState.neutral(), worker.logical().player1());
        assertEquals(PlayerInputState.neutral(), worker.logical().player2());
        assertThrows(IllegalArgumentException.class, () -> SessionInput.NONE.paired(0x800, 0));
    }

    @Test void detailsReachesTheWorkerMenuWithoutEnablingTypingOrSendingGameplayKeys() throws Exception {
        var player = new InputHandler();
        var worker = new InputHandler();
        var dispatch = new SessionInput.Dispatch(SonicConfigurationService.createStandalone(root));
        var events = new HostWindow.Events() {
            @Override public void key(int key, int action, int modifiers) { worker.handleKeyEvent(key, action); }
        };
        player.handleKeyEvent(SceneKeys.F1, 1);
        assertTrue(MenuInput.details(player));
        assertEquals(SessionInput.NONE, SessionScreen.gameInput(player, Pointer.NONE, SessionWire.Controls.BUTTONS, false));
        var input = SessionScreen.gameInput(player, Pointer.NONE, SessionWire.Controls.MENU, false);
        boolean[] buttons = new boolean[15];
        var controller = new InputHandler(InputBindingFactory.standaloneSupplier(), () -> List.of(
                GamepadStateSource.DeviceState.connected(0, "Xbox Wireless Controller", buttons, 0f, 0f)));
        controller.refreshLogicalSnapshot();
        controller.update();
        buttons[GLFW_GAMEPAD_BUTTON_Y] = true;
        controller.refreshLogicalSnapshot();
        assertEquals(input, SessionScreen.gameInput(controller, Pointer.NONE, SessionWire.Controls.MENU, false));

        var pipes = new Pipes();
        try (var client = new SessionClient(() -> pipes, TestSessionBoundaries.plan(root), null, null);
             var payload = pipes.selection(root)) {
            assertTrue(payload.hub());
            // A brief tap can be released before the next frame request.
            client.update(input);
            client.update(SessionInput.NONE);
            pipes.out.writeInt(SessionWire.READY);
            pipes.out.flush();
            var received = pipes.frame(0);
            assertEquals(SessionKeyboard.OFF, received.typing());
            dispatch.deliver(events, received);
            assertTrue(MenuInput.details(worker), "The settings help shortcut must reach the isolated game");
            worker.update();
            dispatch.deliver(events, pipes.frame(1));
            assertFalse(worker.isKeyDown(SceneKeys.F1));
        }
    }

    /** A peer at the exact wire boundary. Closing its end wakes both blocked directions. */
    static final class Pipes implements SessionTransport {
        final PipedInputStream commands = new PipedInputStream(65536);
        final PipedOutputStream requests = new PipedOutputStream(commands);
        final PipedInputStream responses = new PipedInputStream(65536);
        final PipedOutputStream frames = new PipedOutputStream(responses);
        final DataInputStream in = new DataInputStream(commands);
        final DataOutputStream out = new DataOutputStream(frames);
        final CountDownLatch stopped = new CountDownLatch(1);

        Pipes() throws IOException { }

        WorkerPayload selection(Path root) throws IOException {
            SessionWire.checkVersion(in);
            out.writeInt(SessionWire.HELLO);
            out.flush();
            SessionWire.expect(in.readUnsignedByte(), SessionWire.START_GAME);
            return WorkerPayload.read(in, root, false);
        }

        @Override public InputStream input() { return responses; }
        @Override public OutputStream output() { return requests; }
        @Override public void close() {
            try { frames.close(); requests.close(); } catch (IOException ignored) { }
            stopped.countDown();
        }

        SessionInput frame(int sequence) throws IOException {
            assertEquals(SessionWire.STEP, in.readUnsignedByte());
            assertEquals(sequence, in.readInt());
            var input = SessionInput.read(in);
            var picture = new SessionWire.Picture();
            picture.rgba[0] = (byte) (42 + sequence);
            picture.write(out, sequence);
            return input;
        }
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!done.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(5);
        assertTrue(done.getAsBoolean());
    }

    @Test void stalledStartAndStalledFrameAreTerminatedWithoutUiActivity() throws Exception {
        for (boolean ready : new boolean[]{false, true}) {
            var pipes = new Pipes();
            try (var client = new SessionClient(() -> pipes, TestSessionBoundaries.plan(root), null,
                    null, SessionSettings.DEFAULT, false, ready ? 3000 : 250, 250)) {
                if (ready) {
                    try (var payload = pipes.selection(root)) {
                        assertEquals(0, payload.save().length);
                    }
                    pipes.out.writeInt(SessionWire.READY);
                    pipes.out.flush();
                    pipes.frame(0);
                }
                assertTrue(pipes.stopped.await(4, TimeUnit.SECONDS));
                assertEquals(SessionClient.State.TIMEOUT, client.state());
                assertEquals(ready ? 1 : 0, client.acceptedFrames());
            }
        }
    }

    @Test void suspensionDuringStartupCheckpointsAndWaitsForExplicitResume() throws Exception {
        var pipes = new Pipes();
        var plan = TestSessionBoundaries.plan(root);
        var profiles = new SessionProfiles(root);
        try (var client = new SessionClient(() -> pipes, plan, profiles, null)) {
            try (var payload = pipes.selection(root)) {
                assertEquals(0, payload.save().length);
            }
            client.pause(true);
            pipes.out.writeInt(SessionWire.READY);
            pipes.out.flush();
            pipes.frame(0);
            assertEquals(SessionWire.CHECKPOINT, pipes.in.readUnsignedByte());
            WorkerSaves.send(Files.createDirectory(root.resolve("game-saves")), pipes.out);
            await(() -> client.state() == SessionClient.State.PLAYING);
            assertEquals(1, client.acceptedFrames());
            client.pause(false);
            pipes.frame(1);
            await(() -> client.acceptedFrames() == 2);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void checkpointSurvivesTruncatedExitAndOnlyCompleteFramesBecomeVisible(boolean guest) throws Exception {
        var pipes = new Pipes();
        var plan = TestSessionBoundaries.plan(root);
        var profiles = new SessionProfiles(root);
        assertEquals(plan.profile(), plan.saveProfile(false));
        profiles.commit(plan.saveProfile(guest), new byte[]{7});
        profiles.commit(plan.saveProfile(!guest), new byte[]{41});
        try (var client = new SessionClient(() -> pipes, plan, profiles, null,
                SessionSettings.DEFAULT, guest, 3_000, 3_000)) {
            assertEquals(plan.saveProfile(guest), client.saveProfile());
            try (var payload = pipes.selection(root)) {
                assertArrayEquals(new byte[]{7}, payload.save());
            }
            pipes.out.writeInt(SessionWire.READY);
            pipes.out.flush();
            pipes.frame(0);
            await(() -> client.acceptedFrames() == 1);
            var frame = ByteBuffer.allocateDirect(SessionWire.VIDEO_BYTES);
            assertTrue(client.copyLatest(frame));
            assertEquals(42, frame.get(0));
            assertFalse(client.copyLatest(frame));
            client.pause(true);
            int command = pipes.in.readUnsignedByte();
            if (command == SessionWire.STEP) {
                assertEquals(1, pipes.in.readInt());
                SessionInput.read(pipes.in);
                new SessionWire.Picture().write(pipes.out, 1);
                command = pipes.in.readUnsignedByte();
            }
            assertEquals(SessionWire.CHECKPOINT, command);
            // Hold the reply until Finish is latched. No further frame may follow this save.
            client.finish();
            assertEquals(SessionClient.State.SAVING, client.state());
            pipes.out.writeByte(SessionWire.SAVED);
            SessionWire.writeSave(pipes.out, new byte[]{8});
            pipes.out.flush();
            assertEquals(SessionWire.SAVE_AND_EXIT, pipes.in.readUnsignedByte());
            pipes.out.writeByte(SessionWire.SAVED);
            pipes.out.writeInt(100);
            pipes.out.writeByte(99);
            pipes.out.close();
            assertTrue(pipes.stopped.await(3, TimeUnit.SECONDS));
            assertEquals(SessionClient.State.FAILED, client.state());
            assertEquals(SessionClient.Stage.SAVE, client.stage());
            assertArrayEquals(new byte[]{8}, profiles.load(plan.saveProfile(guest)));
            assertArrayEquals(new byte[]{41}, profiles.load(plan.saveProfile(!guest)));
        }
    }

    @Test void trialSeesNoSaveAndCannotCommitEvenOnFinish() throws Exception {
        var plan = TestSessionBoundaries.plan(root);
        var profiles = new SessionProfiles(root);
        profiles.commit(plan.profile(), new byte[]{17});
        var pipes = new Pipes();
        try (var client = new SessionClient(() -> pipes, plan, null, null)) {
            try (var payload = pipes.selection(root)) {
                assertEquals(0, payload.save().length);
            }
            pipes.out.writeInt(SessionWire.READY);
            pipes.out.flush();
            pipes.frame(0);
            await(() -> client.state() == SessionClient.State.PLAYING);
            client.finish();
            assertTrue(pipes.stopped.await(3, TimeUnit.SECONDS));
            assertEquals(SessionClient.State.CANCELLED, client.state());
            assertArrayEquals(new byte[]{17}, profiles.load(plan.profile()));
        }
    }

    @Test void missingSandboxAndUnexpectedControlResponsesNeverStartThePlayer() throws Exception {
        var plan = TestSessionBoundaries.plan(root);
        try (var denied = new SessionClient(() -> { throw new IOException("No sandbox"); }, plan, null, null)) {
            await(() -> denied.state() == SessionClient.State.FAILED);
            assertEquals(0, denied.acceptedFrames());
            assertEquals(SessionClient.Stage.LAUNCH, denied.stage());
        }
        var sent = new java.io.ByteArrayOutputStream();
        var response = new SessionTransport() {
            @Override public InputStream input() { return new ByteArrayInputStream(new byte[]{1, 2, 3, 4}); }
            @Override public OutputStream output() { return sent; }
            @Override public void close() { }
        };
        try (var bad = new SessionClient(() -> response, plan, null, null)) {
            await(() -> bad.state() == SessionClient.State.FAILED);
            assertEquals(0, bad.acceptedFrames());
            assertEquals(36, sent.size(), "only the protocol and build ID may precede a valid greeting");
        }
    }
}
