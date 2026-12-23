package com.openggf.game;

import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.PixelFont;

import java.util.List;
import java.util.Objects;

/**
 * Game-owned provider boundary for ordinary mod settings inside {@link EngineSettingsScreen}.
 *
 * <p>Implementations live in the mod and root composition layers and own schema loading and
 * owner-scoped persistence. Neither the game settings menu nor any player library inspects
 * mod archives or executes creator code to populate controls.</p>
 */
public interface ModSettingsHost {
    ModSettingsHost EMPTY = new ModSettingsHost() {
        @Override public List<OwnerSummary> owners() { return List.of(); }

        @Override public Editor open(String ownerId, PixelFont font, boolean pausedGame) {
            throw new IllegalArgumentException("No mod settings available for " + ownerId);
        }
    };

    /** Summary of one enabled mod that declares a validated settings schema. */
    record OwnerSummary(String ownerId, String displayName, String description,
                        int optionCount, boolean hasChangesFromDefault,
                        boolean recoveredFromMalformed) {
        public OwnerSummary {
            Objects.requireNonNull(ownerId, "ownerId");
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(description, "description");
            if (optionCount < 1) throw new IllegalArgumentException("optionCount must be positive");
        }
    }

    /** Active host-owned settings editor for one mod owner. */
    interface Editor {
        void update(InputHandler input, MenuInput.Pointer localPointer, int width);

        void render(int width);

        boolean consumeCloseRequested();

        boolean consumeSaved();
    }

    /** Enabled mods with valid settings schemas, in catalog order. */
    List<OwnerSummary> owners();

    /** Opens a fresh editor bound to {@code ownerId}'s validated schema and owner-scoped storage. */
    Editor open(String ownerId, PixelFont font, boolean pausedGame);
}
