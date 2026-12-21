package com.openggf.mods.code;

import com.openggf.mods.scene.ModSceneFactory;

import java.util.Objects;

/** Host policy for verified, prelinked startup scenes. Never consulted for external code. */
public interface PrelinkedSceneHost {
    /**
     * Return a host-owned factory instead of initialising this entrypoint here.
     * A recognised owner with inconsistent metadata must fail registration. Return null only for
     * other trusted, built-in mods that this host deliberately runs locally.
     */
    Startup isolatedStartup(String owner, String baseGame, String entrypoint);

    /** Zero width leaves the player's current display setting in effect. */
    record Startup(int requiredWidth, ModSceneFactory factory) implements GgfMod {
        public Startup {
            Objects.requireNonNull(factory);
        }

        @Override public void register(ModContext context) {
            if (requiredWidth != 0) context.requireDisplayWidth(requiredWidth);
            context.registerStartupScene(factory);
        }
    }
}
