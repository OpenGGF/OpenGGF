package com.openggf.game.modzone;

import com.openggf.camera.Camera;
import com.openggf.data.Rom;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.graphics.GraphicsManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * The one feature a stock background needs outside its own zone: the plane is a 512-pixel window
 * that its scroll handler moves over the background layout.
 */
final class BackgroundWindowFeatures implements ZoneFeatureProvider {
    @Override public boolean bgWrapsHorizontally() { return true; }

    @Override public void initZoneFeatures(Rom rom, int zone, int act, int cameraX) { }
    @Override public void update(AbstractPlayableSprite player, int cameraX, int zone) { }
    @Override public void reset() { }
    @Override public boolean hasCollisionFeatures(int zone) { return false; }
    @Override public boolean hasWater(int zone) { return false; }
    @Override public int getWaterLevel(int zone, int act) { return Integer.MAX_VALUE; }
    @Override public void render(Camera camera, int frameCounter) { }
    @Override public int ensurePatternsCached(GraphicsManager graphics, int baseIndex) { return baseIndex; }
}
