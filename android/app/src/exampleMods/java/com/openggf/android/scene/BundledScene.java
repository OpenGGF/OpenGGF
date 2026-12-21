package com.openggf.android.scene;

import com.openggf.mods.code.GgfMod;
import java.util.List;

/** Host policy. An APK update is required to admit another scene or another storage slot. */
enum BundledScene {
    HELLO("hello-scene", "hello.HelloSceneMod", 0, List.of("best.txt")),
    FLAPPY("flappy-tails", "flappytails.FlappyTailsMod", 400, List.of("records.txt")),
    SKY("eggmans-sky", "eggsky.EggmansSkyMod", 400, List.of("expedition.txt", "settings.txt"));

    static final String GAME = "s3k";
    final String owner;
    final String entrypoint;
    final int width;
    final List<String> files;

    BundledScene(String owner, String entrypoint, int width, List<String> files) {
        this.owner = owner;
        this.entrypoint = entrypoint;
        this.width = width;
        this.files = files;
    }

    List<String> cartridges() {
        return this == SKY ? List.of(GAME, "s1", "s2") : List.of(GAME);
    }

    /** Never use a class name supplied in a message to instantiate code. */
    GgfMod createInWorker() {
        GgfMod mod = switch (this) {
            case HELLO -> new hello.HelloSceneMod();
            case FLAPPY -> new flappytails.FlappyTailsMod();
            case SKY -> new eggsky.EggmansSkyMod();
        };
        if (!entrypoint.equals(mod.getClass().getName())) throw new IllegalStateException("Wrong scene entrypoint");
        return mod;
    }
}
