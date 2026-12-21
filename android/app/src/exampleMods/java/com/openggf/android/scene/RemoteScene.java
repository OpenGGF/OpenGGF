package com.openggf.android.scene;

import static com.openggf.android.scene.SceneChannel.*;

import com.openggf.mods.ModStorage;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.host.SceneFrameCodec;
import com.openggf.mods.scene.host.SceneSessionInput;
import com.openggf.mods.scene.host.SessionMedia;

import java.io.IOException;

/** The host's existing owner fault boundary encloses every call, including launch and decode. */
final class RemoteScene implements ModScene {
    private final BundledScene scene;
    private final SceneBinding binding;
    private final SceneBroker broker;
    private SceneChannel channel;
    private SceneFrameCodec.Reader reader;
    private int sequence;
    private boolean ready;

    RemoteScene(SceneBinding binding, BundledScene scene) {
        this.scene = scene;
        this.binding = binding;
        broker = new SceneBroker(scene);
    }

    @Override public void enter(SceneContext ctx) {
        check(scene.owner.equals(ctx.ownerModId()));
        channel = binding.connect(scene);
        reader = new SceneFrameCodec.Reader(ctx.width(), ctx.height());
        try {
            int size = SessionMedia.write(ctx, scene.cartridges(), channel.buffer());
            request(ctx, OPEN, size, null);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot prepare isolated scene art", failure);
        }
    }

    @Override public void update(SceneContext ctx) {
        request(ctx, UPDATE, SceneSessionInput.capture(ctx, channel.buffer()), null);
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        // There can be zero, one or many ticks since the last picture.
        request(ctx, DRAW, 0, canvas);
    }

    @Override public void focusLost(SceneContext ctx) {
        request(ctx, FOCUS_LOST, 0, null);
    }

    @Override public void exit(SceneContext ctx) {
        try {
            if (ready) request(ctx, CLOSE, 0, null);
        } finally {
            binding.close();
            channel = null;
            reader = null;
        }
    }

    private void request(SceneContext ctx, int command, int size, SceneCanvas canvas) {
        // On failure, exit only revokes this channel. Never re-enter a faulty guest for cleanup.
        ready = false;
        channel.begin(command == OPEN ? 4000 : command == CLOSE ? 500 : 1500);
        channel.send(++sequence, command, command == OPEN ? ctx.width() : 0,
                command == OPEN ? ctx.height() : 0, size);
        int calls = 0, remaining = 2 * ModStorage.MAX_TEXT_BYTES;
        while (true) {
            Message reply = channel.receive(sequence);
            if (reply.kind() != DONE) {
                check(++calls <= 32);
                remaining -= broker.serve(ctx, channel, command, reply, remaining);
                continue;
            }
            check(reply.argument() == command);
            int flags = reply.flags();
            check((flags & ~(KEY_CLAIMED | GAME_TITLE | MASTER_TITLE)) == 0);
            check((flags & (GAME_TITLE | MASTER_TITLE)) != (GAME_TITLE | MASTER_TITLE));
            if (command == DRAW) reader.replay(canvas, channel.buffer(), reply.size());
            else check(reply.size() == 0);
            if (command == CLOSE) {
                check(flags == 0);
                return;
            }
            if ((flags & KEY_CLAIMED) != 0) SceneSessionInput.claimStartKey(ctx);
            ready = true;
            if ((flags & GAME_TITLE) != 0) ctx.exitToGameTitle();
            if ((flags & MASTER_TITLE) != 0) ctx.exitToMasterTitle();
            return;
        }
    }
}
