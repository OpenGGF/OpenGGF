package com.openggf.mods.run;

import com.openggf.game.ModApi;

/**
 * A positioned entry to a run's act: every load of the act (launch, retry and respawn after a death)
 * places the main character at the spawn. With a camera fence, the camera is held inside the bounds on every
 * frame, so the character cannot leave (as a boss arena's camera lock holds it). The engine
 * re-applies the bounds after the act's own level events, which may rewrite them each frame.
 *
 * <p>The character's walls follow the camera as in the shipped games: the left wall is 16 pixels
 * inside {@code minX}, the right wall near the right edge of a native 320-pixel screen at
 * {@code maxX} ({@code maxX + 0x128} in S3K, {@code + 0x168} in S1/S2), and falling below the
 * screen at {@code maxY} ({@code maxY + 0xE0}) is a death. A level object can still move the character (a
 * spring, a conveyor) within those walls.
 *
 * <p>Without a fence the level owns its bounds, and the other limits are not read. A positive
 * {@code minX} still shuts the act behind the spawn: the camera stops there, as at a level's normal
 * left limit, until the act starts its first arena. A wide picture stops half its extra width
 * further left. A nearer limit that the act sets itself stays as it is. Zero leaves the act open.
 *
 * @param spawnX ROM centre X of the main character at each load
 * @param spawnY ROM centre Y of the main character at each load (standing on the floor)
 * @param minX   leftmost camera X (the camera's top-left corner)
 * @param maxX   rightmost camera X
 * @param minY   topmost camera Y
 * @param maxY   bottommost camera Y
 * @param cameraFenced whether the run overrides the native camera bounds
 * @param apparentAct act whose events are running after a mid-act map change, or -1 for the loaded act
 */
@ModApi
public record RunArea(int spawnX, int spawnY, int minX, int maxX, int minY, int maxY,
                      boolean cameraFenced, int apparentAct) {
    public RunArea(int spawnX, int spawnY, int minX, int maxX, int minY, int maxY, boolean cameraFenced) {
        this(spawnX, spawnY, minX, maxX, minY, maxY, cameraFenced, -1);
    }

    public RunArea(int spawnX, int spawnY, int minX, int maxX, int minY, int maxY) {
        this(spawnX, spawnY, minX, maxX, minY, maxY, true);
    }

    /** Uses the supplied spawn on every load and lets the level own its camera bounds. */
    public static RunArea entryAt(int spawnX, int spawnY) {
        return new RunArea(spawnX, spawnY, 0, 0, 0, 0, false);
    }

    /** Enters a later map while its preceding act is still in progress. */
    public static RunArea entryAt(int spawnX, int spawnY, int apparentAct) {
        return new RunArea(spawnX, spawnY, 0, 0, 0, 0, false, apparentAct);
    }

    public RunArea {
        if (apparentAct < -1) throw new IllegalArgumentException("invalid apparent act");
        if (spawnX < 0 || spawnY < 0 || spawnX > 0x7FFF || spawnY > 0x7FFF) {
            throw new IllegalArgumentException("spawn must be within 0..0x7FFF");
        }
        if (minX < 0 || minY < 0 || maxX < minX || maxY < minY || maxX > 0x7FFF || maxY > 0x7FFF) {
            throw new IllegalArgumentException("camera bounds must satisfy 0 <= min <= max <= 0x7FFF");
        }
    }
}
