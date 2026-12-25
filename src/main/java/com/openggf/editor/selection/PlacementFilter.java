package com.openggf.editor.selection;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.rings.RingSpawn;

/** Which placements a command may touch; every other one stays exactly as it is. */
public interface PlacementFilter {
    PlacementFilter ALL = new PlacementFilter() {
        @Override public boolean reaches(ObjectSpawn object) { return true; }
        @Override public boolean reaches(RingSpawn ring) { return true; }
    };

    boolean reaches(ObjectSpawn object);
    boolean reaches(RingSpawn ring);
}
