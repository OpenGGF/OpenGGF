package com.openggf.android.scene;

import static com.openggf.android.scene.SceneChannel.*;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.scene.SceneAudio;
import com.openggf.mods.scene.SceneStorage;
import com.openggf.mods.scene.host.ModSceneHost;
import com.openggf.mods.scene.host.SceneSessionInput;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Synchronous owner-scoped requests while the engine thread waits for this callback. */
final class WorkerPorts implements SceneAudio, SceneStorage {
    private final Thread owner = Thread.currentThread();
    private final SceneChannel channel;
    private final BundledScene scene;
    private final SceneSessionInput input = new SceneSessionInput();
    private int sequence;

    WorkerPorts(SceneChannel channel, BundledScene scene) {
        this.channel = channel;
        this.scene = scene;
    }

    ModSceneHost.WorkerPorts ports() {
        return new ModSceneHost.WorkerPorts(input, this, this);
    }

    void begin(int next) { sequence = next; }

    private Message call(int kind, int argument, byte[] data) {
        check(Thread.currentThread() == owner);
        if (data != null) channel.buffer().put(data);
        channel.send(sequence, kind, argument, 0, data == null ? 0 : data.length);
        Message reply = channel.receive(sequence);
        check(reply.kind() == ACK);
        return reply;
    }

    @Override public void playMusic(int id) { call(MUSIC, id, null); }
    @Override public void playSfx(int id) { call(SFX, id, null); }
    @Override public void fadeOutMusic() { call(FADE, 0, null); }
    @Override public void stopMusic() { call(STOP, 0, null); }
    @Override public boolean playSfx(String name) {
        return call(CLIP, 0, ModKeySyntax.requireLocalName(name).getBytes(StandardCharsets.UTF_8)).argument() == 1;
    }

    @Override public Optional<String> read(String name) {
        int slot = scene.files.indexOf(name);
        if (slot < 0) return Optional.empty();
        Message reply = call(READ, slot, null);
        return reply.argument() == 0 ? Optional.empty() :
                Optional.of(StandardCharsets.UTF_8.decode(channel.payload(reply.size())).toString());
    }

    @Override public List<String> list() {
        int mask = call(LIST, 0, null).argument();
        var names = new ArrayList<String>();
        for (int i = 0; i < scene.files.size(); i++) {
            if ((mask & (1 << i)) != 0) names.add(scene.files.get(i));
        }
        return List.copyOf(names);
    }

    @Override public boolean write(String name, String text) {
        int slot = scene.files.indexOf(name);
        if (slot < 0) return false;
        byte[] bytes = (text == null ? "" : text).getBytes(StandardCharsets.UTF_8);
        return bytes.length <= MAX_TEXT_BYTES && call(WRITE, slot, bytes).argument() == 1;
    }

    @Override public boolean delete(String name) { return false; }
    @Override public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
    @Override public boolean writeBytes(String name, byte[] bytes) { return false; }
}
