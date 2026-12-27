package com.openggf.editor.project;

import com.openggf.i18n.UiMessages;
import com.openggf.editor.EditorLabels;
import java.util.Map;


import com.openggf.control.InputHandler;
import com.openggf.editor.FileDialogs;
import com.openggf.control.MenuInput;
import com.openggf.game.MenuDetailsScreen;
import com.openggf.game.MenuChrome;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.game.MenuFeedback;
import com.openggf.game.MenuStyle;
import com.openggf.game.MenuTextEditor;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Modal project commands and forms, sharing the host's keyboard/controller text editor. */
public final class EditorProjectMenu {
    /** Engine-owned presentation intent; display wording is never used to identify a menu. */
    public enum PresentationKind {
        DEFAULT, ADD_ACTOR, ACTOR_PROPERTIES, ADD_OBJECT, OBJECT_PROPERTIES,
        ACTOR_POSITION, ACTOR_VISIBILITY, REVEAL_TIMING, OPEN_SCENE, SAVE_SCENE,
        IMPORT_SCREENPLAY, EXPORT_SCREENPLAY, NATIVE_HOVER, NATIVE_FLY_TO, NATIVE_GLIDE_TO,
        NATIVE_WAIT, NATIVE_RELEASE, NATIVE_CROUCH, NATIVE_ROLL, NATIVE_LOOK_UP, NATIVE_SPINDASH, NATIVE_FACE_LEFT, NATIVE_FACE_RIGHT,
        FLOOR_PLACEMENTS, ROUTE_RESULT, DIRECT_ACTOR, CAMERA_KEYS, OBJECT_LIBRARY,
        LOADED_OBJECTS, OBJECT_PARTS, DIALOGUE_STYLES, DIALOGUE_TYPING, APPEARANCE_LIMITS,
        FLOOR_REFUSAL, PART_KEYS, OBJECT_MOVES, OBJECT_CAST, SCENE_CHANGES,
        CAMERA_SHAKE, CAPTION_LINES, OBJECT_KEYS, PART_OVERRIDES, CHOOSE_TYPER,
        CHOOSE_STYLE, OBJECT_PART
    }
    private PresentationKind presentationKind = PresentationKind.DEFAULT;
    public PresentationKind presentationKind() { return presentationKind; }

    /**
     * One command on an action page. {@code note} is its consequence in a few words, written by the
     * caller ("Starts a new level from a game's layout"); it draws as a quieter second line, so an
     * empty note keeps a one-line row (choice lists such as game names need none).
     */
    public record Action(String label, String note, Runnable callback) {
        public Action { Objects.requireNonNull(label); Objects.requireNonNull(note); Objects.requireNonNull(callback); }
        public Action(String label, Runnable callback) { this(label, "", callback); }
    }
    public record Field(String key, String label, String value, MenuTextEditor.Mode mode, int maxLength, List<String> choices) {
        public Field(String key, String label, String value, MenuTextEditor.Mode mode, int maxLength) {
            this(key,label,value,mode,maxLength,List.of());
        }
        public Field(String key, String label, String value, List<String> choices) {
            this(key,label,value,MenuTextEditor.Mode.TEXT,256,choices);
        }
        public Field(String key, String label, String value, MenuTextEditor.Mode mode) {
            this(key, label, value, mode, mode == MenuTextEditor.Mode.PATH ? 4096 : 256);
        }
        public Field {
            choices = List.copyOf(choices);
            if (!choices.isEmpty() && !choices.contains(value)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.choice_default_is_unavailable_1emjbko"));
            Objects.requireNonNull(key); Objects.requireNonNull(label);
            Objects.requireNonNull(value); Objects.requireNonNull(mode);
            if (maxLength < 1 || maxLength > 8192) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.field_length_must_be_1_8192_1iuz815"));
        }
    }

    private String title = UiMessages.text("editor.editor_project_menu.editor_projects_stvulp");
    private String subtitle = "";
    private String help = "";
    private final LinkedHashMap<String, List<String>> sections = new LinkedHashMap<>();
    private final java.util.Set<String> expanded = new java.util.HashSet<>();
    private final Map<String, Map<String, String>> valueLabels = new java.util.HashMap<>();
    private record Row(Field field, String section, String heading, String group) { }
    private final Map<String, String> pairs = new java.util.HashMap<>();
    private final java.util.Set<String> multiline = new java.util.HashSet<>();
    private final LinkedHashMap<String, List<String>> groups = new LinkedHashMap<>();
    private final Map<String, String> sectionSummaries = new java.util.HashMap<>();
    private final Map<String, String> units = new java.util.HashMap<>();
    private long generation;
    private Consumer<EditorProjectMenu> presenter;
    private boolean helpConfigured, suspended;
    private final Map<Integer,String> actionLabels = new java.util.HashMap<>();
    private final Map<Integer,String> actionHeadings = new java.util.HashMap<>();
    private final Map<Integer,String> actionBadges = new java.util.HashMap<>();
    private final Map<String, java.util.function.BiFunction<String, Integer, String>> fieldSteppers = new java.util.HashMap<>();
    private final Map<String, Runnable> fieldActions = new java.util.HashMap<>();
    private int primaryAction = -1;
    public enum Tone { INFO, SUCCESS, WARNING, ERROR }
    private Tone tone = Tone.INFO;
    private String statusLine = "";
    private final Map<String,String> originalLabels = new java.util.HashMap<>();
    public record PositionField(String x, String y, boolean floor, boolean snap) { }
    private final Map<String,PositionField> positions = new java.util.HashMap<>();
    private Consumer<PositionField> positionPick;
    public void onShow(Consumer<EditorProjectMenu> listener) { presenter = listener; }
    public void onPositionPick(Consumer<PositionField> listener) { positionPick = listener; }
    public void setPositionPicker(String x, String y, boolean floor, boolean snap) {
        requireField(x); if (y != null) requireField(y);
        positions.put(x, new PositionField(x, y, floor, snap));
    }
    public boolean canPick(String key) { return positions.containsKey(key) && positionPick != null; }
    public void pick(String key) { if (!canPick(key)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.this_field_has_no_level_picker_1kvv7rv")); try {positionPick.accept(positions.get(key));}catch(RuntimeException failure){report(failure);} }
    public void suspend() { suspended = true; }
    public void resume() { suspended = false; }
    public void setPrimaryAction(int index) { if (index < 0 || index >= actions.size()) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_action_ur384s")); primaryAction = index; }
    public void setActionLabel(int index, String label) { actionLabels.put(index, label); }
    /** Draws a small section heading above action {@code index}. */
    public void setActionHeading(int index, String heading) {
        if (index < 0 || index >= actions.size()) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_action_ur384s"));
        actionHeadings.put(index, Objects.requireNonNull(heading, "heading"));
    }
    /** Draws a compact right-aligned badge tag on action {@code index}. */
    public void setActionBadge(int index, String badge) {
        if (index < 0 || index >= actions.size()) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_action_ur384s"));
        actionBadges.put(index, Objects.requireNonNull(badge, "badge"));
    }
    /** Allows Left/Right keys and gamepad to step a text field's value while keeping Enter for typing. */
    public void setFieldStepper(String key, java.util.function.BiFunction<String, Integer, String> stepper) {
        requireField(key);
        fieldSteppers.put(key, Objects.requireNonNull(stepper, "stepper"));
    }
    /** Makes Enter/click on a form row trigger an immediate action without closing the form. */
    public void setFieldAction(String key, Runnable action) {
        requireField(key);
        fieldActions.put(key, Objects.requireNonNull(action, "action"));
    }
    public List<Action> actionEntries() { return actions; }
    public List<Field> formFields() { return fields; }
    public void setStatusLine(String text, Tone tone) { statusLine = Objects.requireNonNull(text); this.tone = Objects.requireNonNull(tone); }
    public record ActionRow(String label, String note, int index, boolean primary) {
        public ActionRow(String label, int index, boolean primary) { this(label, "", index, primary); }
    }
    public record ActionView(String title, String hint, String help, List<ActionRow> rows, String status, Tone tone, String error) { }
    public ActionView actionView() {
        if (!isOpen() || submit != null || presenter == null) return null;
        var rows = new java.util.ArrayList<ActionRow>();
        for (int i=0;i<actions.size();i++) rows.add(new ActionRow(actionLabels.getOrDefault(i,actions.get(i).label()),actions.get(i).note(),i,i==primaryAction));
        return new ActionView(title,subtitle,help,List.copyOf(rows),statusLine,tone,error);
    }
    public void runAction(int index) { selected=index; activate(); }
    public String detailsText() {
        StringBuilder text = new StringBuilder(subtitle).append("\n\n").append(help);
        if (error != null) text.append("\n\n").append(error);
        if (submit != null) {
            for (Field field : fields) text.append("\n").append(originalLabels.getOrDefault(field.key(), field.label())).append(": ")
                    .append(multiline.contains(field.key()) ? decodePreviewText(values.get(field.key())) : values.get(field.key()))
                    .append("  ").append(units.getOrDefault(field.key(), ""));
            var form = formView();
            if (form != null) for (var group : form.groups()) text.append("\n").append(group.title()).append("\n").append(group.summary());
        } else for (int i = 0; i < actions.size(); i++) {
            var action = actions.get(i);
            text.append("\n").append(actionLabels.getOrDefault(i, action.label()));
            if (!action.note().isEmpty()) text.append(": ").append(action.note());
        }
        return text.toString();
    }
    public void setDetailsContent(MenuDetailsScreen.Content content) { detailsContent=Objects.requireNonNull(content); }
    public void openDetails() { details = new MenuDetailsScreen(detailsContent==null||error!=null?defaultDetails():detailsContent); }
    private MenuDetailsScreen.Content defaultDetails() {
        var sections=new java.util.ArrayList<MenuDetailsScreen.Section>();
        var form=formView();
        if(form!=null) for(var group:form.groups()) sections.add(new MenuDetailsScreen.Section(
                (group.title().isBlank() ? UiMessages.text("editor.editor_project_menu.values_1696zb6") : group.title()),group.fields().stream().map(f->new MenuDetailsScreen.Row(
                        f.field().label(),f.display())).toList(),false));
        else if(submit!=null) sections.add(new MenuDetailsScreen.Section(UiMessages.text("editor.editor_project_menu.values_1696zb6"),fields.stream().map(f->
                new MenuDetailsScreen.Row(f.label(),displayValue(f,values.get(f.key())))).toList(),false));
        var buttons=new java.util.ArrayList<MenuDetailsScreen.Action>();
        if(submit==null && primaryAction>=0) {
            int index=primaryAction;
            buttons.add(new MenuDetailsScreen.Action(actionLabels.getOrDefault(index,actions.get(index).label()),
                    ()->runAction(index),true));
        }
        return new MenuDetailsScreen.Content(title,statusLine,error==null?subtitle:error,
                MenuDetailsScreen.Tone.valueOf(tone.name()),sections,detailsText(),buttons,"");
    }
    public boolean showingDetails() { return details != null; }
    public String helpText() { return help; }

    // The standard HUD is 3x: 36px rows, 18px section gaps and 21px before buttons.
    private static final int ROW_TOP = 44, ROW_HEIGHT = 12, HEADING_GAP = 6, HEADING_HEIGHT = 16,
            BUTTON_GAP = 7, ROW_GAP = 4, BUTTON_HEIGHT = 20;

    /** Immutable presentation shared with desktop chrome; canonical values stay separate from labels. */
    public record FormField(Field field, String value, String display, List<String> optionLabels, String unit,
                            Field partner, String partnerValue, boolean multiline, boolean pickable) { }
    public record FormGroup(String title, List<FormField> fields, boolean advanced, String summary) { }
    public record FormView(String title, String hint, String help, String apply, List<FormGroup> groups, String error) { }
    public long generation() { return generation; }
    /** One presentation row, with both original coordinate values retained by the form. */
    public void setPair(String first, String second, String label) {
        requireField(first); requireField(second);
        if (first.equals(second) || pairs.containsKey(first) || pairs.containsValue(first)
                || pairs.containsKey(second) || pairs.containsValue(second)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.repeated_coordinate_pair_19bngu4"));
        pairs.put(first, second); configureField(first, label);
    }
    public void setMultilinePreview(String key) { requireField(key); multiline.add(key); }
    /** Context stays in the shared form so both frontends use the same Who row. */
    public void addContextField(String key, String label, String value, String display) {
        if (values.containsKey(key)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.repeated_context_field_12a3kn7"));
        var copy = new java.util.ArrayList<>(fields);
        copy.addFirst(new Field(key, label, value, List.of(value)));
        fields = List.copyOf(copy); values.put(key, value); setValueLabels(key, Map.of(value, display));
    }
    public static String coordinate(String value) {
        try { return new java.math.BigDecimal(value).stripTrailingZeros().toPlainString(); }
        catch (NumberFormatException failure) { return value; }
    }
    public static String encodePreviewText(String value) { return value.replace("\\", "\\\\").replace("\n", "\\n"); }
    private static String decodePreviewText(String value) {
        var text = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                char next = value.charAt(i + 1);
                if (next == 'n') { text.append('\n'); i++; continue; }
                if (next == '\\') { text.append('\\'); i++; continue; }
            }
            text.append(c);
        }
        return text.toString();
    }
    public void setTitle(String value) { title = Objects.requireNonNull(value); }
    public void setSubmitLabel(String value) { submitLabel = Objects.requireNonNull(value); }
    public void setUnit(String key, String unit) { requireField(key); units.put(key, Objects.requireNonNull(unit)); }
    public void setSectionSummary(String section, String summary) {
        if (!sections.containsKey(section)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_section_aoxtrj"));
        sectionSummaries.put(section, Objects.requireNonNull(summary));
    }
    public void configureField(String key, String label) {
        var field = requireField(key); configureField(key, label, field.choices(), valueLabels.getOrDefault(key, Map.of()));
    }
    public void configureField(String key, String label, List<String> choices, Map<String,String> labels) {
        var old = requireField(key);
        String currentVal = values.getOrDefault(key, old.value());
        String nextVal = (!choices.isEmpty() && !choices.contains(currentVal)) ? choices.getFirst() : currentVal;
        var copy = new java.util.ArrayList<>(fields);
        copy.set(copy.indexOf(old), new Field(key, label, nextVal, old.mode(), old.maxLength(), choices));
        fields = List.copyOf(copy);
        values.put(key, nextVal);
        setValueLabels(key, labels);
    }
    private Field requireField(String key) {
        return fields.stream().filter(f -> f.key().equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_project_field_u6ow92", Map.of("value0", String.valueOf(key)))));
    }
    public void setGroup(String title, String... keys) {
        if (submit == null || keys.length == 0 || groups.containsKey(title)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.invalid_form_group_7hej9o"));
        var owned = new java.util.HashSet<String>(); groups.values().forEach(owned::addAll); sections.values().forEach(owned::addAll);
        for (String key : keys) if (!owned.add(key)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.repeated_group_field_ty1uvn")); else requireField(key);
        groups.put(Objects.requireNonNull(title), List.of(keys));
    }
    public FormView formView() {
        if (!isOpen() || submit == null || presenter == null && groups.isEmpty() && sections.isEmpty()) return null;
        var result = new java.util.ArrayList<FormGroup>();
        var owned = new java.util.HashSet<String>(); groups.values().forEach(owned::addAll); sections.values().forEach(owned::addAll);
        var common = fields.stream().filter(f -> !owned.contains(f.key()) && !pairs.containsValue(f.key())).map(this::fieldView).toList();
        if (!common.isEmpty()) result.add(new FormGroup("", common, false, ""));
        groups.forEach((name, keys) -> result.add(new FormGroup(name, keys.stream().filter(key -> !pairs.containsValue(key)).map(this::requireField).map(this::fieldView).toList(), false, "")));
        sections.forEach((name, keys) -> result.add(new FormGroup(name, keys.stream().filter(key -> !pairs.containsValue(key)).map(this::requireField).map(this::fieldView).toList(), true, sectionSummary(name))));
        return new FormView(title, subtitle, help, submitLabel, List.copyOf(result), error);
    }
    private FormField fieldView(Field field) {
        String second = pairs.get(field.key());
        String display = second == null ? displayValue(field, values.get(field.key()))
                : coordinate(values.get(field.key())) + ", " + coordinate(values.get(second));
        if (multiline.contains(field.key())) display = decodePreviewText(values.get(field.key()));
        return new FormField(field, values.get(field.key()), display,
                field.choices().stream().map(value -> displayValue(field, value)).toList(), units.getOrDefault(field.key(), ""),
                second == null ? null : requireField(second), second == null ? "" : values.get(second), multiline.contains(field.key()), canPick(field.key()));
    }
    private String sectionSummary(String name) {
        boolean edited = sections.get(name).stream().anyMatch(key -> !values.get(key).equals(requireField(key).value()));
        return (edited ? UiMessages.text("editor.editor_project_menu.custom_settings_1lw21g2") : sectionSummaries.getOrDefault(name, UiMessages.text("editor.project.more_settings")));
    }
    /** Finds a path with the computer's own window where there is one; every other field opens the shared text editor. */
    public void editField(String key) {
        if (requireField(key).mode() == MenuTextEditor.Mode.PATH && ask(fileRequest(key), path -> setValue(key, fileValue(key, path)),
                why -> { if (why == FileDialogs.None.FAILED) typeField(key); })) return;
        typeField(key);
    }

    private void typeField(String key) {
        var field = requireField(key); editingKey = key;
        String value = pairs.containsKey(key) ? fieldView(field).display() : values.get(key);
        textEditor = new MenuTextEditor(field.label(), value, field.maxLength(), null, field.mode());
    }
    // The computer's own windows for finding files. This page stays where it is behind them.

    /** What a path field looks for, the folder its value is read from, and how what was found is written into it. */
    private record FileChoice(FileDialogs.Kind kind, String files, List<String> endings, java.nio.file.Path home,
                              java.util.function.Function<java.nio.file.Path, String> value) { }
    private static final FileChoice ANY_FILE = new FileChoice(FileDialogs.Kind.OPEN, "", List.of(), java.nio.file.Path.of(""), java.nio.file.Path::toString);
    private java.util.function.Supplier<FileDialogs> fileDialogs = () -> null;
    private final Map<String, FileChoice> fileChoices = new java.util.HashMap<>();
    private boolean askingForFile;
    /** A file that its creator has agreed to replace, and what was in it then. */
    private record Agreed(java.nio.file.Path file, String revision) { }
    private Agreed agreed;

    /** Where the windows come from; the supplier may answer null at any time. */
    public void useFileDialogs(java.util.function.Supplier<FileDialogs> windows) { fileDialogs = Objects.requireNonNull(windows, "windows"); }

    /** Says what a path field looks for: {@code files} names it, {@code endings} are the file name endings without their dot. */
    public void setFileChoice(String key, FileDialogs.Kind kind, String files, String... endings) {
        requireField(key);
        fileChoices.put(key, new FileChoice(kind, files, List.of(endings), ANY_FILE.home(), ANY_FILE.value()));
    }

    /** For a field that names a new folder {@code name} inside the one that is chosen. */
    public void setNewFolderChoice(String key, String name) {
        requireField(key);
        fileChoices.put(key, new FileChoice(FileDialogs.Kind.FOLDER, "", List.of(), ANY_FILE.home(), folder -> folder.resolve(name).toString()));
    }

    /** For a field that names files from {@code home}, with a slash between folders on every system. */
    public void setFileChoiceFrom(java.nio.file.Path home, String key, String files, String... endings) {
        requireField(key);
        fileChoices.put(key, new FileChoice(FileDialogs.Kind.OPEN, files, List.of(endings), home,
                path -> path.startsWith(home) ? home.relativize(path).toString().replace(java.io.File.separatorChar, '/') : path.toString()));
    }

    /** For a form that asks for nothing but a path: opens the window at once and goes on with its answer. */
    public void chooseNow(String key) {
        ask(fileRequest(key), path -> { setValue(key, fileValue(key, path)); submit(); },
                why -> { if (why == FileDialogs.None.CANCELLED) back(); });
    }

    /**
     * Asks for one more file while this page stays open, such as where its result goes. Returns false when there is no
     * window to ask with; one that then fails runs {@code unavailable}.
     */
    public boolean askForFile(FileDialogs.Request request, Consumer<java.nio.file.Path> chosen, Runnable unavailable) {
        if (!ask(request, chosen, why -> { if (why == FileDialogs.None.FAILED) unavailable.run(); })) return false;
        open = true;
        return true;
    }

    /** What was in {@code file} when its creator agreed to replace it, in the window that asked for it; null without a yes. */
    public String agreedRevision(java.nio.file.Path file) { return agreed != null && file.equals(agreed.file()) ? agreed.revision() : null; }

    /** Whether the creator has already agreed to replace this file as it is now. */
    public boolean mayReplace(java.nio.file.Path file) {
        String then = agreedRevision(file);
        return then != null && then.equals(EditorProjectWorkspace.revision(file));
    }

    private FileDialogs.Request fileRequest(String key) {
        var choice = fileChoices.getOrDefault(key, ANY_FILE);
        String value = values.get(key);
        var place = choice.home().resolve(value);
        // What the form suggests is only the usual place, unless it is the very file being worked on.
        boolean usual = value.equals(requireField(key).value()) && !java.nio.file.Files.isRegularFile(place);
        return FileDialogs.Request.at(choice.kind(), place, usual, choice.files(), choice.endings());
    }

    private String fileValue(String key, java.nio.file.Path path) { return fileChoices.getOrDefault(key, ANY_FILE).value().apply(path); }

    private boolean ask(FileDialogs.Request request, Consumer<java.nio.file.Path> chosen, Consumer<FileDialogs.None> none) {
        var windows = fileDialogs.get();
        if (windows == null) return false;
        long page = generation;
        boolean opened = windows.open(request, new FileDialogs.Answer() {
            /** A page that has since gone no longer wants the file. */
            private boolean here() {
                if (!open || generation != page) return false;
                askingForFile = false;
                return true;
            }
            @Override public void chosen(java.nio.file.Path path, boolean replace) {
                if (!here()) return;
                var file = path.toAbsolutePath().normalize();
                agreed = replace ? new Agreed(file, EditorProjectWorkspace.revision(file)) : null;
                try { chosen.accept(path); }
                catch (IllegalArgumentException | IllegalStateException
                       | UnsupportedOperationException | java.io.UncheckedIOException failure) { report(failure); }
            }
            @Override public void none(FileDialogs.None why) { if (here()) none.accept(why); }
        });
        if (opened) { askingForFile = true; error = null; }
        return opened;
    }

    private List<Action> actions = List.of();
    private List<Field> fields = List.of();
    private final LinkedHashMap<String, String> values = new LinkedHashMap<>();
    private Consumer<Map<String, String>> submit;
    private java.util.function.BiConsumer<String, String> valueChanged;
    private Runnable onBack;
    private String submitLabel;
    private MenuTextEditor textEditor;
    private String editingKey;
    private MenuDetailsScreen details;
    private MenuDetailsScreen.Content detailsContent;
    private com.openggf.game.MenuPathBrowser pathBrowser;
    private Consumer<java.nio.file.Path> pathBrowserPicked;
    private com.openggf.platform.image.PixelImage previewImage;
    private String previewCaption = "";
    private java.util.function.IntConsumer selectionChanged;
    private Runnable closeListener;
    private String error;
    private int selected;
    private int width = 320;
    private int height = 224;
    private boolean open;
    private String accept = "Enter", back = "Esc", detailsLabel = "F1";
    private InputHandler lastInput;
    private int chromeFrame;
    /** The row under a mouse that moved, or -1. It is only lit: what is selected may play or show something. */
    private int hovered = -1;
    private int pointerX = Integer.MIN_VALUE, pointerY = Integer.MIN_VALUE;
    /** How soon after a press, in frames, and how near to it the second press of a double click comes. */
    private static final int DOUBLE_CLICK = 20, STILL = 3;
    private int ticks, pressedAt = -DOUBLE_CLICK - 1, pressedX, pressedY;
    /** The page that press was made on, and the one that the last thing done brought up. */
    private long pressedOn, broughtUp = -1;

    /** Framed preview card bounds in MenuChrome top-left logical coordinates. */
    public record PreviewRect(int x, int y, int width, int height,
                              int imageX, int imageY, int imageWidth, int imageHeight) { }

    public void setPreviewImage(com.openggf.platform.image.PixelImage image) {
        setPreviewImage(image, "");
    }

    public void setPreviewImage(com.openggf.platform.image.PixelImage image, String caption) {
        previewImage = image;
        previewCaption = caption == null ? "" : caption;
    }

    public com.openggf.platform.image.PixelImage previewImage() { return previewImage; }
    public String previewCaption() { return previewCaption; }
    public boolean showingOverlay() { return details != null || textEditor != null || pathBrowser != null; }
    public boolean showingPathBrowser() { return pathBrowser != null; }
    public int selectedIndex() { return selected; }
    public void onSelectionChanged(java.util.function.IntConsumer listener) { selectionChanged = listener; }
    public void onClose(Runnable listener) { closeListener = listener; }

    /** Opens the shared local path browser on top of this menu without losing menu state on cancel. */
    public void openPathBrowser(String initial, boolean filesOnly, String browserTitle, String instruction,
                                Consumer<java.nio.file.Path> onPicked) {
        showPathBrowser(initial, filesOnly, browserTitle, instruction, onPicked);
    }

    /** Finds a file of a known kind: with the computer's own window, or else with the shared browser. */
    public void openPathBrowser(String initial, String browserTitle, String instruction, String files, List<String> endings,
                                Consumer<java.nio.file.Path> onPicked) {
        Runnable own = () -> showPathBrowser(initial, true, browserTitle, instruction, onPicked);
        var request = FileDialogs.Request.at(FileDialogs.Kind.OPEN, java.nio.file.Path.of(initial), true, files, endings);
        if (!askForFile(request, onPicked, own)) own.run();
    }

    private void showPathBrowser(String initial, boolean filesOnly, String browserTitle, String instruction,
                                 Consumer<java.nio.file.Path> onPicked) {
        Objects.requireNonNull(onPicked, "onPicked");
        if (pathBrowser != null) pathBrowser.cancel();
        pathBrowser = new com.openggf.game.MenuPathBrowser(initial, filesOnly, browserTitle, instruction);
        pathBrowserPicked = onPicked;
    }

    public PreviewRect previewBounds(int renderWidth) {
        if (previewImage == null) return null;
        int w = Math.max(320, renderWidth);
        int cardW = w >= 360 ? 128 : 98;
        int cardX = w - cardW - 10;
        int cardY = rowsTop();
        int captionH = previewCaption.isEmpty() ? 0 : MenuChrome.compactLineHeight() + 3;
        int maxInnerW = cardW - 6;
        int maxInnerH = Math.min(w >= 360 ? 86 : 66, Math.max(36, rowsBottom() - cardY - captionH - 8));
        int srcW = Math.max(1, previewImage.getWidth());
        int srcH = Math.max(1, previewImage.getHeight());
        double scale = Math.min((double) maxInnerW / srcW, (double) maxInnerH / srcH);
        int fitW = Math.max(1, (int) Math.round(srcW * scale));
        int fitH = Math.max(1, (int) Math.round(srcH * scale));
        int cardH = maxInnerH + 6 + captionH;
        int imgX = cardX + 3 + (maxInnerW - fitW) / 2;
        int imgY = cardY + 3 + (maxInnerH - fitH) / 2;
        return new PreviewRect(cardX, cardY, cardW, cardH, imgX, imgY, fitW, fitH);
    }

    public void showActions(String title, List<Action> actions) {
        showActions(title, actions, 0);
    }

    /** Keeps display order while initially focusing the most useful action. */
    public void showActions(String title, List<Action> actions, int selected) {
        showActions(PresentationKind.DEFAULT, title, actions, selected);
    }

    public void showActions(PresentationKind kind, String title, List<Action> actions) {
        showActions(kind, title, actions, 0);
    }

    public void showActions(PresentationKind kind, String title, List<Action> actions, int selected) {
        reset(title);
        presentationKind = Objects.requireNonNull(kind, "kind");
        this.actions = List.copyOf(actions);
        if (actions.isEmpty()) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.a_project_menu_needs_an_action_2k8gff"));
        if (selected < 0 || selected >= actions.size()) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.invalid_selected_action_roxzpu"));
        this.selected = selected;
        if (presenter != null) presenter.accept(this);
    }

    public void showForm(String title, List<Field> fields, String submitLabel,
                         Consumer<Map<String, String>> submit) {
        showForm(PresentationKind.DEFAULT, title, fields, submitLabel, submit);
    }

    public void showForm(PresentationKind kind, String title, List<Field> fields, String submitLabel,
                         Consumer<Map<String, String>> submit) {
        reset(title);
        presentationKind = Objects.requireNonNull(kind, "kind");
        this.fields = List.copyOf(fields);
        this.submitLabel = Objects.requireNonNull(submitLabel);
        this.submit = Objects.requireNonNull(submit);
        for (Field field : fields) {
            originalLabels.put(field.key(),field.label());
            if (values.putIfAbsent(field.key(), field.value()) != null)
                throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.duplicate_project_field_1maai9z", Map.of("value0", String.valueOf(field.key()))));
        }
        if (presenter != null) presenter.accept(this);
    }

    /** Custom full-screen modal page (such as the Project Hub or Level Check) sharing menu ownership. */
    public interface CustomPage {
        /** Processes one frame of input on the native grid; return false to close the page. */
        boolean update(InputHandler input, int width);
        /** Processes one frame of input on a responsive grid; defaults to {@link #update(InputHandler, int)}. */
        default boolean update(InputHandler input, int width, int height) { return update(input, width); }
        /** Renders the page on the native menu grid; {@code renderer} may be null in font-only tests. */
        void render(PixelFont font, TexturedQuadRenderer renderer, int width);
        /** Renders the page on a responsive grid; defaults to {@link #render(PixelFont, TexturedQuadRenderer, int)}. */
        default void render(PixelFont font, TexturedQuadRenderer renderer, int width, int height) {
            render(font, renderer, width);
        }
        /** True while the page shows something laid out for the game's own 224-line grid, such as text entry. */
        default boolean nativeGrid() { return false; }
        /** Releases any owned GL textures when the page closes or is replaced. */
        default void close() { }
    }

    private CustomPage customPage;
    private List<MenuChrome.FooterTarget> footerTargets = List.of();
    private int footerCaps;

    public void showCustom(String title, CustomPage page) {
        reset(title);
        this.customPage = Objects.requireNonNull(page, "page");
    }

    public CustomPage customPage() { return customPage; }

    private void reset(String title) {
        footerTargets = List.of();
        hovered = -1;
        if (customPage != null) { customPage.close(); customPage = null; }
        notifyClosed();
        if (pathBrowser != null) { pathBrowser.cancel(); pathBrowser = null; }
        pathBrowserPicked = null;
        previewImage = null; previewCaption = "";
        selectionChanged = null;
        presentationKind = PresentationKind.DEFAULT;
        this.title = Objects.requireNonNull(title);
        subtitle = ""; help = ""; sections.clear(); expanded.clear(); valueLabels.clear();
        helpConfigured=false; suspended=false; originalLabels.clear(); actionLabels.clear(); actionHeadings.clear(); actionBadges.clear(); fieldSteppers.clear(); fieldActions.clear(); primaryAction=-1; statusLine=""; tone=Tone.INFO; positions.clear();
        groups.clear(); sectionSummaries.clear(); units.clear(); pairs.clear(); multiline.clear(); generation++;
        fileChoices.clear(); askingForFile = false; agreed = null;
        actions = List.of(); fields = List.of(); values.clear();
        submit = null; valueChanged = null; onBack = null; submitLabel = null; textEditor = null; editingKey = null;
        details = null; detailsContent=null; error = null; selected = 0; open = true;
        chromeFrame = 0; lastInput = null;
    }

    private void notifyClosed() {
        Runnable listener = closeListener;
        closeListener = null;
        if (listener != null) listener.run();
    }

    public void setSubtitle(String subtitle) {
        Objects.requireNonNull(subtitle);
        if (presenter != null && helpConfigured) help += "\n" + subtitle;
        else { this.subtitle=subtitle; help=subtitle; }
    }

    /** A short hint on the form; the full explanation remains scrollable under Details. */
    public void setHelp(String hint, String detail) {
        subtitle = Objects.requireNonNull(hint); help = Objects.requireNonNull(detail); helpConfigured=true;
    }

    /** Optional fields keep their values and submit together with the main form. */
    public void setSection(String title, String... keys) {
        if (submit == null || keys.length == 0 || sections.containsKey(title))
            throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.a_section_needs_a_form_a_unique_title_and_fields_1zvmiu"));
        var grouped = java.util.stream.Stream.concat(sections.values().stream(), groups.values().stream()).flatMap(List::stream).toList();
        var requested = List.of(keys);
        if (requested.stream().distinct().count() != requested.size()
                || requested.stream().anyMatch(key -> !values.containsKey(key) || grouped.contains(key)))
            throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_or_repeated_section_field_1o149xc"));
        sections.put(Objects.requireNonNull(title), requested);
        selected = Math.min(selected, rowCount() - 1);
    }

    /** Display names are separate from saved identities and editable values. */
    public void setValueLabels(String key, Map<String, String> labels) {
        if (!values.containsKey(key)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_project_field_u6ow92", Map.of("value0", String.valueOf(key))));
        valueLabels.put(key, Map.copyOf(labels));
    }
    public boolean isOpen() { return open && !suspended; }
    public boolean capturesText() { return open && textEditor != null; }
    public String title() { return title; }
    public String error() { return error; }
    public Map<String, String> values() { return Map.copyOf(values); }
    public void setValue(String key, String value) {
        if (!values.containsKey(key)) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.unknown_project_field_u6ow92", Map.of("value0", String.valueOf(key))));
        values.put(key, Objects.requireNonNull(value));
        if (valueChanged != null) valueChanged.accept(key, value);
    }
    public void onValueChanged(java.util.function.BiConsumer<String, String> listener) { valueChanged = listener; }
    public void onBack(Runnable listener) { onBack = listener; }
    public void close() {
        if (customPage != null) { customPage.close(); customPage = null; }
        notifyClosed();
        if (pathBrowser != null) { pathBrowser.cancel(); pathBrowser = null; }
        pathBrowserPicked = null;
        open = false; suspended=false; textEditor = null; details = null;
    }

    /** Returns true whenever this frame is owned by the modal, including its closing frame. */
    public boolean update(InputHandler input) {
        if (!isOpen()) return false;
        lastInput = input; chromeFrame++; ticks++;
        accept = MenuInput.confirmLabel(input); back = MenuInput.backLabel(input); detailsLabel = MenuInput.detailsLabel(input);
        if (customPage != null) {
            CustomPage active = customPage;
            if (!active.update(input, width, height) && customPage == active) close();
            return true;
        }
        if (details != null) {
            if (details.update(input)) details = null;
            return true;
        }
        if (pathBrowser != null) {
            var browserPointer = MenuInput.pointer(input, width, 224);
            if (browserPointer.inside()) {
                pathBrowser.pointer(browserPointer.x(), browserPointer.y(), true,
                        browserPointer.leftPressed() && !doubled(browserPointer), browserPointer.rightPressed(), browserPointer.wheel());
            }
            pathBrowser.update(input);
            if (pathBrowser.selected() != null) {
                java.nio.file.Path picked = java.nio.file.Path.of(pathBrowser.selected());
                Consumer<java.nio.file.Path> callback = pathBrowserPicked;
                pathBrowser = null;
                pathBrowserPicked = null;
                if (callback != null) {
                    try { callback.accept(picked); }
                    catch (IllegalArgumentException | IllegalStateException
                           | UnsupportedOperationException | java.io.UncheckedIOException failure) {
                        report(failure);
                    }
                }
            } else if (pathBrowser.cancelled()) {
                pathBrowser = null;
                pathBrowserPicked = null;
            }
            return true;
        }
        if (textEditor != null) {
            // A double click on a field opens it once; the second press must not type the key that lies there.
            var press = MenuInput.pointer(input, width, 224);
            if (press.leftPressed() && doubled(press)) textEditor.update(input, null);
            else textEditor.update(input);
            switch (textEditor.consumeResult()) {
                case ACCEPTED -> {
                    String value = textEditor.value(); textEditor = null;
                    try {
                        if (pairs.containsKey(editingKey)) {
                            String[] parts = value.split(",", -1);
                            if (parts.length != 2) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.enter_position_as_x_y_mgfmwc"));
                            for (String part : parts) if (!Double.isFinite(Double.parseDouble(part.trim())))
                                throw new IllegalArgumentException(UiMessages.text("editor.editor_project_menu.position_needs_two_finite_numbers_11hy007"));
                            setValue(editingKey, parts[0].trim()); setValue(pairs.get(editingKey), parts[1].trim());
                        } else setValue(editingKey, value);
                        error = null;
                    } catch (RuntimeException failure) { report(failure); }
                }
                case CANCELLED -> textEditor = null;
                case NONE -> { }
            }
            return true;
        }
        // Typing outside a field never becomes a later field's input.
        MenuInput.consumeText(input);
        var pointer = MenuInput.pointer(input, width, 224);
        boolean pressed = pressed(pointer);
        int cap = pressed ? pressedCap(pointer) : -1;
        if (MenuInput.back(input) || cap == 0 || pointer.inside() && pointer.rightPressed()) {
            back();
            broughtUp = generation;
            return true;
        }
        if (MenuInput.details(input) || cap == 1) { openDetails(); return true; }
        if (input.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_F2)) {
            var rows=formRows();
            if (submit != null && selected<rows.size() && rows.get(selected).field()!=null) typeField(rows.get(selected).field().key());
            return true;
        }
        int previous = selected, count = rowCount();
        if (MenuInput.up(input)) selected = Math.floorMod(selected - 1, count);
        if (MenuInput.down(input)) selected = (selected + 1) % count;
        if (MenuInput.left(input)) changeChoice(-1);
        if (MenuInput.right(input)) changeChoice(1);
        if (previous != selected) hovered = -1;
        if (pointer.inside()) selected = Math.clamp(selected - pointer.wheel(), 0, count - 1);
        int under = rowAt(pointer);
        if (pointerMoved(pointer) || hovered >= 0) hovered = under;
        boolean clicked = pressed && under >= 0;
        if (clicked) selected = under;
        if (previous != selected) {
            MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
            if (selectionChanged != null) selectionChanged.accept(selected);
        }
        if (clicked && chooseOption(pointer.x())) return true;
        if (MenuInput.accept(input) || clicked) {
            activate();
            broughtUp = generation;
        }
        return true;
    }

    private void back() {
        Runnable backAction = onBack;
        close();
        if (backAction != null) backAction.run();
        MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
    }

    private boolean pointerMoved(MenuInput.Pointer pointer) {
        if (!pointer.inside()) return false;
        boolean moved = pointer.x() != pointerX || pointer.y() != pointerY;
        pointerX = pointer.x(); pointerY = pointer.y();
        return moved;
    }

    /**
     * Whether the left button went down here. The second press of a double click counts only on the page the first
     * one was made on, or it would answer the question that the first one brought up.
     */
    private boolean pressed(MenuInput.Pointer pointer) {
        if (!pointer.inside() || !pointer.leftPressed()) return false;
        if (doubled(pointer) && broughtUp == generation && pressedOn != generation) return false;
        pressedAt = ticks; pressedX = pointer.x(); pressedY = pointer.y(); pressedOn = generation;
        return true;
    }

    private boolean doubled(MenuInput.Pointer pointer) {
        return ticks - pressedAt <= DOUBLE_CLICK && Math.abs(pointer.x() - pressedX) <= STILL && Math.abs(pointer.y() - pressedY) <= STILL;
    }

    private int rowAt(MenuInput.Pointer pointer) {
        if (pointer.inside()) for (var row : new RowLayout().visible)
            if (pointer.over(9, row.top(), rowRight(width) - 6, row.height())) return row.index();
        return -1;
    }

    /** A press on one of a field's values takes that value; anywhere else on the row takes the next one. */
    private boolean chooseOption(int x) {
        var rows = formRows();
        Field field = submit == null || selected >= rows.size() ? null : rows.get(selected).field();
        if (field == null || field.choices().size() < 2 || fieldActions.containsKey(field.key())) return false;
        var options = options(field);
        if (options.size() < 2) return false;
        for (var option : options) if (x >= option.x() && x < option.x() + option.width()) {
            setValue(field.key(), field.choices().get(option.index()));
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            return true;
        }
        return false;
    }

    /** The footer cap under a click, counted from the last one: 0 leaves, 1 opens help; -1 is no cap. */
    private int pressedCap(MenuInput.Pointer pointer) {
        for (var target : footerTargets)
            if (pointer.over(target.x(), target.y(), target.width(), target.height())) return footerCaps - 1 - target.index();
        return -1;
    }

    private void activate() {
        var rows = formRows();
        if (submit != null && selected < rows.size() && rows.get(selected).section() != null) {
            String section = rows.get(selected).section();
            if (!expanded.remove(section)) expanded.add(section);
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        } else if (submit != null && selected < rows.size()) {
            Field field = rows.get(selected).field();
            if (fieldActions.containsKey(field.key())) {
                try { fieldActions.get(field.key()).run(); MenuFeedback.emit(MenuFeedback.Cue.CONFIRM); }
                catch (IllegalArgumentException | IllegalStateException
                       | UnsupportedOperationException | java.io.UncheckedIOException failure) { report(failure); }
                return;
            }
            if (!field.choices().isEmpty()) {
                int next = (field.choices().indexOf(values.get(field.key()))+1)%field.choices().size();
                setValue(field.key(),field.choices().get(next));
                MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
                return;
            }
            if (canPick(field.key())) pick(field.key()); else editField(field.key());
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
        } else if (submit != null) submit();
        else {
            Action action = actions.get(selected);
            close();
            try { action.callback().run(); MenuFeedback.emit(MenuFeedback.Cue.CONFIRM); }
            catch (RuntimeException failure) { open = true; report(failure); }
        }
    }

    public void submit() {
        if (submit == null) throw new IllegalStateException(UiMessages.text("editor.editor_project_menu.no_project_form_is_active_163m1d2"));
        var callback = submit;
        var submitted = values();
        error = null;
        close();
        try { callback.accept(submitted); MenuFeedback.emit(MenuFeedback.Cue.CONFIRM); }
        catch (RuntimeException failure) { open = true; report(failure); }
    }

    public void report(Throwable failure) {
        error = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        MenuFeedback.emit(MenuFeedback.Cue.ERROR);
    }

    private List<Row> formRows() {
        var rows = new java.util.ArrayList<Row>();
        var owned = new java.util.HashSet<String>(); groups.values().forEach(owned::addAll); sections.values().forEach(owned::addAll);
        for (Field field : fields) if (!owned.contains(field.key()) && !pairs.containsValue(field.key())) rows.add(new Row(field, null, null, null));
        groups.forEach((title, keys) -> {
            var visible = keys.stream().filter(key -> !pairs.containsValue(key)).toList();
            for (int i = 0; i < visible.size(); i++) rows.add(new Row(requireField(visible.get(i)), null, i == 0 ? title : null, title));
        });
        sections.forEach((title, keys) -> {
            rows.add(new Row(null, title, null, null));
            if (expanded.contains(title)) for (String key : keys) if (!pairs.containsValue(key)) rows.add(new Row(requireField(key), null, null, title));
        });
        return rows;
    }
    private boolean changeChoice(int direction) {
        var rows = formRows();
        if (submit == null || selected >= rows.size() || rows.get(selected).field() == null) return false;
        var field = rows.get(selected).field();
        if (field.choices().isEmpty()) {
            var stepper = fieldSteppers.get(field.key());
            if (stepper == null) return false;
            try {
                String next = stepper.apply(values.get(field.key()), direction);
                if (next != null) {
                    setValue(field.key(), next);
                    error = null;
                    MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE);
                    return true;
                }
            } catch (IllegalArgumentException | IllegalStateException
                     | UnsupportedOperationException | java.io.UncheckedIOException failure) {
                report(failure);
            }
            return false;
        }
        int at = field.choices().indexOf(values.get(field.key()));
        setValue(field.key(), field.choices().get(Math.floorMod(at + direction, field.choices().size())));
        MenuFeedback.emit(MenuFeedback.Cue.NAVIGATE); return true;
    }
    private int gapBefore(int index, List<Row> rows) {
        if (submit != null && index==rows.size()) return BUTTON_GAP;
        if (submit != null && index<rows.size() && rows.get(index).section()!=null) return HEADING_GAP;
        if (submit != null && index<rows.size() && rows.get(index).heading()!=null) return Math.max(HEADING_HEIGHT, rowPitch() + 4);
        if (submit == null && actionHeadings.containsKey(index)) return Math.max(HEADING_HEIGHT, rowPitch() + 4);
        if (submit == null && primaryAction >= 0 && (index == primaryAction || index == primaryAction + 1))
            return BUTTON_GAP;
        return 0;
    }
    private static int headerRule() { return Math.max(25, 14 + MenuChrome.labelLineHeight()); }
    private static int subtitleY() { return headerRule() + 7; }
    private static int rowsTop() { return Math.max(ROW_TOP, subtitleY() + MenuChrome.compactLineHeight() + 4); }
    private static int footerTop() { return Math.min(207, 224 - MenuChrome.compactLineHeight() - 6); }
    private static int statusY() { return footerTop() - MenuChrome.compactLineHeight() - 4; }
    private static int rowPitch() { return Math.max(ROW_HEIGHT, MenuChrome.compactLineHeight() + 4); }
    private static int actionNotePitch() { return Math.max(10, MenuChrome.compactLineHeight()); }

    private int rowCount() { return submit == null ? actions.size() : formRows().size() + 1; }
    private int rowsBottom() { return error == null && statusLine.isEmpty() ? footerTop() - 2 : statusY() - 4; }

    private record VisibleRow(int index, int top, int height) { }

    /** Rendering and hit testing use the same page, including space outside the button frame. */
    private final class RowLayout {
        final List<Row> rows = formRows();
        final int count = submit == null ? actions.size() : rows.size() + 1;
        final int buttonHeight;
        final int spacing;
        final List<VisibleRow> visible = new java.util.ArrayList<>();

        RowLayout() {
            // Compact the fields first. Shrink Apply only if the button itself would overflow.
            int available = rowsBottom() - rowsTop();
            int fullButton = Math.max(BUTTON_HEIGHT, rowPitch());
            if (submit == null) {
                buttonHeight = fullButton;
                spacing = ROW_GAP;
            } else {
                int room = available - BUTTON_GAP;
                for (int i = 0; i < rows.size(); i++)
                    room -= gapBefore(i, rows) + fieldHeight(rows.get(i));
                buttonHeight = room >= fullButton ? fullButton : rowPitch();
                spacing = room >= fullButton + rows.size() * ROW_GAP ? ROW_GAP : 0;
            }

            // Fill backwards to the earliest row that keeps the selection on screen.
            int first = selected;
            int remaining = available - height(first) - gapBefore(first, rows);
            while (first > 0) {
                remaining -= height(first - 1) + gapBefore(first - 1, rows);
                if (remaining < 0) break;
                first--;
            }
            int y = rowsTop();
            for (int i = first; i < count; i++) {
                y += gapBefore(i, rows);
                int height = height(i);
                if (y + height > rowsBottom() && i > selected) break;
                visible.add(new VisibleRow(i, y, height));
                y += height;
            }
        }

        private int fieldHeight(Row row) {
            return row.field() != null && multiline.contains(row.field().key()) ? 2 * rowPitch() : rowPitch();
        }

        int height(int index) {
            if (submit != null) {
                if (index == rows.size()) return buttonHeight;
                return fieldHeight(rows.get(index)) + spacing;
            }
            if (index == primaryAction) return buttonHeight;
            return actions.get(index).note().isEmpty() ? rowPitch() + spacing : MenuChrome.actionRowHeight();
        }
    }
    private String displayValue(Field field, String value) {
        var labels = valueLabels.get(field.key());
        if (labels != null && labels.containsKey(value)) return labels.get(value);
        if (!field.choices().isEmpty()) return switch (value) {
            case "true" -> UiMessages.text("editor.editor_project_menu.on_1z3"); case "false" -> UiMessages.text("editor.editor_project_menu.off_1p3j");
            default -> EditorLabels.value(value);
        };
        return value.isEmpty() ? "-" : value;
    }
    private static String hint(String text, int width) {
        String line = text.split("\\R", 2)[0];
        return MenuStyle.fit(line, width);
    }
    private int rowRight(int renderWidth) {
        PreviewRect rect = previewBounds(renderWidth);
        return rect == null ? renderWidth - 12 : rect.x() - 9;
    }
    private int valueColumn() {
        int right = rowRight(width);
        int defaultCol = previewImage == null ? Math.round(width * .45f) : Math.round(right * .50f);
        if (fields.isEmpty()) return defaultCol;
        int maxLabel = 0;
        for (Field field : fields) {
            maxLabel = Math.max(maxLabel, 22 + MenuChrome.compactWidth(field.label()) + 6);
        }
        int minCol = Math.round(right * .28f);
        int maxCol = previewImage == null ? defaultCol : Math.round(right * .58f);
        return Math.max(minCol, Math.min(maxCol, maxLabel));
    }
    private int valueWidth() {
        return Math.max(24, rowRight(width) - valueColumn() - 3);
    }
    private void right(PixelFont font, String value, int y, float r, float g, float b) {
        String fitted = MenuStyle.fit(value, valueWidth());
        MenuStyle.text(font, fitted, width - 15 - MenuChrome.compactWidth(fitted), y, valueWidth(), r, g, b);
    }
    /** One value of a field with choices, as it stands on its row. */
    private record Option(int index, String label, int x, int width) { }

    /** The values in sight: all of them where they fit, else only the chosen one. */
    private List<Option> options(Field field) {
        var labels = field.choices().stream().map(value -> displayValue(field, value)).toList();
        int start = 0, end = labels.size();
        int total = labels.stream().mapToInt(label -> MenuChrome.compactWidth(label) + 10).sum();
        if (total > valueWidth()) { start = Math.max(0, field.choices().indexOf(values.get(field.key()))); end = Math.min(labels.size(), start + 1); }
        var options = new java.util.ArrayList<Option>();
        int x = valueColumn();
        for (int i = start; i < end; i++) {
            String label = MenuStyle.fit(labels.get(i), valueWidth() - 10);
            options.add(new Option(i, label, x, MenuChrome.compactWidth(label) + 10));
            x += options.getLast().width();
        }
        return options;
    }
    private void options(PixelFont font, Field field, int y) {
        int selectedOption = field.choices().indexOf(values.get(field.key()));
        if (selectedOption < 0) {
            // Imported/temporarily invalid values must not look like the first valid choice.
            MenuChrome.compact(font, MenuChrome.fitCompact(displayValue(field, values.get(field.key())), valueWidth()),
                    valueColumn(), y, MenuChrome.TEXT);
            return;
        }
        if (field.choices().size() == 1) {
            MenuStyle.text(font, displayValue(field, field.choices().getFirst()), valueColumn(), y, valueWidth(), .88f, .92f, .98f); return;
        }
        for (var option : options(field)) {
            boolean chosen = option.index() == selectedOption;
            if (chosen) MenuStyle.fill(font, option.x(), y - MenuChrome.compactMetrics().above() - 1, option.width(), rowPitch() - 2, .12f, .31f, .39f, 1);
            MenuStyle.text(font, option.label(), option.x() + 5, y, option.width() - 10, chosen ? .65f : .4f, chosen ? .94f : .47f, chosen ? 1 : .55f);
        }
    }
    private List<String> previewLines(String text, int pixels) {
        var lines = HostText.shared().wrap(text, Math.max(1, pixels), TextFace.COMPACT, HostTextContext.current());
        if (lines.size() <= 2) return lines;
        int first = Math.floorMod(chromeFrame / 150, (lines.size() + 1) / 2) * 2;
        return lines.subList(first, Math.min(lines.size(), first + 2));
    }
    // Numeric pairs have no strong character. Keep X before Y and current before total
    // in RTL menus, without adding directional marks to the editable or saved values.
    private static String numericDisplay(String value) {
        return HostText.shared().shape(value, TextFace.COMPACT, HostTextContext.current()).rightToLeft()
                ? "\u200E" + value : value;
    }

    private void drawValue(PixelFont font, Field field, int y) {
        var view = fieldView(field);
        if (fieldActions.containsKey(field.key())) {
            int triY = y - MenuChrome.compactMetrics().above() + 2;
            MenuChrome.triangle(font, valueColumn(), triY, 3, 'R', MenuChrome.CYAN, 1f);
            MenuStyle.text(font, view.display(), valueColumn() + 7, y, Math.max(16, valueWidth() - 7), .65f, .94f, 1f);
        } else if (view.multiline()) {
            var lines = previewLines(view.display(), Math.max(1, valueWidth()));
            for (int i = 0; i < lines.size(); i++) MenuStyle.text(font, lines.get(i), valueColumn(), y + i * rowPitch(), valueWidth(), .88f, .92f, .98f);
        } else if (view.partner() != null) {
            MenuStyle.text(font, numericDisplay(view.display()), valueColumn(), y, valueWidth(), .88f, .92f, .98f);
        } else if (!field.choices().isEmpty()) options(font, field, y);
        else if (view.value().matches("-?\\d+(\\.\\d+)?")) {
            String unit = view.unit(), value = numericDisplay(coordinate(view.value()));
            MenuStyle.text(font, value, valueColumn(), y, valueWidth(), .88f, .92f, .98f);
            if (!unit.isEmpty()) MenuStyle.text(font, unit, valueColumn()+MenuChrome.compactWidth(value)+6, y, valueWidth()-MenuChrome.compactWidth(value)-6, .4f, .48f, .58f);
        } else MenuStyle.text(font, view.display(), valueColumn(), y, valueWidth(), .88f, .92f, .98f);
    }

    public void render(PixelFont font, int width) {
        render(font, null, width, 224);
    }

    public void render(PixelFont font, TexturedQuadRenderer renderer, int width) {
        render(font, renderer, width, 224);
    }

    public void render(PixelFont font, TexturedQuadRenderer renderer, int width, int height) {
        if (!isOpen()) return;
        this.width = Math.max(320, width);
        this.height = Math.max(224, height);
        if (customPage != null) { customPage.render(font, renderer, this.width, this.height); return; }
        if (details != null) { details.render(font, this.width); return; }
        if (pathBrowser != null) { pathBrowser.render(font, this.width); return; }
        if (textEditor != null) { textEditor.render(font, this.width); return; }
        MenuChrome.background(font, this.width);
        var layout = new RowLayout();
        PreviewRect preview = previewBounds(this.width);
        int rightEdge = preview == null ? this.width - 12 : preview.x() - 9;
        boolean scrolling = layout.visible.size() < layout.count;
        String position = scrolling ? numericDisplay((selected + 1) + " / " + layout.count) : null;
        int titleRoom = this.width - 18 - (position == null ? 0 : MenuChrome.tagWidth(position) + 10);
        MenuChrome.header(font, this.width, MenuChrome.fitLabel(title.toUpperCase(java.util.Locale.ROOT), titleRoom), position);
        MenuChrome.compact(font, hint(subtitle, this.width - 24), 12, subtitleY(), MenuChrome.MUTED);
        var rows = layout.rows;
        int above = MenuChrome.compactMetrics().above();
        for (var slot : layout.visible) {
            int i = slot.index(), y = slot.top(), rowHeight = slot.height();
            var row = i < rows.size() ? rows.get(i) : null;
            if (submit != null && row != null && row.heading() != null) {
                int headingY = y - gapBefore(i, rows) + HEADING_GAP + above;
                MenuChrome.section(font, row.heading().toUpperCase(java.util.Locale.ROOT), 15, headingY, rightEdge - 18);
            }
            if (submit == null && actionHeadings.containsKey(i)) {
                int headingY = y - gapBefore(i, rows) + HEADING_GAP + above;
                MenuChrome.section(font, actionHeadings.get(i).toUpperCase(java.util.Locale.ROOT), 15, headingY, rightEdge - 18);
            }
            // A button row shows focus on the button itself rather than a second frame around it.
            boolean buttonRow = submit == null ? i == primaryAction : i == rows.size();
            int textY = y + layout.spacing / 2 + 2 + above;
            int inset = Math.max(1, layout.spacing / 2);
            if (i == selected && !buttonRow) MenuChrome.focus(font, 12, y + inset, rightEdge - 12, rowHeight - 2 * inset, chromeFrame);
            else if (i == hovered && !buttonRow) MenuChrome.fill(font, 12, y + inset, rightEdge - 12, rowHeight - 2 * inset, MenuChrome.BUTTON, .45f);
            if (submit == null) {
                String label=actionLabels.getOrDefault(i,actions.get(i).label());
                // Actions read as a list; the primary one keeps the shared gold-edged button.
                if (i==primaryAction) {
                    int w=Math.min(rightEdge-18,MenuChrome.compactWidth(label)+20);
                    MenuChrome.button(font,15,y,w,rowHeight,label,i==selected,true,chromeFrame);
                } else {
                    String badge = actionBadges.get(i);
                    int badgeReserve = 0;
                    if (badge != null && !badge.isEmpty()) {
                        int bw = MenuChrome.tagWidth(badge);
                        badgeReserve = bw + 6;
                        int badgeY = y + Math.max(1, (rowHeight - MenuChrome.compactLineHeight() - 2) / 2);
                        MenuChrome.tag(font, rightEdge - 18 - bw, badgeY, badge, i == selected ? MenuChrome.GOLD : MenuChrome.CYAN);
                    }
                    // A chevron marks rows that open another page, like folders in the path browser.
                    MenuChrome.compact(font,MenuChrome.fitCompact(label,Math.max(24, rightEdge-32-badgeReserve)),18,textY,i==selected?MenuChrome.WHITE:MenuChrome.TEXT);
                    String note=actions.get(i).note();
                    if (!note.isEmpty()) MenuChrome.compact(font,MenuChrome.fitCompact(note,Math.max(24, rightEdge-32-badgeReserve)),18,textY+actionNotePitch(),
                            i==selected?MenuChrome.MUTED:MenuChrome.DIM);
                    MenuChrome.triangle(font,rightEdge-12,y+(rowHeight-6)/2,3,'R',i==selected?MenuChrome.GOLD:MenuChrome.DIM,1f);
                }
            }
            else if (i == rows.size()) {
                int buttonWidth = Math.min(rightEdge - 18, MenuChrome.compactWidth(submitLabel) + 20);
                MenuChrome.button(font, 15, y, buttonWidth, rowHeight, submitLabel, i == selected, true, chromeFrame);
            } else if (row.section() != null) {
                String section = row.section();
                MenuChrome.compact(font, MenuChrome.fitCompact((expanded.contains(section) ? "- " : "+ ") + section, valueColumn() - 26),
                        18, textY, MenuChrome.CYAN);
                if (!expanded.contains(section)) MenuChrome.compact(font, MenuChrome.fitCompact(sectionSummary(section), valueWidth()), valueColumn(), textY, MenuChrome.DIM);
            } else {
                if (row.group() != null) MenuChrome.fill(font, 15, y, 1, rowHeight, MenuChrome.EDGE);
                int labelX = row.group() == null ? 18 : 22;
                MenuChrome.compact(font, MenuChrome.fitCompact(row.field().label(), valueColumn() - labelX - 6), labelX, textY,
                        i == selected ? MenuChrome.WHITE : MenuChrome.MUTED);
                drawValue(font, row.field(), textY);
            }
        }
        if (preview != null) {
            MenuChrome.panel(font, preview.x(), preview.y(), preview.width(), preview.height());
            if (!previewCaption.isEmpty()) {
                String cap = MenuChrome.fitCompact(previewCaption, preview.width() - 6);
                int capX = preview.x() + (preview.width() - MenuChrome.compactWidth(cap)) / 2;
                int capY = preview.y() + preview.height() - MenuChrome.compactLineHeight() - 1;
                MenuChrome.compact(font, cap, capX, capY, MenuChrome.MUTED);
            }
        }
        if (scrolling) MenuChrome.scrollbar(font, rightEdge + 2, rowsTop(),
                rowsBottom() - rowsTop(),
                layout.visible.getFirst().index(), layout.visible.size(), layout.count);
        // Status and errors use the shared tone icons and colours above the footer.
        if (askingForFile) {
            MenuChrome.icon(font, MenuChrome.Icon.INFO, 12, statusY(), MenuChrome.CYAN);
            MenuChrome.compact(font, MenuChrome.fitCompact(UiMessages.text("editor.desktop.files.waiting"), this.width - 36), 23, statusY(), MenuChrome.TEXT);
        } else if (error == null && !statusLine.isEmpty()) {
            var color = switch (tone) { case ERROR -> MenuChrome.RED; case WARNING -> MenuChrome.AMBER;
                case SUCCESS -> MenuChrome.GREEN; case INFO -> MenuChrome.CYAN; };
            MenuChrome.icon(font, switch (tone) { case SUCCESS -> MenuChrome.Icon.CHECK; case INFO -> MenuChrome.Icon.INFO;
                default -> MenuChrome.Icon.WARNING; }, 12, statusY(), color);
            MenuChrome.compact(font, MenuChrome.fitCompact(statusLine, this.width - 36), 23, statusY(), MenuChrome.TEXT);
        }
        if (error != null) {
            // Name the problem itself; the key cap at the right opens the full explanation.
            var why = java.util.List.of(MenuChrome.hint(detailsLabel, UiMessages.text("editor.menu.editor_project_menu.why")));
            int helpWidth = MenuChrome.hintsWidth(why);
            MenuChrome.icon(font, MenuChrome.Icon.WARNING, 12, statusY(), MenuChrome.RED);
            String shown = error.isBlank() ? UiMessages.text("editor.menu.editor_project_menu.check_the_values") : MenuDetailsScreen.readable(error.lines().findFirst().orElse(error));
            MenuChrome.compact(font, MenuChrome.fitCompact(shown, this.width - 44 - helpWidth), 23, statusY(), MenuChrome.RED);
            MenuChrome.hints(font, this.width - 12 - helpWidth, statusY() - 1, why, MenuChrome.controller(lastInput), MenuChrome.MUTED);
        }
        boolean apply = submit != null && selected == rows.size();
        boolean pick = submit != null && selected < rows.size() && rows.get(selected).field() != null
                && canPick(rows.get(selected).field().key());
        var hints = new java.util.ArrayList<MenuChrome.Hint>();
        hints.add(MenuChrome.upDown(lastInput, pick ? "" : UiMessages.text("editor.menu.editor_project_menu.move")));
        // Enter opens the same editor as the secondary left/right shortcuts. Keep all primary
        // actions visible at 320 rather than letting the shared footer drop navigation.
        hints.add(MenuChrome.hint(accept, apply ? UiMessages.text("editor.menu.editor_project_menu.apply") : pick ? UiMessages.text("editor.menu.editor_project_menu.pick") : submit == null ? UiMessages.text("menu.path.open_caps") : UiMessages.text("settings.screen.edit_caps")));
        if (pick) hints.add(MenuChrome.hint("F2", UiMessages.text("settings.screen.edit_caps")));
        // Help before the way out, as on every other page: the back key is always the last cap.
        hints.add(MenuChrome.hint(detailsLabel, UiMessages.text("hub.ui.help_caps")));
        hints.add(MenuChrome.hint(back, UiMessages.text("editor.menu.editor_project_menu.close")));
        MenuChrome.footer(font, this.width, null, hints, MenuChrome.controller(lastInput));
        footerTargets = MenuChrome.footerLayout(this.width, null, hints, 0).targets();
        footerCaps = hints.size();
    }
}
