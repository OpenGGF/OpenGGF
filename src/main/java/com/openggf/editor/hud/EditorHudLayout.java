package com.openggf.editor.hud;

/**
 * Window-resolution layout for the controller-first editor HUD. UI units are a whole number of
 * framebuffer pixels, chosen so the HUD always has at least 640x360 units: the engine's 9x10 menu
 * font then reads at 18-30 screen pixels on ordinary 720p-4K displays, which suits a couch as well
 * as a desk. In the level view the level fills the window behind the chrome ({@link #world}); every
 * other view keeps the native-sized game at an integer scale inside the stage, never under a panel.
 */
public final class EditorHudLayout {
    public record Rect(float x, float y, float w, float h) {
        public float right() { return x + w; }
        public float bottom() { return y + h; }
        public boolean contains(double px, double py) { return px >= x && py >= y && px < x + w && py < y + h; }
        public Rect inset(float d) { return new Rect(x + d, y + d, Math.max(0, w - 2 * d), Math.max(0, h - 2 * d)); }
    }

    static final int TOP_BAR = 22;
    static final int PROMPT_BAR = 18;
    static final int DOCK = 60;
    static final int GAP = 6;
    /** One line of help between the game and the dock in the level view. */
    static final int HELP_LINE = 12;
    /** Narrowest workbench that still shows an 8x8 block at 32 units per cell beside its details. */
    static final int MIN_WORKBENCH = 300;
    /** Below this the workbench takes the place of the game instead of standing beside it. */
    static final int SMALLEST_WORKBENCH = 200;

    private final int uiScale;
    private final int dockHeight;
    private final int width;
    private final int height;
    private final Rect stage;
    private final Rect workbench;
    private final int[] gameViewport;
    private final Rect game;
    /** The native-sized picture inside a level view, for the engine's own overlays; null elsewhere. */
    private int[] nativeViewport;
    /** The floating hotbar, or null where the dock is a strip of its own or hidden. */
    private Rect bar;
    private boolean bare;

    private EditorHudLayout(int uiScale, int width, int height, Rect stage, Rect workbench, int[] gameViewport) {
        this(uiScale, DOCK, width, height, stage, workbench, gameViewport);
    }

    private EditorHudLayout(int uiScale, int dockHeight, int width, int height, Rect stage, Rect workbench,
                            int[] gameViewport) {
        this.uiScale = uiScale;
        this.dockHeight = dockHeight;
        this.width = width;
        this.height = height;
        this.stage = stage;
        this.workbench = workbench;
        this.gameViewport = gameViewport;
        this.game = new Rect(gameViewport[0] / (float) uiScale, gameViewport[1] / (float) uiScale,
                gameViewport[2] / (float) uiScale, gameViewport[3] / (float) uiScale);
    }

    /** Largest integer UI scale that keeps at least 640x360 units. */
    public static int uiScale(int framebufferWidth, int framebufferHeight) {
        return Math.max(1, Math.min(framebufferWidth / 640, framebufferHeight / 360));
    }

    /**
     * Lays out one frame. {@code workbench} selects the composition layout (block/chunk editing),
     * which shrinks the game to the largest integer scale that leaves room for the workbench.
     */
    public static EditorHudLayout of(int framebufferWidth, int framebufferHeight, int logicalWidth, int logicalHeight,
                                     boolean workbench) {
        return of(framebufferWidth, framebufferHeight, logicalWidth, logicalHeight, workbench, DOCK);
    }

    /** As {@link #of}, with a dock of {@code dockHeight} units (the route tape timeline needs both pads' tracks). */
    static EditorHudLayout of(int framebufferWidth, int framebufferHeight, int logicalWidth, int logicalHeight,
                              boolean workbench, int dockHeight) {
        int scale = uiScale(framebufferWidth, framebufferHeight);
        int width = framebufferWidth / scale;
        int height = framebufferHeight / scale;
        float stageTop = TOP_BAR + GAP;
        float stageBottom = height - PROMPT_BAR - dockHeight - GAP;
        Rect stage = new Rect(GAP, stageTop, Math.max(1, width - 2 * GAP), Math.max(1, stageBottom - stageTop));
        int maxScale = Math.max(1, Math.min((int) (stage.w() * scale) / Math.max(1, logicalWidth),
                (int) (stage.h() * scale) / Math.max(1, logicalHeight)));
        int gameScale = maxScale;
        Rect bench = null;
        float gameAreaX = stage.x();
        float gameAreaW = stage.w();
        if (workbench) {
            gameScale = 1;
            for (int s = maxScale; s >= 1; s--) {
                float gameUnits = logicalWidth * s / (float) scale;
                if (stage.w() - gameUnits - GAP >= MIN_WORKBENCH) { gameScale = s; break; }
            }
            float gameUnits = logicalWidth * gameScale / (float) scale;
            float benchW = Math.min(stage.w() - gameUnits - GAP, 460);
            if (benchW < SMALLEST_WORKBENCH) {
                // No room side by side: the workbench is what is being used, so it covers the game.
                benchW = Math.min(stage.w(), 460);
                bench = new Rect(stage.x() + (stage.w() - benchW) / 2f, stage.y(), benchW, stage.h());
            } else {
                float used = gameUnits + GAP + benchW;
                gameAreaX = stage.x() + (stage.w() - used) / 2f;
                gameAreaW = gameUnits;
                bench = new Rect(gameAreaX + gameUnits + GAP, stage.y(), benchW, stage.h());
            }
        }
        int gameW = logicalWidth * gameScale;
        int gameH = logicalHeight * gameScale;
        int gameX = Math.round(gameAreaX * scale + (gameAreaW * scale - gameW) / 2f);
        int gameY = Math.round(stage.y() * scale + (stage.h() * scale - gameH) / 2f);
        // On a tight fit the game moves up a little, so the help line still has its own space.
        if (!workbench && dockHeight == DOCK) gameY = Math.max((TOP_BAR + 2) * scale,
                Math.min(gameY, (height - PROMPT_BAR - dockHeight - HELP_LINE) * scale - gameH));
        return new EditorHudLayout(scale, dockHeight, width, height, stage, bench,
                inWindow(gameX, gameY, gameW, gameH, gameScale, framebufferWidth, framebufferHeight));
    }

    /** Graphics drivers refuse a picture that starts outside the window, so one too large for it is made to fit. */
    private static int[] inWindow(int x, int y, int w, int h, int scale, int windowW, int windowH) {
        float fit = Math.min(1, Math.min(windowW / (float) w, windowH / (float) h));
        w = Math.max(1, (int) (w * fit));
        h = Math.max(1, (int) (h * fit));
        return new int[] {Math.max(0, Math.min(x, windowW - w)), Math.max(0, Math.min(y, windowH - h)), w, h, scale};
    }

    /** Width the floating hotbar's panel keeps free around its slots. */
    static final int BAR_PAD = 6;

    /**
     * The level view: the level fills the window between the top bar and the prompts at the same whole
     * scale the native picture would have, with a hotbar {@code barWidth} units wide floating over it.
     * {@code bare} hides the chrome and gives the level the whole window.
     */
    static EditorHudLayout world(int framebufferWidth, int framebufferHeight, int logicalWidth, int logicalHeight,
                                 float barWidth, boolean bare) {
        EditorHudLayout framed = of(framebufferWidth, framebufferHeight, logicalWidth, logicalHeight, false);
        int scale = framed.uiScale, gameScale = framed.gameViewport[4];
        int top = bare ? 0 : TOP_BAR * scale;
        int bottom = bare ? framebufferHeight : (framed.height - PROMPT_BAR) * scale;
        var layout = new EditorHudLayout(scale, framed.width, framed.height, framed.stage, null,
                new int[] {0, top, framebufferWidth, Math.max(gameScale, bottom - top), gameScale});
        layout.nativeViewport = framed.gameViewport;
        layout.bare = bare;
        if (!bare) {
            float y = layout.dock().y() + 16 - BAR_PAD;
            layout.bar = new Rect((layout.width - barWidth) / 2f, y, barWidth, layout.promptBar().y() - 2 - y);
        }
        return layout;
    }

    /** Where the level view draws the level, or null outside it. */
    com.openggf.editor.EditorCanvasNavigation.Frame canvas(int framebufferHeight) {
        if (nativeViewport == null) return null;
        int barX = bar == null ? 0 : Math.round(bar.x() * uiScale), barW = bar == null ? 0 : Math.round(bar.w() * uiScale);
        int barH = bar == null ? 0 : gameViewport[1] + gameViewport[3] - Math.round(bar.y() * uiScale);
        return new com.openggf.editor.EditorCanvasNavigation.Frame(framebufferHeight, gameViewport[0], gameViewport[1],
                gameViewport[2], gameViewport[3], gameViewport[4], barX, barW, Math.clamp(barH, 0, gameViewport[3] - 1));
    }

    /** The native-sized picture {x, y, width, height, scale} from the top left, wherever the level itself is drawn. */
    int[] nativeViewport() { return (nativeViewport == null ? gameViewport : nativeViewport).clone(); }

    /** The hotbar's panel floating over the level, or null when the dock is a strip or hidden. */
    Rect bar() { return bar; }

    /** Whether the level fills the window behind the chrome. */
    boolean overLevel() { return nativeViewport != null; }

    /** Whole framebuffer pixels per level pixel at zoom 1. */
    int gameScale() { return gameViewport[4]; }

    /** Whether the chrome is hidden, leaving the whole window to the level. */
    boolean bare() { return bare; }

    /** A transient position picker gives the level the area normally used by panels and the dock. */
    static EditorHudLayout positionPicker(int framebufferWidth,int framebufferHeight,int logicalWidth,int logicalHeight) {
        int scale=uiScale(framebufferWidth,framebufferHeight),width=framebufferWidth/scale,height=framebufferHeight/scale;
        Rect stage=new Rect(GAP,TOP_BAR+GAP,width-2*GAP,Math.max(1,height-TOP_BAR-PROMPT_BAR-2*GAP));
        double fit=Math.min(stage.w()*scale/Math.max(1,logicalWidth),stage.h()*scale/Math.max(1,logicalHeight));
        double magnification=fit>=1?Math.floor(fit):fit;
        int w=Math.max(1,(int)(logicalWidth*magnification)),h=Math.max(1,(int)(logicalHeight*magnification));
        int x=Math.round(stage.x()*scale+(stage.w()*scale-w)/2),y=Math.round(stage.y()*scale+(stage.h()*scale-h)/2);
        return new EditorHudLayout(scale,width,height,stage,null,new int[]{x,y,w,h,fit>=1?(int)magnification:0});
    }

    public int uiScale() { return uiScale; }
    public int width() { return width; }
    public int height() { return height; }
    public Rect topBar() { return new Rect(0, 0, width, TOP_BAR); }
    public Rect dock() { return new Rect(0, height - PROMPT_BAR - dockHeight, width, dockHeight); }
    /** The help line, centred in the space the game leaves above the dock. */
    public Rect helpLine() {
        if (bare) return new Rect(0, height - HELP_LINE - GAP, width, HELP_LINE);
        // Over the level it sits just above the name of the chosen brush.
        if (nativeViewport != null) {
            // Both lines grow upward together with the language's lettering.
            int extra = EditorHudCanvas.extraLine(EditorHudCanvas.Size.SMALL);
            return new Rect(0, dock().y() - HELP_LINE - 4 - 2 * extra, width, HELP_LINE + extra);
        }
        float bottom = height - PROMPT_BAR - dockHeight, room = Math.max(HELP_LINE, bottom - game.bottom());
        return new Rect(0, bottom - room / 2 - HELP_LINE / 2f, width, HELP_LINE);
    }
    public Rect promptBar() { return new Rect(0, height - PROMPT_BAR, width, PROMPT_BAR); }
    public Rect stage() { return stage; }
    /** Composition workbench beside the game, or null at world depth. */
    public Rect workbench() { return workbench; }
    /** Whether the workbench lies over the game because the window is too narrow for both. */
    boolean workbenchCoversGame() { return workbench != null && workbench.x() < game.right() && game.x() < workbench.right(); }
    /** Game rectangle in UI units (top-left origin). */
    public Rect game() { return game; }
    /** Modal sheets cover the stage and dock, leaving the top bar and button prompts visible. */
    public Rect sheet() { return new Rect(GAP * 2, TOP_BAR + GAP, width - GAP * 4, height - TOP_BAR - PROMPT_BAR - GAP * 2); }

    /** Game viewport {x, y, width, height, scale} in framebuffer pixels with a top-left origin. */
    public int[] gameViewport() { return gameViewport.clone(); }
}
