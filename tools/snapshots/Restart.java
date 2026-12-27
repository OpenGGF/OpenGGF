package com.openggf.tools;

import com.openggf.game.CheckpointState;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.snapshot.GameStateSnapshot;
import java.io.*;
import java.nio.file.*;

/** Fixed v1 checkpoint. The checkpoint owner applies game-specific restart rules. */
record Restart(String route, int zone, int act, int apparent, int score, int lives, int continues, int stage,
    int emeraldCount, int emeralds, int supers, boolean converted, CheckpointState.RewindState post) {
    static int mask(boolean[] flags) {
        if (flags.length > 32)
            throw new IllegalArgumentException();
        int bits = 0;
        for (int i = 0; i < flags.length; i++)
            if (flags[i])
                bits |= 1 << i;
        return bits;
    }
    static boolean[] flags(int bits, int size) {
        boolean[] result = new boolean[size];
        for (int i = 0; i < size; i++) result[i] = (bits & (1 << i)) != 0;
        if (mask(result) != bits)
            throw new IllegalArgumentException("unsupported emerald");
        return result;
    }
    static Restart capture(String route) {
        var l = GameServices.level();
        var g = GameServices.gameState().capture();
        return new Restart(route, l.getCurrentZone(), l.getCurrentAct(), l.getApparentAct(), g.score(),
            g.lives(), g.continues(), g.currentSpecialStageIndex(), g.emeraldCount(), mask(g.gotEmeralds()),
            mask(g.gotSuperEmeralds()), g.emeraldsConverted(),
            ((CheckpointState) l.getCheckpointState()).captureRewindState());
    }
    byte[] encode() throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var d = new DataOutputStream(bytes)) {
            d.writeInt(0x4f474301); // OGC, v1
            d.writeUTF(route);
            for (int v : new int[] {
                     zone, act, apparent, score, lives, continues, stage, emeraldCount, emeralds, supers})
                d.writeInt(v);
            d.writeBoolean(converted);
            d.writeInt(post.lastCheckpointIndex());
            d.writeInt(post.starPostActivationMark());
            d.writeInt(post.savedX());
            d.writeInt(post.savedY());
            d.writeInt(post.savedCameraX());
            d.writeInt(post.savedCameraY());
            d.writeBoolean(post.cameraLock());
            d.writeBoolean(post.usedForSpecialStage());
            d.writeInt(post.savedWaterLevel());
            d.writeInt(post.savedWaterRoutine());
            d.writeBoolean(post.hasWaterState());
            d.writeInt(post.savedCameraMaxY());
            d.writeInt(post.savedDynamicResizeRoutine());
            d.writeBoolean(post.hasS3kRuntimeState());
            d.writeByte(post.savedTopSolidBit());
            d.writeByte(post.savedLrbSolidBit());
            d.writeBoolean(post.hasSolidBits());
            d.writeLong(post.savedTimerFrames());
            d.writeBoolean(post.hasSavedTimer());
            d.writeInt(post.savedRings());
            d.writeInt(post.savedRingExtraLifeFlags());
        }
        return bytes.toByteArray();
    }
    static Restart decode(byte[] bytes) throws IOException {
        var d = new DataInputStream(new ByteArrayInputStream(bytes));
        if (d.readInt() != 0x4f474301)
            throw new IOException("unsupported checkpoint");
        var cp = new Restart(d.readUTF(), d.readInt(), d.readInt(), d.readInt(), d.readInt(), d.readInt(),
            d.readInt(), d.readInt(), d.readInt(), d.readInt(), d.readInt(), d.readBoolean(),
            new CheckpointState.RewindState(d.readInt(), d.readInt(), d.readInt(), d.readInt(), d.readInt(),
                d.readInt(), d.readBoolean(), d.readBoolean(), d.readInt(), d.readInt(), d.readBoolean(),
                d.readInt(), d.readInt(), d.readBoolean(), d.readByte(), d.readByte(), d.readBoolean(),
                d.readLong(), d.readBoolean(), d.readInt(), d.readInt()));
        if (d.read() != -1 || cp.zone() != 0 || cp.act() < 0 || cp.act() > 4 || cp.lives() < 0)
            throw new IOException("bad checkpoint");
        return cp;
    }
    void apply(String code) {
        var l = GameServices.level();
        var g = GameServices.gameState();
        var s = g.capture();
        if (!code.equals(route) || l.getCurrentZone() != zone || l.getCurrentAct() != act)
            throw new IllegalArgumentException("wrong start");
        g.restore(new GameStateSnapshot(score, lives, continues, stage, emeraldCount,
            flags(emeralds, s.gotEmeralds().length), flags(supers, s.gotSuperEmeralds().length), converted,
            s.currentBossId(), s.bossDefeatedFlag(), s.screenShakeActive(), s.backgroundCollisionFlag(),
            s.bigRingCollected(), s.wfzFireToggle(), s.itemBonus(), s.reverseGravityActive(),
            s.collectedSpecialRings(), s.endOfLevelActive(), s.endOfLevelFlag(), s.screenLocked()));
        l.setApparentAct(apparent);
        var owner = ((CheckpointState) l.getCheckpointState());
        owner.restoreRewindState(post);
        var p = GameServices.sprites().getMainPlayable();
        owner.restoreToPlayer(p, GameServices.camera());
        if (!equals(capture(code))
            || owner.isActive() && (p.getCentreX() != post.savedX() || p.getCentreY() != post.savedY()))
            throw new AssertionError("restart mismatch");
    }
}
