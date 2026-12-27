package com.openggf.editor.sprite;

import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.game.*;
import com.openggf.i18n.UiMessages;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.objects.creation.*;
import com.openggf.level.render.SpriteMappingRasterizer.RasterizedFrame;

import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/** Transient, ROM-backed drawing canvases. Only differences from the original go into the document. */
public final class EditorLooks {
    private EditorLooks() { }
    public record Subject(String key, String name, int chapter, boolean character) { }
    private record Frame(int index, LookArt.Source source, RasterizedFrame image) { }
    private record Group(String id, String name, List<Frame> frames, int x, int y, int width, int height, int line) {
        int cost() { return width * height / 64 * frames.size(); }
    }

    public static List<Subject> subjects(EditorProjectDocument doc, EditorStockObjectPalette palette) {
        var module = GameServices.worldSession().getGameModule();
        if (module.getGameId() != doc.metadata().gameId()) return List.of();
        var result = new ArrayList<Subject>();
        for (var code : module.getStockRunCharacters()) {
            String key = "playable:" + code;
            if (PlayableSkinDomain.forModule(module).containsCharacter(code))
                add(result, doc, key, EditorStockObjectPalette.displayName(code), true);
        }
        if (palette == null) return List.copyOf(result);
        var available = LevelObjectArt.sheets(doc.level());
        var names = new LinkedHashMap<String, String>();
        for (var entry : palette.entries()) {
            if (entry.stockObjectId() == null) continue;
            var label = EditorStockObjectPalette.displayName(entry.label());
            if (entry.previewArtKey() != null) names.putIfAbsent(entry.previewArtKey(), label);
            for (var part : palette.preview(palette.previewSpawn(entry, 0, 0)).parts())
                names.putIfAbsent(part.artKey(), label);
        }
        for (var spawn : doc.level().getObjects()) if (spawn.objectKey() == null)
            for (var part : palette.preview(spawn).parts())
                names.putIfAbsent(part.artKey(), EditorStockObjectPalette.displayName(palette.entries().get(spawn.objectId()).label()));
        for (var key : available.keySet().stream().sorted().toList()) {
            if (!drawable(module, key)) continue;
            if (!names.containsKey(key) && !key.contains("spring") && !key.equals("monitor") && !key.equals("signpost")) continue;
            add(result, doc, key, names.getOrDefault(key, EditorStockObjectPalette.displayName(key)), false);
        }
        return List.copyOf(result);
    }

    private static boolean drawable(GameModule module, String key) {
        return !key.contains("shield") && !key.contains("invincibility") && key.matches("[a-zA-Z0-9_-]{1,80}")
                && !ObjectArtOverlayProvider.overrides(module.getObjectArtProvider(), key);
    }

    /** Whether {@link #subjects} lists the art an object in this level is drawn with. */
    public static boolean changes(EditorProjectDocument doc, String key) {
        var module = GameServices.worldSession().getGameModule();
        return module.getGameId() == doc.metadata().gameId() && LevelObjectArt.sheets(doc.level()).containsKey(key)
                && drawable(module, key) && !chapters(() -> doc, new Subject(key, key, 0, false)).isEmpty();
    }

    private static void add(List<Subject> result, EditorProjectDocument doc, String key, String name, boolean character) {
        var subject = new Subject(key, name, 0, character);
        int count = chapters(() -> doc, subject).size();
        for (int i = 0; i < count; i++) result.add(new Subject(key, name, i, character));
    }

    public static Chapter open(EditorProjectDocument doc, Subject subject) { return open(() -> doc, subject); }

    /** The same for a project whose document is replaced while it stays open, as when its level is resized. */
    static Chapter open(Supplier<EditorProjectDocument> doc, Subject subject) {
        var pages = chapters(doc, subject);
        if (subject.chapter() < 0 || subject.chapter() >= pages.size())
            throw new IllegalArgumentException(UiMessages.text("editor.look.unavailable"));
        return pages.get(subject.chapter());
    }

    public static CreationDefinition preview(EditorProjectDocument doc, String key) {
        var look = doc.looks().find(key);
        if (look == null) return null;
        for (var chapter : chapters(() -> doc, new Subject(key, key, 0, true))) {
            for (var group : chapter.groups) {
                for (int i = 0; i < group.frames().size(); i++) {
                    if (!look.poses().isEmpty() && !look.poses().containsKey(group.frames().get(i).index())) continue;
                    var sprite = chapter.library().find(group.id());
                    var still = CreationDefinition.blank(group.id(), group.name(), group.width(), group.height(),
                            sprite.palette(), sprite.behaviour());
                    return new CreationDefinition(group.id(), group.name(), group.width(), group.height(), sprite.palette(),
                            List.of(sprite.frames().get(i)), still.animations(), still.hitbox(), still.behaviour());
                }
            }
        }
        return null;
    }

    private static List<Chapter> chapters(Supplier<EditorProjectDocument> doc, Subject subject) {
        var world = GameServices.worldSession();
        var module = world.getGameModule();
        var frames = new TreeMap<Integer, Frame>();
        LookArt.Catalogue catalogue;
        try {
            catalogue = LookArt.catalogue(module, world.getDataSource(), subject.key(),
                    LevelObjectArt.sheets(doc.get().level()).get(subject.key()));
        } catch (IOException unavailable) {
            return List.of();
        }
        if (catalogue == null) return List.of();
        int limit = catalogue.tileLimit();
        for (int i = 0; i < catalogue.frames().size(); i++) collect(frames, i, catalogue.frames().get(i), limit);
        var groups = new ArrayList<Group>();
        for (var script : catalogue.animations().entrySet()) {
            var ordered = new ArrayList<Frame>();
            for (int index : script.getValue()) {
                var frame = frames.remove(index);
                if (frame != null) ordered.add(frame);
            }
            group(groups, ordered, subject.character() ? title(module, script.getKey()) : subject.name());
        }
        group(groups, List.copyOf(frames.values()), subject.character() ? UiMessages.text("editor.look.other") : subject.name());
        var result = new ArrayList<Chapter>();
        var page = new ArrayList<Group>();
        int tiles = 0;
        for (var group : groups) {
            if (tiles + group.cost() > CreationLibrary.MAX_TILES || page.size() == CreationLibrary.MAX_CREATIONS) {
                result.add(new Chapter(doc, subject.key(), List.copyOf(page), limit));
                page.clear();
                tiles = 0;
            }
            page.add(group);
            tiles += group.cost();
        }
        if (!page.isEmpty()) result.add(new Chapter(doc, subject.key(), List.copyOf(page), limit));
        return result;
    }

    private static void collect(Map<Integer, Frame> frames, int index, LookArt.Source source, int limit) {
        var pieces = source.mapping().pieces();
        if (pieces.isEmpty() || pieces.size() > 80 || pieces.stream().mapToInt(p -> p.widthTiles()*p.heightTiles()).sum() > limit) return;
        var image = source.raster();
        if (image.width() <= 128 && image.height() <= 128 && Math.abs(image.originX()) <= 192 && Math.abs(image.originY()) <= 192)
            frames.put(index, new Frame(index, source, image));
    }

    private static void group(List<Group> groups, List<Frame> frames, String name) {
        for (int i = 0; i < frames.size();) {
            int first = i, left = 256, top = 256, right = -256, bottom = -256;
            while (i < frames.size() && i - first < 32) {
                var raster = frames.get(i).image();
                int x = Math.min(left, -raster.originX()), y = Math.min(top, -raster.originY());
                int endX = Math.max(right, raster.width() - raster.originX());
                int endY = Math.max(bottom, raster.height() - raster.originY());
                if (endX - x > 128 || endY - y > 128) break;
                left = x; top = y; right = endX; bottom = endY;
                i++;
            }
            int w = Math.min(128, (right - left + 15) & ~7), h = Math.min(128, (bottom - top + 15) & ~7);
            var source = frames.get(first).source();
            int line = (Math.max(0, source.line()) + source.mapping().pieces().getFirst().paletteIndex()) & 3;
            groups.add(new Group("pose-" + frames.get(first).index(), name, List.copyOf(frames.subList(first, i)),
                    left - (w - right + left)/2, top - (h - bottom + top)/2, w, h, line));
        }
    }

    public static final class Chapter {
        private final Supplier<EditorProjectDocument> doc;
        private final String key;
        private final List<Group> groups;
        private final int limit;
        private CreationLibrary original;

        // A studio undo entry holds just one page. Keep the other pages at a whole-look
        // reset boundary for as long as that exact entry survives in the session history.
        private record Reset(java.lang.ref.WeakReference<CreationLibrary> before, LookSet.Look look) { }
        private final List<Reset> resets = new ArrayList<>();

        private Chapter(Supplier<EditorProjectDocument> doc, String key, List<Group> groups, int limit) {
            this.doc = doc;
            this.key = key;
            this.groups = groups;
            this.limit = limit;
        }

        public CreationLibrary original() {
            if (original == null) original = build(null);
            return original;
        }
        public CreationLibrary library() { return build(doc.get().looks().find(key)); }

        private CreationLibrary build(LookSet.Look look) {
            var palettes = look == null || look.colors() == null ? List.<CreationPalette>of() : List.of(look.colors());
            var creations = new ArrayList<CreationDefinition>();
            for (var g : groups) {
                var sprite = CreationDefinition.blank(g.id(), g.name(), g.width(), g.height(),
                        palettes.isEmpty() ? g.line() : 4, new CreationBehaviour.Scenery(false));
                var frames = new ArrayList<CreationDefinition.Frame>();
                var steps = new ArrayList<CreationDefinition.Step>();
                for (var f : g.frames()) {
                    var pixels = LookArt.canvas(f.image(), g.x(), g.y(), g.width(), g.height());
                    var pose = look == null ? null : look.poses().get(f.index());
                    if (pose != null && pose.hash().equals(LookArt.hash(f.image()))) {
                        for (int change : pose.changes()) {
                            int x = pose.x() + (change >> 4) % pose.width() - g.x();
                            int y = pose.y() + (change >> 4) / pose.width() - g.y();
                            if (x >= 0 && y >= 0 && x < g.width() && y < g.height())
                                pixels[y*g.width()+x] = (byte)(change & 15);
                        }
                    }
                    steps.add(new CreationDefinition.Step(frames.size(), 6));
                    frames.add(new CreationDefinition.Frame(pixels));
                }
                creations.add(new CreationDefinition(g.id(), g.name(), g.width(), g.height(), sprite.palette(), frames,
                        List.of(new CreationDefinition.Animation(CreationDefinition.Role.IDLE, CreationDefinition.Loop.LOOP, steps)),
                        sprite.hitbox(), sprite.behaviour()));
            }
            return new CreationLibrary(palettes, creations);
        }

        public CreationLibrary restore(CreationLibrary edited, String id, int frame) {
            if (id == null) {
                resets.removeIf(reset -> reset.before().get() == null);
                resets.add(new Reset(new java.lang.ref.WeakReference<>(edited), doc.get().looks().find(key)));
                return original();
            }
            var sprite = edited.find(id);
            var frames = new ArrayList<>(sprite.frames());
            frames.set(frame, original().find(id).frames().get(frame));
            return edited.with(new CreationDefinition(id, sprite.name(), sprite.width(), sprite.height(), sprite.palette(),
                    frames, sprite.animations(), sprite.hitbox(), sprite.behaviour()));
        }

        public void publish(CreationLibrary edited) {
            if (edited == original) {
                doc.get().setLooks(doc.get().looks().with(key, null));
                return;
            }
            var previous = doc.get().looks().find(key);
            for (var reset : resets) if (reset.before().get() == edited) previous = reset.look();
            var changes = new TreeMap<Integer, LookSet.Pose>();
            if (previous != null) changes.putAll(previous.poses());
            CreationPalette colors = null;
            for (var g : groups) {
                var sprite = edited.find(g.id());
                if (sprite == null || sprite.width() != g.width() || sprite.height() != g.height()
                        || sprite.frames().size() != g.frames().size()) throw new IllegalArgumentException(UiMessages.text("editor.look.size"));
                if (sprite.usesCustomPalette()) colors = edited.palettes().get(sprite.palette() - 4);
                for (int i = 0; i < g.frames().size(); i++) {
                    var f = g.frames().get(i);
                    changes.remove(f.index());
                    var before = original().find(g.id()).frames().get(i);
                    var after = sprite.frames().get(i);
                    if (before.equals(after)) continue;
                    var edits = new ArrayList<Integer>();
                    for (int n = 0; n < before.length(); n++) if (before.pixel(n) != after.pixel(n))
                        edits.add(n << 4 | after.pixel(n));
                    var pose = new LookSet.Pose(g.x(), g.y(), g.width(), g.height(), LookArt.hash(f.image()), edits);
                    try {
                        LookArt.compose(f.source(), pose, new ArrayList<>(), limit);
                    } catch (IllegalArgumentException tooBig) {
                        throw new IllegalArgumentException(UiMessages.text("editor.look.tiles"), tooBig);
                    }
                    changes.put(f.index(), pose);
                }
            }
            try {
                doc.get().setLooks(doc.get().looks().with(key, changes.isEmpty() && colors == null ? null : new LookSet.Look(changes, colors)));
            } catch (IllegalArgumentException full) {
                throw new IllegalArgumentException(UiMessages.text("editor.look.full"), full);
            }
        }
    }

    private static String title(GameModule module, int id) {
        if (id == module.resolveAnimationId(CanonicalAnimation.WALK)) return UiMessages.text("editor.look.walk");
        if (id == module.resolveAnimationId(CanonicalAnimation.RUN)) return UiMessages.text("editor.look.run");
        if (id == module.resolveAnimationId(CanonicalAnimation.ROLL)) return UiMessages.text("editor.look.roll");
        if (id == module.resolveAnimationId(CanonicalAnimation.PUSH)) return UiMessages.text("editor.look.push");
        if (id == module.resolveAnimationId(CanonicalAnimation.WAIT)) return UiMessages.text("editor.look.wait");
        if (id == module.resolveAnimationId(CanonicalAnimation.DUCK)) return UiMessages.text("editor.look.duck");
        if (id == module.resolveAnimationId(CanonicalAnimation.LOOK_UP)) return UiMessages.text("editor.look.look_up");
        if (id == module.resolveAnimationId(CanonicalAnimation.SPRING)) return UiMessages.text("editor.look.spring");
        if (id == module.resolveAnimationId(CanonicalAnimation.BALANCE)) return UiMessages.text("editor.look.balance");
        if (id == module.resolveAnimationId(CanonicalAnimation.HURT)) return UiMessages.text("editor.look.hurt");
        if (id == module.resolveAnimationId(CanonicalAnimation.DEATH)) return UiMessages.text("editor.look.death");
        if (id == module.resolveAnimationId(CanonicalAnimation.DROWN)) return UiMessages.text("editor.look.drown");
        if (id == module.resolveAnimationId(CanonicalAnimation.STOP)) return UiMessages.text("editor.look.stop");
        if (id == module.resolveAnimationId(CanonicalAnimation.SKID)) return UiMessages.text("editor.look.skid");
        if (id == module.resolveAnimationId(CanonicalAnimation.SURF)) return UiMessages.text("editor.look.surf");
        if (id == module.resolveAnimationId(CanonicalAnimation.GET_AIR)) return UiMessages.text("editor.look.get_air");
        if (id == module.resolveAnimationId(CanonicalAnimation.BURNT)) return UiMessages.text("editor.look.burnt");
        if (id == module.resolveAnimationId(CanonicalAnimation.SHRINK)) return UiMessages.text("editor.look.shrink");
        if (id == module.resolveAnimationId(CanonicalAnimation.WATER_SLIDE)) return UiMessages.text("editor.look.water_slide");
        if (id == module.resolveAnimationId(CanonicalAnimation.FLOAT)) return UiMessages.text("editor.look.float");
        if (id == module.resolveAnimationId(CanonicalAnimation.HANG)) return UiMessages.text("editor.look.hang");
        if (id == module.resolveAnimationId(CanonicalAnimation.SPINDASH)) return UiMessages.text("editor.look.spindash");
        if (id == module.resolveAnimationId(CanonicalAnimation.GLIDE)) return UiMessages.text("editor.look.glide");
        if (id == module.resolveAnimationId(CanonicalAnimation.VICTORY)) return UiMessages.text("editor.look.victory");
        if (id == module.resolveAnimationId(CanonicalAnimation.TAILS_FLY)) return UiMessages.text("editor.look.tails_fly");
        if (id == module.resolveAnimationId(CanonicalAnimation.TAILS_SWIM)) return UiMessages.text("editor.look.tails_swim");
        if (id == module.resolveAnimationId(CanonicalAnimation.BLINK)) return UiMessages.text("editor.look.blink");
        if (id == module.resolveAnimationId(CanonicalAnimation.GET_UP)) return UiMessages.text("editor.look.get_up");
        return numbered(UiMessages.text("editor.look.other"), id);
    }

    /** One of several sets of poses with the same name. */
    static String numbered(String name, int number) {
        return UiMessages.text("editor.look.numbered", Map.of("name", name, "number", number));
    }
}
