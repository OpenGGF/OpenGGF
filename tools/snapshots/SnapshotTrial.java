package com.openggf.tools;

import java.util.*;
import java.nio.file.*;
import java.io.*;
import com.openggf.game.*;
import com.openggf.game.session.*;
import com.openggf.game.rewind.*;
import com.openggf.debug.playback.*;
import java.lang.management.ManagementFactory;

/**
 * Stage 1 lab only. Run write and read as separate processes via run.sh. Based on the December rewind spike.
 */
class SnapshotTrial extends Routes {
    static Path file(String name) {
        return dir.resolve(game + "." + name);
    }
    static GameplayModeContext world() {
        return SessionManager.getCurrentGameplayMode();
    }
    static RewindRegistry registry() {
        return world().getRewindRegistry();
    }
    static final CheckpointLog checkpoints = new CheckpointLog();
    static String identity;
    static void save() throws Exception {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = bean.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
        var state = registry().capture();
        long captured = System.nanoTime(), allocated = bean.getCurrentThreadAllocatedBytes();
        Wire.setup(state);
        var entries = new LinkedHashMap<>(state.entries());
        var bytes = Wire.pack(List.of(entries, tape[cut() - 1], Extra.capture(world())));
        long encoded = System.nanoTime(), total = bean.getCurrentThreadAllocatedBytes();
        var path = file("state");
        LocalFile.publish(path, identity, bytes);
        long written = System.nanoTime();
        System.out.printf(
            "COST captureUs=%d captureB=%d encodeUs=%d totalOwnerB=%d publishUs=%d raw=%d disk=%d%n",
            (captured - start) / 1000, allocated - before, (encoded - captured) / 1000, total - before,
            (written - encoded) / 1000, bytes.length, Files.size(path));
        Files.write(file("types"), Wire.types);
    }
    @SuppressWarnings("unchecked")
    static void restore() throws Exception {
        long start = System.nanoTime();
        if (game.equals("scd"))
            GameServices.module()
                .getGameService(com.openggf.game.soniccd.program.CdSceneCoordinator.class)
                .flow();
        var base = registry().capture();
        Wire.setup(base);
        var data = (List<?>) Wire.unpack(LocalFile.read(file("state"), identity));
        var entries = (Map<String, Object>) data.getFirst();
        if (!base.entries().keySet().equals(entries.keySet()))
            throw new IOException("different rewind owners");
        registry().restore(new CompositeSnapshot(entries));
        session.restoreInputHistory((Bk2FrameInput) data.get(1));
        Extra.restore(world(), (byte[]) data.get(2));
        System.out.println("COST restoreUs=" + (System.nanoTime() - start) / 1000);
    }
    static void play() throws Exception {
        checkpoints.poll(0);
        boolean special = false, returned = false, warp = false;
        for (int i = 0; i < cut(); i++) {
            session.step(tape[i]);
            var mode = session.loop().getCurrentGameMode().name();
            if (mode.equals("SPECIAL_STAGE"))
                special = true;
            if (mode.equals("LEVEL") && special)
                returned = true;
            if (game.equals("scd")
                && com.openggf.game.soniccd.timetravel.CdTimeTravel.of(GameServices.module()).warpReady())
                warp = true;
            if (!mode.equals("SPECIAL_STAGE") && !mode.equals("SPECIAL_STAGE_RESULTS"))
                checkpoints.poll(i + 1);
        }
        var l = GameServices.level();
        if (l.getCurrentAct() != act() || session.player().getDead()
            || !session.loop().getCurrentGameMode().name().equals("LEVEL"))
            throw new AssertionError("missed stop");
        boolean reached = switch (game) {
            case "s1" ->
                l.getCheckpointState().getLastCheckpointIndex() == 2
                    && !GameServices.sprites().getSidekicks().isEmpty();
            case "s2" -> returned && !GameServices.sprites().getSidekicks().isEmpty();
            case "s3k" -> l.getApparentAct() == 0;
            default -> warp;
        };
        if (!reached)
            throw new AssertionError("missing route event");
    }
    public static void main(String[] args) throws Exception {
        prepare(args[0]);
        boolean read = args[1].equals("read");
        Restart restart = args[1].equals("restart") ? CheckpointLog.read(Integer.parseInt(args[2])) : null;
        identity = Objects.requireNonNull(System.getenv("BUILD")) + "/" + game + "/" + cut();
        long start = System.nanoTime();
        try (var cap = new GameplayCaptureSession(settings); var art = new RetainedArt()) {
            Wire.art = art;
            session = cap;
            boot(restart != null ? restart.act() : read ? act() : 0);
            var slot = world().getWorldSession().getSaveSessionContext();
            if (!session.usesNullAudioBackend() || slot != null && slot.activeSlot().isPresent())
                throw new IllegalStateException("requires no audio device and no slot");
            System.out.println("COST bootUs=" + (System.nanoTime() - start) / 1000);
            if (restart != null) {
                restart.apply(game);
                System.out.println("RESULT restart " + restart + " " + session.stateLine(0, null));
                return;
            }
            if (!read) {
                play();
                save();
            } else
                restore();
            Comparison.observe();
            Comparison.compare(read);
        }
    }
}
