package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.rewind.RewindStateful;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.level.objects.ObjectServices;
import com.openggf.sprites.playable.PlayableArchetype;

/** The head SST shared by Obj_RobotnikHead and the Head3/4 variants. */
public final class S3kBossPilot implements RewindStateful<S3kBossPilot.Value> {
    public record Value(boolean initialized, boolean eggRobo, boolean ending, int timer, int cursor, int frame) {}

    private boolean initialized;
    private boolean eggRobo;
    private boolean ending;
    private int timer;
    private int cursor;
    private int frame;

    public void update(ObjectServices services, boolean hurt, boolean defeated) {
        if (!initialized) {
            // Obj_RobotnikHeadInit and Obj_RobotnikHead3Init sample P1 once.
            // sub_67B14 changes both the mappings and animation while queuing
            // the art into the shared ship bank (sonic3k.asm:136112-136132,136253-136268).
            var players = services.playerQuery();
            eggRobo = players != null && PlayableArchetype.isKnuckles(players.mainPlayerOrNull());
            if (eggRobo) {
                EggRoboHeadArt.submit(services);
            }
            initialized = true;
            return;
        }
        if (ending) return;

        // Both raw scripts alternate 0, 1, $FC. Advance BEFORE overriding
        // the pose. The hurt face persists until the next timer underflow
        // (sonic3k.asm:136137-136157,136271-136287,136785-136788,177432-177453).
        animate(eggRobo ? 0x0F : 5);
        if (defeated) {
            ending = true;
            frame = 3;
        } else if (hurt) {
            frame = 2;
        }
    }

    void updateHead3(ObjectServices services, boolean hurt, boolean defeated) {
        // Obj_RobotnikHead3End resumes the frozen timer when the ship clears
        // bit 7. Even EggRobo uses the shorter Robotnik script on escape
        // (sonic3k.asm:136290-136295,136314-136317,136785-136788).
        if (ending && !defeated) {
            animate(5);
        } else {
            update(services, hurt, defeated);
        }
    }

    private void animate(int delay) {
        if (--timer < 0) {
            timer = delay;
            cursor ^= 1;
            frame = cursor;
        }
    }

    public String artKey() {
        return eggRobo ? Sonic3kObjectArtKeys.EGG_ROBO_HEAD : Sonic3kObjectArtKeys.ROBOTNIK_SHIP;
    }

    public int frame() {
        return frame;
    }

    @Override
    public Value captureRewindStateValue() {
        return new Value(initialized, eggRobo, ending, timer, cursor, frame);
    }

    @Override
    public void restoreRewindStateValue(Value value) {
        initialized = value.initialized();
        eggRobo = value.eggRobo();
        ending = value.ending();
        timer = value.timer();
        cursor = value.cursor();
        frame = value.frame();
    }
}
