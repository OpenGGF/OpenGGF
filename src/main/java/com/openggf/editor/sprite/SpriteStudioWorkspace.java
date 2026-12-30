package com.openggf.editor.sprite;

import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorStockObjectPalette;
import com.openggf.editor.ground.GroundSession;
import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.editor.project.EditorProjectWorkspace.Adoption;
import com.openggf.editor.project.SourceStages;
import com.openggf.game.GameId;
import com.openggf.game.GamePoses;
import com.openggf.i18n.UiMessages;
import com.openggf.level.MutableLevel;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.authored.AuthoredObjectProperties;
import com.openggf.level.objects.creation.CreationBehaviour;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.CreationPalette;
import com.openggf.platform.PlatformRuntime;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The Sprite Studio: draws custom sprites for the open project. Both editors present this one
 * model. It has its own undo history; every finished edit goes straight into the project, so
 * saving, playtesting and exporting always see the current pictures.
 */
public final class SpriteStudioWorkspace {
    /** Engine services the studio needs. */
    public interface Host {
        /** The open project, or null while a stock level is being edited. */
        EditorProjectDocument document();
        /** A view of the configured game for this project only. */
        default GamePoses gamePoses() { return GamePoses.NONE; }
        void finishPendingEdits();
        /** Makes this creation the brush for placing objects in the level. */
        void selectBrush(String creationId);
        void status(String message);
        /** Runs a change to the level as a step of the level's own undo history. */
        void execute(EditorCommand command);
        /** Called whenever a finished Sprite Studio edit is published to the project. */
        default void spriteEdited() { }
        /** Makes a project from the level on screen; after {@code NONE} the host has taken over. */
        default void makeProject(Consumer<Adoption> made) { made.accept(Adoption.NONE); }
        /** Saves the project as the editor's own save command does. */
        default void saveProject() { }
        /** The object chosen in the level, or null. */
        default ObjectSpawn chosen() { return null; }
        /** The game's own objects, or null when there is no level to ask. */
        default EditorStockObjectPalette stockObjects() { return null; }
        /** One of the level's four palette lines, or null when there is no level to ask. */
        default Palette levelPalette(int line) { return null; }
        /** How the ground of the open project's level is changed, or null when that is not possible. */
        default GroundSession.Editor ground() { return null; }
        /** Plays what a sprite with this behaviour sounds like at a moment, in the game on screen. */
        default void hear(CreationBehaviour behaviour, CreationBehaviour.Option moment) { }
        /** What a key types without Shift in the keyboard layout in use, or null when that is not known. */
        default String keyName(int key) {
            var window = PlatformRuntime.window();
            return window == null || !window.namesKeys() ? null : window.keyName(key);
        }
    }

    /** A command a host adds to a front end that has no import and save pages of its own. */
    public record Command(String label, Runnable run) {
        public Command { Objects.requireNonNull(label); Objects.requireNonNull(run); }
    }

    private final Host host;
    private List<Command> pictureCommands = List.of();
    private EditorProjectDocument document;
    private GamePoses gamePoses;
    private SpriteStudioSubject subject;
    private SpriteStudioSession session;
    private boolean active, looksFirst, direct;
    private int visits;
    /** The character or object whose look is open, or null for the project's own sprites. */
    private SpriteStudioLook look;
    private final Map<String, SpriteStudioSession> sessions = new HashMap<>();
    private final SpriteStudioClipboard clipboard = new SpriteStudioClipboard();
    private final Map<String, SpriteStudioLook> looks = new HashMap<>();
    private Map<String, List<EditorLooks.Subject>> lookable;
    private List<Lookable> lookables = List.of();
    /** Where deleted sprites stood in the level, so that undoing the deletion brings those back too. */
    private final Map<String, List<ObjectSpawn>> stood = new HashMap<>();
    /** What the project made of the last edit; it keeps a sprite that still stands in the level. */
    private CreationLibrary completed;
    private Path dropped;
    /** The point and layer of the level whose ground is being painted, or null while sprites are. */
    private int[] spot;
    private GroundSession ground;

    public SpriteStudioWorkspace(Host host) { this.host = Objects.requireNonNull(host, "host"); }

    public boolean active() { return active; }

    /** Counts openings, so a front end can start each visit on its first page. */
    public int visits() { return visits; }

    /** Where a visit starts when the level or its library asked for one sprite or for a new one. */
    public enum Start { USUAL, SPRITE, NEW }
    private Start start = Start.USUAL;

    /** Opens the studio on one of the project's sprites. */
    public void activateOn(String id) {
        activate();
        if (session == null || session.library().find(id) == null) return;
        session.open(id);
        start = Start.SPRITE;
    }

    /** Opens the studio where a new sprite is started. */
    public void activateNew() {
        activate();
        if (session != null) start = Start.NEW;
    }

    /** Where this visit starts, told once. */
    public Start takeStart() {
        Start asked = start;
        start = Start.USUAL;
        return asked;
    }

    public Host host() { return host; }

    public GamePoses gamePoses() {
        if (document == null) return GamePoses.NONE;
        if (gamePoses == null) gamePoses = host.gamePoses();
        return gamePoses;
    }

    public void setPictureCommands(List<Command> commands) { pictureCommands = List.copyOf(commands); }
    public List<Command> pictureCommands() { return pictureCommands; }

    /** Opens the studio on the project's sprites. Without a project it opens on an offer to make one. */
    public void activate() { looksFirst = false; spot = null; enter(); }

    /** Opens the studio on the look of the thing chosen in the level, or on everything whose look can change. */
    public void activateLooks() { looksFirst = true; spot = null; enter(); }

    /**
     * Opens the ground around a point of the level for painting; layer 0 is the front one. Without a
     * project the studio offers to make one first and then carries on with the same spot.
     */
    public void paintGround(int worldX, int worldY, int layer) {
        if (host.document() != null && (host.document().nativeSource() != null || host.ground() == null)) {
            host.status(UiMessages.text("editor.sprite_studio.ground.not_here"));
            return;
        }
        if (active) deactivate();
        spot = new int[] {worldX, worldY, layer};
        looksFirst = false;
        enter();
    }

    /** Opens the place of a block that is nearest to a point of the level; says so when the block stands nowhere yet. */
    public void paintBlock(int block, int worldX, int worldY, int layer) {
        MutableLevel level = host.document() == null ? null : host.document().level();
        if (level == null) { paintGround(worldX, worldY, layer); return; }
        int size = level.getBlockPixelSize(), nearX = 0, nearY = 0;
        long nearest = Long.MAX_VALUE;
        for (int y = 0; y < level.getMap().getHeight(); y++) for (int x = 0; x < level.getMap().getWidth(); x++) {
            if (Byte.toUnsignedInt(level.getMap().getValue(layer, x, y)) != block) continue;
            long dx = x * size + size / 2 - worldX, dy = y * size + size / 2 - worldY, away = dx * dx + dy * dy;
            if (away < nearest) { nearest = away; nearX = x * size + size / 2; nearY = y * size + size / 2; }
        }
        if (nearest == Long.MAX_VALUE) host.status(UiMessages.text("editor.sprite_studio.ground.not_placed"));
        else paintGround(nearX, nearY, layer);
    }

    /** Whether the studio was opened to paint the ground, even if there is no project for it yet. */
    public boolean painting() { return spot != null; }

    /** The ground that is open for painting, or null while sprites are. */
    public GroundSession ground() { return spot == null || session() == null ? null : ground; }

    /** Whether this visit began with the looks, so leaving them leads back to the level. */
    public boolean looksFirst() { return looksFirst; }

    /** Whether what is open is what was chosen in the level, so there was no list on the way in. */
    public boolean direct() { return direct; }

    private void enter() {
        host.finishPendingEdits();
        if (!active) visits++;
        active = true;
        if (session() == null) return;
        if (spot != null) {
            // The tool, the colour and the choices in hand stay from one visit to the next.
            if (ground == null) ground = new GroundSession(document.level(), document.metadata().gameId() != GameId.S1, document.importedPatternSlots(), host.ground(), clipboard);
            else ground.imported(document.importedPatternSlots());
            var stage = document.metadata().settings().source();
            ground.moving(SourceStages.movingTiles(document.metadata().gameId(), stage), stage != null && stage.movingTiles());
            ground.open(spot[0], spot[1], spot[2]);
            return;
        }
        lookable = null;
        var chosen = host.chosen();
        var wanted = looksFirst ? lookOf(chosen) : null;
        if (wanted != null) openLook(wanted.key());
        else if (look != null) openSprites();
        String own = looksFirst || chosen == null || !(chosen.authoredProperties() instanceof AuthoredObjectProperties.Creation placed) ? null : placed.creationId();
        if (own != null && session.library().find(own) != null) session.open(own);
        else own = null;
        direct = wanted != null || own != null;
    }

    public void deactivate() {
        if (session != null) putDown();
        if (ground != null) ground.settle();
        active = false;
        // The level editor shows the project's own sprites from the same session.
        if (look != null) show(null);
    }

    /** The session for what is open. It carries on when something else changes the project's pictures. */
    public SpriteStudioSession session() {
        EditorProjectDocument open = host.document();
        if (open != null && document != null && document != open && open.continues(document)) {
            // The same project around a rebuilt level, such as a longer one: only what holds on to the old level goes.
            document = open;
            ground = null;
            lookable = null;
            session.follow(subject.library(), look == null && subject.library() == completed);
        } else if (open == null || document != open) {
            document = open;
            gamePoses = null;
            clipboard.leaveGameArt();
            stood.clear();
            sessions.clear();
            looks.clear();
            lookable = null;
            session = null;
            subject = null;
            look = null;
            ground = null;
            if (open != null) show(null);
        } else session.follow(subject.library(), look == null && subject.library() == completed);
        return session;
    }

    /** What the session edits; null without a project. */
    public SpriteStudioSubject subject() { return subject; }

    private void show(SpriteStudioLook next) {
        look = next;
        subject = next == null ? new Sprites() : next;
        session = sessions.computeIfAbsent(next == null ? "" : next.key(), key -> new SpriteStudioSession(subject, this::levelColors, clipboard));
    }

    /** The project's own sprites. */
    private final class Sprites implements SpriteStudioSubject {
        @Override public String title() { return UiMessages.text("editor.sprite_studio.gallery"); }
        @Override public CreationLibrary library() { return document.creations(); }
        @Override public void publish(CreationLibrary edited) {
            document.setCreations(edited);
            completed = document.creations();
            host.spriteEdited();
        }
    }

    // ------------------------------------------------------------------ looks for what the game already has

    /** A character or object of the game whose look can change. */
    public record Lookable(String key, String name, boolean character) { }

    /** Everything whose look can change in this project, characters first; read once per visit. */
    public List<Lookable> lookables() {
        if (document == null) return List.of();
        if (lookable != null) return lookables;
        lookable = new LinkedHashMap<>();
        for (var part : EditorLooks.subjects(document, host.stockObjects()))
            lookable.computeIfAbsent(part.key(), key -> new ArrayList<>()).add(part);
        var all = lookable.values().stream().map(parts -> new Lookable(parts.getFirst().key(), name(parts.getFirst()), parts.getFirst().character())).toList();
        // Six springs that are all called "Spring" are told apart by what the game calls their pictures.
        return lookables = all.stream().map(each -> all.stream().filter(other -> other.name().equals(each.name())).count() == 1 ? each
                : new Lookable(each.key(), plain(capitalZone(EditorStockObjectPalette.displayName(each.key()))), each.character())).toList();
    }

    private static final Pattern ZONE = Pattern.compile("^[A-Z][a-z]z\\b");
    private static String capitalZone(String name) {
        return ZONE.matcher(name).find() ? name.substring(0, 3).toUpperCase(Locale.ROOT) + name.substring(3) : name;
    }

    /** The ones for Sonic 3 & Knuckles say so in their names, which tells a creator nothing. */
    private static String plain(String name) {
        String rest = name.replaceFirst("^S3k ", "");
        return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
    }

    private static String name(EditorLooks.Subject part) {
        return plain(part.name()).replaceFirst("^(?:[A-Z]{2,3}Z)+\\d? (?=.)", "");
    }

    /** Which things the project draws differently from the game. */
    public Set<String> changedLooks() { return document.looks().entries().keySet(); }

    /** The look that is open; null while the project's own sprites are. */
    public SpriteStudioLook look() { return look; }

    /** Whether a look has been read from the game already; reading a character's takes a moment. */
    public boolean read(String key) { return looks.containsKey(key); }

    /** The look of one thing from {@link #lookables}, whether or not it has been changed. */
    public SpriteStudioLook look(String key) {
        return looks.computeIfAbsent(key, wanted -> new SpriteStudioLook(() -> document,
                lookables().stream().filter(each -> each.key().equals(wanted)).findFirst().orElseThrow().name(), lookable.get(wanted)));
    }

    /** Opens the look of one thing from {@link #lookables} in the session. */
    public void openLook(String key) { putDown(); direct = false; show(look(key)); }

    /** Goes back to the project's own sprites. */
    public void openSprites() { putDown(); direct = false; show(null); }

    /** Opens one picture of what is open; a look may have it in another chapter. */
    public void open(String id) {
        if (look != null && session.library().find(id) == null) {
            putDown();
            look.turnTo(id);
            session.follow(look.library(), true);
        }
        session.open(id);
    }

    private void putDown() { session.settle(); session.endChange(); }

    /** Whether {@link #activateLooks} would open this thing's own look. */
    public boolean hasLook(ObjectSpawn spawn) { return session() != null && lookOf(spawn) != null; }

    /** What this thing in the level is drawn with, if that can change. */
    private Lookable lookOf(ObjectSpawn spawn) {
        if (spawn == null || spawn.objectKey() != null || host.stockObjects() == null) return null;
        for (var part : host.stockObjects().preview(spawn).parts())
            for (var each : lookables()) if (each.key().equals(part.artKey())) return each;
        return null;
    }

    private int[] levelColors(int line) {
        Palette palette = host.levelPalette(line);
        if (palette == null) return SpriteStudioPalettes.Preset.TOYBOX.words();
        int[] words = new int[CreationPalette.SIZE];
        for (int i = 1; i < words.length; i++) {
            Palette.Color color = palette.getColor(i);
            words[i] = CreationPalette.nearest((color.r & 255) << 16 | (color.g & 255) << 8 | color.b & 255);
        }
        return words;
    }

    // ------------------------------------------------------------------ sprites that stand in the level

    /** How many copies of a sprite stand in the level. */
    public int placed(String id) { return document == null ? 0 : document.placedCreations(id); }

    /** Whether a copy in the level is locked, which a question about deleting them should say. */
    public boolean locked(String id) {
        if (document == null) return false;
        var locked = document.shelf().locked().objects();
        return document.creationPlacements(id).stream().anyMatch(spawn -> locked.contains(spawn.layoutIndex()));
    }

    /** The sprites that stand in the level and would be gone with {@code target}, such as after an undo. */
    public List<CreationDefinition> stranded(CreationLibrary target) {
        return target == null ? List.of() : session.library().creations().stream()
                .filter(creation -> target.find(creation.id()) == null && placed(creation.id()) > 0).toList();
    }

    /** Takes a sprite out of the level before it is deleted. */
    public void removeFromLevel(String id) {
        List<ObjectSpawn> standing = document.creationPlacements(id);
        if (standing.isEmpty()) return;
        host.execute(document.removePlacedCreations(id));
        stood.put(id, standing);
    }

    public void undo() { session.undo(); returnToLevel(); }

    public void redo() { session.redo(); returnToLevel(); }

    private void returnToLevel() {
        stood.entrySet().removeIf(entry -> {
            if (session.library().find(entry.getKey()) == null) return false;
            // The level's own undo may already have put them back.
            if (placed(entry.getKey()) == 0) host.execute(document.returnPlacedCreations(entry.getValue()));
            return true;
        });
    }

    // ------------------------------------------------------------------ the way in and out

    /**
     * Makes a project from the level on screen and carries on with the first sprite, which {@code carryOn} then hears.
     * The creator may be asked something first, and may go back to the level instead.
     */
    public void makeProject(Consumer<Adoption> carryOn) {
        host.finishPendingEdits();
        active = false;
        host.makeProject(made -> {
            if (made == Adoption.NONE) return;
            // A fresh level has other ground than the one that was pointed at; its own begins at its start.
            if (made == Adoption.FRESH && spot != null) spot = new int[] {host.document().metadata().startX() + 96, host.document().metadata().startY(), 0};
            enter();
            carryOn.accept(made);
        });
    }

    /** Leaves the studio with the open creation ready to place in the level. */
    public void placeInLevel() {
        if (session == null || session.creation() == null) return;
        String id = session.creation().id();
        deactivate();
        host.selectBrush(id);
    }

    /** Takes a file dropped on the window while the studio is open; false when it is not for the studio. */
    public boolean drop(List<Path> files) {
        if (!active || spot != null || host.document() == null || files.size() != 1 || !SpriteStudioFiles.readable(files.getFirst())) return false;
        dropped = files.getFirst();
        return true;
    }

    /** The dropped file, once. */
    public Path takeDropped() {
        Path file = dropped;
        dropped = null;
        return file;
    }
}
