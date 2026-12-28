package com.openggf.isolation;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.platform.HostGamepads;
import com.openggf.platform.HostWindow;
import com.openggf.platform.gl.GL;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/** The shared live loop still owns simulation timing, including rewind and catch-up. */
final class WorkerWindow implements HostWindow {
    private static final Size SIZE = new Size(SessionWire.WIDTH, SessionWire.HEIGHT);
    private final AutoCloseable graphics;
    private final Events events;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final WorkerAudio audio;
    private final java.nio.file.Path saves;
    private final SessionInput.Dispatch controls;
    private final SessionWire.Picture picture = new SessionWire.Picture();
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(SessionWire.VIDEO_BYTES);
    private BooleanSupplier menu = () -> false;
    private BooleanSupplier rewind = () -> false;
    private int sequence;
    private boolean ready;
    private boolean pending;
    private boolean stop;
    private boolean save;
    private boolean over;

    WorkerWindow(WorkerPlatform platform, Events events, DataInputStream in, DataOutputStream out,
                 WorkerAudio audio, SonicConfigurationService config, java.nio.file.Path saves) {
        this.events = events;
        this.in = in;
        this.out = out;
        this.audio = audio;
        this.saves = saves;
        this.controls = new SessionInput.Dispatch(config);
        try {
            graphics = platform.openOffscreen(SIZE.width(), SIZE.height());
        } catch (Exception unavailable) {
            throw new IllegalStateException("No isolated offscreen renderer", unavailable);
        }
    }

    void observeControls(BooleanSupplier menu, BooleanSupplier rewind) {
        this.menu = menu;
        this.rewind = rewind;
    }

    HostGamepads gamepads() { return controls; }

    @Override public Size size() { return SIZE; }
    @Override public Size framebufferSize() { return SIZE; }
    @Override public Output output() { return new Output(1, 60); }
    @Override public boolean shouldClose() { return stop; }
    @Override public void requestExit() { stop = true; }
    boolean saveRequested() { return save; }
    void over() { over = true; }

    @Override public void pollEvents() {
        if (stop || pending) return;
        try {
            if (!ready) {
                out.writeInt(SessionWire.READY);
                out.flush();
                ready = true;
            }
            int command = in.readUnsignedByte();
            while (command == SessionWire.CHECKPOINT) {
                WorkerSaves.send(saves, out);
                command = in.readUnsignedByte();
            }
            if (command == SessionWire.SAVE_AND_EXIT) {
                save = true;
                stop = true;
                return;
            }
            SessionWire.expect(command, SessionWire.STEP);
            SessionWire.expect(in.readInt(), sequence);
            pending = true;
            controls.deliver(events, SessionInput.read(in));
        } catch (IOException disconnected) {
            throw new UncheckedIOException(disconnected);
        }
    }

    @Override public void swapBuffers() {
        pollEvents();
        if (stop) return;
        GL.glPixelStorei(GL.GL_PACK_ALIGNMENT, 1);
        pixels.clear();
        GL.glReadPixels(0, 0, SIZE.width(), SIZE.height(), GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, pixels);
        pixels.position(0);
        pixels.get(picture.rgba);
        audio.drain(picture);
        picture.controls = over ? SessionWire.Controls.OVER : menu.getAsBoolean() ? SessionWire.Controls.MENU
                : rewind.getAsBoolean() ? SessionWire.Controls.BUTTONS_WITH_REWIND : SessionWire.Controls.BUTTONS;
        try {
            picture.write(out, sequence++);
            pending = false;
        } catch (IOException disconnected) {
            throw new UncheckedIOException(disconnected);
        }
    }

    @Override public void close() {
        try {
            graphics.close();
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }
}
