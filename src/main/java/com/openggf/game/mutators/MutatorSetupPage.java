package com.openggf.game.mutators;

import com.openggf.control.InputHandler;
import com.openggf.graphics.PixelFont;

import java.util.function.BooleanSupplier;

/** Game Setup's view of the host-owned mutator preferences editor. */
public interface MutatorSetupPage extends AutoCloseable {
    @FunctionalInterface
    interface Factory {
        MutatorSetupPage create(BooleanSupplier donorActive);
    }

    long enabledCount();
    void open();
    boolean isOpen();
    void update(InputHandler input);
    void render(PixelFont font, int width);
    @Override void close();
}
