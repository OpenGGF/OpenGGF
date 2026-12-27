package com.openggf.tools;

import com.openggf.game.GameServices;
import java.util.Arrays;
import static com.openggf.tools.SnapshotTrial.*;

/** One observation per completed step, including a fresh act before the first post. */
final class CheckpointLog {
    private int zone = -1, act = -1, apparent = -1, last = -1, serial;
    void poll(int tick) throws Exception {
        var l = GameServices.level();
        var post = l.getCheckpointState();
        if (post == null)
            return;
        boolean entry =
            l.getCurrentZone() != zone || l.getCurrentAct() != act || l.getApparentAct() != apparent;
        int index = post.getLastCheckpointIndex();
        if (entry || index >= 0 && last != index) {
            var cp = Restart.capture(game);
            var bytes = cp.encode();
            if (!cp.equals(Restart.decode(bytes)))
                throw new AssertionError("checkpoint codec");
            var path = file("restart" + serial++);
            LocalFile.publish(path, game, bytes);
            System.out.println("SAVE checkpoint " + tick + " " + cp.act() + "." + cp.apparent()
                + " post=" + index + " bytes=" + java.nio.file.Files.size(path));
            zone = cp.zone();
            act = cp.act();
            apparent = cp.apparent();
        }
        last = index;
    }
    static Restart read(int serial) throws Exception {
        return Restart.decode(LocalFile.read(file("restart" + serial), game));
    }
}
