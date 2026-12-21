package com.openggf.android.scene;

import static com.openggf.android.scene.SceneChannel.*;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.ModStorage;
import com.openggf.mods.scene.SceneContext;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/** Host only. Resolve all authority from the current visit, never from a worker-supplied owner or path. */
final class SceneBroker {
    private final BundledScene scene;
    private long window = System.nanoTime();
    private int writes, savedBytes;

    SceneBroker(BundledScene scene) {
        this.scene = scene;
    }

    int serve(SceneContext visit, SceneChannel channel, int command, Message request, int remaining) {
        check(scene.owner.equals(visit.ownerModId()) && request.flags() == 0);
        check(command == OPEN || command == UPDATE || command == CLOSE);
        int kind = request.kind();
        int arg = request.argument();
        int size = request.size();
        check(size >= 0 && size <= remaining);
        int result = 0;
        int length = 0;
        if (kind != WRITE && kind != CLIP) check(size == 0);
        if (kind == READ || kind == WRITE || kind == LIST) {
            if (kind == LIST) {
                check(arg == 0);
                var existing = visit.storage().list();
                for (int i = 0; i < scene.files.size(); i++) {
                    if (existing.contains(scene.files.get(i))) result |= 1 << i;
                }
            } else {
                check(arg >= 0 && arg < scene.files.size());
                String name = scene.files.get(arg);
                if (kind == READ) {
                    var text = visit.storage().read(name);
                    if (text.isPresent()) {
                        byte[] bytes = text.get().getBytes(StandardCharsets.UTF_8);
                        check(bytes.length <= ModStorage.MAX_TEXT_BYTES && bytes.length <= remaining);
                        channel.buffer().put(bytes);
                        length = bytes.length;
                        result = 1;
                    }
                } else {
                    check(size <= ModStorage.MAX_TEXT_BYTES);
                    chargeWrite(size);
                    String text = snapshotText(channel.payload(size));
                    result = visit.storage().write(name, text) ? 1 : 0;
                }
            }
        } else {
            // Flappy Tails stops its song on exit. The host has already retired this
            // visit's audio, so acknowledge the stop without changing the next owner's audio.
            check(command != CLOSE || kind == STOP);
            if (kind == MUSIC || kind == SFX) check(arg >= 0 && arg <= 255);
            else check(arg == 0);
            switch (kind) {
                case MUSIC -> visit.audio().playMusic(arg);
                case SFX -> visit.audio().playSfx(arg);
                case FADE -> visit.audio().fadeOutMusic();
                case STOP -> {
                    if (command != CLOSE) visit.audio().stopMusic();
                }
                case CLIP -> {
                    check(scene == BundledScene.SKY && size > 0 && size <= 128);
                    String id = ModKeySyntax.requireLocalName(snapshotText(channel.payload(size)));
                    result = visit.audio().playSfx(id) ? 1 : 0;
                }
                default -> throw new IllegalStateException("Unsupported isolated scene operation");
            }
        }
        channel.send(request.sequence(), ACK, result, 0, length);
        return length + size;
    }

    private void chargeWrite(int size) {
        long now = System.nanoTime();
        if (now - window >= 1_000_000_000L) {
            window = now;
            writes = savedBytes = 0;
        }
        check(++writes <= 8 && (savedBytes += size) <= 2 * ModStorage.MAX_TEXT_BYTES);
    }

    private static String snapshotText(ByteBuffer source) {
        byte[] bytes = new byte[source.remaining()];
        source.get(bytes);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException invalid) {
            throw new IllegalStateException("Invalid scene text", invalid);
        }
    }
}
