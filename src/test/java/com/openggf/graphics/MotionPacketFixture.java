package com.openggf.graphics;

import java.util.List;
import java.util.Map;

/** Pure native-picture inputs, without requiring a renderer or a test-only production factory. */
public final class MotionPacketFixture {
    private MotionPacketFixture() { }
    public record Picture(SpritePresentation.Frame frame, MotionPacket packet) { }

    public static Picture owned(Object key, int x, int y, int cameraX, int cameraY) {
        var tile = new SpritePresentation.Tile(SpritePresentation.Layer.PLAYER, 1, 0, false, false, false,
                x - cameraX, y - cameraY, 8, 8, true, 15, false, 1);
        return picture(List.of(tile), Map.of(), cameraX, cameraY,
                new MotionPacket.Owner(key, x, y, MotionPacket.Anchoring.FOLLOW));
    }

    public static Picture picture(List<SpritePresentation.Tile> tiles,
                                  Map<Integer, SpritePresentation.PatternVersion> versions,
                                  int cameraX, int cameraY, MotionPacket.Binding... owners) {
        int[] column = new int[owners.length];
        for (int i = 0; i < owners.length; i++) if (owners[i] != null) column[i] = i + 1;
        var sidecar = new MotionPacket.TileBindings(column, owners.clone(), new Object());
        return new Picture(new SpritePresentation.Frame(tiles, List.of(), versions, sidecar),
                new MotionPacket(cameraX, cameraY, sidecar));
    }
}
