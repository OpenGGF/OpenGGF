package com.openggf.game;

import com.openggf.i18n.UiMessages;
import com.openggf.control.InputActionMasks;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.control.PlayerInputState;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.SolidColorTexture;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.ToIntFunction;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.GL_BLEND;
import static com.openggf.platform.gl.GL.GL_ONE_MINUS_SRC_ALPHA;
import static com.openggf.platform.gl.GL.GL_SRC_ALPHA;
import static com.openggf.platform.gl.GL.glBlendFunc;
import static com.openggf.platform.gl.GL.glEnable;

/**
 * Legal disclaimer screen shown on engine startup before the master title
 * screen. Shows the five-second wait on Continue and chains entry/exit
 * fades through {@link FadeManager}.
 */
public class LegalDisclaimerScreen {

    private static final Logger LOGGER = Logger.getLogger(LegalDisclaimerScreen.class.getName());
    private static final int SCREEN_W = 320;
    private static final int SCREEN_H = 224;

    /** Side margin in px on each edge: the body panel's inset plus its padding. */
    private static final int SIDE_MARGIN = 22;

    /** Maximum width in px for a wrapped body line. */
    static final int BODY_MAX_WIDTH = SCREEN_W - (SIDE_MARGIN * 2);

    /** Select the authored compact font; glyphs remain on the native pixel grid. */
    static final float BODY_SCALE = 0.75f;

    /** Pixel advance from one body line to the next. */
    static final int BODY_LINE_HEIGHT = 10;

    /** Pixel gap inserted for each empty paragraph entry. */
    static final int BODY_PARAGRAPH_GAP = 6;

    /** First body line baseline Y. */
    static final int BODY_START_Y = 41;

    /** Dismiss prompt baseline Y. Body must not extend past this. */
    static final int PROMPT_Y = MenuChrome.FOOTER_Y;

    /** Pulse cycle period (frames). 90 frames = 1.5 s at 60 fps. */
    static final int PROMPT_PULSE_PERIOD_FRAMES = 90;

    private static final double PROMPT_PULSE_OMEGA =
            2.0 * Math.PI / PROMPT_PULSE_PERIOD_FRAMES;

    /**
     * Historical English source fixture, one entry per paragraph. Runtime content is read only
     * from the source catalog; this fixture retains the monospaced wrapping regression.
     * Word-wrapped at draw time
     * by {@link #wrapParagraph} so the layout survives font-metric changes.
     * Empty string entries produce a blank line between paragraphs.
     * Package-private so {@link TestLegalDisclaimerTextWrap} can verify
     * the wrapped body fits before the dismiss prompt.
     */
    static final String[] BODY_PARAGRAPHS = {
        "OpenGGF is an independent, open-source reimplementation of the original Sonic the Hedgehog games for the Sega Mega Drive / Genesis. It is developed and verified against community-maintained disassemblies.",
        "",
        "No copyrighted Sega assets are distributed with this engine. ROM data, sprites, music, and all other game assets must be supplied by the user from a legally obtained copy.",
        "",
        "This project is not affiliated with or endorsed by Sega. Sonic the Hedgehog and all related characters, names, and trademarks are the property of Sega Corporation, to which no claim is made."
    };

    private long localeRevision = -1;
    private long textRevision = -1;
    private int bodyPage;
    private List<List<String>> bodyPages = List.of(List.of());
    private String confirmKey = "Enter";
    private boolean controller;

    private final FadeManager fadeManager;
    private final com.openggf.configuration.SonicConfigurationService config;
    private LanguagePickerScreen languagePicker;
    private String languageKey = "F1";
    private final LegalDisclaimerState state = new LegalDisclaimerState();

    private TexturedQuadRenderer renderer;
    private PixelFont font;
    private int solidWhiteTextureId;
    private List<String> wrappedBodyLines;
    private int logicalWidth = SCREEN_W;

    public LegalDisclaimerScreen(FadeManager fadeManager) {
        this(fadeManager, null);
    }

    public LegalDisclaimerScreen(FadeManager fadeManager,
                                 com.openggf.configuration.SonicConfigurationService config) {
        this.fadeManager = Objects.requireNonNull(fadeManager, "fadeManager");
        this.config = config;
    }

    public void initialize() {
        try {
            renderer = new TexturedQuadRenderer();
            renderer.init();
            font = new MenuPixelFont();
            font.init("pixel-font.png", renderer);
            solidWhiteTextureId = SolidColorTexture.createWhite();
            refreshLocalizedBody();
            fadeManager.startFadeFromBlack(state::onFadeInComplete);
            LOGGER.info("Legal disclaimer screen initialized");
        } catch (IOException e) {
            LOGGER.severe("Failed to initialize legal disclaimer screen: " + e.getMessage());
            throw new RuntimeException("Failed to initialize legal disclaimer screen", e);
        }
    }

    public void update(InputHandler inputHandler) {
        refreshLocalizedBody();
        if (languagePicker != null) {
            if (languagePicker.update(inputHandler)) languagePicker = null;
            state.tick(false);
            return;
        }
        languageKey = MenuInput.detailsLabel(inputHandler);
        if (config != null && MenuInput.details(inputHandler)) {
            languagePicker = new LanguagePickerScreen(
                    config.getString(com.openggf.configuration.SonicConfiguration.UI_LANGUAGE),
                    tag -> UiLanguageSettings.save(config, tag));
            state.tick(false);
            return;
        }
        confirmKey = MenuInput.confirmLabel(inputHandler);
        controller = MenuInput.controller(inputHandler);
        PlayerInputState p1 = inputHandler.logical().player1();
        boolean p1LogicalDismiss = (p1.actionPressedMask() & InputActionMasks.ACTION_ALL) != 0
                || p1.startPressed();
        boolean keyPressed = MenuInput.accept(inputHandler) || inputHandler.isAnyKeyJustPressed()
                || p1LogicalDismiss || MenuInput.pointer(inputHandler, SCREEN_W, SCREEN_H).leftPressed();
        boolean movedBack = bodyPage > 0 && (MenuInput.left(inputHandler) || MenuInput.up(inputHandler));
        if (movedBack) { bodyPage--; keyPressed = false; }
        if (keyPressed && hasNextPage()) {
            bodyPage++;
            keyPressed = false;
        }
        boolean enteredExiting = state.tick(keyPressed);
        if (enteredExiting) {
            fadeManager.startFadeToBlack(state::onFadeOutComplete);
        }
    }

    public void draw() {
        if (renderer == null) {
            return;
        }
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

        drawContent();
    }

    /** Package-private command seam for layout tests without an OpenGL context. */
    void drawForTesting() {
        drawContent();
    }

    private void drawContent() {
        if (languagePicker != null) { languagePicker.render(font, logicalWidth); return; }

        // Solid black underlay (separate texture; not batched with text) so fades start from black.
        renderer.drawTexture(solidWhiteTextureId, 0, 0, backdropWidthForWidth(logicalWidth), SCREEN_H,
                0f, 0f, 0f, 1f);

        refreshLocalizedBody();
        font.beginMegaBatch();
        if (font instanceof MenuPixelFont menu) {
            menu.drawStaticPage(new Page(logicalWidth, bodyPage, localeRevision, textRevision), this::drawPage);
        } else {
            drawPage();
        }
        drawFooter();
        font.endMegaBatch();
    }

    private record Page(int width, int number, long locale, long metrics) { }

    private void drawPage() {
        MenuChrome.background(font, backdropWidthForWidth(logicalWidth));
        MenuChrome.header(font, backdropWidthForWidth(logicalWidth), UiMessages.text("legal.header"), UiMessages.text("legal.fan_project"));
        int origin = nativeOriginForWidth(logicalWidth);
        MenuChrome.descriptionBox(font, origin + 12, BODY_START_Y - 6, SCREEN_W - 24,
                PROMPT_Y - BODY_START_Y - 1, List.of(), List.of());

        // Body — iterate cached wrapped lines (computed once at init).
        int bodyY = BODY_START_Y + (font instanceof MenuPixelFont menu ? menu.lineMetrics(BODY_SCALE).above() : 0);
        for (String line : bodyPages.get(bodyPage)) {
            if (line.isEmpty()) {
                bodyY += BODY_PARAGRAPH_GAP;
                continue;
            }
            int bodyX = com.openggf.graphics.text.HostText.shared().shape(line,
                    com.openggf.graphics.text.TextFace.COMPACT, com.openggf.graphics.text.HostTextContext.current()).rightToLeft()
                    ? origin + SCREEN_W - SIDE_MARGIN - font.measureWidth(line, BODY_SCALE) : origin + SIDE_MARGIN;
            font.drawText(line, bodyX, bodyY, BODY_SCALE,
                    MenuChrome.TEXT[0], MenuChrome.TEXT[1], MenuChrome.TEXT[2], 1f);
            bodyY += bodyLineHeight();
        }
    }

    private boolean hasNextPage() {
        return bodyPage + 1 < bodyPages.size();
    }

    private void drawFooter() {
        int width = backdropWidthForWidth(logicalWidth);
        boolean showPrompt = state.isDismissPromptVisible();
        boolean nextPage = hasNextPage();
        List<MenuChrome.Hint> hints = new ArrayList<>(2);
        if (config != null) hints.add(MenuChrome.hint(languageKey, UiMessages.text("legal.language_action")));
        if (showPrompt) {
            String action = nextPage
                    ? UiMessages.text("legal.next_action", java.util.Map.of("page", bodyPage + 1, "count", bodyPages.size()))
                    : UiMessages.text("legal.continue_action");
            hints.add(MenuChrome.hint(confirmKey, action));
        }
        MenuChrome.footer(font, width, null, hints, controller);

        // Language and Next work throughout the wait. Only Continue is gated.
        if (!showPrompt || nextPage) return;
        var target = MenuChrome.footerLayout(width, null, hints, 0).targets().getLast();
        boolean ready = state.getPhase() == LegalDisclaimerState.Phase.DISMISSIBLE;
        float veil = ready
                ? .125f * (1f - (float) Math.cos(state.getDismissibleFrameCounter() * PROMPT_PULSE_OMEGA))
                : .45f;
        if (veil > 0) MenuChrome.fill(font, target.x(), target.y(), target.width(), target.height(), MenuChrome.INK, veil);
        if (!ready) {
            // Leave the final pixel unfilled until the same tick that enables dismissal.
            int filled = target.width() * state.getReadingFrameCounter() / LegalDisclaimerState.READING_FRAMES;
            MenuChrome.fill(font, target.x(), SCREEN_H - 3, target.width(), 2, MenuChrome.EDGE);
            if (filled > 0) MenuChrome.fill(font, target.x(), SCREEN_H - 3, filled, 2, MenuChrome.GOLD);
        }
    }

    private int bodyLineHeight() {
        return font instanceof MenuPixelFont menu ? Math.max(BODY_LINE_HEIGHT, menu.lineHeight(BODY_SCALE)) : BODY_LINE_HEIGHT;
    }

    private void refreshLocalizedBody() {
        long locale = UiMessages.revision();
        long metrics = com.openggf.graphics.text.HostTextContext.revision();
        if (font == null || locale == localeRevision && metrics == textRevision && wrappedBodyLines != null) return;
        if (!(font instanceof MenuPixelFont) && wrappedBodyLines != null) {
            bodyPages = paginateBody(wrappedBodyLines, bodyLineHeight());
            localeRevision = locale;
            textRevision = metrics;
            return;
        }
        wrappedBodyLines = com.openggf.graphics.text.HostText.shared().wrap(UiMessages.text("legal.body"),
                BODY_MAX_WIDTH, com.openggf.graphics.text.TextFace.COMPACT,
                com.openggf.graphics.text.HostTextContext.current());
        bodyPages = paginateBody(wrappedBodyLines, bodyLineHeight());
        bodyPage = Math.clamp(bodyPage, 0, bodyPages.size() - 1);
        localeRevision = locale;
        textRevision = metrics;
    }

    /**
     * Measured-pitch pagination keeps every wrapped line reachable above the prompt. A paragraph that
     * would run over the end of a page starts the next one instead when it fits there whole.
     */
    static List<List<String>> paginateBody(List<String> lines, int lineHeight) {
        int available = PROMPT_Y - BODY_START_Y - Math.max(8, lineHeight);
        List<List<String>> pages = new ArrayList<>();
        List<String> page = new ArrayList<>();
        int height = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int pitch = line.isEmpty() ? BODY_PARAGRAPH_GAP : lineHeight;
            int room = pitch;
            if (!line.isEmpty() && (i == 0 || lines.get(i - 1).isEmpty())) {
                int end = i;
                while (end < lines.size() && !lines.get(end).isEmpty()) end++;
                int paragraph = (end - i) * lineHeight;
                if (paragraph <= available) room = paragraph;
            }
            if (!page.isEmpty() && height + room > available) {
                pages.add(List.copyOf(page));
                page.clear();
                height = 0;
            }
            page.add(line);
            height += pitch;
        }
        if (!page.isEmpty() || pages.isEmpty()) pages.add(List.copyOf(page));
        return List.copyOf(pages);
    }

    /**
     * Greedy word-wrap. Decoupled from {@link PixelFont} so it can be tested
     * without OpenGL: the caller supplies the per-string width measure.
     * Words longer than {@code maxWidth} get their own line (do not loop or
     * truncate). An empty input returns a single empty line so the caller
     * can preserve paragraph break spacing.
     */
    static List<String> wrapParagraph(String paragraph,
                                      ToIntFunction<String> measure,
                                      int maxWidth) {
        if (paragraph.isEmpty()) {
            return List.of("");
        }
        List<String> out = new ArrayList<>();
        String[] words = paragraph.split(" ");
        StringBuilder current = new StringBuilder();
        for (String word : words) {
            if (current.length() == 0) {
                current.append(word);
                continue;
            }
            String candidate = current + " " + word;
            if (measure.applyAsInt(candidate) <= maxWidth) {
                current.setLength(0);
                current.append(candidate);
            } else {
                out.add(current.toString());
                current.setLength(0);
                current.append(word);
            }
        }
        if (current.length() > 0) {
            out.add(current.toString());
        }
        return out;
    }

    /** Supplies the current logical width for the next legal-screen draw. */
    public void setViewportWidth(int logicalWidth) {
        int next = Math.max(SCREEN_W, logicalWidth);
        if (this.logicalWidth != next) {
            this.logicalWidth = next;
            localeRevision = -1;
        }
    }

    static int nativeOriginForWidth(int logicalWidth) {
        return (logicalWidth - SCREEN_W) / 2;
    }

    static int backdropWidthForWidth(int logicalWidth) {
        return Math.max(SCREEN_W, logicalWidth);
    }

    static int centeredTextXForWidth(int logicalWidth, int textWidth) {
        return nativeOriginForWidth(logicalWidth) + (SCREEN_W - textWidth) / 2;
    }

    public void setProjectionMatrix(float[] projectionMatrix) {
        if (renderer != null && projectionMatrix != null) {
            renderer.setProjectionMatrix(projectionMatrix);
        }
    }

    public boolean isDismissed() {
        return state.isDismissed();
    }

    public void cleanup() {
        if (font != null) {
            font.cleanup();
        }
        PngTextureLoader.deleteTexture(solidWhiteTextureId);
        if (renderer != null) {
            renderer.cleanup();
        }
        LOGGER.info("Legal disclaimer screen cleaned up");
    }
}
