package com.openggf.editor.project;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.assets.EditorArtImport;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.level.Level;
import com.openggf.level.LevelCreations;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties.Creation;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.level.Pattern;
import com.openggf.level.Palette;
import com.openggf.level.MutableLevel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.Objects;

/** Durable authored data and saved revision, retained across transient playtest sessions. */
public final class EditorProjectDocument {
    private EditorProjectMetadata metadata;
    private final com.openggf.game.internal.NativeProjectSource nativeSource;
    private MutableLevel level;
    private Path path;
    private Path originPath;
    /** What was in the file when it was read or last saved ({@link EditorProjectStore#revision}). */
    private String revision;
    private String recoverySlotId;
    private boolean startedFromTemplate;
    private EditorProjectMetadata savedMetadata;
    private EditorProjectLevel savedLevel;
    private EditorProjectAssets assets = EditorProjectAssets.EMPTY;
    private EditorProjectAssets savedAssets;
    private com.openggf.level.objects.creation.LookSet looks = com.openggf.level.objects.creation.LookSet.EMPTY;
    private com.openggf.level.objects.creation.LookSet savedLooks;
    public com.openggf.level.objects.creation.LookSet looks() { return looks; }
    public void setLooks(com.openggf.level.objects.creation.LookSet value) {
        looks = Objects.requireNonNull(value);
        LevelCreations.installLooks(level, value);
    }

    /** The open project this belongs to, however often its level is rebuilt. */
    private Object project = new Object();
    private CreationLibrary creations = CreationLibrary.EMPTY;
    private CreationLibrary savedCreations;
    private EditorProjectMedia media = EditorProjectMedia.EMPTY;
    private EditorProjectMedia savedMedia;
    private com.openggf.editor.stamp.ProjectShelf shelf = com.openggf.editor.stamp.ProjectShelf.EMPTY;
    private com.openggf.editor.stamp.ProjectShelf savedShelf;
    // Presentation-only readiness: ROM object pictures are never part of the canonical payload.
    private boolean objectPreviewLibraryMissing;

    private EditorProjectDocument(EditorProjectMetadata metadata, Level source) {
        this(metadata, source, source instanceof com.openggf.game.internal.NativeProjectLevel nativeLevel
                ? nativeLevel.nativeProjectSource() : null);
    }

    private EditorProjectDocument(EditorProjectMetadata metadata, Level source,
            com.openggf.game.internal.NativeProjectSource nativeSource) {
        this.nativeSource = nativeSource;
        if (nativeSource != null && !metadata.sourceFingerprint().equals(nativeSource.mediaIdentity()))
            throw new IllegalArgumentException("Native project metadata and media identity disagree");
        replace(metadata, source);
    }

    static EditorProjectDocument restore(EditorProjectMetadata metadata, Level source,
            com.openggf.game.internal.NativeProjectSource nativeSource) {
        return new EditorProjectDocument(metadata, source, nativeSource);
    }

    public com.openggf.game.internal.NativeProjectSource nativeSource() { return nativeSource; }

    private void validateMetadata(EditorProjectMetadata value, Level source) {
        if (nativeSource == null) value.validateAgainst(source);
        else {
            if (!value.sourceFingerprint().equals(nativeSource.mediaIdentity()))
                throw new IllegalArgumentException("Native project metadata and media identity disagree");
            if (source instanceof com.openggf.game.internal.NativeProjectLevel nativeLevel
                    && !nativeSource.equals(nativeLevel.nativeProjectSource()))
                throw new IllegalArgumentException("Cannot replace a native project with a different source stage");
            value.validateAgainst(source, nativeSource.blockGridSide());
            if (value.startX() >= (long) source.getMap().getWidth() * source.getBlockPixelSize()
                    || value.startY() >= (long) source.getMap().getHeight() * source.getBlockPixelSize())
                throw new IllegalArgumentException("Native project start must lie inside terrain dimensions");
        }
    }

    public static EditorProjectDocument create(EditorProjectMetadata metadata, Level source) {
        return new EditorProjectDocument(metadata, source);
    }

    public static EditorProjectDocument cloneLevel(EditorProjectMetadata metadata, Level source) {
        if (source instanceof com.openggf.game.internal.NativeProjectLevel) return create(metadata, source);
        var copy = EditorProjectLevel.withSpareSlots(EditorProjectLevel.copyOf(source));
        SourceStages.settleColors(copy, metadata);
        return create(bounded(metadata, copy, copy.getMinX(), copy.getMaxX(), copy.getMinY(), copy.getMaxY()), copy);
    }

    /** New bounds move the start only when the level would no longer show it. */
    private static EditorProjectMetadata bounded(EditorProjectMetadata metadata, Level level, int minX, int maxX, int minY, int maxY) {
        var result = metadata.withBounds(minX, maxX, minY, maxY);
        int x = metadata.startX(), y = metadata.startY(), size = level.getBlockPixelSize();
        return x < level.getMap().getWidth() * size && y < level.getMap().getHeight() * size
                && FullLevelExporter.startInView(minX, maxX, minY, maxY, x, y) ? result.withStart(x, y) : result;
    }

    public static EditorProjectDocument blank(EditorProjectMetadata metadata, Level library, int width, int height) {
        EditorProjectLevel blank = EditorProjectLevel.blank(library, width, height);
        return create(metadata.withBounds(blank.getMinX(), blank.getMaxX(), blank.getMinY(), blank.getMaxY()), blank);
    }

    public MutableLevel level() { return level; }
    public EditorProjectMetadata metadata() { return metadata; }
    public Path path() { return path; }
    /** Saved file path if saved, otherwise the original project path remembered across recovery or version restore. */
    public Path originPath() { return path != null ? path : originPath; }
    /** Folder used to resolve project-relative custom music and art overrides. */
    public Path assetDirectory() { Path p = originPath(); return p == null ? null : p.getParent(); }
    public void setOriginPath(Path originalProjectFile) {
        this.originPath = originalProjectFile == null ? null : originalProjectFile.toAbsolutePath().normalize();
    }

    /** Detaches an open document from its deleted backing file so the editor clearly marks it unsaved. */
    public void detachFromFile() {
        this.path = null;
        this.originPath = null;
        this.revision = null;
        this.savedLevel = null;
        this.savedMetadata = null;
    }

    String revision() { return revision; }

    /** Whether {@code file} is the one this is saved in, whatever way leads there. */
    boolean ownsFile(Path file) {
        try { return path != null && java.nio.file.Files.isSameFile(path, file.toAbsolutePath().normalize()); }
        catch (java.io.IOException oneIsNotThere) { return false; }
    }

    /** Takes over the name that {@code saved}, the same project without what is unsaved here, now has in the file. */
    void renamedInFile(EditorProjectDocument saved) {
        String name = saved.metadata.name();
        metadata = metadata.withName(name);
        savedMetadata = savedMetadata.withName(name);
        revision = saved.revision;
    }
    /** The recovery copy of this open document, and of no other. */
    public String recoverySlotId() { return recoverySlotId; }
    public void setRecoverySlotId(String slotId) { this.recoverySlotId = slotId; }
    public boolean isStartedFromTemplate() { return startedFromTemplate; }
    public void markStartedFromTemplate() { this.startedFromTemplate = true; }
    public BitSet importedPatternSlots() { return assets.slots(); }
    boolean needsObjectPreviewLibrary() { return objectPreviewLibraryMissing; }
    void requireObjectPreviewLibrary() { objectPreviewLibraryMissing = true; }
    void attachObjectPreviewLibrary(Level library) {
        com.openggf.level.LevelObjectArt.inherit(level, library);
        objectPreviewLibraryMissing = false;
    }
    EditorProjectAssets assets() { return assets; }
    /** Custom sprites drawn for this project. */
    public CreationLibrary creations() { return creations; }
    /** Populate a view from this game's own media without changing serialized project identity. */
    public void bindGamePoses(com.openggf.game.GameModule module, com.openggf.game.GameDataSource media)
            throws java.io.IOException {
        if (!com.openggf.game.GamePoses.needed(creations)
                && shelf.stamps().stream().noneMatch(stamp -> com.openggf.game.GamePoses.needed(stamp.sprites()))) return;
        var source = com.openggf.game.GamePoses.open(module, media);
        try {
            var stamps = new java.util.ArrayList<com.openggf.editor.stamp.Stamp>();
            for (var stamp : shelf.stamps()) stamps.add(stamp.bindGamePoses(source));
            var bound = source.bind(creations);
            if (bound != creations) setCreations(bound);
            shelf = shelf.withStamps(stamps);
        } catch (com.openggf.game.GamePoses.Unavailable missing) {
            throw new com.openggf.editor.share.ShareUserMessages.UserFacingIOException(
                    com.openggf.editor.share.ShareUserMessages.toUserMessage(missing), missing);
        }
    }

    public void setCreations(CreationLibrary value) {
        reconcilePlacements(Objects.requireNonNull(value, "creations"));
    }
    /** Custom WAV/OGG music tracks and baked art overrides attached to this project. */
    public EditorProjectMedia media() { return media; }
    public void setMedia(EditorProjectMedia value) {
        media = Objects.requireNonNull(value, "media");
    }

    // The level and studio have independent undo stacks. Every sprite is remembered as it last was, so undoing a
    // deletion in the level can recover its art, its private colours and what it throws, makes or leaves.
    private record Known(CreationDefinition definition, CreationPalette colors) { }
    private final java.util.Map<String, Known> known = new java.util.HashMap<>();

    private void remember(CreationLibrary library) {
        for (var sprite : library.creations()) known.put(sprite.id(), new Known(sprite,
                sprite.usesCustomPalette() ? library.palettes().get(sprite.palette() - CreationDefinition.CUSTOM_PALETTE) : null));
    }

    /** The library these placements need. Changes nothing, and says so when the project has no room for it. */
    private CreationLibrary recover(CreationLibrary library, List<ObjectSpawn> objects) {
        var missing = new java.util.LinkedHashMap<String, Known>();
        for (var spawn : objects)
            if (spawn.authoredProperties() instanceof Creation p) gather(p.creationId(), library, missing);
        if (missing.isEmpty()) return library;
        String name = missing.values().iterator().next().definition().name();
        int tiles = library.tiles();
        for (var each : missing.values()) tiles += each.definition().tiles();
        if (library.creations().size() + missing.size() > CreationLibrary.MAX_CREATIONS || tiles > CreationLibrary.MAX_TILES) throw noRoomFor(name);
        var palettes = new java.util.ArrayList<>(library.palettes());
        var used = library.usedPalettes();
        var sprites = new java.util.ArrayList<CreationDefinition>();
        for (var each : missing.values()) {
            var sprite = each.definition();
            int row = sprite.palette() - CreationDefinition.CUSTOM_PALETTE;
            // Two sets can have the same name and colours, so the row it had comes first.
            if (each.colors() != null && (row >= palettes.size() || !palettes.get(row).equals(each.colors()))) {
                int palette = CreationLibrary.takePalette(palettes, used, each.colors());
                if (palette < 0) throw noRoomFor(name);
                sprite = sprite.withPalette(palette);
            }
            used.set(sprite.palette());
            sprites.add(CreationLibrary.relinked(sprite, id -> library.find(id) != null || missing.containsKey(id) ? id : ""));
        }
        return library.withPalettes(palettes).with(sprites);
    }

    // An unknown id is left as it is; project validation reports it.
    private void gather(String id, CreationLibrary library, java.util.Map<String, Known> missing) {
        var last = known.get(id);
        if (last == null || library.find(id) != null || missing.putIfAbsent(id, last) != null) return;
        for (String link : CreationLibrary.links(last.definition())) gather(link, library, missing);
    }

    private static IllegalStateException noRoomFor(String name) {
        return new IllegalStateException(com.openggf.i18n.UiMessages.text("editor.sprite_studio.no_room_to_return", java.util.Map.of("name", name)));
    }

    private void reconcilePlacements(CreationLibrary wanted) {
        var library = recover(wanted, level.getObjects());
        remember(library);
        java.util.ArrayList<ObjectSpawn> resized = null;
        var objects = level.getObjects();
        for (int i = 0; i < objects.size(); i++) {
            var spawn = objects.get(i);
            if (!(spawn.authoredProperties() instanceof Creation p)) continue;
            var sprite = library.find(p.creationId());
            if (sprite == null || p.width() == sprite.width() && p.height() == sprite.height()) continue;
            if (resized == null) resized = new java.util.ArrayList<>(objects);
            resized.set(i, com.openggf.editor.properties.EditorGizmoPlacements.withProperties(spawn,
                    new Creation(sprite.width(), sprite.height(), sprite.id())));
        }
        if (resized != null) level.replaceObjectSpawnsPersisted(resized);
        creations = library;
        LevelCreations.install(level, library);
    }

    /** Replaces everything placed, once it is certain that the sprites for it can be there. */
    private void place(List<ObjectSpawn> objects) {
        recover(creations, objects);
        level.replaceObjectSpawnsPersisted(objects);
        reconcilePlacements(creations);
        level.markModifiedSinceLastSave();
    }

    public int placedCreations(String id) {
        int count = 0;
        for (var spawn : level.getObjects())
            if (spawn.authoredProperties() instanceof Creation p && p.creationId().equals(id)) count++;
        return count;
    }

    /** Execute before deleting the definition. Undo also recovers a since-deleted definition. */
    public EditorCommand removePlacedCreations(String id) {
        var before = List.copyOf(level.getObjects());
        var after = before.stream().filter(spawn -> !(spawn.authoredProperties() instanceof Creation p)
                || !p.creationId().equals(id)).toList();
        return new EditorCommand() {
            private List<CreationDefinition> recovered = List.of();
            @Override public void apply() {
                place(after);
                setCreations(withoutUnused(recovered));
            }
            @Override public void undo() {
                var had = creations;
                place(before);
                recovered = creations.creations().stream().filter(sprite -> had.find(sprite.id()) == null).toList();
            }
        };
    }

    /** The library without sprites that came back only for their placements, unless they were changed or are used since. */
    private CreationLibrary withoutUnused(List<CreationDefinition> recovered) {
        var library = creations;
        for (int before = -1; before != library.creations().size(); ) {
            before = library.creations().size();
            for (var sprite : recovered)
                if (library.find(sprite.id()) == sprite && library.usersOf(sprite.id()).isEmpty()) library = library.without(sprite.id());
        }
        return library;
    }

    /** Drops objects a freshly copied level cannot run, and says whether one will be missed; not an edit, so there is nothing to undo. */
    public boolean leaveOut(java.util.function.Predicate<ObjectSpawn> unusable) {
        var left = level.getObjects().stream().filter(unusable).toList();
        if (left.isEmpty()) return false;
        // What holds a row of rings together may go: the rings stay.
        boolean missed = !level.ringObjectPlacementMapping().keySet().containsAll(left);
        level.replaceObjectSpawnsPersisted(level.getObjects().stream().filter(unusable.negate()).toList());
        return missed;
    }

    /** Where a sprite stands in the level, for {@link #returnPlacedCreations}. */
    public List<ObjectSpawn> creationPlacements(String id) {
        return level.getObjects().stream().filter(spawn -> spawn.authoredProperties() instanceof Creation p
                && p.creationId().equals(id)).toList();
    }

    /** Puts removed sprites back where they stood, beside whatever was placed since. Their definition must exist. */
    public EditorCommand returnPlacedCreations(List<ObjectSpawn> placements) {
        return new EditorCommand() {
            private List<ObjectSpawn> before;
            @Override public void apply() {
                before = List.copyOf(level.getObjects());
                var objects = new java.util.ArrayList<>(before);
                // The level may have been made smaller since.
                int right = level.getMap().getWidth() * level.getBlockPixelSize(), bottom = level.getMap().getHeight() * level.getBlockPixelSize();
                for (var spawn : placements) if (spawn.x() < right && spawn.y() < bottom) objects.add(spawn);
                place(objects);
            }
            @Override public void undo() { place(before); }
        };
    }

    /** Stamps, favourites, recently used things and what is locked. */
    public com.openggf.editor.stamp.ProjectShelf shelf() { return shelf; }
    /** Locks on what is no longer in the level go: a later placement may be given the same number. */
    public void setShelf(com.openggf.editor.stamp.ProjectShelf value) {
        shelf = value.withLocked(com.openggf.editor.selection.EditorPlacementOperations.normalize(level, value.locked()));
    }

    void restoreAssets(EditorProjectAssets value) {
        Objects.requireNonNull(value, "assets").validateAgainst(level.getPatternCount());
        assets = value;
    }

    /** The settings the level is played and shared with, which name the stage its tiles and its things' pictures come from. */
    public com.openggf.game.modzone.ModLevelSettings playSettings() {
        var stage = SourceStages.of(this);
        return metadata.settings().withSource(stage == null || !stage.movingTiles() ? stage : stage.withSteadyColors(SourceStages.steadyColors(this, stage)));
    }

    /** Duplicate authored assets, including unused transparent imported tiles, without a savepoint. */
    public EditorProjectDocument duplicate(EditorProjectMetadata value) {
        var candidate = restore(value, level, nativeSource);
        candidate.assets = assets;
        candidate.setCreations(creations);
        candidate.setLooks(looks);
        candidate.media = media;
        candidate.shelf = shelf;
        candidate.objectPreviewLibraryMissing = objectPreviewLibraryMissing;
        return candidate;
    }

    public record ArtImport(EditorCommand command, List<Integer> patternIndices, int frameCount) {
        public ArtImport { patternIndices = List.copyOf(patternIndices); }
    }

    /** Decode first; the returned history step claims its tiles only on a successful apply. */
    public ArtImport prepareArtImport(Path folder, Path png, Path sheet, boolean importPalette,
            BiPredicate<Integer, Integer> editablePaletteCell, IntConsumer refreshPalette,
            Consumer<List<Integer>> refreshArt) throws IOException {
        Objects.requireNonNull(refreshArt, "refreshArt");
        MutableLevel target = level;
        EditorProjectAssets previous = assets;
        // The game would draw over new art in the slots of its moving tiles.
        var taken = SourceStages.movingTiles(metadata.gameId(), metadata.settings().source());
        taken.or(previous.slots());
        var prepared = EditorArtImport.prepare(folder, png, sheet, target, taken, importPalette,
                editablePaletteCell, refreshPalette);
        EditorProjectAssets replacement = previous.plus(prepared.patternIndices());
        EditorCommand command = new EditorCommand() {
            @Override public void apply() { change(previous, replacement, true); }
            @Override public void undo() { change(replacement, previous, false); }

            private void change(EditorProjectAssets expected, EditorProjectAssets next, boolean applying) {
                if (level != target || !assets.equals(expected))
                    throw new IllegalStateException("The project or imported tile reservations changed");
                // Keep a small byte snapshot so a graphics refresh failure cannot leave
                // imported data or ownership half-applied, even if a recovery upload fails.
                Pattern[] patterns = new Pattern[prepared.patternIndices().size()];
                for (int i = 0; i < patterns.length; i++) {
                    patterns[i] = new Pattern();
                    patterns[i].copyFrom(target.getPattern(prepared.patternIndices().get(i)));
                }
                int line = prepared.importsPalette() ? prepared.paletteLine() : -1;
                Palette palette = line < 0 ? null : target.getPalette(line).deepCopy();
                boolean changed = false;
                try {
                    if (applying) prepared.command().apply(); else prepared.command().undo();
                    changed = true;
                    assets = next;
                    refreshArt.accept(prepared.patternIndices());
                } catch (RuntimeException failure) {
                    if (!changed) throw failure;
                    for (int i = 0; i < patterns.length; i++) target.setPattern(prepared.patternIndices().get(i), patterns[i]);
                    if (palette != null) target.setPalette(line, palette);
                    assets = expected;
                    try { if (palette != null) refreshPalette.accept(line); }
                    catch (RuntimeException restoreFailure) { if (restoreFailure != failure) failure.addSuppressed(restoreFailure); }
                    try { refreshArt.accept(prepared.patternIndices()); }
                    catch (RuntimeException restoreFailure) { if (restoreFailure != failure) failure.addSuppressed(restoreFailure); }
                    throw failure;
                }
            }
        };
        return new ArtImport(command, prepared.patternIndices(), prepared.frameCount());
    }

    /** Prepare a structural replacement without publishing it or losing its savepoint. */
    EditorProjectDocument copyForReplacement() {
        var candidate = restore(metadata, level, nativeSource);
        candidate.assets = assets;
        candidate.shelf = shelf;
        candidate.carryFrom(this);
        return candidate;
    }

    /** Whether this is {@code other} around a rebuilt level: the same open project, with the same sprites and file. */
    public boolean continues(EditorProjectDocument other) { return project == other.project; }

    /** Takes over the file, the last save and all that has no undo step in the level, such as sprites and stamps. */
    void carryFrom(EditorProjectDocument other) {
        project = other.project;
        path = other.path;
        originPath = other.originPath;
        revision = other.revision;
        recoverySlotId = other.recoverySlotId;
        startedFromTemplate = other.startedFromTemplate;
        savedMetadata = other.savedMetadata;
        savedLevel = other.savedLevel;
        savedAssets = other.savedAssets;
        setCreations(other.creations);
        setLooks(other.looks);
        savedCreations = other.savedCreations;
        savedLooks = other.savedLooks;
        media = other.media;
        savedMedia = other.savedMedia;
        // Locks have their own steps in the history and name the placements of one level, so each copy keeps its own.
        setShelf(other.shelf.withLocked(shelf.locked()));
        savedShelf = other.savedShelf;
        objectPreviewLibraryMissing = other.objectPreviewLibraryMissing;
    }

    public void setMetadata(EditorProjectMetadata value) {
        validateMetadata(Objects.requireNonNull(value, "metadata"), level);
        com.openggf.level.LevelBoundsEdit.apply(level, value.minX(), value.maxX(), value.minY(), value.maxY());
        metadata = value;
    }

    /** Atomic document replacement suitable for host-owned undoable property/resize commands. */
    public void replace(EditorProjectMetadata value, Level source) {
        validateMetadata(Objects.requireNonNull(value, "metadata"), source);
        EditorProjectLevel replacement = EditorProjectLevel.withBounds(
                nativeSource != null && source instanceof com.openggf.game.internal.NativeProjectLevel ? EditorProjectLevel.nativeView(source) : source, value.minX(), value.maxX(), value.minY(), value.maxY());
        assets.validateAgainst(replacement.getPatternCount());
        MutableLevel mutable = MutableLevel.snapshot(replacement);
        if (level != null) LevelCreations.onPlacementEdit(level, null, null);
        metadata = value; level = mutable;
        LevelCreations.installLooks(level, looks);
        LevelCreations.onPlacementEdit(level, objects -> recover(creations, objects), () -> reconcilePlacements(creations));
        reconcilePlacements(creations);
    }

    public void resize(int width, int height, boolean allowCrop) {
        int size = level.getBlockPixelSize();
        int rightMargin = retainedCameraInset(level.getMap().getWidth() * size, metadata.maxX(), 320);
        int bottomMargin = retainedCameraInset(level.getMap().getHeight() * size, metadata.maxY(), 224);
        EditorProjectLevel resized = EditorProjectLevel.resized(level, width, height, allowCrop);
        int maxX = Math.max(0, width * size - 1 - rightMargin);
        int maxY = Math.max(0, height * size - 1 - bottomMargin);
        int minX = Math.min(metadata.minX(), maxX), minY = Math.min(metadata.minY(), maxY);
        // Cropping takes the start along only if it would be out of sight.
        var start = metadata.withStart(FullLevelExporter.nearestStartX(minX, maxX, width * size, metadata.startX()),
                FullLevelExporter.nearestStartY(minY, maxY, height * size, metadata.startY()));
        replace(bounded(start, resized, minX, maxX, minY, maxY), resized);
        setShelf(shelf);
    }

    private static int retainedCameraInset(int canvasPixels, int maximum, int nativeViewportPixels) {
        // A native camera cannot have a negative origin. On a canvas smaller than
        // its viewport, zero is the clipped camera limit, not evidence that the
        // viewport shrank. Recover the canonical inset when growing it again.
        // Full-canvas bounds have a positive maximum and keep their zero inset.
        return maximum == 0 && canvasPixels < nativeViewportPixels
                ? nativeViewportPixels - 1 : canvasPixels - 1 - maximum;
    }

    public EditorProjectLevel snapshot() {
        validateMetadata(metadata, level);
        var copy = EditorProjectLevel.copyOf(level);
        com.openggf.level.LevelCreations.install(copy, creations);
        LevelCreations.installLooks(copy, looks);
        return copy;
    }

    public boolean isModified() {
        return savedLevel == null || !metadata.equals(savedMetadata) || !assets.equals(savedAssets)
                || !looks.equals(savedLooks) || !creations.equals(savedCreations) || !media.equals(savedMedia) || !shelf.sameChoices(savedShelf)
                || !savedLevel.contentEquals(level);
    }

    void markSaved(Path file, String persistedRevision, EditorProjectMetadata persistedMetadata, EditorProjectLevel persistedLevel) {
        savedAssets = assets;
        savedCreations = creations;
        savedLooks = looks;
        savedMedia = media;
        savedShelf = shelf;
        savedMetadata = persistedMetadata;
        savedLevel = EditorProjectLevel.copyOf(persistedLevel);
        path = file.toAbsolutePath().normalize();
        originPath = path;
        revision = persistedRevision;
        if (!isModified()) level.markSaved();
    }
}
