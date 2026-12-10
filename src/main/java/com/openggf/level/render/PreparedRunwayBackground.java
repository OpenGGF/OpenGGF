package com.openggf.level.render;

import com.openggf.game.ScrollHandlerProvider;

/** Worker-built art and a scroll provider owned exclusively by a hosted preview. */
public record PreparedRunwayBackground(ZonePictureSource.Picture plane, int periodHeight,
                                      ScrollHandlerProvider scroll) {
    public DetachedBackground open(int zone, int act, int cameraX, int cameraY) {
        scroll.resetZoneState();
        scroll.initForZone(zone, act, cameraX, cameraY);
        var handler = scroll.getHandler(zone);
        return new DetachedBackground(plane, handler, act, plane.width(), periodHeight);
    }
}
