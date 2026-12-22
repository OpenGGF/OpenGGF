package com.openggf.stageplay;

import com.openggf.stageplay.StageplayDocument.Facing;
import com.openggf.stageplay.StageplayDocument.Interpolation;
import com.openggf.stageplay.StageplayDocument.ObjectKey;
import com.openggf.stageplay.StageplayDocument.ObjectMode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Picture props and holds, carried beside a {@link StageplayDocument} rather than inside it so the
 * document's public record shape is unchanged. Not Mod API: creators reach props through scene
 * files ({@code props} / {@code holds} in a {@code .stageplay} or screenplay), loaded by asset path.
 *
 * <p>A <em>prop</em> is a creator picture (a still PNG or a sheet of equal frames) keyed in the world
 * like a Posed object. A <em>hold</em> makes an item (a prop or a Held/Posed object role) follow a
 * holder (a player or object role) from its frame, at an offset authored for a holder facing right;
 * a later hold hands the item over, and a hold with no holder drops it where it is.
 */
public record StageplayStaging(List<Prop> props, List<Hold> holds) {
    public static final StageplayStaging EMPTY = new StageplayStaging(List.of(), List.of());
    public static final int MAX_PROPS = 256;
    public static final int MAX_HOLDS = 4096;
    public static final int MAX_FRAME_SIZE = 256;
    private static final int MAX_KEYS = 100_000;
    private static final double MAX_COORDINATE = 1_048_576;
    private static final double MAX_OFFSET = 4096;

    public StageplayStaging {
        props = bounded(props, MAX_PROPS, "props");
        holds = bounded(holds, MAX_HOLDS, "holds");
        Set<String> ids = new HashSet<>();
        int keys = 0;
        for (var prop : props) {
            require(ids.add(prop.id()), "Duplicate id: " + prop.id());
            keys += prop.keys().size();
        }
        require(keys <= MAX_KEYS, "Props have too many keys");
        int previous = -1;
        for (var hold : holds) {
            require(ids.add(hold.id()), "Duplicate id: " + hold.id());
            require(hold.frame() >= previous, "Holds must be in frame order");
            previous = hold.frame();
        }
        Map<String, Integer> lastFrame = new HashMap<>();
        for (var hold : holds) {
            Integer before = lastFrame.put(hold.item(), hold.frame());
            require(before == null || before < hold.frame(),
                    "Two holds of " + hold.item() + " share frame " + hold.frame() + " (" + hold.id() + ")");
        }
    }

    public boolean isEmpty() { return props.isEmpty() && holds.isEmpty(); }

    public StageplayStaging withProps(List<Prop> value) { return new StageplayStaging(value, holds); }
    public StageplayStaging withHolds(List<Hold> value) { return new StageplayStaging(props, value); }

    public Prop prop(String id) {
        for (var prop : props) if (prop.id().equals(id)) return prop;
        return null;
    }

    /** Holds of one item, in frame order. */
    public List<Hold> holdsOf(String item) {
        return holds.stream().filter(hold -> hold.item().equals(item)).toList();
    }

    /** The hold in force for {@code item} at {@code frame}, or {@code null} when it was never held. */
    public Hold holdAt(String item, int frame) {
        Hold result = null;
        for (var hold : holds) {
            if (hold.frame() > frame) break;
            if (hold.item().equals(item)) result = hold;
        }
        return result;
    }

    /** Every picture this staging reads, once each, in stable order. */
    public List<String> picturePaths() {
        var paths = new java.util.LinkedHashSet<String>();
        for (var prop : props) paths.add(prop.picture());
        return List.copyOf(paths);
    }

    /**
     * Checks references against the scene: ids are unique across both, every key and hold lies
     * inside the scene, items and holders exist, holders are never items themselves, and an object
     * role is never Live while it is held.
     */
    public void validate(StageplayDocument document) {
        validate(document, frame -> "frame " + frame);
    }

    /**
     * As {@link #validate(StageplayDocument)}; {@code where} names a scene frame in messages (the
     * screenplay compiler names the shot and its local frame).
     */
    public void validate(StageplayDocument document, java.util.function.IntFunction<String> where) {
        Set<String> documentIds = new HashSet<>();
        Set<String> players = new HashSet<>();
        Map<String, StageplayDocument.ObjectActor> objects = new HashMap<>();
        for (var actor : document.actors()) { documentIds.add(actor.id()); players.add(actor.id()); }
        for (var actor : document.objectActors()) { documentIds.add(actor.id()); objects.put(actor.id(), actor); }
        document.captions().forEach(v -> documentIds.add(v.id()));
        document.audio().forEach(v -> documentIds.add(v.id()));
        document.cameraEffects().forEach(v -> documentIds.add(v.id()));
        document.sceneChanges().forEach(v -> documentIds.add(v.id()));
        document.dialogue().forEach(v -> documentIds.add(v.id()));
        document.worldCommands().forEach(v -> documentIds.add(v.id()));
        document.inputTracks().forEach(v -> documentIds.add(v.id()));
        for (var track : document.puppets()) track.commands().forEach(v -> documentIds.add(v.id()));
        for (var actor : document.objectActors()) actor.commands().forEach(v -> documentIds.add(v.id()));
        for (var prop : props) {
            require(!documentIds.contains(prop.id()), "Prop " + prop.id() + " reuses the id of another scene item");
            require(prop.keys().getLast().frame() < document.durationFrames(),
                    "Prop " + prop.id() + " has a key after the scene ends (" + where.apply(prop.keys().getLast().frame()) + ")");
        }
        Set<String> items = new HashSet<>();
        for (var hold : holds) {
            require(!documentIds.contains(hold.id()), "Hold " + hold.id() + " reuses the id of another scene item");
            require(hold.frame() < document.durationFrames(), "Hold " + hold.id() + " starts after the scene ends");
            require(prop(hold.item()) != null || objects.containsKey(hold.item()), where.apply(hold.frame())
                    + ": hold item " + hold.item() + " is not a prop or object role");
            items.add(hold.item());
        }
        for (var hold : holds) {
            if (hold.holder().isEmpty()) continue;
            require(players.contains(hold.holder()) || objects.containsKey(hold.holder()), where.apply(hold.frame())
                    + ": holder " + hold.holder() + " is not a player or object role");
            require(!items.contains(hold.holder()), where.apply(hold.frame()) + ": " + hold.holder()
                    + " is held elsewhere in the scene, so it cannot hold " + hold.item());
        }
        // A held object role is directed, never Live: its own behaviour would fight the holder.
        for (var item : items) {
            var actor = objects.get(item);
            if (actor == null) continue;
            var itemHolds = holdsOf(item);
            for (int i = 0; i < itemHolds.size(); i++) {
                var hold = itemHolds.get(i);
                if (hold.holder().isEmpty()) continue;
                int end = i + 1 < itemHolds.size() ? itemHolds.get(i + 1).frame() : document.durationFrames();
                ObjectKey inForce = null;
                for (var key : actor.keys()) {
                    if (key.frame() <= hold.frame()) inForce = key;
                    else if (key.frame() < end) require(!key.visible() || key.mode() != ObjectMode.FREE,
                            where.apply(key.frame()) + ": object " + item + " turns Live while " + hold.holder()
                                    + " holds it; keep it Held or Posed until a drop");
                }
                require(inForce == null || !inForce.visible() || inForce.mode() != ObjectMode.FREE,
                        where.apply(hold.frame()) + ": object " + item + " is Live when " + hold.holder()
                                + " takes it; give it a Held or Posed key at or before the hold");
            }
        }
    }

    /** A creator picture: one PNG, cut into equal frames read left to right, top to bottom. */
    public record Prop(String id, String name, String picture, int frameWidth, int frameHeight,
                       int originX, int originY, int frameDelay, int bucket, boolean highPriority,
                       List<PropKey> keys) {
        public Prop {
            id = identifier(id);
            name = label(name, "prop name");
            picture = pngPath(picture);
            range(frameWidth, 1, MAX_FRAME_SIZE, "prop frameWidth");
            range(frameHeight, 1, MAX_FRAME_SIZE, "prop frameHeight");
            range(originX, -1024, 1024, "prop originX");
            range(originY, -1024, 1024, "prop originY");
            range(frameDelay, 1, 128, "prop frameDelay");
            range(bucket, 0, 7, "prop bucket");
            keys = bounded(keys, MAX_KEYS, "prop keys");
            require(!keys.isEmpty() && keys.getFirst().frame() == 0, "Prop keys must start at frame zero: " + id);
            int previous = -1;
            for (var key : keys) {
                require(key.frame() > previous, "Prop keys must be strictly ascending: " + id);
                previous = key.frame();
            }
        }

        public Prop withKeys(List<PropKey> value) {
            return new Prop(id, name, picture, frameWidth, frameHeight, originX, originY, frameDelay, bucket,
                    highPriority, value);
        }
    }

    /** {@code pose} -1 loops every frame of the picture at {@code frameDelay}; 0 or more holds that frame. */
    public record PropKey(int frame, double x, double y, Facing facing, boolean visible, int pose,
                          Interpolation interpolation) {
        public PropKey {
            range(frame, 0, StageplayDocument.MAX_DURATION_FRAMES - 1, "prop key frame");
            coordinate(x, "prop x"); coordinate(y, "prop y");
            require(facing != null && interpolation != null, "Prop key facing and interpolation are required");
            range(pose, -1, 1023, "prop pose");
        }
    }

    public enum HoldLayer { FRONT, BEHIND }

    /** From {@code frame}, {@code holder} carries {@code item}; an empty holder drops it in place. */
    public record Hold(String id, int frame, String item, String holder, double offsetX, double offsetY,
                       HoldLayer layer) {
        public Hold {
            id = identifier(id);
            range(frame, 0, StageplayDocument.MAX_DURATION_FRAMES - 1, "hold frame");
            item = identifier(item);
            require(holder != null, "Hold holder is required (empty drops the item)");
            if (!holder.isEmpty()) holder = identifier(holder);
            require(!holder.equals(item), "An item cannot hold itself: " + item);
            require(Double.isFinite(offsetX) && Math.abs(offsetX) <= MAX_OFFSET
                    && Double.isFinite(offsetY) && Math.abs(offsetY) <= MAX_OFFSET, "Hold offset is out of range");
            require(layer != null, "Hold layer is required");
            if (holder.isEmpty()) require(offsetX == 0 && offsetY == 0 && layer == HoldLayer.FRONT,
                    "A drop has no offset or layer");
        }

        public static Hold drop(String id, int frame, String item) {
            return new Hold(id, frame, item, "", 0, 0, HoldLayer.FRONT);
        }
    }

    private static <T> List<T> bounded(List<T> values, int maximum, String field) {
        require(values != null && values.size() <= maximum, field + " is missing or exceeds " + maximum);
        require(values.stream().noneMatch(value -> value == null), field + " contains null");
        return List.copyOf(values);
    }

    private static String identifier(String value) {
        require(value != null && value.length() <= 64 && value.matches("[A-Za-z0-9][A-Za-z0-9._-]*"),
                "Ids must contain 1-64 letters, digits, dots, underscores or hyphens");
        return value;
    }

    private static String label(String value, String field) {
        require(value != null && !value.isBlank() && value.length() <= 256
                && value.chars().noneMatch(Character::isISOControl), field + " must contain 1-256 printable characters");
        return value;
    }

    private static String pngPath(String value) {
        require(value != null && !value.isEmpty() && value.length() <= 1024, "prop picture is missing or too long");
        require(!value.startsWith("/") && !value.contains("\\") && !value.contains(":")
                && value.chars().noneMatch(Character::isISOControl), "prop picture must be a safe portable relative path");
        for (String component : value.split("/", -1))
            require(!component.isEmpty() && !component.equals(".") && !component.equals("..")
                    && !component.endsWith(".") && !component.endsWith(" "), "prop picture contains an unsafe path component");
        require(value.toLowerCase(Locale.ROOT).endsWith(".png"), "prop picture must reference a PNG file");
        return value;
    }

    private static void coordinate(double value, String field) {
        require(Double.isFinite(value) && Math.abs(value) <= MAX_COORDINATE, field + " is out of range");
    }

    private static void range(int value, int minimum, int maximum, String field) {
        require(value >= minimum && value <= maximum, field + " is out of range");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }

    /**
     * The staging after a document edit: holds naming a cast member or object role the document no
     * longer has, and prop keys or holds past its end, are dropped. Everything else is kept unchanged.
     */
    public StageplayStaging reconciledWith(StageplayDocument document) {
        Set<String> players = new HashSet<>(), objects = new HashSet<>();
        document.actors().forEach(actor -> players.add(actor.id()));
        document.objectActors().forEach(actor -> objects.add(actor.id()));
        int end = document.durationFrames();
        var keptProps = new ArrayList<Prop>();
        Set<String> propIds = new HashSet<>();
        for (var prop : props) {
            propIds.add(prop.id());
            var keys = prop.keys().stream().filter(key -> key.frame() < end).toList();
            keptProps.add(keys.size() == prop.keys().size() ? prop : prop.withKeys(keys));
        }
        var keptHolds = new ArrayList<Hold>();
        for (var hold : holds) {
            boolean item = propIds.contains(hold.item()) || objects.contains(hold.item());
            boolean holder = hold.holder().isEmpty() || players.contains(hold.holder()) || objects.contains(hold.holder());
            if (hold.frame() < end && item && holder) keptHolds.add(hold);
        }
        if (keptProps.equals(props) && keptHolds.equals(holds)) return this;
        return new StageplayStaging(keptProps, keptHolds);
    }

    /** Helper for callers that rebuild holds after renaming or removing a cast member. */
    public StageplayStaging withoutReferencesTo(String id) {
        var keptProps = new ArrayList<Prop>();
        for (var prop : props) if (!prop.id().equals(id)) keptProps.add(prop);
        var keptHolds = new ArrayList<Hold>();
        for (var hold : holds) if (!hold.item().equals(id) && !hold.holder().equals(id)) keptHolds.add(hold);
        return new StageplayStaging(keptProps, keptHolds);
    }
}
