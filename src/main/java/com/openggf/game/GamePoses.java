package com.openggf.game;

import com.openggf.game.internal.GamePoseSource;
import com.openggf.game.internal.GamePoseSource.Pictures;
import com.openggf.game.internal.GamePoseSource.Sheet;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationDefinition.Frame;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.PoseReference;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Per-open media binding. A loaded view must never stand in for the next player's own source. */
public final class GamePoses {
    /** Only these reasons, never arbitrary decoder exceptions, should reach a player. */
    public static final class Unavailable extends IOException {
        public enum Reason { GAME, SOURCE, CHANGED }
        private final Reason reason;
        private final GameId expected;

        private Unavailable(Reason reason, GameId expected, Throwable cause) {
            super("Cannot load game pose: " + reason, cause);
            this.reason = reason;
            this.expected = expected;
        }

        public Reason reason() { return reason; }
        public GameId expected() { return expected; }
    }

    public static final GamePoses NONE = new GamePoses("", null, List.of());
    private final String game;
    private final GameDataSource media;
    private final List<Sheet> sheets;
    private final Map<String, Pictures> cache = new HashMap<>();

    private GamePoses(String game, GameDataSource media, List<Sheet> sheets) {
        this.game = game;
        this.media = media;
        this.sheets = List.copyOf(sheets);
    }

    public static GamePoses open(GameModule module, GameDataSource media) {
        if (module == null || media == null || media.rom().isEmpty()) return NONE;
        var provider = module.getGameService(GamePoseSource.class);
        return provider == null ? NONE : new GamePoses(module.getGameId().code(), media, provider.sheets());
    }

    public List<Sheet> sheets() { return sheets; }

    public Pictures pictures(String id) throws Unavailable {
        var found = cache.get(id);
        if (found != null) return found;
        for (var sheet : sheets) if (sheet.id().equals(id)) {
            try {
                var pictures = sheet.reader().read(media);
                cache.put(id, pictures);
                return pictures;
            } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException invalid) {
                throw new Unavailable(Unavailable.Reason.SOURCE, null, invalid);
            }
        }
        throw new Unavailable(Unavailable.Reason.SOURCE, null, null);
    }

    /** Make a fresh link for the editor without passing the original pixels to an encoder. */
    public Frame link(String id, int index) throws Unavailable {
        var set = pictures(id);
        Frame original = set.frames().get(index);
        var ref = new PoseReference(game, id, index, fingerprint(set, original), List.of());
        return Frame.linked(ref, original.length()).resolve(original);
    }

    public static boolean needed(CreationLibrary library) {
        return library.creations().stream().anyMatch(CreationDefinition::usesGameArt);
    }

    /** All-or-nothing. Nothing in the destination library changes on a failed import. */
    public CreationLibrary bind(CreationLibrary library) throws Unavailable {
        if (!needed(library)) return library;
        var sprites = new ArrayList<CreationDefinition>();
        for (var sprite : library.creations()) {
            if (!sprite.usesGameArt()) {
                sprites.add(sprite);
                continue;
            }
            var frames = new ArrayList<Frame>();
            for (var frame : sprite.frames()) {
                var ref = frame.reference();
                if (ref == null) {
                    frames.add(frame);
                    continue;
                }
                if (!ref.game().equals(game)) {
                    for (GameId id : GameId.values()) if (id.code().equals(ref.game()))
                        throw new Unavailable(Unavailable.Reason.GAME, id, null);
                    throw new Unavailable(Unavailable.Reason.SOURCE, null, null);
                }
                var source = pictures(ref.sheet());
                if (source.width() != sprite.width() || source.height() != sprite.height()
                        || ref.pose() >= source.frames().size()) throw mismatch();
                Frame original = source.frames().get(ref.pose());
                if (!ref.hash().equals(fingerprint(source, original))) throw mismatch();
                try {
                    frames.add(frame.resolve(original));
                } catch (IllegalArgumentException invalid) {
                    throw new Unavailable(Unavailable.Reason.CHANGED, null, invalid);
                }
            }
            sprites.add(new CreationDefinition(sprite.id(), sprite.name(), sprite.width(), sprite.height(),
                    sprite.palette(), frames, sprite.animations(), sprite.hitbox(), sprite.behaviour()));
        }
        return new CreationLibrary(library.palettes(), sprites);
    }

    private static Unavailable mismatch() { return new Unavailable(Unavailable.Reason.CHANGED, null, null); }

    private static String fingerprint(Pictures pictures, Frame original) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update((byte) pictures.width());
            digest.update((byte) pictures.height());
            return HexFormat.of().formatHex(digest.digest(original.pixels()));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
