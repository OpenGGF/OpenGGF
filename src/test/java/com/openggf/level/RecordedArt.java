package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Notes every picture that things of the loaded level ask for and the level does not have. */
public final class RecordedArt extends ObjectArtOverlayProvider {
    private final Set<String> missing = new TreeSet<>(), lent = new TreeSet<>();

    private RecordedArt(com.openggf.game.ObjectArtProvider base) { super(base, Map.of()); }

    public static RecordedArt install() {
        var manager = GameServices.level();
        var recorded = new RecordedArt(manager.objectRenderManager.getArtProvider());
        manager.objectRenderManager = new ObjectRenderManager(recorded);
        return recorded;
    }

    /**
     * What was missing since the last call, and what the level only has for the sake of something else that is
     * placed in it: neither the stage brings it nor is it in {@code own}, the art that the level loads for this thing.
     */
    public Set<String> take(Set<String> own) {
        lent.removeAll(own);
        var found = new TreeSet<>(missing);
        found.addAll(lent);
        missing.clear();
        lent.clear();
        return found;
    }

    @Override public synchronized PatternSpriteRenderer getRenderer(String key) {
        var renderer = super.getRenderer(key);
        if (renderer == null) missing.add(String.valueOf(key));
        else if (owner(this).getRenderer(key) == null) lent.add(key);
        return renderer;
    }

    @Override public ObjectSpriteSheet getSheet(String key) {
        var sheet = super.getSheet(key);
        if (sheet == null) missing.add(String.valueOf(key));
        return sheet;
    }
}
