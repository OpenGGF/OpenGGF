package com.openggf.editor.stageplay;

import com.openggf.editor.project.EditorProjectMenu;
import com.openggf.game.MenuTextEditor;
import com.openggf.i18n.UiMessages;
import com.openggf.stageplay.StageplayController;
import com.openggf.stageplay.StageplayDocument.Facing;
import com.openggf.stageplay.StageplayDocument.Interpolation;
import com.openggf.stageplay.StageplayScene;
import com.openggf.stageplay.StageplayStaging;
import com.openggf.stageplay.StageplayStaging.Hold;
import com.openggf.stageplay.StageplayStaging.HoldLayer;
import com.openggf.stageplay.StageplayStaging.Prop;
import com.openggf.stageplay.StageplayStaging.PropKey;
import com.openggf.stageplay.StageplayTimeline;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Picture props and holds in the shared editor menu: add a picture, then hold, hand over or drop it
 * at the playhead. Every apply is one undo step through the controller's scene edit.
 */
final class StageplayPropAuthoring {
    private static final long MAX_PICTURE_BYTES = 32L * 1024 * 1024;
    private final EditorProjectMenu menu;
    private final StageplayController controller;
    private final Consumer<UnaryOperator<StageplayScene>> edit;
    private final Supplier<Path> assetRoot;

    StageplayPropAuthoring(EditorProjectMenu menu, StageplayController controller,
                           Consumer<UnaryOperator<StageplayScene>> edit, Supplier<Path> assetRoot) {
        this.menu = menu; this.controller = controller; this.edit = edit; this.assetRoot = assetRoot;
    }

    void show() {
        var staging = controller.staging();
        var actions = new ArrayList<EditorProjectMenu.Action>();
        actions.add(StageplayMenuPresentation.action(UiMessages.text("editor.stageplay_props.add_picture_prop"),
                UiMessages.text("editor.stageplay_props.add_picture_prop"), true, () -> propForm(null)));
        for (var prop : staging.props()) actions.add(new EditorProjectMenu.Action(prop.name(),
                UiMessages.text("editor.stageplay_props.prop_note", Map.of("picture", prop.picture(),
                        "holder", holderAt(prop.id(), controller.frame()))), () -> propMenu(prop)));
        if (!staging.holds().isEmpty()) actions.add(new EditorProjectMenu.Action(UiMessages.text("editor.stageplay_props.holds"),
                UiMessages.text("editor.stageplay_props.holds_note", Map.of("count", String.valueOf(staging.holds().size()))), this::holdsMenu));
        menu.showActions(UiMessages.text("editor.stageplay_props.title"), actions);
        hint(staging.props().isEmpty() ? UiMessages.text("editor.stageplay_props.empty")
                : UiMessages.text("editor.stageplay_props.subtitle"));
    }

    private void propMenu(Prop prop) {
        int frame = controller.frame();
        var actions = new ArrayList<EditorProjectMenu.Action>();
        actions.add(StageplayMenuPresentation.action(UiMessages.text("editor.stageplay_props.hold"), UiMessages.text("editor.stageplay_props.hold"),
                true, () -> holdForm(prop.id())));
        // Only a carried prop can be let go; a drop on a free or dropped prop would do nothing.
        var current = controller.staging().holdAt(prop.id(), frame);
        if (current != null && !current.holder().isEmpty())
            actions.add(new EditorProjectMenu.Action(UiMessages.text("editor.stageplay_props.drop"),
                    UiMessages.text("editor.stageplay_props.drop_note", Map.of("frame", String.valueOf(frame))), () -> drop(prop.id(), frame)));
        actions.add(new EditorProjectMenu.Action(UiMessages.text("editor.stageplay_props.edit"), () -> propForm(prop)));
        actions.add(new EditorProjectMenu.Action(UiMessages.text("editor.stageplay_props.remove"),
                UiMessages.text("editor.stageplay_props.remove_note"), () -> {
            apply(scene -> scene.withStaging(scene.staging().withoutReferencesTo(prop.id())));
            show();
        }));
        actions.add(new EditorProjectMenu.Action(UiMessages.text("editor.stageplay_props.back"), this::show));
        menu.showActions(prop.name(), actions);
        hint(UiMessages.text("editor.stageplay_props.prop_subtitle", Map.of("frame", String.valueOf(frame),
                "holder", holderAt(prop.id(), frame))));
    }

    /** Adds or edits a prop. A new prop starts at the camera's centre at frame 0. */
    private void propForm(Prop old) {
        var document = controller.document();
        var camera = StageplayTimeline.sample(document, 0).camera();
        double x = old == null ? Math.round(camera.x() + document.width() / 2.0) : old.keys().getFirst().x();
        double y = old == null ? Math.round(camera.y() + document.height() / 2.0) : old.keys().getFirst().y();
        menu.showForm(old == null ? UiMessages.text("editor.stageplay_props.add_picture_prop") : old.name(), List.of(
                field("name", UiMessages.text("editor.stageplay_props.name"), old == null ? UiMessages.text("editor.stageplay_props.default_name") : old.name()),
                new EditorProjectMenu.Field("picture", UiMessages.text("editor.stageplay_props.picture"),
                        old == null ? "" : old.picture(), MenuTextEditor.Mode.PATH),
                field("frameWidth", UiMessages.text("editor.stageplay_props.frame_width"), old == null ? "" : Integer.toString(old.frameWidth())),
                field("frameHeight", UiMessages.text("editor.stageplay_props.frame_height"), old == null ? "" : Integer.toString(old.frameHeight())),
                field("originX", UiMessages.text("editor.stageplay_props.origin_x"), old == null ? "" : Integer.toString(old.originX())),
                field("originY", UiMessages.text("editor.stageplay_props.origin_y"), old == null ? "" : Integer.toString(old.originY())),
                number("x", UiMessages.text("editor.stageplay_props.x"), x), number("y", UiMessages.text("editor.stageplay_props.y"), y)),
                old == null ? UiMessages.text("editor.stageplay_props.add") : UiMessages.text("editor.stageplay_props.apply"), values -> {
            String picture = relativePicture(values.get("picture"));
            var first = old == null ? new PropKey(0, 0, 0, Facing.RIGHT, true, -1, Interpolation.HOLD) : old.keys().getFirst();
            var keys = new ArrayList<>(old == null ? List.of() : old.keys());
            if (!keys.isEmpty()) keys.removeFirst();
            keys.addFirst(new PropKey(0, decimal(values, "x"), decimal(values, "y"), first.facing(), first.visible(),
                    first.pose(), first.interpolation()));
            // Blank frame size is the whole picture; a blank origin is the frame's centre.
            var size = pictureSize(picture);
            int frameWidth = blank(values, "frameWidth") ? size.width() : integer(values, "frameWidth");
            int frameHeight = blank(values, "frameHeight") ? size.height() : integer(values, "frameHeight");
            var prop = new Prop(old == null ? nextId("prop") : old.id(), values.get("name"), picture, frameWidth, frameHeight,
                    blank(values, "originX") ? frameWidth / 2 : integer(values, "originX"),
                    blank(values, "originY") ? frameHeight / 2 : integer(values, "originY"), old == null ? 8 : old.frameDelay(), old == null ? 3 : old.bucket(),
                    old != null && old.highPriority(), keys);
            checkPicture(prop);
            apply(scene -> {
                var props = new ArrayList<>(scene.staging().props());
                // An edit keeps the prop's place in the list; a new prop goes last.
                int index = -1;
                for (int i = 0; i < props.size(); i++) if (props.get(i).id().equals(prop.id())) index = i;
                if (index < 0) props.add(prop); else props.set(index, prop);
                return scene.withStaging(scene.staging().withProps(props));
            });
            propMenu(prop);
        });
    }

    /** Hold or hand over at the playhead; the holder choice lists players, then object roles. */
    private void holdForm(String item) {
        int frame = controller.frame();
        var document = controller.document();
        var holders = new ArrayList<String>();
        var labels = new LinkedHashMap<String, String>();
        for (var actor : document.actors()) { holders.add(actor.id()); labels.put(actor.id(), actor.name()); }
        for (var actor : document.objectActors()) if (!actor.id().equals(item)) {
            holders.add(actor.id()); labels.put(actor.id(), actor.name());
        }
        if (holders.isEmpty()) throw new IllegalArgumentException(UiMessages.text("editor.stageplay_props.no_holders"));
        var current = controller.staging().holdAt(item, frame);
        String selected = controller.selectedActorId();
        String holder = current != null && !current.holder().isEmpty() ? current.holder()
                : holders.contains(selected) ? selected : holders.getFirst();
        var layers = List.of(HoldLayer.FRONT.name(), HoldLayer.BEHIND.name());
        menu.showForm(UiMessages.text("editor.stageplay_props.hold_title", Map.of("frame", String.valueOf(frame))), List.of(
                new EditorProjectMenu.Field("holder", UiMessages.text("editor.stageplay_props.holder"), holder, holders),
                number("offsetX", UiMessages.text("editor.stageplay_props.offset_x"), current == null ? 0 : current.offsetX()),
                number("offsetY", UiMessages.text("editor.stageplay_props.offset_y"), current == null ? 0 : current.offsetY()),
                new EditorProjectMenu.Field("layer", UiMessages.text("editor.stageplay_props.layer"),
                        current == null ? HoldLayer.FRONT.name() : current.layer().name(), layers)),
                UiMessages.text("editor.stageplay_props.apply_hold"), values -> {
            var hold = new Hold(nextId("hold"), frame, item, values.get("holder"), decimal(values, "offsetX"),
                    decimal(values, "offsetY"), HoldLayer.valueOf(values.get("layer")));
            apply(scene -> scene.withStaging(withHold(scene.staging(), hold)));
            show();
        });
        menu.configureField("holder", UiMessages.text("editor.stageplay_props.holder"), holders, labels);
        menu.configureField("layer", UiMessages.text("editor.stageplay_props.layer"), layers, Map.of(
                HoldLayer.FRONT.name(), UiMessages.text("editor.stageplay_props.layer_front"),
                HoldLayer.BEHIND.name(), UiMessages.text("editor.stageplay_props.layer_behind")));
    }

    private void drop(String item, int frame) {
        apply(scene -> scene.withStaging(withHold(scene.staging(), Hold.drop(nextId("drop"), frame, item))));
        show();
    }

    private void holdsMenu() {
        var actions = new ArrayList<EditorProjectMenu.Action>();
        for (var hold : controller.staging().holds()) {
            String frame = String.valueOf(hold.frame());
            String row = hold.holder().isEmpty()
                    ? UiMessages.text("editor.stageplay_props.drop_row", Map.of("frame", frame, "item", name(hold.item())))
                    : UiMessages.text("editor.stageplay_props.hold_row",
                            Map.of("frame", frame, "item", name(hold.item()), "holder", name(hold.holder())));
            actions.add(new EditorProjectMenu.Action(row,
                    UiMessages.text("editor.stageplay_props.remove_hold_note"), () -> {
                apply(scene -> scene.withStaging(scene.staging().withHolds(scene.staging().holds().stream()
                        .filter(h -> !h.id().equals(hold.id())).toList())));
                holdsMenu();
            }));
        }
        actions.add(new EditorProjectMenu.Action(UiMessages.text("editor.stageplay_props.back"), this::show));
        menu.showActions(UiMessages.text("editor.stageplay_props.holds"), actions);
        hint(UiMessages.text("editor.stageplay_props.holds_help"));
    }

    /** Every apply is checked against the whole scene, so a bad hold reports in the form instead of at playback. */
    private void apply(UnaryOperator<StageplayScene> operation) {
        edit.accept(scene -> {
            var next = operation.apply(scene);
            next.staging().validate(next.document());
            return next;
        });
    }

    /** One hold per item and frame: a new hold replaces the one already there, and holds stay in frame order. */
    static StageplayStaging withHold(StageplayStaging staging, Hold hold) {
        var holds = new ArrayList<>(staging.holds());
        holds.removeIf(h -> h.item().equals(hold.item()) && h.frame() == hold.frame());
        holds.add(hold);
        holds.sort(Comparator.comparingInt(Hold::frame));
        return staging.withHolds(holds);
    }

    private String holderAt(String item, int frame) {
        var hold = controller.staging().holdAt(item, frame);
        return hold == null ? UiMessages.text("editor.stageplay_props.free")
                : hold.holder().isEmpty() ? UiMessages.text("editor.stageplay_props.dropped") : name(hold.holder());
    }

    private String name(String id) {
        var document = controller.document();
        for (var actor : document.actors()) if (actor.id().equals(id)) return actor.name();
        for (var actor : document.objectActors()) if (actor.id().equals(id)) return actor.name();
        var prop = controller.staging().prop(id);
        return prop == null ? id : prop.name();
    }

    /** Pictures are stored relative to the scene's folder; an absolute path inside it is accepted. */
    private String relativePicture(String value) {
        Path root = assetRoot.get();
        Path path = Path.of(value.strip());
        if (path.isAbsolute()) {
            path = path.normalize();
            if (!path.startsWith(root)) throw new IllegalArgumentException(UiMessages.text("editor.stageplay_props.picture_outside"));
            path = root.relativize(path);
        }
        return path.toString().replace('\\', '/');
    }

    private void checkPicture(Prop prop) {
        try {
            com.openggf.stageplay.runtime.StageplayPropArt.decode(prop, pictureBytes(prop.picture()));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid.getMessage(), invalid);
        }
    }

    private com.openggf.stageplay.runtime.StageplayPropArt.Size pictureSize(String picture) {
        try {
            return com.openggf.stageplay.runtime.StageplayPropArt.size(pictureBytes(picture));
        } catch (IOException invalid) {
            throw new IllegalArgumentException(invalid.getMessage(), invalid);
        }
    }

    private byte[] pictureBytes(String picture) throws IOException {
        Path file = assetRoot.get().resolve(picture).normalize();
        if (picture.isBlank() || !file.startsWith(assetRoot.get()) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                || Files.size(file) > MAX_PICTURE_BYTES)
            throw new IOException(UiMessages.text("editor.stageplay_props.picture_missing", Map.of("picture", picture)));
        return Files.readAllBytes(file);
    }

    private static boolean blank(Map<String, String> values, String key) { return values.get(key).isBlank(); }

    private String nextId(String prefix) {
        return StageplayWorkspace.nextId(prefix, controller.document(), controller.staging());
    }


    /** The page's hint line, after the shared presentation has set its default. */
    private void hint(String value) {
        menu.setHelp(value, UiMessages.text("editor.stageplay.presentation.action_details", Map.of("title", menu.title())));
    }

    private static EditorProjectMenu.Field field(String key, String label, String value) {
        return new EditorProjectMenu.Field(key, label, value, MenuTextEditor.Mode.TEXT);
    }

    private static EditorProjectMenu.Field number(String key, String label, Number value) {
        String shown = value instanceof Double d && d == Math.rint(d) ? Long.toString(d.longValue()) : value.toString();
        return field(key, label, shown);
    }

    /** Errors name the field as the form shows it, not its internal key. */
    private static String label(String key) {
        return switch (key) {
            case "frameWidth" -> UiMessages.text("editor.stageplay_props.frame_width");
            case "frameHeight" -> UiMessages.text("editor.stageplay_props.frame_height");
            case "originX" -> UiMessages.text("editor.stageplay_props.origin_x");
            case "originY" -> UiMessages.text("editor.stageplay_props.origin_y");
            case "x" -> UiMessages.text("editor.stageplay_props.x");
            case "y" -> UiMessages.text("editor.stageplay_props.y");
            case "offsetX" -> UiMessages.text("editor.stageplay_props.offset_x");
            case "offsetY" -> UiMessages.text("editor.stageplay_props.offset_y");
            default -> key;
        };
    }

    private static int integer(Map<String, String> values, String key) {
        try { return Integer.parseInt(values.get(key).strip()); }
        catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(UiMessages.text("editor.stageplay_props.whole_number", Map.of("field", label(key))));
        }
    }

    private static double decimal(Map<String, String> values, String key) {
        try { return Double.parseDouble(values.get(key).strip()); }
        catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(UiMessages.text("editor.stageplay_props.number", Map.of("field", label(key))));
        }
    }
}
