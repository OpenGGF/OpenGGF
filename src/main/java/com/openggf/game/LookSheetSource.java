package com.openggf.game;

import com.openggf.level.objects.ObjectSpriteSheet;
import java.io.IOException;

/** A flat custom act skips zone PLCs. Resolve only the requested standalone ROM sheet. */
public interface LookSheetSource {
    ObjectSpriteSheet loadLookSheet(String key) throws IOException;
}
