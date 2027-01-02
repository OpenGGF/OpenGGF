package com.openggf.game.internal;

import com.openggf.game.GameDataSource;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Frame;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;

/** A module's allow-list of poses suitable for a creator sprite. No request can name a file or offset. */
public interface GamePoseSource {
    List<Sheet> sheets();

    @FunctionalInterface
    interface Reader {
        Pictures read(GameDataSource media) throws IOException;
    }

    /** Look up the title when drawing the studio, so changing language never changes a saved link. */
    record Sheet(String id, Supplier<String> displayName, Reader reader) {
        public Sheet { CreationDefinition.requireId(id); }
        public String title() { return displayName.get(); }
    }

    /** One common canvas keeps the anchor still when the creator rearranges poses. */
    record Pictures(int width, int height, int palette, List<Frame> frames) {
        public Pictures {
            if (width < 8 || width > 128 || height < 8 || height > 128 || ((width | height) & 7) != 0
                    || palette < 0 || palette > 3 || frames.isEmpty() || frames.size() > CreationDefinition.MAX_FRAMES)
                throw new IllegalArgumentException("Invalid game pose set");
            frames = List.copyOf(frames);
            for (var frame : frames) {
                if (frame.reference() != null || frame.length() != width * height)
                    throw new IllegalArgumentException("Invalid game pose frame");
            }
        }
    }
}
