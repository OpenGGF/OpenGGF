package paradise.ui;

import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.game.TitleScreenProvider;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ModMessages;
import paradise.model.RewindAllowance;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;

/** Standalone creator title screen. Launch selections arrive before the standard one-player exit. */
public final class GolfMenu implements TitleScreenProvider {
    public enum Mode { PRACTICE, LOCAL, HOST, JOIN }
    public enum CharacterChoice {
        SONIC("sonic"), TAILS("tails");
        private final String code;
        CharacterChoice(String code) { this.code = code; }
        public String code() { return code; }
    }
    public enum Viewport {
        NATIVE_4_3(320), WIDE_16_10(352), WIDE_16_9(400), ULTRA_21_9(528), SUPER_32_9(800);
        private final int width;
        Viewport(int width) { this.width = width; }
        public int pixelWidth() { return width; }
        public String configName() { return name(); }
    }
    public enum Field { MODE, PLAYER_ONE, PLAYER_TWO, ACT, VIEWPORT, REWINDS_HOLE, REWINDS_TURN, ADDRESS, PORT, EXPOSURE, START, BACK }
    /** Menu sounds requested from the adapter, which plays them from the ROM. */
    public enum Cue { MUSIC, MOVE, ENTER, LAUNCH, ERROR }

    public record Selection(Mode mode, CharacterChoice playerOne, CharacterChoice playerTwo,
                            int actIndex, String address, int port, Viewport viewport, RewindAllowance.Rules rewinds, boolean lanHost) {
        public Selection(Mode mode, CharacterChoice playerOne, CharacterChoice playerTwo,
                         int actIndex, String address, int port, Viewport viewport, RewindAllowance.Rules rewinds) {
            this(mode, playerOne, playerTwo, actIndex, address, port, viewport, rewinds, false);
        }
        public Selection(Mode mode, CharacterChoice playerOne, CharacterChoice playerTwo,
                         int actIndex, String address, int port, Viewport viewport) {
            this(mode, playerOne, playerTwo, actIndex, address, port, viewport, RewindAllowance.Rules.defaults());
        }
        public Selection {
            Objects.requireNonNull(mode, "mode"); Objects.requireNonNull(playerOne, "playerOne");
            Objects.requireNonNull(playerTwo, "playerTwo"); Objects.requireNonNull(viewport, "viewport");
            Objects.requireNonNull(rewinds, "rewinds");
            address = Objects.requireNonNull(address, "address").trim();
            if (address.isBlank() || address.length() > 253 || port < 1 || port > 65535 || actIndex < 0 || actIndex > 1
                    || (mode != Mode.PRACTICE && actIndex != 0)) throw new IllegalArgumentException("Invalid golf launch selection");
        }
    }

    private GraphicsManager graphics;
    private IntSupplier logicalWidth;
    private final Consumer<Selection> launchConsumer;
    private final GolfTitleArt titleArt;
    private final BiConsumer<AudioManager, Cue> cues;
    private final ModMessages messages;
    private final GolfCanvas.Buffers buffers = new GolfCanvas.Buffers();
    private AudioManager audio;
    private boolean musicPending;
    private long animationTick;
    // Presentation-only easing anchors: when the panel last changed page and the highlight last moved.
    private long pageTick = -100, rowTick = -100;
    private int fromRow;
    private State state = State.INACTIVE;
    private Mode mode = Mode.PRACTICE;
    private boolean setup;
    private int selectedMode;
    private int row;
    private int setupScroll;
    private int pointerX = Integer.MIN_VALUE, pointerY = Integer.MIN_VALUE;
    private CharacterChoice playerOne = CharacterChoice.SONIC;
    private CharacterChoice playerTwo = CharacterChoice.TAILS;
    private int practiceAct;
    private Viewport viewport = Viewport.NATIVE_4_3;
    private RewindAllowance.Rules rewinds = RewindAllowance.Rules.defaults();
    private String address = "127.0.0.1";
    private String portText = "20502";
    private boolean lanHost;
    private boolean editing;
    private String editBuffer = "";
    private boolean replaceOnType;
    private String errorKey = "";
    private boolean gamepadHint;
    private String dirLabel = "", confirmLabel = "", backLabel = "";
    private String measuredLang = "";
    private GolfCanvas.Lettering lettering = GolfCanvas.Lettering.compact();
    private Selection selected;
    private TitleScreenAction exitAction = TitleScreenAction.OTHER;

    public GolfMenu(GraphicsManager graphics, IntSupplier logicalWidth, Consumer<Selection> launchConsumer) {
        this(graphics, logicalWidth, launchConsumer, null);
    }
    public GolfMenu(GraphicsManager graphics, IntSupplier logicalWidth, Consumer<Selection> launchConsumer,
                    GolfTitleArt titleArt) {
        this(graphics, logicalWidth, launchConsumer, titleArt, cue -> { });
    }
    public GolfMenu(GraphicsManager graphics, IntSupplier logicalWidth, Consumer<Selection> launchConsumer,
                    GolfTitleArt titleArt, Consumer<Cue> cues) {
        this(graphics, logicalWidth, launchConsumer, titleArt, (ignored, cue) -> cues.accept(cue), GolfMessages.fallback());
    }
    public GolfMenu(GraphicsManager graphics, IntSupplier logicalWidth, Consumer<Selection> launchConsumer,
                    GolfTitleArt titleArt, Consumer<Cue> cues, ModMessages messages) {
        this(graphics, logicalWidth, launchConsumer, titleArt, (ignored, cue) -> cues.accept(cue), messages);
    }
    private GolfMenu(GraphicsManager graphics, IntSupplier logicalWidth, Consumer<Selection> launchConsumer,
                     GolfTitleArt titleArt, BiConsumer<AudioManager, Cue> cues, ModMessages messages) {
        this.graphics = graphics;
        this.logicalWidth = Objects.requireNonNull(logicalWidth, "logicalWidth");
        this.launchConsumer = Objects.requireNonNull(launchConsumer, "launchConsumer");
        this.titleArt = titleArt;
        this.cues = Objects.requireNonNull(cues, "cues");
        this.messages = messages == null ? GolfMessages.fallback() : messages;
    }
    /** Factory for runtime title screens receiving injected graphics and audio from the host. */
    public static GolfMenu create(Consumer<Selection> launchConsumer, GolfTitleArt titleArt,
                                  BiConsumer<AudioManager, Cue> cues) {
        return create(launchConsumer, titleArt, cues, GolfMessages.fallback());
    }
    public static GolfMenu create(Consumer<Selection> launchConsumer, GolfTitleArt titleArt,
                                  BiConsumer<AudioManager, Cue> cues, ModMessages messages) {
        return new GolfMenu(null, () -> 320, launchConsumer, titleArt, cues, messages);
    }
    public GolfMenu(GraphicsManager graphics, Consumer<Selection> launchConsumer) { this(graphics, () -> 320, launchConsumer); }

    @Override public void initialize() {
        if (titleArt != null) titleArt.initialize();
        animationTick = 0; pageTick = rowTick = -100; fromRow = 0;
        musicPending = audio == null;
        if (!musicPending) cues.accept(audio, Cue.MUSIC);
        state = State.ACTIVE; setup = false; row = 0; setupScroll = 0; editing = false; errorKey = "";
        selected = null; exitAction = TitleScreenAction.OTHER;
        pointerX = pointerY = Integer.MIN_VALUE;
        gamepadHint = false; dirLabel = confirmLabel = backLabel = "";
    }
    @Override public void reset() {
        state = State.INACTIVE;
        editing = false;
        // GolfModule reads the chosen viewport when the level starts, after this
        // title has closed. initialize() clears the selection on the next visit.
        exitAction = TitleScreenAction.OTHER;
    }
    @Override public State getState() { return state; }
    @Override public boolean isExiting() { return state == State.EXITING; }
    @Override public boolean isActive() { return state != State.INACTIVE; }
    @Override public int startZoneIndex() { return 0; }
    @Override public int startActIndex() { return selected == null ? 0 : selected.actIndex(); }
    @Override public TitleScreenAction consumeExitAction() {
        TitleScreenAction action = exitAction; exitAction = TitleScreenAction.OTHER; return action;
    }
    public Selection getSelection() { return selected; }
    public String errorMessage() { return errorKey.isEmpty() ? "" : messages.text(errorKey); }
    public boolean editing() { return editing; }
    public String controlsHint() {
        return gamepadHint
                ? messages.text("menu.controls.gamepad", Map.of("directions", dirLabel, "confirm", confirmLabel, "back", backLabel))
                : messages.text(isAndroid() ? "menu.controls.touch" : "menu.controls.keyboard");
    }
    public Field focusedField() { return setup ? fields().get(row) : Field.MODE; }

    private void refreshMetrics() {
        String tag = messages.languageTag();
        if (tag.equals(measuredLang)) return;
        measuredLang = tag;
        lettering = GolfMessages.lettering(messages);
    }

    /** One where lines keep room for accents above seven-pixel capitals, otherwise zero. */
    private int accented() { return lettering.letters() == GolfCanvas.Letters.NAME ? 1 : 0; }

    private record PanelLayout(int panelTop, int panelHeight, int listTop, int rowPitch, int rowHeight, int visibleRows, int footerTop, int footerHeight) { }

    private PanelLayout panelLayout() {
        refreshMetrics();
        if (lettering.letters() == GolfCanvas.Letters.COMPACT) {
            return setup
                    ? new PanelLayout(107, 101, 122, 9, 9, fields().size(), 212, 10)
                    : new PanelLayout(107, 101, 126, 17, 13, 4, 212, 10);
        }
        if (lettering.capitals()) {
            if (!setup) return new PanelLayout(107, 100, 126, 17, 13, 4, 209, 13);
            // The panel grows upwards until every option shows.
            int listTop = 194 - 12 * fields().size();
            return new PanelLayout(listTop - 18, 225 - listTop, listTop, 12, 12, fields().size(), 209, 13);
        }
        int lineH = lettering.shapedLine();
        int footerH = lineH + 2;
        int footerTop = 224 - footerH;
        int headerH = lineH + 4;
        int helpH = lineH + 3;
        if (!setup) {
            int rowPitch = Math.max(17, lineH + 2);
            int needed = 4 + headerH + 4 * rowPitch + helpH + 4;
            int panelTop = Math.max(54, footerTop - 2 - needed);
            int panelH = footerTop - 2 - panelTop;
            int listTop = panelTop + 4 + headerH;
            return new PanelLayout(panelTop, panelH, listTop, rowPitch, lineH + 1, 4, footerTop, footerH);
        }
        int rowPitch = Math.max(12, lineH + 2);
        int panelTop = Math.max(66, Math.min(107, footerTop - 2 - (4 + headerH + 5 * rowPitch + helpH + 4)));
        int panelH = footerTop - 2 - panelTop;
        int listTop = panelTop + 4 + headerH;
        int avail = Math.max(rowPitch, panelH - 8 - headerH - helpH);
        int visible = Math.max(1, Math.min(fields().size(), avail / rowPitch));
        return new PanelLayout(panelTop, panelH, listTop, rowPitch, lineH + 1, visible, footerTop, footerH);
    }

    private void clampScroll(int visibleRows, int total) {
        if (row < setupScroll) setupScroll = row;
        if (row >= setupScroll + visibleRows) setupScroll = row - visibleRows + 1;
        setupScroll = Math.clamp(setupScroll, 0, Math.max(0, total - visibleRows));
    }

    @Override public void update(InputHandler input, AudioManager audio) {
        this.audio = audio;
        if (musicPending && audio != null && state == State.ACTIVE) {
            musicPending = false;
            cues.accept(audio, Cue.MUSIC);
        }
        update(input);
    }

    @Override public void update(InputHandler input) {
        if (state == State.ACTIVE) animationTick++;
        if (input == null || state != State.ACTIVE) return;
        boolean wasSetup = setup, wasEditing = editing;
        int oldRow = setup ? row : selectedMode;
        String oldValues = values(), oldError = errorKey;
        handle(input);
        int newRow = setup ? row : selectedMode;
        if (setup != wasSetup) { pageTick = animationTick; fromRow = 0; rowTick = -100; setupScroll = 0; }
        else if (newRow != oldRow) { fromRow = oldRow; rowTick = animationTick; }
        // Sonic 2's title menu blips on each selection change (s2.asm Obj0F); the adapter maps cues to ROM sounds.
        if (state == State.EXITING) cues.accept(audio, Cue.LAUNCH);
        else if (!errorKey.isEmpty() && !errorKey.equals(oldError)) cues.accept(audio, Cue.ERROR);
        else if (setup && !wasSetup || editing && !wasEditing) cues.accept(audio, Cue.ENTER);
        else if (setup != wasSetup || newRow != oldRow || !values().equals(oldValues) || wasEditing && !editing) cues.accept(audio, Cue.MOVE);
    }

    private String values() { return playerOne + "/" + playerTwo + "/" + practiceAct + "/" + viewport + "/" + rewinds + "/" + address + "/" + portText + "/" + lanHost; }

    private void handle(InputHandler input) {
        gamepadHint = MenuInput.controller(input);
        if (gamepadHint) {
            dirLabel = MenuInput.directionLabel(input);
            confirmLabel = MenuInput.confirmLabel(input);
            backLabel = MenuInput.backLabel(input);
        }
        String text = MenuInput.consumeText(input); // Discard typing outside the editor; never replay it on later focus.
        if (editing) { updateEditor(input, text); return; }
        if (MenuInput.back(input)) {
            if (setup) { setup = false; row = 0; setupScroll = 0; errorKey = ""; }
            return;
        }
        int vertical = (MenuInput.down(input) ? 1 : 0) - (MenuInput.up(input) ? 1 : 0);
        int horizontal = (MenuInput.right(input) ? 1 : 0) - (MenuInput.left(input) ? 1 : 0);
        boolean accept = MenuInput.accept(input);
        if (vertical == 0 && horizontal == 0 && !accept
                && updatePointer(MenuInput.pointer(input, logicalWidth.getAsInt(), 224))) return;
        if (!setup) {
            if (vertical != 0 || horizontal != 0) selectedMode = Math.floorMod(selectedMode + (vertical != 0 ? vertical : horizontal), modeCount());
            if (accept) { mode = Mode.values()[selectedMode]; setup = true; row = 0; setupScroll = 0; errorKey = ""; }
            return;
        }
        if (vertical != 0) { row = Math.floorMod(row + vertical, fields().size()); errorKey = ""; }
        Field field = focusedField();
        if (horizontal != 0) change(field, horizontal);
        if (accept) activate(field);
    }

    private void activate(Field field) {
        switch (field) {
            case PLAYER_ONE, PLAYER_TWO, ACT, VIEWPORT, REWINDS_HOLE, REWINDS_TURN, EXPOSURE -> change(field, 1);
            case ADDRESS, PORT -> {
                editing = true; editBuffer = field == Field.ADDRESS ? address : portText;
                replaceOnType = true; errorKey = "";
            }
            case START -> launch();
            case BACK -> { setup = false; row = 0; setupScroll = 0; }
            default -> { }
        }
    }

    /** Shared logical coordinates; only the creator knows the title's hit regions. */
    boolean updatePointer(MenuInput.Pointer pointer) {
        if (state != State.ACTIVE || editing || !pointer.inside()) return false;
        if (pointer.rightPressed()) {
            if (setup) { setup = false; row = 0; setupScroll = 0; errorKey = ""; }
            return true;
        }
        boolean moved = pointer.x() != pointerX || pointer.y() != pointerY;
        pointerX = pointer.x(); pointerY = pointer.y();
        if (!moved && !pointer.leftPressed()) return false;
        int width = Math.clamp(logicalWidth.getAsInt(), 320, 800);
        int panelWidth = Math.min(width - 24, 376), left = (width - panelWidth) / 2;
        var layout = panelLayout();
        int total = setup ? fields().size() : modeCount();
        int firstIndex = 0;
        if (setup) {
            clampScroll(layout.visibleRows(), total);
            firstIndex = setupScroll;
        }
        int visible = Math.min(layout.visibleRows(), total - firstIndex);
        for (int slot = 0; slot < visible; slot++) {
            int index = firstIndex + slot;
            int top = layout.listTop() + slot * layout.rowPitch();
            if (!pointer.over(left + 7, top, panelWidth - 14, layout.rowHeight())) continue;
            if (setup) row = index; else selectedMode = index;
            errorKey = "";
            if (pointer.leftPressed()) {
                if (setup) activate(focusedField());
                else { mode = Mode.values()[selectedMode]; setup = true; row = 0; setupScroll = 0; }
                return true;
            }
            break;
        }
        return false;
    }

    private void change(Field field, int direction) {
        switch (field) {
            case PLAYER_ONE -> playerOne = playerOne == CharacterChoice.SONIC ? CharacterChoice.TAILS : CharacterChoice.SONIC;
            case PLAYER_TWO -> playerTwo = playerTwo == CharacterChoice.SONIC ? CharacterChoice.TAILS : CharacterChoice.SONIC;
            case ACT -> practiceAct = 1 - practiceAct;
            case VIEWPORT -> viewport = Viewport.values()[Math.floorMod(viewport.ordinal() + direction, Viewport.values().length)];
            case EXPOSURE -> lanHost = !lanHost;
            case REWINDS_HOLE -> rewinds = new RewindAllowance.Rules(cycle(new int[]{0, 3, 5, -1}, rewinds.perHole(), direction), rewinds.perTurn());
            case REWINDS_TURN -> rewinds = new RewindAllowance.Rules(rewinds.perHole(), cycle(new int[]{1, 3, -1}, rewinds.perTurn(), direction));
            default -> { }
        }
    }

    private static int cycle(int[] values, int current, int direction) {
        for (int i = 0; i < values.length; i++) if (values[i] == current) return values[Math.floorMod(i + direction, values.length)];
        throw new IllegalArgumentException("Unknown rewind setting");
    }

    private void updateEditor(InputHandler input, String text) {
        if (MenuInput.textBack(input)) { editing = false; errorKey = ""; return; }
        if (MenuInput.textKeyRepeated(input, GLFW_KEY_BACKSPACE)) {
            if (!editBuffer.isEmpty()) editBuffer = editBuffer.substring(0, editBuffer.length() - 1);
            replaceOnType = false; errorKey = "";
        }
        if (!text.isEmpty()) {
            if (replaceOnType) editBuffer = "";
            replaceOnType = false; errorKey = "";
            int limit = focusedField() == Field.PORT ? 6 : 253;
            for (int i = 0; i < text.length() && editBuffer.length() < limit; i++) {
                char c = text.charAt(i);
                if (focusedField() == Field.PORT ? c >= '0' && c <= '9' : c >= 32 && c <= 126) editBuffer += c;
            }
        }
        if (!MenuInput.textAccept(input)) return;
        if (focusedField() == Field.ADDRESS) {
            if (editBuffer.isBlank()) { errorKey = "setup.error.address"; replaceOnType = true; return; }
            address = editBuffer.trim();
        } else {
            if (!validPort(editBuffer)) { errorKey = "setup.error.port"; replaceOnType = true; return; }
            portText = editBuffer;
        }
        editing = false; errorKey = "";
    }

    private static boolean validPort(String text) {
        if (text.isEmpty() || text.length() > 5) return false;
        try { int port = Integer.parseInt(text); return port >= 1 && port <= 65535; }
        catch (NumberFormatException invalid) { return false; }
    }

    private void launch() {
        if (address.isBlank() || !validPort(portText)) { errorKey = "setup.error.launch"; return; }
        Selection choice = new Selection(mode, playerOne, playerTwo, mode == Mode.PRACTICE ? practiceAct : 0,
                address, Integer.parseInt(portText), viewport, rewinds, mode == Mode.HOST && lanHost);
        launchConsumer.accept(choice);
        selected = choice; exitAction = TitleScreenAction.ONE_PLAYER; state = State.EXITING;
    }

    private List<Field> fields() {
        return switch (mode) {
            case PRACTICE -> List.of(Field.PLAYER_ONE, Field.ACT, Field.VIEWPORT, Field.REWINDS_HOLE, Field.REWINDS_TURN, Field.START, Field.BACK);
            case LOCAL -> List.of(Field.PLAYER_ONE, Field.PLAYER_TWO, Field.VIEWPORT, Field.REWINDS_HOLE, Field.REWINDS_TURN, Field.START, Field.BACK);
            case HOST -> List.of(Field.PLAYER_ONE, Field.VIEWPORT, Field.REWINDS_HOLE, Field.REWINDS_TURN, Field.PORT, Field.EXPOSURE, Field.START, Field.BACK);
            case JOIN -> List.of(Field.PLAYER_ONE, Field.VIEWPORT, Field.REWINDS_HOLE, Field.REWINDS_TURN, Field.ADDRESS, Field.PORT, Field.START, Field.BACK);
        };
    }

    /** The ROM-backed backdrop covers the viewport without a direct GL clear-color call. */
    @Override public void setClearColor() { }

    @Override public void draw(GraphicsManager injectedGraphics) {
        if (injectedGraphics != null) {
            this.graphics = injectedGraphics;
            this.logicalWidth = injectedGraphics::getProjectionWidth;
        }
        draw();
    }

    @Override public void draw() {
        if (state == State.INACTIVE) return;
        Objects.requireNonNull(graphics, "Rendering the menu requires injected graphics");
        refreshMetrics();
        int width = Math.clamp(logicalWidth.getAsInt(), 320, 800);
        if (titleArt != null) titleArt.draw(graphics, width, animationTick);
        drawMenu(buffers.canvas(graphics, width, 224, lettering));
    }

    void drawMenu(GolfCanvas c) {
        int width = c.width();
        if (titleArt == null) backdrop(c); // Geometry-only preview and input fixtures need no ROM.
        var layout = panelLayout();
        // The banner drops in and settles; the menu panel rises after it.
        float banner = GolfMotion.easeOutBack(GolfMotion.progress(animationTick, 22));
        var top = c.offset(0, GolfMotion.lerp(-30, 0, banner));
        String bannerText = messages.text("title.banner");
        int bannerW = Math.min(width - 12, Math.max(236, c.textWidth(bannerText, 2) + 20));
        int bannerLeft = (width - bannerW) / 2;
        top.rect(bannerLeft + 2, 4, bannerW, 22, 0x3A0A1A, 0.6f);
        top.rect(bannerLeft, 2, bannerW, 22, 0xAC2638);
        top.rect(bannerLeft, 2, bannerW, 2, 0xE0505E);
        top.frame(bannerLeft, 2, bannerW, 22, GolfText.GOLD);
        if (c.scale(bannerText, 2, width - 32) == 2) {
            top.centered(bannerText, 8, 2, 0x641B36);
            top.centered(bannerText, 7, 2, GolfText.GOLD);
        } else {
            top.centered(bannerText, 2 + Math.max(1, (22 - c.textHeight(bannerText, 1)) / 2), 1, GolfText.GOLD);
        }
        // A glint sweeps across the title every few seconds.
        long glint = Math.floorMod(animationTick, 240);
        if (glint < 30) top.rect(bannerLeft + (int) (glint * bannerW / 30) - 6, 3, 4, 20, GolfOverlay.WHITE, 0.35f);
        var subtitle = c.fade(GolfMotion.progress(animationTick - 10, 14));
        String subText = messages.text("title.subtitle");
        int subW = Math.min(width - 12, Math.max(112, c.textWidth(subText, 1) + 12));
        int subH = Math.max(10, c.textHeight(subText, 1) + 3) + c.accents();
        subtitle.rect((width - subW) / 2, 24, subW, subH, 0x15254F);
        subtitle.centered(subText, 24 + Math.max(1, (subH + c.accents() - c.textHeight(subText, 1)) / 2), 1, GolfText.CREAM);
        int panelWidth = Math.min(width - 24, 376), left = (width - panelWidth) / 2;
        var panel = c.offset(0, GolfMotion.lerp(130, 0, GolfMotion.easeOut(GolfMotion.progress(animationTick - 6, 24))));
        panel.rect(left + 2, layout.panelTop() + 2, panelWidth, layout.panelHeight(), 0x06112B, 0.8f);
        panel.rect(left, layout.panelTop(), panelWidth, layout.panelHeight(), 0x15254F, 0.96f);
        panel.rect(left, layout.panelTop(), panelWidth, 1, 0x3D5FA8);
        panel.frame(left, layout.panelTop(), panelWidth, layout.panelHeight(), GolfText.GOLD);
        // Page changes slide the contents in from the side they lead to.
        float page = GolfMotion.easeOut(GolfMotion.progress(animationTick - pageTick, 12));
        var content = panel.offset(Math.round((1 - page) * (setup ? 18 : -18)), 0).fade(page);
        if (setup) drawSetup(content, left, panelWidth, layout);
        else drawModes(content, left, panelWidth, layout);
        var footer = c.fade(GolfMotion.progress(animationTick - 20, 12));
        String hintText = c.fit(controlsHint(), width - 12, 1);
        int footW = Math.min(width - 8, Math.max(222, c.textWidth(hintText, 1) + 12));
        footer.rect((width - footW) / 2, layout.footerTop(), footW, layout.footerHeight(), 0x15254F, 0.96f);
        footer.centered(hintText, layout.footerTop() + Math.max(1, (layout.footerHeight() - c.textHeight(hintText, 1)) / 2), 1, GolfText.CREAM);
    }

    /** Highlight bar eases from the previous row; the selected label's cursor nudges in time. */
    private int highlightY(int index, int first, int spacing) {
        float t = GolfMotion.easeOut(GolfMotion.progress(animationTick - rowTick, 6));
        return GolfMotion.lerp(first + fromRow * spacing, first + index * spacing, t);
    }

    private void backdrop(GolfCanvas c) {
        int width = c.width();
        c.rect(0, 0, width, 224, GolfText.BLUE, 1);
        for (int y = 52; y < 78; y++) {
            int rise = y - 52;
            c.rect(0, y, width, 1, y < 62 ? 0x56A185 : 0x278B69, 1);
            int hillWidth = Math.min(width, 80 + rise * 9);
            c.rect((width - hillWidth) / 2, y, hillWidth, 1, 0x33835D, 1);
        }
        c.rect(0, 204, width, 20, 0x1F654E, 1);
        c.rect(width - 29, 52, 2, 23, GolfText.CREAM, 1);
        for (int i = 0; i < 10; i++) c.rect(width - 27, 52 + i, 12 - i, 1, GolfText.GOLD, 1);
        c.rect(23, 62, 7, 7, GolfText.CREAM, 1);
        c.rect(25, 64, 1, 1, 0xB4C9BD, 1);
        c.rect(28, 67, 1, 1, 0xB4C9BD, 1);
    }

    private String modeLabel(Mode mode) {
        return switch (mode) {
            case PRACTICE -> messages.text("mode.practice");
            case LOCAL -> messages.text("mode.local");
            case HOST -> messages.text("mode.host");
            case JOIN -> messages.text("mode.join");
        };
    }

    private void drawModes(GolfCanvas c, int left, int panelWidth, PanelLayout layout) {
        String heading = c.fit(messages.text("menu.modes.heading"), panelWidth - 24, 1);
        c.text(heading, left + 12, layout.panelTop() + 6, 1, GolfText.CREAM);
        c.rect(left + 7, highlightY(selectedMode, layout.listTop(), layout.rowPitch()), panelWidth - 14, layout.rowHeight(), 0xAC2638);
        int nudge = Math.round(GolfMotion.pulse(animationTick, 30));
        for (int i = 0; i < modeCount(); i++) {
            String label = c.fit(modeLabel(Mode.values()[i]), panelWidth - 36, 1);
            int textOffset = Math.max(0, (layout.rowHeight() - c.textHeight(label, 1)) / 2);
            int y = layout.listTop() + i * layout.rowPitch() + textOffset;
            boolean on = i == selectedMode;
            c.text((on ? ">" : " "), left + 12 + (on ? nudge : 0), layout.listTop() + i * layout.rowPitch() + Math.max(1, (layout.rowHeight() - 7) / 2), 1, GolfText.GOLD);
            c.text(label, left + 24, y, 1, on ? GolfText.GOLD : GolfText.CREAM);
        }
        String tagline = c.fit(messages.text("menu.modes.tagline"), panelWidth - 24, 1);
        int tagY = lettering.capitals() ? 197 - accented() : layout.panelTop() + layout.panelHeight() - c.textHeight(tagline, 1) - 3;
        c.text(tagline, left + 12, tagY, 1, 0x90B9E7);
    }

    private void drawSetup(GolfCanvas c, int left, int panelWidth, PanelLayout layout) {
        List<Field> fields = fields();
        clampScroll(layout.visibleRows(), fields.size());
        String header = c.fit(modeLabel(mode), panelWidth - 24, 1);
        c.text(header, left + 12, layout.panelTop() + 6, 1, GolfText.GOLD);
        int selectedSlot = row - setupScroll;
        int highlightTop = layout.visibleRows() == fields.size()
                ? highlightY(row, layout.listTop(), layout.rowPitch())
                : layout.listTop() + selectedSlot * layout.rowPitch();
        c.rect(left + 7, highlightTop, panelWidth - 14, layout.rowHeight(), 0xAC2638);
        int end = Math.min(fields.size(), setupScroll + layout.visibleRows());
        for (int i = setupScroll; i < end; i++) {
            int slot = i - setupScroll;
            Field field = fields.get(i);
            int rowTop = layout.listTop() + slot * layout.rowPitch();
            String label = switch (field) {
                case PLAYER_ONE -> messages.text(mode == Mode.HOST || mode == Mode.JOIN ? "setup.your_character" : "setup.player_one");
                case PLAYER_TWO -> messages.text("setup.player_two");
                case ACT -> messages.text("setup.practice_act");
                case VIEWPORT -> messages.text("setup.viewport");
                case ADDRESS -> messages.text("setup.address");
                case PORT -> messages.text("setup.port");
                case EXPOSURE -> messages.text("setup.host_access");
                case REWINDS_HOLE -> messages.text("setup.rewinds_hole");
                case REWINDS_TURN -> messages.text("setup.rewinds_turn");
                case START -> messages.text("setup.start");
                case BACK -> messages.text("setup.back");
                default -> "";
            };
            String value = switch (field) {
                case PLAYER_ONE -> playerOne.name();
                case PLAYER_TWO -> playerTwo.name();
                case ACT -> messages.text("setup.value.act", Map.of("act", practiceAct + 1));
                case VIEWPORT -> messages.text("setup.value.viewport", Map.of("width", viewport.pixelWidth()));
                case ADDRESS -> address;
                case PORT -> portText;
                case REWINDS_HOLE -> rewinds.perHole() == 0 ? messages.text("setup.value.off") : RewindAllowance.Rules.label(rewinds.perHole());
                case REWINDS_TURN -> RewindAllowance.Rules.label(rewinds.perTurn());
                case EXPOSURE -> messages.text(lanHost ? "setup.value.lan_invite" : "setup.value.loopback_only");
                default -> "";
            };
            boolean on = i == row;
            if (editing && on) value = editBuffer + (GolfMotion.blink(animationTick, 30) ? "_" : " ");
            else if (on && !value.isEmpty() && field != Field.ADDRESS && field != Field.PORT) value = "< " + value + " >";
            int maxValueW = Math.max(72, panelWidth / 2 - 16);
            value = c.fit(value, maxValueW, 1);
            int valueW = c.textWidth(value, 1);
            int labelRoom = Math.max(40, panelWidth - 28 - valueW - (value.isEmpty() ? 0 : 12));
            label = c.fit(label, labelRoom, 1);
            int labelY = rowTop + (lettering.capitals() ? 2 + accented() : Math.max(0, (layout.rowHeight() - c.textHeight(label, 1)) / 2));
            int valueY = rowTop + (lettering.capitals() ? 2 + accented() : Math.max(0, (layout.rowHeight() - c.textHeight(value, 1)) / 2));
            c.text(label, left + 12, labelY, 1, on ? GolfText.GOLD : GolfText.CREAM);
            int valueColour = field == Field.PLAYER_ONE || field == Field.PLAYER_TWO
                    ? GolfOverlay.characterColour(field == Field.PLAYER_ONE ? playerOne.name() : playerTwo.name()) : GolfText.CREAM;
            if (field == Field.PLAYER_ONE || field == Field.PLAYER_TWO)
                c.rect(left + panelWidth - 16 - valueW - 6, valueY + 1, 4, 5, valueColour);
            c.text(value, left + panelWidth - 12 - valueW, valueY, 1, GolfText.CREAM);
        }
        if (setupScroll > 0) c.text("^", left + panelWidth - 12, layout.panelTop() + 6, 1, GolfText.GOLD);
        if (end < fields.size()) c.text("v", left + panelWidth - 12, layout.panelTop() + layout.panelHeight() - 12, 1, GolfText.GOLD);
        String help = !errorKey.isEmpty() ? messages.text(errorKey)
                : editing ? messages.text("setup.help.editing")
                : focusedField() == Field.REWINDS_HOLE || focusedField() == Field.REWINDS_TURN ? messages.text("setup.help.rewinds")
                : mode == Mode.JOIN || mode == Mode.HOST ? messages.text("setup.help.online")
                : messages.text("setup.help.options");
        String fittedHelp = c.fit(help, panelWidth - 28, 1);
        int helpY = lettering.capitals() ? 198 - accented() : layout.panelTop() + layout.panelHeight() - c.textHeight(fittedHelp, 1) - 3;
        c.text(fittedHelp, left + 12, helpY, 1, errorKey.isEmpty() ? 0x90B9E7 : GolfText.GOLD);
    }

    /** Host and Join need a typed address and give no message when nobody answers, so Android shows only Practice and Local. */
    private static int modeCount() {
        return isAndroid() ? 2 : Mode.values().length;
    }

    /** Android's ART reports Dalvik. MenuInput exposes gamepad labels but no touch prompt. */
    private static boolean isAndroid() {
        return "Dalvik".equals(System.getProperty("java.vm.name"));
    }
}
