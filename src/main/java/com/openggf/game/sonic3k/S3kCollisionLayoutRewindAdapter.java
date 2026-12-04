package com.openggf.game.sonic3k;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.RewindSnapshottable;
import java.util.Arrays;

/** Per-game layout metadata; resident definitions already belong to LevelSnapshot COW arrays. */
public final class S3kCollisionLayoutRewindAdapter implements RewindSnapshottable<S3kCollisionLayoutRewindAdapter.State> {
    private static final State EMPTY = new State(null, null);
    private State last;
    private byte[] lastSource;
    public record State(byte[] encoded, Sonic3kLevel.SceneLayoutSnapshot scene) {
        public State { encoded = encoded == null ? null : encoded.clone(); }
        @Override public byte[] encoded() { return encoded == null ? null : encoded.clone(); }
        byte[] encodedShared() { return encoded; }
    }
    @Override public String key() { return "s3k-collision-layout"; }
    @Override public State capture() {
        if (!(GameServices.level().getCurrentLevel() instanceof Sonic3kLevel level)
                || level.collisionLayout == null) return EMPTY;
        byte[] source = level.collisionLayout.encoded();
        if (last != null && lastSource == source && last.scene().mapData() == level.getMap().getData()) return last;
        lastSource = source;
        return last = new State(source, level.captureSceneLayout());
    }
    @Override public void restore(State state) {
        byte[] encoded = state.encodedShared();
        if (encoded == null) return;
        if (!(GameServices.level().getCurrentLevel() instanceof Sonic3kLevel level))
            throw new IllegalStateException("Encoded collision layout restored without its level");
        var scene = state.scene();
        byte[] liveEncoded = level.collisionLayout == null ? null : level.collisionLayout.encoded();
        boolean encodedSame = liveEncoded != null
                && (liveEncoded == encoded
                || (last == state && lastSource == liveEncoded)
                || Arrays.equals(liveEncoded, encoded));
        boolean geometryChanged = !encodedSame
                || level.getMap().getData() != scene.mapData()
                || level.getMap().getWidth() != scene.width()
                || level.getMap().getHeight() != scene.height()
                || level.getLayerWidthBlocks(0) != scene.fgWidth()
                || level.getLayerHeightBlocks(0) != scene.fgHeight()
                || level.getLayerWidthBlocks(1) != scene.bgWidth()
                || level.getLayerHeightBlocks(1) != scene.bgHeight();
        if (geometryChanged) {
            level.collisionLayout = new S3kCollisionLayout(encoded, scene.width(), scene.height());
            level.restoreSceneLayout(scene);
            level.getMap().restoreData(scene.mapData());
            com.openggf.level.LevelTilemapRewindAccess.rebindCurrentLevelGeometryForRestore(GameServices.level());
            last = state;
            lastSource = level.collisionLayout.encoded();
        } else {
            level.collisionLayout.invalidateCowEpoch();
            level.restoreBackgroundCollisionRows(scene);
            last = state;
            lastSource = liveEncoded;
        }
    }
    @Override public void resetForMissingSnapshot() { last = null;lastSource = null; }
}
