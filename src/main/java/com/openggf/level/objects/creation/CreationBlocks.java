package com.openggf.level.objects.creation;

import com.openggf.level.objects.ObjectInstance;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The solid sprites of a level as ground and walls for its other sprites. One is made for each update of a
 * moving sprite, from one pass over the active objects, and holds nothing between frames. No answer
 * depends on the order of the objects, so a rewound level answers the same.
 */
final class CreationBlocks {
    /** How far a step may lead up or down, as on the level's own ground. */
    static final int STEP = 8;
    static final int NONE = Integer.MAX_VALUE;
    private static final CreationBlocks EMPTY = new CreationBlocks(List.of());

    private final List<CreationInstance> blocks;
    /** The block that the last {@link #floor} is the top of. */
    CreationInstance ground;

    private CreationBlocks(List<CreationInstance> blocks) { this.blocks = blocks; }

    static CreationBlocks around(CreationInstance mover, Collection<ObjectInstance> active) {
        List<CreationInstance> found = null;
        for (var object : active) {
            if (object == mover || !(object instanceof CreationInstance block) || !block.solidNow()) continue;
            if (found == null) found = new ArrayList<>();
            found.add(block);
        }
        return found == null ? EMPTY : new CreationBlocks(found);
    }

    /** The solid block in an object slot, or null. */
    CreationInstance inSlot(int slot) {
        for (var block : blocks) if (block.getSlotIndex() == slot) return block;
        return null;
    }

    /** Pixels from {@code foot} down to the highest top at {@code x}, from a step up to {@code down}, or {@link #NONE}. */
    int floor(int x, int foot, int down) {
        int best = NONE;
        ground = null;
        for (var block : blocks) {
            if (Math.abs(x - block.getCollisionX()) > block.touchWidth()) continue;
            int distance = block.top() - foot;
            if (distance < -STEP || distance > down) continue;
            if (distance < best || distance == best && block.getSlotIndex() < ground.getSlotIndex()) {
                best = distance;
                ground = block;
            }
        }
        return best;
    }

    /** Whether going from {@code fromX} to {@code toX} runs into the side of a block that is too high to step on. */
    boolean wall(CreationInstance body, int fromX, int toX) {
        for (var block : blocks) {
            if (block.isTopSolidOnly() || block.top() >= body.bottom() - STEP || block.bottom() <= body.top()) continue;
            int room = block.touchWidth() + body.touchWidth();
            if (Math.abs(block.getCollisionX() - toX) < room && Math.abs(block.getCollisionX() - fromX) >= room) return true;
        }
        return false;
    }

    /** The bottom of the lowest block that a body going up from {@code fromTop} to {@code toTop} bumps into, or {@link #NONE}. */
    int ceiling(CreationInstance body, int fromTop, int toTop) {
        int lowest = NONE;
        for (var block : blocks) {
            if (block.isTopSolidOnly() || Math.abs(block.getCollisionX() - body.getCollisionX()) >= block.touchWidth() + body.touchWidth()) continue;
            int under = block.bottom();
            if (fromTop >= under && toTop < under && (lowest == NONE || under > lowest)) lowest = under;
        }
        return lowest;
    }

    /**
     * How far a block that has moved into a body pushes it aside, or up or down. A block it is deep inside
     * leaves it alone, and one that a walking body can step on is ground, not a wall.
     */
    int push(CreationInstance body, boolean vertical, boolean walks) {
        int push = 0;
        for (var block : blocks) {
            if (block.isTopSolidOnly() || walks && block.top() >= body.bottom() - STEP) continue;
            int alongX = body.getCollisionX() - block.getCollisionX(), alongY = body.getCollisionY() - block.getCollisionY();
            int insideX = block.touchWidth() + body.touchWidth() - Math.abs(alongX);
            int insideY = block.touchHeight() + body.touchHeight() - Math.abs(alongY);
            if (insideX <= 0 || insideY <= 0 || !walks && vertical != insideY < insideX) continue;
            int inside = vertical ? insideY : insideX;
            if (inside > STEP || inside <= Math.abs(push)) continue;
            push = (vertical ? alongY : alongX) < 0 ? -inside : inside;
        }
        return push;
    }

    /** Where a flying body going {@code step} pixels sideways or up and down has to stop. */
    int reach(CreationInstance body, int step, boolean vertical) {
        for (var block : blocks) {
            if (block.isTopSolidOnly()) continue;
            int alongX = block.getCollisionX() - body.getCollisionX(), alongY = block.getCollisionY() - body.getCollisionY();
            int roomX = block.touchWidth() + body.touchWidth(), roomY = block.touchHeight() + body.touchHeight();
            int along = vertical ? alongY : alongX, room = vertical ? roomY : roomX;
            if (Math.abs(vertical ? alongX : alongY) >= (vertical ? roomX : roomY) || Math.abs(along) < room) continue;
            if (step > 0 && along > 0) step = Math.min(step, along - room);
            if (step < 0 && along < 0) step = Math.max(step, along + room);
        }
        return step;
    }

    enum Hit { NOTHING, SIDE, UNDER, TOP }

    /** What a thrown body meets when it has gone from an earlier place to where it is; {@link #ground} is the block. */
    Hit hit(CreationInstance body, int fromX, int fromY) {
        var first = Hit.NOTHING;
        ground = null;
        for (var block : blocks) {
            int roomX = block.touchWidth() + body.touchWidth(), roomY = block.touchHeight() + body.touchHeight();
            if (Math.abs(body.getCollisionX() - block.getCollisionX()) >= roomX
                    || Math.abs(body.getCollisionY() - block.getCollisionY()) >= roomY) continue;
            // The block may have done part of the way.
            int wasX = Math.abs(fromX - block.earlierX()), wasY = fromY - block.earlierY();
            Hit hit = wasY <= -roomY ? Hit.TOP : block.isTopSolidOnly() ? Hit.NOTHING
                    : wasY >= roomY ? Hit.UNDER : wasX >= roomX ? Hit.SIDE : Hit.NOTHING;
            if (hit == Hit.NOTHING || hit.ordinal() < first.ordinal()
                    || hit == first && (hit != Hit.TOP || block.top() >= ground.top())) continue;
            first = hit;
            ground = block;
        }
        return first;
    }
}
