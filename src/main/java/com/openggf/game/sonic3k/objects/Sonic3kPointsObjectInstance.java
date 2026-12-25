package com.openggf.game.sonic3k.objects;

import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractPointsObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;

/**
 * Sonic 3&amp;K floating points display object (Obj_EnemyScore).
 * <p>
 * Uses Map_EnemyScore mappings (7 frames):
 * Frame 0: "100", Frame 1: "200", Frame 2: "500", Frame 3: "1000",
 * Frame 4: "10" (single tile), Frame 5: "10000", Frame 6: "50000".
 * <p>
 * Art shared with StarPost via ArtNem_EnemyPtsStarPost.
 * Score tiles occupy the first 8 tiles of the combined art blob.
 */
public class Sonic3kPointsObjectInstance extends AbstractPointsObjectInstance {

    public Sonic3kPointsObjectInstance(ObjectSpawn spawn, ObjectServices services, int points) {
        super(spawn, "S3KPoints", services, points);
    }

    @Override
    public boolean usesCustomOutOfRangeCheck() {
        // loc_2CD0C (sonic3k.asm:61420-61435) draws without a placement
        // window check. The score keeps its slot until y_vel reaches zero,
        // then branches to loc_2C9DA (sonic3k.asm:61140-61141).
        return true;
    }

    @Override
    public int getPriorityBucket() {
        // Obj_EnemyScore (sonic3k.asm, pinned skdisasm 044fa46): priority(a0) = $80.
        return RenderPriority.fromS3kWord(0x80);
    }

    @Override
    public boolean isHighPriority() {
        // Obj_EnemyScore: make_art_tile(ArtTile_StarPost,0,1), independent of the bucket.
        return true;
    }

    @Override
    protected int getFrameForScore(int score) {
        return switch (score) {
            case 10 -> 4;      // "10"
            case 100 -> 0;     // "100"
            case 200 -> 1;     // "200"
            case 500 -> 2;     // "500"
            case 1000 -> 3;    // "1000"
            // loc_2C940 (sonic3k.asm:61121-61128) halves the chain's $A frame offset.
            case 10000 -> 5;   // "10000"
            default -> 0;      // Default to "100"
        };
    }
}
