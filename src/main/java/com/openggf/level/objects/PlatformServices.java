package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.physics.CollisionSystem;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * The supply room has its own object slots, solid history and collision list.
 * Its player may be a private runner while a linked script is held. Only the
 * contents routine awards the real player, using the act's renderer and audio.
 */
final class PlatformServices extends DefaultObjectServices {
    private final ObjectManager contacts;
    private final ObjectPlayerQuery players;
    final AbstractPlayableSprite recipient;
    final IntUnaryOperator mount;

    PlatformServices(DefaultObjectServices source, ObjectRegistry registry, Camera camera,
                     CollisionSystem collision, TouchResponseTable table,
                     AbstractPlayableSprite recipient, IntUnaryOperator mount) {
        super(source, camera, collision);
        this.recipient = recipient;
        this.mount = mount;
        players = new ObjectPlayerQuery(camera::getFocusedSprite, List::of);
        contacts = new ObjectManager(List.of(), registry, 0, null, table, graphicsManager(), camera, this);
    }

    @Override public List<com.openggf.game.PlayableEntity> sidekicks() { return List.of(); }
    @Override public ObjectPlayerQuery playerQuery() { return players; }
    @Override public ObjectManager objectManager() { return contacts; }
}
