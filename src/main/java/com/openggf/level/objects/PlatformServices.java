package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.physics.CollisionSystem;

import java.util.List;

/**
 * Use the held act's native factories and renderers, but give their
 * platform routines the runner's camera, contacts and collision system.
 * No placement, script or solid history in the held act advances.
 */
final class PlatformServices extends DefaultObjectServices {
    private final ObjectManager contacts;

    PlatformServices(DefaultObjectServices source, Camera camera, CollisionSystem collision) {
        super(source, camera, collision);
        contacts = new ObjectManager(List.of(), null, 0, null, null, null, camera, this);
    }

    @Override public ObjectManager objectManager() { return contacts; }
}
