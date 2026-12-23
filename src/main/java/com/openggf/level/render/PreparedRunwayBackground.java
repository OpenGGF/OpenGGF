package com.openggf.level.render;

import com.openggf.game.ScrollHandlerProvider;

import java.util.function.IntFunction;

/** Worker-built art and a scroll provider owned exclusively by a hosted preview. */
public record PreparedRunwayBackground(ZonePictureSource.Picture plane, int periodHeight,
                                      ScrollHandlerProvider scroll,
                                      IntFunction<ZonePictureSource.Picture> streamedPlane, Clock clock) {
    public enum Clock { LEVEL_FRAME, VINT }

    /** Reproject from the outgoing world on every draw, including repeats and rewind.
     * Only the detached provider may be changed. A new world has no source. */
    public interface ArrivalScroll {
        void prepareArrival(int zone, ScrollHandlerProvider source);
    }

    private DetachedBackground open(int zone, int act, int cameraX, int cameraY) {
        scroll.resetZoneState();
        scroll.initForZone(zone, act, cameraX, cameraY);
        var handler = scroll.getHandler(zone);
        return new DetachedBackground(plane, handler, act, plane.width(), periodHeight);
    }

    public ZonePictureSource.Picture sample(int zone, int act, int cameraX, int cameraY, long frame,
                                            int width, int height) {
        return sample(zone, act, cameraX, cameraY, frame, width, height, null);
    }

    public ZonePictureSource.Picture sample(int zone, int act, int cameraX, int cameraY, long frame,
                                            int width, int height, ScrollHandlerProvider outgoing) {
        if (scroll instanceof ArrivalScroll arrival) arrival.prepareArrival(zone, outgoing);
        var background = open(zone, act, cameraX, cameraY);
        background.update(cameraX, cameraY, frame);
        // Native streams can consume state from this scroll update (such as the
        // just-published line deformation). Apply them before sampling colour.
        var source = streamedPlane == null ? plane : streamedPlane.apply(cameraX);
        return SceneBackgroundPreparation.sample(background, source, width, height);
    }
}
