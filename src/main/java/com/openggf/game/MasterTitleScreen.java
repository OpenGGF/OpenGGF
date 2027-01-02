package com.openggf.game;

import com.openggf.graphics.OrthoMatrix;
import com.openggf.i18n.UiMessages;
import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.game.preview.TitlePreviewProvider.Sequence;

import com.openggf.TraceSessionLauncher;
import com.openggf.control.HubIdleTimer;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.MenuInput;
import com.openggf.control.HubMenuInput;
import com.openggf.control.TouchMenuPointer;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomImageCatalogue;
import com.openggf.data.RomIdentity;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.platform.PlatformRuntime;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.launch.LaunchProfileStore;
import com.openggf.game.launch.HubProgressStore;
import com.openggf.graphics.PngTextureLoader;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.TitleScreenArt;
import com.openggf.graphics.SolidColorTexture;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.TextFace;
import com.openggf.ExternalFrameOrInputOwnership;
import com.openggf.game.session.EngineServices;
import com.openggf.game.playback.PlaybackBrowser;
import com.openggf.game.playback.PlaybackLibrary;
import com.openggf.game.playback.PlaybackLauncher;
import com.openggf.game.recording.menu.UserRecordingMenu;
import com.openggf.platform.AppUpdates;
import com.openggf.version.AppVersion;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static com.openggf.platform.gl.GL.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT;

/**
 * Master title screen shown on startup for game selection.
 * Runs before gameplay initialization, using host UI and ROM-backed preview textures.
 *
 * <p>The hub fits the native 320x224 viewport. The left pane preserves animated
 * ROM logos and their aspect ratio; the right pane exposes launch and engine actions.
 * Wider viewports expand the panes without changing the navigation model.
 */
public class MasterTitleScreen {

    private static final Logger LOGGER = Logger.getLogger(MasterTitleScreen.class.getName());
    static final int SCREEN_W = 320;
    private static final int SCREEN_H = 224;

    record PreviewLayout(int width, int height, float x, float y) {
    }

    public enum GameEntry {
        SONIC_1("Sonic The Hedgehog", "Sonic 1", "s1", SonicConfiguration.SONIC_1_ROM,
                "s1.gen"),
        SONIC_2("Sonic The Hedgehog 2", "Sonic 2", "s2", SonicConfiguration.SONIC_2_ROM,
                "s2.gen"),
        SONIC_3K("Sonic 3 & Knuckles", "Sonic 3K", "s3k", SonicConfiguration.SONIC_3K_ROM,
                "s3k.gen"),
        SONIC_CD("Sonic CD", "Sonic CD", "scd", SonicConfiguration.SONIC_CD_DISC, "");

        public final String displayName;
        public final String menuLabel;
        public final String gameId;
        public final SonicConfiguration romConfigKey;
        public final String expectedRomFilename;

        GameEntry(String displayName,
                  String menuLabel,
                  String gameId,
                  SonicConfiguration romConfigKey,
                  String expectedRomFilename) {
            this.displayName = displayName;
            this.menuLabel = menuLabel;
            this.gameId = gameId;
            this.romConfigKey = romConfigKey;
            this.expectedRomFilename = expectedRomFilename;
        }

        public boolean cartridge() {
            return GameModuleRegistry.mediaKind(GameId.fromCode(gameId)) == GameModuleRegistry.MediaKind.CARTRIDGE_ROM;
        }

        public static GameEntry fromGameId(String gameId) {
            for (GameEntry entry : values()) {
                if (entry.gameId.equalsIgnoreCase(gameId)) {
                    return entry;
                }
            }
            throw new IllegalArgumentException("Unknown game id: " + gameId);
        }

        /** Localized full title from the UI catalog, keeping the field intact for non-UI callers. */
        String localizedDisplayName() {
            return switch (this) {
                case SONIC_1 -> UiMessages.text("menu.menugameonboarding.sonic_the_hedgehog");
                case SONIC_2 -> UiMessages.text("menu.menugameonboarding.sonic_the_hedgehog_2");
                case SONIC_3K -> UiMessages.text("editor.editor_project_workspace.sonic_3_knuckles_138eayj");
                case SONIC_CD -> UiMessages.text("settings.value.scd");
            };
        }

        /** Localized short name from the UI catalog for hub hints, prompts and compact card labels. */
        String localizedMenuLabel() {
            return switch (this) {
                case SONIC_1 -> UiMessages.text("settings.value.s1");
                case SONIC_2 -> UiMessages.text("settings.value.s2");
                case SONIC_3K -> UiMessages.text("launch.value.sonic_3_k");
                case SONIC_CD -> UiMessages.text("settings.value.scd");
            };
        }
    }

    static String localizedDisplayName(MasterTitleEntry entry) {
        if (entry instanceof MasterTitleEntry.Suspended suspended) return localizedDisplayName(suspended.labelSource());
        if (entry instanceof MasterTitleEntry.Stock stock) return stock.game().localizedDisplayName();
        if (entry instanceof MasterTitleEntry.Hosted hosted && hosted.game() == GameId.SCD) {
            return UiMessages.text("settings.value.scd");
        }
        return entry.displayName();
    }

    static String localizedMenuLabel(MasterTitleEntry entry) {
        if (entry instanceof MasterTitleEntry.Suspended suspended) return localizedMenuLabel(suspended.labelSource());
        if (entry instanceof MasterTitleEntry.Stock stock) return stock.game().localizedMenuLabel();
        if (entry instanceof MasterTitleEntry.Hosted hosted && hosted.game() == GameId.SCD) {
            return UiMessages.text("settings.value.scd");
        }
        return entry.menuLabel();
    }

    public enum State {
        INACTIVE, FADE_IN, ACTIVE, ERROR_DISPLAY, CONFIRMING, EXITING
    }

    /** Host-owned feedback events emitted before any game ROM is selected. */
    public enum AudioCue {
        NAVIGATE("UI_NAVIGATE"),
        CONFIRM("UI_CONFIRM"),
        CANCEL("UI_CANCEL"),
        UNDO("UI_UNDO"),
        PLACE("UI_PLACE"),
        START("UI_START"),
        ERROR("UI_ERROR");

        private final String sfxName;

        AudioCue(String sfxName) {
            this.sfxName = sfxName;
        }

        public String sfxName() {
            return sfxName;
        }
    }

    @FunctionalInterface
    public interface AudioSink {
        AudioSink NO_OP = cue -> { };

        void play(AudioCue cue);
    }

    // Cloud sprite for parallax animation
    private static class CloudSprite {
        int textureId;
        float x;
        float y;
        float speed;
        int width;
        int height;

        CloudSprite(int textureId, float x, float y, float speed, int width, int height) {
            this.textureId = textureId;
            this.x = x;
            this.y = y;
            this.speed = speed;
            this.width = width;
            this.height = height;
        }

        void update(int vpWidth) {
            x += speed;
            // Wrap when fully off the right edge
            if (x > vpWidth) {
                x = -width;
            }
            // Wrap when fully off the left edge (negative speed)
            if (x + width < 0) {
                x = vpWidth;
            }
        }
    }

    private State state = State.INACTIVE;
    private int selectedIndex = 1; // Default to Sonic 2
    private int frameCounter = 0;
    private String launchErrorTitle;
    private String launchErrorDetail;
    /** Recovery action offered on the title error page (for example switching off a broken shared level). */
    @FunctionalInterface
    public interface ErrorActionHandler {
        void run() throws java.io.IOException;
    }

    public record ErrorAction(String buttonLabel, String footerHint, ErrorActionHandler apply) { }

    /** A refused team's offer to trim it at its source; null on every other error page. */
    private com.openggf.game.launch.TeamCapacityReduction.Offer teamReduction;
    /** Optional recovery button on launch error pages (e.g. switch off a failing shared level). */
    private ErrorAction errorAction;
    /** The error page's heading: a failed start, or a hub action that could not open. */
    private String errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
    private boolean traceFailureAnnounced;

    private List<MasterTitleEntry> entries;
    private java.util.function.Supplier<List<MasterTitleEntry>> entrySource;
    private final Map<GameEntry, Boolean> stockAvailability = new EnumMap<>(GameEntry.class);
    /** Hosted-media games: whether their media was found, and what to tell the player when not. */
    private final Map<GameId, com.openggf.game.internal.HostedGameMedia.Availability> hostedAvailability =
            new EnumMap<>(GameId.class);
    private Map<GameEntry, List<String>> enabledModsByGame = Map.of();
    private boolean modsToGetBack;

    // GL resources
    private TexturedQuadRenderer renderer;
    private PixelFont font;
    private PlaybackBrowser playbackBrowser;
    private com.openggf.game.coop.CoopStartPicker.Memory coopStarts = new com.openggf.game.coop.CoopStartPicker.Memory();
    public void setCoopStarts(com.openggf.game.coop.CoopStartPicker.Memory memory) { coopStarts = memory; }

    private PlaybackBrowser.SelectionMemory playbackSelection = new PlaybackBrowser.SelectionMemory();
    private java.util.concurrent.Callable<PlaybackLibrary> playbackLibrarySource;
    private UserRecordingMenu.PlaybackStarter userRecordingPlaybackStarter =
            (entry, options) -> LOGGER.info("User recording playback callback not configured.");
    private int bgTextureId;
    private int solidWhiteTextureId; // 1x1 white texture for solid color overlays
    private final TitleScreenArt branding = new TitleScreenArt();
    private final HubIdleTimer idle = new HubIdleTimer();
    private int cloudLargeTextureId;
    private int cloudLargeWidth, cloudLargeHeight;
    private int cloudSmallTextureId;
    private int cloudSmallWidth, cloudSmallHeight;
    private final Map<String, RomPreviewState> modPreviews = new java.util.HashMap<>();
    private final Map<GameEntry, RomPreviewState> romPreviews = new EnumMap<>(GameEntry.class);
    private int previewAnimationFrame = 0;

    private final List<CloudSprite> clouds = new ArrayList<>();
    private final SonicConfigurationService configService;
    private final LaunchProfileStore launchProfileStore;
    private final HubProgressStore hubProgress;
    private final TitleGameLibrary library;
    private boolean libraryOpen;
    @FunctionalInterface
    public interface ModCoverProvider {
        Image load(String owner) throws IOException;
    }

    private ModCoverProvider modCovers = owner -> null;

    public void setModCoverProvider(ModCoverProvider covers) {
        modCovers = Objects.requireNonNull(covers);
    }

    private java.util.function.Consumer<String> modTitleOpener = this::showModLaunchError;

    public void setModTitleOpener(java.util.function.Consumer<String> opener) {
        modTitleOpener = Objects.requireNonNull(opener);
    }
    private com.openggf.game.launch.GameSupportNotices supportNotices;
    /** Please-note dialog asked before starting a game whose support is unfinished, and its game. */
    private GameSupportNoticeDialog supportNotice;
    private MasterTitleEntry.Stock supportNoticeEntry;
    private com.openggf.util.ExternalBrowser.Launcher supportLinkLauncher = com.openggf.util.ExternalBrowser.SYSTEM;
    private boolean helpShortcutHeld;
    private final AudioSink audioSink;
    private LaunchConfigPanel launchConfigPanel;
    private boolean programmaticSelection;
    private final TitleHubNavigation navigation = new TitleHubNavigation();
    private InputHandler menuInput;
    private EngineSettingsScreen settingsScreen;

    public TouchSettingsPanel touchEditor() {
        return settingsScreen == null ? null : settingsScreen.touchEditor();
    }
    private java.util.function.Supplier<ModSettingsHost> modSettingsHostSupplier = () -> ModSettingsHost.EMPTY;
    private float[] currentProjection;
    private boolean toolsOpen;
    private ReportPage reportPage;
    /** The one-time speed step, opened by itself on the first start or from Advanced. */
    private SpeedSetupPage speedPage;
    private AppUpdates appUpdates;
    private AppUpdatePage updatePage;
    private com.openggf.game.achievements.LocalAchievements achievements;
    private AchievementPictures.Source achievementArt;
    private AchievementPage achievementPage;

    public void setAchievements(com.openggf.game.achievements.LocalAchievements progress,
                                AchievementPictures.Source artwork) {
        achievements = progress;
        achievementArt = Objects.requireNonNull(artwork);
        navigation.setExtrasVisible(!extrasRows().isEmpty());
    }

    public void setAppUpdates(AppUpdates updates) {
        appUpdates = updates;
        navigation.setExtrasVisible(!extrasRows().isEmpty());
    }

    private java.util.function.Supplier<com.openggf.platform.SpeedSetup> speedSetup =
            com.openggf.platform.SpeedSetup::offered;
    private Runnable editorProjectsOpenHandler;
    Runnable contentImportOpenHandler;

    public void setEditorProjectsOpenHandler(Runnable handler) { editorProjectsOpenHandler = handler; }
    private MenuRomLocator romLocator;
    private MenuGameOnboarding onboarding;
    /** Engine-owned for the whole run; null for hubs built by tools and tests, which never open the guide. */
    private SetupGuideSession setupGuideSession;
    private boolean fixedLibrary;
    private MenuSetupGuide setupGuide;
    private MenuCharacterWorkshop workshop;
    /** Open-source licences page opened from Extras; null when closed. */
    private MenuDetailsScreen licences;
    /** The Extras entry Race online opens (the bundled Time Attack mode), or -1 when it is not enabled. */
    private int multiplayerEntry = -1;
    private HubMusicController hubMusic;
    private MenuLoadTask<?> catalogLoad;
    private java.util.function.Consumer<Object> catalogLoaded;
    private String catalogLoadingTitle;
    private final Map<GameId, RomPreviewState> hostedPreviews = new EnumMap<>(GameId.class);
    private MenuLoadTask<Map<GameId, Sequence>> hostedPreviewLoad;
    private final Map<GameEntry, String> previewSources = new EnumMap<>(GameEntry.class);
    /** User-supplied images as last scanned; rebuilt on initialise and after Settings apply. */
    private RomImageCatalogue romCatalogue;
    private int toolIndex;
    private boolean helpOpen;
    private int helpScroll;
    private boolean modsShortcutHeld;
    private boolean childInputPending;
    private Runnable modManagerOpenHandler =
            () -> LOGGER.info("Mod manager open callback not configured.");
    private ModManagerScreenFactory modManagerScreenFactory;
    private Runnable modManagerApplyHandler = () -> { };
    private Consumer<String> modLevelsPlayHandler = id -> { };
    private String pendingModLevels;
    private boolean modApplyPending;
    private ModManagerView modManagerScreen;
    private Image modScreenshot;
    private int modScreenshotTexture;

    /**
     * Projection width supplied by Engine each frame. Defaults to SCREEN_W (320)
     * so the screen behaves identically to native when no explicit width is set.
     * At widescreen (e.g. 400, 528) the background/clouds expand to fill the full
     * width while foreground elements stay centered.
     */
    private int viewportWidth = SCREEN_W;

    private boolean gameSelected = false;
    private com.openggf.game.coop.CoopLobby coopLobby;
    private com.openggf.game.coop.CoopSession coopSetup;
    private com.openggf.game.workshop.WorkshopSolo soloSetup;
    private boolean coopNotice;
    private com.openggf.game.coop.LocalParty.Projects projects;
    public void setCoopProjects(com.openggf.game.coop.LocalParty.Projects projects) { this.projects = projects; }
    private com.openggf.game.coop.LocalParty localParty = com.openggf.game.coop.LocalParty.EMPTY;
    public com.openggf.game.coop.LocalParty localParty() { return localParty; }
    private List<Integer> coopDevices = List.of();

    public java.util.function.Consumer<InputHandler> localControls() {
        var devices = coopDevices;
        return handler -> com.openggf.control.CoopLocalInput.assign(handler, devices);
    }

    public com.openggf.game.workshop.WorkshopSolo selectedWorkshopSolo() { return soloSetup; }
    public com.openggf.game.coop.CoopSession selectedCoop() { return coopSetup; }

    private MasterTitleEntry.Launch selectedLaunch;
    private boolean standaloneActionOpen;
    private List<String> titleEntries = List.of();
    private java.util.function.ObjIntConsumer<List<String>> titleEntryOpener = (games, index) -> { };
    private boolean extrasOpen;
    private boolean extrasIncludeBuiltIns;
    private int extrasIndex;
    private int standaloneActionIndex;

    /** The game suspended with a held Escape: first on the shelf until it is resumed or ended. */
    private MasterTitleEntry.Suspended suspended;
    private Image suspendedImage;
    private int suspendedTextureId;
    private Image suspendFrame;
    private int suspendFrameTextureId;
    static final int SUSPEND_ZOOM_TICKS = 32;
    private int suspendZoomTicks = SUSPEND_ZOOM_TICKS;
    private boolean resumeZooming;
    private boolean resumeZoomFinished;
    private Runnable suspendedGameEndHandler = () -> { };
    private boolean resumeRequested;
    /** Asks before anything that would end the suspended game; {@link #endPromptThen} runs after. */
    private boolean endPrompt;
    private boolean endSelected;
    private String endPromptDetail;
    private Runnable endPromptThen;

    private static final class RomPreviewState {
        int textureId;
        int width;
        int height;
        int frameToken = Integer.MIN_VALUE;
        Sequence sequence;
    }

    public MasterTitleScreen() {
        this(GameServices.configuration());
    }

    private static List<MasterTitleEntry> defaultEntries() {
        return java.util.Arrays.stream(GameEntry.values()).filter(GameEntry::cartridge)
                .map(game -> (MasterTitleEntry) new MasterTitleEntry.Stock(game)).toList();
    }

    public MasterTitleScreen(SonicConfigurationService configService) {
        this(configService, new LaunchProfileStore(configService));
    }

    public MasterTitleScreen(SonicConfigurationService configService,
                             LaunchProfileStore launchProfileStore) {
        this(configService, launchProfileStore, defaultEntries(), AudioSink.NO_OP);
    }

    public MasterTitleScreen(SonicConfigurationService configService,
                             LaunchProfileStore launchProfileStore,
                             AudioSink audioSink) {
        this(configService, launchProfileStore, defaultEntries(), audioSink);
    }

    public MasterTitleScreen(SonicConfigurationService configService,
                             LaunchProfileStore launchProfileStore,
                             List<MasterTitleEntry> entries) {
        this(configService, launchProfileStore, entries, AudioSink.NO_OP);
    }

    public MasterTitleScreen(SonicConfigurationService configService,
                             LaunchProfileStore launchProfileStore,
                             List<MasterTitleEntry> entries,
                             AudioSink audioSink) {
        this.configService = Objects.requireNonNull(configService, "configService");
        this.launchProfileStore = Objects.requireNonNull(launchProfileStore, "launchProfileStore");
        this.hubProgress = new HubProgressStore(configService);
        this.supportNotices = new com.openggf.game.launch.GameSupportNotices(configService);
        this.library = new TitleGameLibrary(configService);
        library.catalog(Objects.requireNonNull(entries, "entries"));
        this.entries = library.shelf();
        this.audioSink = Objects.requireNonNull(audioSink, "audioSink");
        this.selectedIndex = rememberedSelectionIndex(this.entries);
        for (GameEntry game : GameEntry.values()) stockAvailability.put(game, false);
    }

    public void initialize() {
        refreshStockAvailability();

        try {
            // Initialize renderer and font
            renderer = new TexturedQuadRenderer();
            renderer.init();

            font = new com.openggf.graphics.MenuPixelFont();
            font.init("pixel-font.png", renderer);

            // Load background
            bgTextureId = PngTextureLoader.loadTexture("titlescreen/bg.png");

            // Create 1x1 solid white texture for overlays
            solidWhiteTextureId = SolidColorTexture.createWhite();

            branding.initialize();

            // Load cloud textures
            cloudLargeTextureId = PngTextureLoader.loadTexture("titlescreen/cloud-l.png");
            cloudLargeWidth = PngTextureLoader.getLastWidth();
            cloudLargeHeight = PngTextureLoader.getLastHeight();

            cloudSmallTextureId = PngTextureLoader.loadTexture("titlescreen/cloud-s.png");
            cloudSmallWidth = PngTextureLoader.getLastWidth();
            cloudSmallHeight = PngTextureLoader.getLastHeight();

            // Randomly generate clouds with varied positions and speeds
            Random rng = new Random();
            int cloudCount = 5 + rng.nextInt(3); // 5-7 clouds
            for (int i = 0; i < cloudCount; i++) {
                boolean large = rng.nextBoolean();
                int texId = large ? cloudLargeTextureId : cloudSmallTextureId;
                int cw = large ? cloudLargeWidth : cloudSmallWidth;
                int ch = large ? cloudLargeHeight : cloudSmallHeight;
                float x = rng.nextFloat() * (SCREEN_W + cw) - cw;
                float y = 55 + rng.nextFloat() * 100; // y range 55-155
                float speed = 0.08f + rng.nextFloat() * 0.4f; // speed 0.08-0.48
                clouds.add(new CloudSprite(texId, x, y, speed, cw, ch));
            }

            loadRomPreviews();
            resetRomPreviewTextureFrames();
            hubMusic = new HubMusicController(configService);
            openStartupChild();

            state = State.FADE_IN;
            LOGGER.info("Master title screen initialized");

        } catch (IOException e) {
            LOGGER.severe("Failed to initialize master title screen: " + e.getMessage());
            throw new RuntimeException("Failed to initialize master title screen", e);
        }
    }

    /**
     * Updates the title screen state. Called once per frame from GameLoop.
     */
    public void update(InputHandler inputHandler) {
        MenuFeedback.withSink(cue -> audioSink.play(AudioCue.valueOf(cue.name())),
                () -> updateMenu(inputHandler));
        hubProgress.update();
    }

    private void updateMenu(InputHandler inputHandler) {
        menuInput = inputHandler;
        if (hubMusic != null) hubMusic.update(getSelectedGameId(), settingsScreen != null || helpOpen || toolsOpen
                || romLocator != null || onboarding != null || updatePage != null || speedPage != null || workshop != null || setupGuide != null || achievementPage != null || licences != null || quitPrompt || endPrompt || supportNotice != null
                || state != State.ACTIVE);
        finishHostedPreviews();
        if (idle.update(inputHandler, onShelf() && configService.getBoolean(SonicConfiguration.DISPLAY_HUB_SCREENSAVER))) {
            // Baseline the waking pointer so the next stationary frame cannot move focus.
            if (!idle.showing()) pointer = readPointer(inputHandler);
            return;
        }
        navigation.capture(inputHandler);
        pointer = readPointer(inputHandler);
        frameCounter++;
        advancePreviewAnimationFrame();
        advanceHubAnimation();
        if (coopLobby != null) {
            coopLobby.update(inputHandler);
            if (coopLobby.closed()) {
                var setup = coopLobby.result();
                var devices = coopLobby.devices();
                var project = setup != null && setup.start().contentDigest() != null ? projects.resolve(setup) : null;
                if (project != null && project.reason() != null) {
                    coopLobby.refuseStart(project.reason());
                    return;
                }
                var party = new com.openggf.game.coop.LocalParty(coopLobby.names(), project);
                coopLobby = null;
                childInputPending = true;
                if (setup != null) {
                    var entry = selectedEntry();
                    Runnable start = () -> {
                        confirmLaunch(new MasterTitleEntry.Launch(entry, MasterTitleEntry.Action.NEW_GAME), false);
                        coopSetup = setup;
                        coopDevices = devices;
                        localParty = party;
                    };
                    if (!askToEndSuspended(UiMessages.text("hub.starting_ends_game",
                            java.util.Map.of("game", localizedMenuLabel(entry))), start)) start.run();
                }
            }
            return;
        }
        if (resumeZooming) {
            if (suspendZoomTicks > 0) suspendZoomTicks--;
            else if (!resumeZoomFinished) {
                // Hold the full-size picture for a rendered frame before handing back control.
                resumeZoomFinished = true;
                resumeRequested = true;
            }
            return;
        }
        if (suspendZoomTicks < SUSPEND_ZOOM_TICKS) {
            suspendZoomTicks++;
            childInputPending = true;
            if (suspendZoomTicks == SUSPEND_ZOOM_TICKS) releaseSuspendTexture();
            return;
        }

        // Update cloud animation
        for (CloudSprite cloud : clouds) {
            cloud.update(viewportWidth);
        }

        if (state == State.FADE_IN) {
            // Transition to active after a brief delay
            if (frameCounter > 10) {
                state = State.ACTIVE;
            }
            return;
        }

        if (state == State.ERROR_DISPLAY) {
            if (errorAction != null) {
                boolean overAction = errorPageLayout().locate().contains(pointer);
                boolean overFooter = pointer != null && pointer.over(0, MenuChrome.FOOTER_Y, viewportWidth, MenuChrome.FOOTER_H);
                if (navigation.accept() || clicked() && overAction) {
                    applyErrorAction(errorAction);
                } else if (navigation.back() || backClicked() || clicked() && overFooter) {
                    errorAction = null;
                    state = State.ACTIVE;
                    playCancelSound();
                }
                return;
            }
            var reduction = reducibleTeam();
            if (reduction != null) {
                // TEAM ART LIMIT offers the trim first; Back returns to the card unchanged.
                boolean overReduce = errorPageLayout().locate().contains(pointer);
                boolean overFooter = pointer != null && pointer.over(0, MenuChrome.FOOTER_Y, viewportWidth, MenuChrome.FOOTER_H);
                if (navigation.accept() || clicked() && overReduce) {
                    applyTeamReduction(reduction);
                } else if (navigation.back() || backClicked() || clicked() && overFooter) {
                    teamReduction = null;
                    state = State.ACTIVE;
                    playCancelSound();
                }
                return;
            }
            MasterTitleEntry.Stock locatable = locatableMissingRom();
            if (locatable != null) {
                // ROM NOT FOUND offers the Start locator first; Back returns to the same card.
                boolean overLocate = errorPageLayout().locate().contains(pointer);
                boolean overFooter = pointer != null && pointer.over(0, MenuChrome.FOOTER_Y, viewportWidth, MenuChrome.FOOTER_H);
                if (navigation.accept() || clicked() && overLocate) {
                    state = State.ACTIVE;
                    openRomLocator(locatable);
                } else if (navigation.back() || backClicked() || clicked() && overFooter) {
                    state = State.ACTIVE;
                    playCancelSound();
                }
                return;
            }
            if (navigation.back() || navigation.accept() || clicked() || backClicked()) {
                state = State.ACTIVE;
                playCancelSound();
            }
            return;
        }

        if (state == State.CONFIRMING || state == State.EXITING) {
            return; // Waiting for fade
        }

        if (state != State.ACTIVE) {
            return;
        }

        if (childInputPending) {
            if (MenuInput.accept(inputHandler) || MenuInput.back(inputHandler) || MenuInput.up(inputHandler)
                    || MenuInput.down(inputHandler) || MenuInput.left(inputHandler) || MenuInput.right(inputHandler)) return;
            childInputPending = false;
        }
        if (catalogLoad != null) { updateCatalogLoad(); return; }
        if (achievementPage != null) {
            GameId before = achievementPage.game();
            var goal = achievementPage.goal();
            if (achievementPage.update(navigation, pointer, viewportWidth)) {
                achievementPage = null;
                childInputPending = true;
                playCancelSound();
            } else if (before != achievementPage.game() || goal != achievementPage.goal()) playNavigateSound();
            return;
        }
        if (updatePage != null) {
            var result = updatePage.update(navigation, pointer, viewportWidth, inputHandler);
            if (result == AppUpdatePage.Result.PAGE_CHANGED) {
                childInputPending = true;
            } else if (result != AppUpdatePage.Result.STAY) {
                updatePage = null;
                childInputPending = true;
                if (result == AppUpdatePage.Result.QUIT) openQuitPrompt();
                else playCancelSound();
            }
            return;
        }
        if (speedPage != null) { updateSpeedPage(); return; }
        if (workshop != null) { updateWorkshop(inputHandler); return; }
        if (setupGuide != null) { updateSetupGuide(inputHandler); return; }
        if (licences != null) {
            if (licences.update(inputHandler)) { licences = null; childInputPending = true; }
            return;
        }
        if (onboarding != null) {
            if (pointer != null) onboarding.pointer(pointer.x(), pointer.y(), pointer.moved(), pointer.click(),
                    pointer.backClick(), pointer.wheel());
            onboarding.update(inputHandler);
            if (onboarding.completed()) { refreshRomPreviews(); onboarding = null; childInputPending = true; }
            else if (onboarding.cancelled()) { onboarding = null; childInputPending = true; }
            return;
        }
        if (romLocator != null) {
            if (pointer != null) romLocator.pointer(pointer.x(), pointer.y(), pointer.moved(),
                    pointer.click(), pointer.backClick(), pointer.wheel());
            romLocator.update(inputHandler);
            if (romLocator.completed() || romLocator.cancelled()) {
                if (romLocator.completed()) refreshRomPreviews();
                romLocator = null;
                if (modManagerScreen != null) {
                    updateModCartridges();
                    modManagerScreen.suppressInputUntilNeutral();
                }
            }
            return;
        }
        if (quitPrompt) { updateQuitPrompt(); return; }
        if (endPrompt) { updateEndPrompt(); return; }
        if (supportNotice != null) { updateSupportNotice(inputHandler); return; }
        if (settingsScreen != null) {
            settingsScreen.update(inputHandler);
            if (settingsScreen.consumeApplied()) refreshRomPreviews();
            if (settingsScreen.consumeCloseRequested()) settingsScreen = null;
            return;
        }
        if (helpOpen) {
            if (navigation.back() || backClicked() || clicked()) { helpOpen = false; helpScroll = 0; playCancelSound(); }
            else {
                int before = helpScroll;
                int step = Math.max(10, MenuChrome.compactLineHeight() + 2);
                if (navigation.up()) helpScroll -= step;
                if (navigation.down()) helpScroll += step;
                if (pointer != null) helpScroll -= pointer.wheel() * step;
                helpScroll = Math.clamp(helpScroll, 0, helpMaxScroll());
                if (helpScroll != before) playNavigateSound();
            }
            return;
        }
        if (toolsOpen) {
            updateTools();
            return;
        }
        if (modManagerScreen != null) {
            ModManagerView menu = modManagerScreen;
            // The manager draws as a centred 320-pixel page (drawNativePage).
            int margin = Math.max(0, (viewportWidth - SCREEN_W) / 2);
            if (pointer != null) {
                menu.pointer(pointer.x() - margin, pointer.y(), pointer.moved(), pointer.click(),
                        pointer.backClick(), pointer.wheel());
            }
            menu.update(inputHandler);
            String requestedGame = menu.consumeLocateRomRequest();
            if (requestedGame != null) {
                for (MasterTitleEntry entry : entries) {
                    if (requestedGame.equals(entry.gameId()) && canLocate(entry)) {
                        openRomLocator(stockOf(entry));
                        break;
                    }
                }
                return;
            }
            pendingModLevels = menu.consumePlayRequest();
            if (pendingModLevels != null) return;
            if (menu.consumeActivationRequested()) {
                modApplyPending = true;
                return;
            }
            String card = menu.consumeCardRequest();
            if (modManagerScreen == menu && (card != null || menu.consumeCloseRequested())) {
                menu.close();
                releaseModScreenshot();
                modManagerScreen = null;
                if (entrySource != null) replaceEntries(entrySource.get());
                if (card != null) showCard(card);
                if (launchConfigPanel != null && selectedEntry() instanceof MasterTitleEntry.Stock stock) {
                    launchConfigPanel.setEnabledMods(enabledModsByGame.getOrDefault(stock.game(), List.of()));
                    launchConfigPanel.resumeAfterMods();
                    childInputPending = true;
                }
            }
            return;
        }

        if (playbackBrowser != null) {
            PlaybackBrowser browser = playbackBrowser;
            // Playback and all its children draw in the same centred native page.
            int margin = Math.max(0, (viewportWidth - SCREEN_W) / 2);
            MasterTitlePointer local = pointer == null ? null : new MasterTitlePointer(
                    pointer.x() - margin, pointer.y(), pointer.moved(), pointer.click(), pointer.backClick(), pointer.wheel());
            browser.update(inputHandler, local);
            playbackSelection.remember(browser);
            switch (browser.consumeResult()) {
                case BACK -> {
                    configService.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
                    playbackBrowser = null;
                    childInputPending = true;
                }
                case LAUNCHED -> playbackBrowser = null;
                case NONE -> { }
            }
            return;
        }
        if (configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)) {
            openPlaybackBrowser("", PlaybackBrowser.Filter.TRACES, true);
            return;
        }

        if (launchConfigPanel != null) {
            launchConfigPanel.update(inputHandler);
            LaunchConfigPanel.Result result = launchConfigPanel.consumeResult();
            if (result == LaunchConfigPanel.Result.CANCELLED) {
                launchConfigPanel = null;
            } else if (result == LaunchConfigPanel.Result.OPEN_MODS) {
                // Game Setup stays open underneath; it resumes when the mod manager closes.
                openModManager(selectedEntry().gameId());
                // A host without an in-title manager screen opens it elsewhere: resume at once.
                if (modManagerScreen == null) launchConfigPanel.resumeAfterMods();
            } else if (result == LaunchConfigPanel.Result.CLOSED) {
                MasterTitleEntry.Stock stock = stockOf(selectedEntry());
                try {
                    launchProfileStore.save(stock.game(), launchConfigPanel.currentProfile());
                    launchConfigPanel = null;
                    playConfirmSound();
                } catch (java.io.UncheckedIOException failure) {
                    LOGGER.warning("Could not save launch profile: " + failure.getMessage());
                    launchConfigPanel.saveFailed();
                    playErrorSound();
                }
            }
            return;
        }

        if (standaloneActionOpen) {
            updateStandaloneActionChooser(inputHandler);
            return;
        }
        if (extrasOpen) {
            updateExtrasChooser();
            return;
        }

        if (libraryOpen) { updateGameLibrary(inputHandler); return; }
        if (library.hasMods() && HubMenuInput.library(inputHandler)) { openGameLibrary(); return; }

        boolean helpShortcut = MenuInput.details(inputHandler);
        boolean openHelp = helpShortcut && !helpShortcutHeld;
        helpShortcutHeld = helpShortcut;
        if (openHelp) { helpOpen = true; childInputPending = true; playConfirmSound(); return; }

        // Shortcuts remain optional; every action is also in the visible menu.
        boolean modsShortcut = inputHandler.isKeyPressedWithoutModifiers(GLFW_KEY_M);
        boolean openMods = modsShortcut && !modsShortcutHeld;
        modsShortcutHeld = modsShortcut;
        if (openMods) {
            openModManager(navigation.zone() == TitleHubNavigation.Zone.TABS ? null : modFilterFor(selectedEntry()));
            return;
        }
        int recordKey = configService.getInt(SonicConfiguration.RECORDING_RECORD_KEY);
        boolean recordingRequest = inputHandler.isKeyPressed(recordKey) && inputHandler.isShiftDown();
        if (recordingRequest) {
            openRecordings();
            return;
        }
        if (inputHandler.isKeyPressed(GLFW_KEY_TAB) || com.openggf.control.ViewHold.setupPressed(inputHandler)) {
            if (!openLaunchOptions(null)) showActionError(UiMessages.text("hub.ui.game_setup"));
            return;
        }

        refreshHubRows();
        if (updateHubPointer()) return;
        TitleHubNavigation.Zone zone = navigation.zone();
        if (navigation.up()) { if (navigation.moveRow(-1)) playNavigateSound(); return; }
        if (navigation.down()) { if (navigation.moveRow(1)) playNavigateSound(); return; }
        if (navigation.back()) {
            if (zone == TitleHubNavigation.Zone.CARD) openQuitPrompt();
            else { navigation.focus(TitleHubNavigation.Zone.CARD); playCancelSound(); }
            return;
        }
        if (navigation.left() || navigation.right()) {
            int delta = navigation.left() ? -1 : 1;
            boolean moved = zone == TitleHubNavigation.Zone.CARD ? cycleSelectedEntry(delta) : navigation.moveWithin(delta);
            if (moved) playNavigateSound();
            return;
        }
        if (!navigation.accept()) {
            // Give the player's input priority. Never displace setup, a launch or a suspended game.
            if (appUpdates != null && !fixedLibrary && !hasSuspendedGame() && onShelf()
                    && zone == TitleHubNavigation.Zone.CARD && appUpdates.takeNotice()) {
                updatePage = new AppUpdatePage(appUpdates, true, true);
                childInputPending = true;
            }
            return;
        }
        switch (zone) {
            case CARD -> startSelectedEntry();
            case ACTIONS -> runHubAction(focusedAction());
            case TABS -> runHubTab(navigation.tab());
        }
    }

    private void runHubAction(TitleHubNavigation.Action action) {
        switch (action) {
            case START -> startSelectedEntry();
            case SETUP -> { if (!openLaunchOptions(null)) showActionError(UiMessages.text("hub.ui.game_setup")); }
            case RECORDINGS -> openRecordings();
            case COOP -> {
                var card = selectedEntry();
                if (!isEntryAvailable(card)) startSelectedEntry();
                else if (card instanceof MasterTitleEntry.Stock stock && openSupportNotice(stock)) coopNotice = true;
                else openCoop(stockOf(card));
            }
            case RESUME -> requestResume();
            case END -> askToEndSuspended(UiMessages.text("hub.ui.its_progress_will_be_lost"), () -> { });
        }
    }

    /** The action under focus, from the selected card's own list (a paused game has its own). */
    private TitleHubNavigation.Action focusedAction() {
        List<TitleHubNavigation.Action> actions = hubActions();
        return actions.get(Math.clamp(navigation.actionIndex(), 0, actions.size() - 1));
    }

    /** Playback from Recordings starts a session, so a paused game is ended first. */
    private void openRecordings() {
        if (askToEndSuspended(UiMessages.text("hub.ui.opening_playback_ends_it"), this::openRecordings)) return;
        if (!tryOpenUserRecordingMenuForSelectedGame()) showActionError(UiMessages.text("hub.ui.recordings"));
    }

    private void runHubTab(TitleHubNavigation.Tab tab) {
        switch (tab) {
            case MODS -> openModManager();
            case SETTINGS -> openSettings();
            case EXTRAS -> openExtras();
            case ADVANCED -> { toolsOpen = true; toolIndex = 0; playConfirmSound(); }
            case QUIT -> openQuitPrompt();
        }
    }

    /**
     * Mod-contributed master-title entries (from enabled mods' latest registration pass) and
     * how to open one; the opener receives the games whose ROMs are present.
     */
    public void setTitleEntries(List<String> labels, java.util.function.ObjIntConsumer<List<String>> opener) {
        setTitleEntries(labels, false, opener);
    }

    /**
     * Extras entries: built-in extras (when {@code includesBuiltIns}) followed by
     * mod-contributed entries; the opener receives the games whose ROMs are present.
     */
    public void setTitleEntries(List<String> labels, boolean includesBuiltIns,
                                java.util.function.ObjIntConsumer<List<String>> opener) {
        extrasIncludeBuiltIns = includesBuiltIns;
        titleEntries = List.copyOf(labels);
        titleEntryOpener = Objects.requireNonNull(opener, "opener");
        navigation.setExtrasVisible(!extrasRows().isEmpty());
    }

    /**
     * After the game and mod entries, show the available achievements, setup, updates, licences and Workshop pages.
     */
    private List<String> extrasRows() {
        boolean workshopAvailable = workshopAvailable();
        if (achievements == null && setupGuideSession == null && appUpdates == null
                && !OpenSourceLicences.available() && !workshopAvailable) return titleEntries;
        List<String> rows = new ArrayList<>(titleEntries);
        if (achievements != null) rows.add(UiMessages.text("achievements.title"));
        if (setupGuideSession != null) rows.add(UiMessages.text("menu.setup.extras.entry"));
        if (appUpdates != null && !fixedLibrary) rows.add(UiMessages.text("updates.title"));
        if (OpenSourceLicences.available()) rows.add(UiMessages.text("menu.licences.entry"));
        if (workshopAvailable) rows.add(UiMessages.text("workshop.title"));
        return rows;
    }

    private void openExtrasRow(int index) {
        if (index < titleEntries.size()) { openTitleEntry(index); return; }
        if (workshopAvailable() && index == extrasRows().size() - 1) {
            openWorkshop();
            return;
        }
        playConfirmSound();
        if (achievements != null) {
            if (index == titleEntries.size()) {
                achievementPage = new AchievementPage(achievements,
                        new AchievementPictures(achievementArt, configService, romCatalogue,
                                romCatalogue == null ? java.util.Set.of() : availableTeamMedia()));
                childInputPending = true;
                return;
            }
            index--;
        }
        if (setupGuideSession != null && index == titleEntries.size()) openSetupGuide(true);
        else if (appUpdates != null && !fixedLibrary
                && index == titleEntries.size() + (setupGuideSession == null ? 0 : 1)) {
            updatePage = new AppUpdatePage(appUpdates, false, !hasSuspendedGame());
            childInputPending = true;
        } else {
            licences = new MenuDetailsScreen(OpenSourceLicences.content(), viewportWidth);
            childInputPending = true;
        }
    }

    private boolean workshopAvailable() {
        return WorkshopLaunch.enabled(configService) && !fixedLibrary
                && !availableStockGames().isEmpty();
    }

    private void openWorkshop() {
        if (askToEndSuspended(UiMessages.text("hub.ui.opening_extras_ends_it"), this::openWorkshop)) return;
        playConfirmSound();
        workshop = MenuCharacterWorkshop.choose(availableStockGames(), this::loadWorkshop);
        childInputPending = true;
    }

    private void loadWorkshop(GameEntry entry) {
        var media = romCatalogue;
        var game = GameId.fromCode(entry.gameId);
        workshop = null;
        loadCatalog(UiMessages.text("workshop.title"), () -> entry.cartridge()
                        ? new WorkshopPreview(game, media.open(logicalRomFor(entry)))
                        : WorkshopPreview.hosted(game, configService),
                preview -> workshop = new MenuCharacterWorkshop(preview, new CharacterLibrary(PlatformRuntime.storage())));
    }

    private void updateWorkshop(InputHandler input) {
        workshop.update(input, pointer, viewportWidth);
        if (workshop == null || !workshop.closed()) return;
        var selection = workshop.launch();
        workshop = null;
        childInputPending = true;
        if (selection != null && workshopAvailable()) {
            selectEntry(GameEntry.fromGameId(selection.game().code()));
            soloSetup = selection;
        }
    }

    MenuDetailsScreen licencesForTest() { return licences; }

    /**
     * Gives this hub the run's setup guide session: the guide may open on its own once, and Extras gains
     * its entry. {@code multiplayerEntry} is the Extras index Race online opens, or -1.
     */
    public void setSetupGuideSession(SetupGuideSession session, int multiplayerEntry) {
        this.setupGuideSession = session;
        this.multiplayerEntry = multiplayerEntry;
        navigation.setExtrasVisible(!extrasRows().isEmpty());
    }

    /** A disposable game can use the granted cartridges and standalone entries only. */
    public void useFixedLibrary() {
        fixedLibrary = true;
    }

    /**
     * The page the hub opens by itself: the setup guide once per run while it is unsettled and no game is
     * paused behind the hub; otherwise, as
     * before the guide, Add your games when no cartridge is available (never in a run whose guide already
     * opened, so one run never opens two such pages on its own). Hubs without a session keep the old rule.
     */
    private void openStartupChild() {
        if (fixedLibrary) {
            entries = entries.stream().filter(this::isEntryAvailable).toList();
            selectedIndex = rememberedSelectionIndex(entries);
            // An Extras-only mod without cartridge access has no card to select.
            extrasOpen = entries.isEmpty() && !titleEntries.isEmpty();
            return;
        }
        var speed = hasSuspendedGame() ? null : speedSetup.get();
        if (speed != null && speed.askNow()) {
            // The guide or Add your games follows once this is answered.
            speedPage = new SpeedSetupPage(speed);
            childInputPending = true;
            return;
        }
        // A hub that holds a paused game was opened from play (a direct boot, then the hub): never set up over it.
        if (setupGuideSession != null && !hasSuspendedGame() && setupGuideSession.claimAutomaticOpen(configService))
            openSetupGuide(false);
        else if (entries.stream().noneMatch(entry -> (entry instanceof MasterTitleEntry.Stock
                || entry instanceof MasterTitleEntry.Hosted) && isEntryAvailable(entry))
                && (setupGuideSession == null || !setupGuideSession.automaticOpenUsed()))
            onboarding = new MenuGameOnboarding(configService);
    }

    void openStartupChildForTest() { openStartupChild(); }
    void setSpeedSetupForTest(com.openggf.platform.SpeedSetup setup) { speedSetup = () -> setup; }
    AppUpdatePage updatePageForTest() { return updatePage; }
    AchievementPage achievementPageForTest() { return achievementPage; }
    SpeedSetupPage speedPageForTest() { return speedPage; }
    List<String> toolLabelsForTest() { return toolActions().stream().map(ToolAction::label).toList(); }
    MenuSetupGuide setupGuideForTest() { return setupGuide; }
    boolean onboardingOpenForTest() { return onboarding != null; }
    List<String> extrasRowsForTest() { return extrasRows(); }
    void openExtrasRowForTest(int index) { extrasIndex = index; extrasOpen = false; openExtrasRow(index); }

    private void openSetupGuide(boolean reentry) {
        setupGuide = new MenuSetupGuide(configService, setupGuideSession, new MenuSetupGuide.Host() {
            @Override public boolean onlineAvailable() { return multiplayerEntry >= 0 && multiplayerEntry < titleEntries.size(); }
            @Override public void libraryChanged() { refreshStockAvailability(); }
        }, reentry);
        childInputPending = true;
    }

    private void updateSetupGuide(InputHandler inputHandler) {
        if (pointer != null) setupGuide.pointer(pointer.x(), pointer.y(), pointer.moved(), pointer.click(),
                pointer.backClick(), pointer.wheel());
        setupGuide.update(inputHandler);
        MenuSetupGuide.Outcome outcome = setupGuide.outcome();
        if (outcome == null) return;
        setupGuide = null;
        childInputPending = true;
        refreshRomPreviews();
        switch (outcome.exit()) {
            case PLAY, LOCAL_TWO_PLAYER -> {
                for (int i = 0; i < entries.size(); i++) {
                    if (!(entries.get(i) instanceof MasterTitleEntry.Suspended) && entries.get(i).gameId().equals(outcome.gameId())) {
                        setSelectedIndex(i);
                        startSelectedEntry();
                        break;
                    }
                }
            }
            case ONLINE -> { if (multiplayerEntry >= 0 && multiplayerEntry < titleEntries.size()) openTitleEntry(multiplayerEntry); }
            default -> { }
        }
    }

    private void openExtras() {
        if (extrasRows().isEmpty()) {
            showActionError(UiMessages.text("hub.ui.extras"));
        } else {
            extrasOpen = true;
            extrasIndex = 0;
            playConfirmSound();
        }
    }

    private void openTitleEntry(int index) {
        if (askToEndSuspended(UiMessages.text("hub.ui.opening_extras_ends_it"), () -> openTitleEntry(index))) return;
        playConfirmSound();
        titleEntryOpener.accept(availableStockGames(), index);
    }

    public List<String> availableStockGames() {
        return entries.stream()
                .filter(entry -> entry instanceof MasterTitleEntry.Stock || entry instanceof MasterTitleEntry.Hosted)
                .filter(this::isEntryAvailable)
                .map(MasterTitleEntry::gameId)
                .toList();
    }

    private void updateExtrasChooser() {
        if (navigation.back() || backClicked()) { extrasOpen = false; playCancelSound(); return; }
        int previous = extrasIndex;
        if (navigation.up()) extrasIndex = Math.max(0, extrasIndex - 1);
        int rows = extrasRows().size();
        if (navigation.down()) extrasIndex = Math.min(rows - 1, extrasIndex + 1);
        boolean clicked = false;
        int start = chooserStart(rows, extrasIndex);
        for (int i = start; pointer != null && i < Math.min(rows, start + chooserVisible()); i++) {
            if (pointer.over(viewportWidth / 2 - 90, 76 + (i - start) * chooserStep(), 180, chooserStep() - 5) && (pointer.moved() || pointer.click())) {
                extrasIndex = i;
                clicked |= pointer.click();
            }
        }
        if (extrasIndex != previous) playNavigateSound();
        if (navigation.accept() || clicked) {
            extrasOpen = false;
            openExtrasRow(extrasIndex);
        }
    }

    /** This tick's mouse in menu pixels; null without a window or before the mouse is used. */
    private MasterTitlePointer pointer;
    private int pointerX = Integer.MIN_VALUE;
    private int pointerY = Integer.MIN_VALUE;
    /** Window point to {@code {x, y, inside}} menu pixels, or null; tests substitute their own. */
    private java.util.function.BiFunction<Double, Double, int[]> pointerMapper = (wx, wy) ->
            com.openggf.graphics.LogicalMouse.map(com.openggf.platform.PlatformRuntime.window(),
                    GameServices.graphics(), wx, wy, viewportWidth, SCREEN_H);

    void setPointerMapperForTest(java.util.function.BiFunction<Double, Double, int[]> mapper) {
        pointerMapper = mapper;
    }

    boolean isRomLocatorOpenForTest() { return romLocator != null; }
    boolean joinPicturesReadyForTest() { return coopLobby != null && coopLobby.portraitsReady(); }
    TitleHubNavigation.Action focusedActionForTest() { return focusedAction(); }
    boolean errorPageOpenForTest() { return state == State.ERROR_DISPLAY; }

    boolean isQuitPromptOpenForTest() {
        return quitPrompt;
    }

    GameSupportNoticeDialog supportNoticeForTest() { return supportNotice; }

    void setSupportNoticesForTest(com.openggf.game.launch.GameSupportNotices notices) {
        supportNotices = Objects.requireNonNull(notices, "notices");
    }

    void setSupportLinkLauncherForTest(com.openggf.util.ExternalBrowser.Launcher launcher) {
        supportLinkLauncher = Objects.requireNonNull(launcher, "launcher");
    }

    boolean isEndPromptOpenForTest() {
        return endPrompt;
    }

    List<TitleHubNavigation.Action> hubActionsForTest() {
        return hubActions();
    }

    int selectedIndexForTest() {
        return selectedIndex;
    }

    private MasterTitlePointer readPointer(InputHandler input) {
        int wheel = com.openggf.control.MouseWheel.of(input).notches();
        if (!input.hasMouseInputSeen()) return null;
        int[] p = pointerMapper.apply(input.getMouseX(), input.getMouseY());
        if (p == null || p[2] == 0) return null;
        boolean moved = p[0] != pointerX || p[1] != pointerY;
        pointerX = p[0];
        pointerY = p[1];
        return new MasterTitlePointer(p[0], p[1], moved, input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_LEFT),
                input.isMouseButtonPressed(GLFW_MOUSE_BUTTON_RIGHT), wheel);
    }

    private boolean clicked() {
        return pointer != null && pointer.click();
    }

    private boolean backClicked() {
        return pointer != null && pointer.backClick();
    }

    /**
     * Mouse on the hub: hovering a tab or action focuses it and clicking runs it (the setup
     * chips are status only);
     * side cards change game, the centre card starts it, the page dots open the game
     * browser, the wheel changes game and the right button goes back. Rectangles come
     * from {@link #hubLayout()}, the same geometry drawHub uses.
     */
    private boolean updateHubPointer() {
        if (pointer == null) return false;
        Rect help = helpHintBounds();
        if (pointer.click() && help != null && help.contains(pointer)
                && !InputHandlerInternalAccess.touchPresentation(menuInput)) {
            if (library.hasMods()) { openGameLibrary(); return true; }
            helpOpen = true; childInputPending = true; playConfirmSound(); return true;
        }
        if (pointer.backClick()) {
            if (navigation.zone() != TitleHubNavigation.Zone.CARD) {
                navigation.focus(TitleHubNavigation.Zone.CARD);
                playCancelSound();
            } else openQuitPrompt();
            return true;
        }
        int swipe = TouchMenuPointer.horizontalSwipe(menuInput);
        if (swipe != 0 && pointer.over(0, CARD_CENTER_Y - CARD_H / 2, viewportWidth, CARD_H)) {
            navigation.focus(TitleHubNavigation.Zone.CARD);
            if (cycleSelectedEntry(-swipe)) playNavigateSound();
            return true;
        }
        if (pointer.wheel() != 0 && !InputHandlerInternalAccess.touchPresentation(menuInput)) {
            if (cycleSelectedEntry(pointer.wheel() > 0 ? -1 : 1)) playNavigateSound();
            return true;
        }
        boolean hover = pointer.moved() || pointer.click();
        if (!hover) return false;
        HubLayout layout = hubLayout();
        for (int i = 0; i < layout.tabs().size(); i++) {
            if (!layout.tabs().get(i).contains(pointer)) continue;
            if (navigation.zone() != TitleHubNavigation.Zone.TABS || navigation.tabIndex() != i) {
                navigation.selectTab(i);
                playNavigateSound();
            }
            if (pointer.click()) runHubTab(navigation.tab());
            return pointer.click();
        }
        for (int i = 0; i < layout.actions().size(); i++) {
            if (!layout.actions().get(i).contains(pointer)) continue;
            if (navigation.zone() != TitleHubNavigation.Zone.ACTIONS || navigation.actionIndex() != i) {
                navigation.selectAction(i);
                playNavigateSound();
            }
            if (pointer.click()) runHubAction(focusedAction());
            return pointer.click();
        }
        for (CardSlot card : layout.cards()) {
            if (!card.rect().contains(pointer)) continue;
            if (card.offset() == 0) {
                if (navigation.zone() != TitleHubNavigation.Zone.CARD) {
                    navigation.focus(TitleHubNavigation.Zone.CARD);
                    playNavigateSound();
                }
                if (pointer.click()) startSelectedEntry();
                return pointer.click();
            }
            if (pointer.click()) {
                if (cycleSelectedEntry(card.offset())) playNavigateSound();
                return true;
            }
            return false;
        }
        return false;
    }

    private void openPlaybackBrowser(String gameId, PlaybackBrowser.Filter filter, boolean traceOnly) {
        var identity = AppVersion.identity();
        var source = playbackLibrarySource != null ? playbackLibrarySource
                : (java.util.concurrent.Callable<PlaybackLibrary>) () -> {
                    Path root = com.openggf.platform.PlatformRuntime.storage().recordingWriteRoot();
                    Path traces = root.resolve(configService.getString(SonicConfiguration.TRACE_CATALOG_DIR)).normalize();
                    String movie = configService.getString(SonicConfiguration.PLAYBACK_MOVIE_PATH);
                    Path moviePath = movie == null || movie.isBlank() ? null : root.resolve(movie).normalize();
                    return PlaybackLibrary.scan(root, traces, moviePath, identity);
                };
        loadCatalog(UiMessages.text("hub.ui.playback"), source, library -> {
            if (traceOnly && !library.issues().isEmpty()) {
                configService.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
            }
            var launcher = new PlaybackLauncher(userRecordingPlaybackStarter, entry -> {
                boolean previousMode = configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED);
                boolean launched = false;
                try {
                    if (traceOnly) configService.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, true);
                    launched = TraceSessionLauncher.launch(entry);
                    return launched;
                } finally {
                    if (!launched) configService.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, previousMode);
                }
            }, () -> ExternalFrameOrInputOwnership.active(EngineServices.current()),
                    () -> configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED));
            playbackBrowser = new PlaybackBrowser(library, gameId, filter, traceOnly, font, launcher);
            playbackSelection.restore(playbackBrowser);
            if (traceFailureAnnounced) {
                playbackBrowser.markFailureFeedbackAnnounced();
                traceFailureAnnounced = false;
            }
        });
    }

    @SuppressWarnings("unchecked")
    private <T> void loadCatalog(String title, java.util.concurrent.Callable<T> read,
                                 java.util.function.Consumer<T> loaded) {
        cancelCatalogLoad();
        catalogLoadingTitle = title;
        catalogLoaded = value -> loaded.accept((T) value);
        catalogLoad = new MenuLoadTask<>(read);
    }

    private void cancelCatalogLoad() {
        if (catalogLoad != null) catalogLoad.cancel();
        catalogLoad = null;
        catalogLoaded = null;
    }

    private void updateCatalogLoad() {
        if (navigation.back()) {
            cancelCatalogLoad();
            configService.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
            playCancelSound();
            return;
        }
        if (!catalogLoad.done()) return;
        var completed = catalogLoad;
        var loaded = catalogLoaded;
        catalogLoad = null;
        catalogLoaded = null;
        try { loaded.accept(completed.result()); childInputPending = true; }
        catch (Exception failure) {
            configService.setConfigValue(SonicConfiguration.TEST_MODE_ENABLED, false);
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            showUnavailableAction(UiMessages.text("hub.catalog_error", java.util.Map.of("error", String.valueOf(cause.getMessage()))));
        }
    }

    private boolean quitPrompt;
    private boolean quitSelected;
    private boolean quitRequested;

    private void openQuitPrompt() {
        quitPrompt = true;
        quitSelected = false;
        playConfirmSound();
    }

    private void updateQuitPrompt() {
        if (navigation.back() || backClicked()) { quitPrompt = false; playCancelSound(); return; }
        if (fixedLibrary) {
            // Only the player's pause menu can request the final save and close the session.
            if (navigation.accept() || pointer != null && pointer.click() && choiceOptionBounds(0).contains(pointer))
                confirmQuitPrompt();
            return;
        }
        if (pointer != null) {
            // The same semantic choice rectangles that drawQuitPrompt uses.
            for (int option = 0; option < 2; option++) {
                if (!choiceOptionBounds(option).contains(pointer)) continue;
                boolean quit = option == 1;
                if (pointer.moved() && quitSelected != quit) { quitSelected = quit; playNavigateSound(); }
                if (pointer.click()) { quitSelected = quit; confirmQuitPrompt(); return; }
            }
        }
        if (navigation.left() || navigation.right() || navigation.up() || navigation.down()) {
            quitSelected = !quitSelected;
            playNavigateSound();
        } else if (navigation.accept()) {
            confirmQuitPrompt();
        }
    }

    private void confirmQuitPrompt() {
        quitPrompt = false;
        if (quitSelected) {
            hubProgress.flush();
            quitRequested = true;
            state = State.EXITING;
            playConfirmSound();
        } else playCancelSound();
    }

    boolean consumeQuitRequest() {
        boolean requested = quitRequested;
        quitRequested = false;
        return requested;
    }

    private void showActionError(String action) { showActionError(action, false); }

    /** {@code action} is the action's display label; {@code starting} says whether it starts a game. */
    private void showActionError(String action, boolean starting) {
        errorPageTitle = starting ? UiMessages.text("hub.ui.unable_to_start_caps") : UiMessages.text("hub.ui.unable_to_open");
        if (selectedEntry() == null) { showUnavailableAction(UiMessages.text("hub.ui.no_games_are_available_check_mods_and_settings")); return; }
        if (selectedEntry() instanceof MasterTitleEntry.Suspended paused) {
            showUnavailableAction(UiMessages.text("hub.action_other_card", java.util.Map.of("action", action, "game", localizedMenuLabel(paused))));
        } else if (canLocate(selectedEntry())) {
            openRomLocator(stockOf(selectedEntry()));
        } else showUnavailableAction(selectedEntry() instanceof MasterTitleEntry.Standalone
                ? UiMessages.text("hub.standalone_action_unavailable", java.util.Map.of("action", action))
                : UiMessages.text("hub.could_not_open", java.util.Map.of("action", action)));
    }

    /** Opens the ROM locator over the hub; the card and focused action stay as they were. */
    private void openRomLocator(MasterTitleEntry.Stock stock) {
        romLocator = new MenuRomLocator(stock.game(), configService);
        childInputPending = true;
        playConfirmSound();
    }

    /** Desktop hosted games keep their media diagnostics. Import hosts can locate a disc directly. */
    private boolean canLocate(MasterTitleEntry entry) {
        return !isEntryAvailable(entry) && (entry instanceof MasterTitleEntry.Stock
                || entry instanceof MasterTitleEntry.Hosted && MenuGamePicker.importsCopies());
    }

    private void applyErrorAction(ErrorAction action) {
        errorAction = null;
        try {
            action.apply().run();
        } catch (java.io.IOException failure) {
            LOGGER.log(java.util.logging.Level.WARNING, "Could not apply launch-error recovery action", failure);
            launchErrorDetail = UiMessages.text("share.launch.switch_off_failed");
            playErrorSound();
            return;
        }
        state = State.ACTIVE;
        playConfirmSound();
    }

    /** The team-art refusal's trim, while the page still offers it. */
    private com.openggf.game.launch.TeamCapacityReduction.Offer reducibleTeam() {
        return teamReduction != null && teamReduction.reducible() ? teamReduction : null;
    }

    /** Writes the trimmed team where it was chosen and returns to the card to launch again. */
    private void applyTeamReduction(com.openggf.game.launch.TeamCapacityReduction.Offer reduction) {
        teamReduction = null;
        try {
            reduction.apply().run();
        } catch (java.io.IOException failure) {
            LOGGER.log(java.util.logging.Level.WARNING, "Could not save the reduced team", failure);
            launchErrorDetail = UiMessages.text("hub.team_art_capacity.reduce_failed");
            playErrorSound();
            return;
        }
        state = State.ACTIVE;
        playConfirmSound();
    }

    /** The stock game whose missing ROM the error page can locate, or null for other errors. */
    private MasterTitleEntry.Stock locatableMissingRom() {
        return launchErrorTitle == null && selectedEntry() instanceof MasterTitleEntry.Stock stock ? stock : null;
    }

    private String launchErrorHeading(MasterTitleEntry entry) {
        if (launchErrorTitle != null) return launchErrorTitle;
        // A hosted disc can pass discovery and fail the full check at launch.
        return entry instanceof MasterTitleEntry.Hosted
                ? UiMessages.text("hub.ui.check_files_in_engine_settings")
                : UiMessages.text("hub.ui.rom_not_found_caps");
    }

    /**
     * The error page's panel holds its content and nothing more: nine clear rows inside the edge,
     * the headline, the detail on a 10-row pitch, then (for a missing ROM) Locate ROM and the
     * Settings note. The panel sits centred between the game's name under the header and the
     * footer. Drawing and the pointer share {@link #errorPageLayout}.
     */
    private static final int ERROR_PANEL_X = 9, ERROR_BODY_TOP = 45, ERROR_PAD = 9, ERROR_TEXT_X = 17,
            ERROR_DETAIL_PITCH = 10, ERROR_DETAIL_ROWS = 5, LOCATE_H = 20;

    record ErrorPageLayout(Rect panel, List<String> detail, int headlineY, int detailY, Rect locate, int noteY) { }

    /** The error page as drawn: the panel, the wrapped detail and, when the ROM can be located, its button. */
    ErrorPageLayout errorPageLayout() {
        MasterTitleEntry entry = selectedEntry();
        String detail = launchErrorDetail;
        if (detail == null && entry instanceof MasterTitleEntry.Stock stock)
            detail = configService.getString(stock.game().romConfigKey);
        if (detail == null || detail.isBlank()) {
            detail = entry instanceof MasterTitleEntry.Hosted hosted
                    ? UiMessages.text("hub.choose_game_disc", Map.of("game", localizedMenuLabel(hosted)))
                    : UiMessages.text("hub.ui.no_rom_path_configured");
        }
        int textW = viewportWidth - 2 * ERROR_TEXT_X;
        List<String> lines = MenuStyle.wrapPath(detail, textW, MenuStyle.COMPACT);
        int pitch = Math.max(ERROR_DETAIL_PITCH, MenuChrome.compactLineHeight());
        int capacity = Math.max(1, Math.min(ERROR_DETAIL_ROWS, (MenuChrome.FOOTER_Y - ERROR_BODY_TOP
                - 2 * ERROR_PAD - MenuChrome.labelLineHeight() - 5
                - (locatableMissingRom() != null ? LOCATE_H + 13 + MenuChrome.compactLineHeight()
                        : (reducibleTeam() != null || errorAction != null) ? LOCATE_H + 7 : 0)) / pitch));
        int count = Math.min(capacity, lines.size());
        int first = Math.floorMod(frameCounter / 120, Math.max(1, (lines.size()+capacity-1)/capacity))*capacity;
        lines = lines.subList(first, Math.min(lines.size(), first + capacity));
        // Offsets from the panel's top. Headline ink is rows 1-7 of its 10-row cell; the detail
        // starts five clear rows under it; each line ends with its descender row.
        int headline = ERROR_PAD - 1;
        int detailY = headline + Math.max(13, MenuChrome.labelLineHeight() + 3);
        int end = detailY + (count - 1) * pitch + MenuChrome.compactLineHeight();
        int locateY = -1, noteY = 0;
        if (locatableMissingRom() != null) {
            // Five clear rows to the button's frame, then the note four clear rows under it.
            locateY = end + 7;
            noteY = locateY + LOCATE_H + 6;
            end = noteY + MenuChrome.compactLineHeight();
        } else if (reducibleTeam() != null || errorAction != null) {
            // The recovery button sits where Locate ROM would, with no note under it.
            locateY = end + 7;
            end = locateY + LOCATE_H;
        }
        int height = end + ERROR_PAD;
        int top = ERROR_BODY_TOP + (MenuChrome.FOOTER_Y - ERROR_BODY_TOP - height) / 2;
        Rect panel = new Rect(ERROR_PANEL_X, top, viewportWidth - 2 * ERROR_PANEL_X, height);
        Rect locate = locateY < 0 ? null : new Rect(ERROR_TEXT_X, top + locateY, textW, LOCATE_H);
        return new ErrorPageLayout(panel, List.copyOf(lines), top + headline, top + detailY, locate, top + noteY);
    }

    /** Settings saved since start-up that only take effect after a restart. */
    private boolean restartPending() {
        return !com.openggf.configuration.PendingRestart.current(configService).isEmpty();
    }

    /** The stock game a card sets up: its own, or the one a paused card holds. */
    private static MasterTitleEntry.Stock stockOf(MasterTitleEntry entry) {
        if (entry instanceof MasterTitleEntry.Suspended paused) entry = paused.game();
        return entry instanceof MasterTitleEntry.Stock stock ? stock
                : entry instanceof MasterTitleEntry.Hosted hosted
                        ? new MasterTitleEntry.Stock(GameEntry.fromGameId(hosted.gameId())) : null;
    }

    /**
     * Whether the game Settings is about can field a sidekick team: the suspended game as it runs,
     * otherwise the selected card's stock game with its saved Game Setup. Standalone content
     * declares its own team, so its card leaves Heroes mode available.
     */
    private boolean heroesSidekicksAvailable() {
        var world = com.openggf.game.session.SessionManager.getCurrentWorldSession();
        if (suspended != null && world != null) return HeroesModeAvailability.runningGame(world.getGameModule());
        MasterTitleEntry.Stock stock = stockOf(selectedEntry());
        return stock == null || HeroesModeAvailability.hubLaunch(stock.game(), launchProfileStore.load(stock.game()));
    }

    /** Settings say which saved changes reach the paused game on resume. */
    private void markPausedGame(EngineSettingsScreen screen) {
        if (suspended != null) {
            boolean inLevel = suspended.inLevel();
            screen.setPausedGame(key -> com.openggf.game.launch.LiveSettings.appliesOnResume(key, inLevel));
        }
    }

    private void openSettings() {
        settingsScreen = new EngineSettingsScreen(configService, font, EngineSettingsScreen.Scope.MAIN,
                modSettingsHostSupplier.get());
        markPausedGame(settingsScreen);
        settingsScreen.setHeroesAvailability(() -> HeroesModeAvailability.unavailableReason(heroesSidekicksAvailable()));
        playConfirmSound();
        childInputPending = true;
    }

    private void updateSpeedPage() {
        boolean done = false;
        if (navigation.back() || backClicked()) {
            done = speedPage.back();
            playCancelSound();
        } else {
            if (navigation.up()) speedPage.move(-1);
            if (navigation.down()) speedPage.move(1);
            boolean choose = navigation.accept();
            int width = speedPage.rowWidth(viewportWidth);
            for (int i = 0; pointer != null && i < speedPage.rows(); i++) {
                if (pointer.over((viewportWidth - width) / 2, speedPage.top() + i * SpeedSetupPage.ROW, width,
                        SpeedSetupPage.BUTTON) && (pointer.moved() || pointer.click())) {
                    speedPage.select(i);
                    choose |= pointer.click();
                }
            }
            if (choose) {
                done = speedPage.choose();
                playConfirmSound();
            }
        }
        if (!done) return;
        speedPage = null;
        childInputPending = true;
        // Opened from Advanced, the page returns there.
        if (!toolsOpen) openStartupChild();
    }

    private void updateTools() {
        if (reportPage != null) {
            if (navigation.back() || backClicked()) {
                reportPage = null;
                playCancelSound();
                return;
            }
            if (navigation.up()) reportPage.move(-1);
            if (navigation.down()) reportPage.move(1);
            boolean choose = navigation.accept();
            int width = reportPage.rowWidth(viewportWidth);
            for (int i = 0; pointer != null && i < reportPage.rows(); i++) {
                if (pointer.over((viewportWidth - width) / 2, reportPage.top() + i * ReportPage.ROW, width, ReportPage.BUTTON)
                        && (pointer.moved() || pointer.click())) {
                    reportPage.select(i);
                    choose |= pointer.click();
                }
            }
            if (choose) {
                if (reportPage.choose()) reportPage = null;
                playConfirmSound();
            }
            return;
        }
        if (navigation.back() || backClicked()) { toolsOpen = false; playCancelSound(); return; }
        int previous = toolIndex;
        if (navigation.up()) toolIndex = Math.max(0, toolIndex - 1);
        var tools = toolActions();
        int count = tools.size();
        if (navigation.down()) toolIndex = Math.min(count - 1, toolIndex + 1);
        boolean clickedTool = false;
        int first = toolFirst(count);
        for (int i = first; pointer != null && i < Math.min(count, first + toolCapacity()); i++) {
            if (pointer.over(10, TOOL_TOP + (i - first) * toolPitch(), viewportWidth - 20, toolRowHeight()) && (pointer.moved() || pointer.click())) {
                toolIndex = i;
                clickedTool |= pointer.click();
            }
        }
        if (toolIndex != previous) playNavigateSound();
        if (!navigation.accept() && !clickedTool) return;
        toolsOpen = false;
        tools.get(toolIndex).callback().run();
        playConfirmSound();
    }

    private record ToolAction(String label, String note, MenuChrome.Icon icon, Runnable callback) { }

    /**
     * Advanced rows: icon, name and its one-line note, so the page reads without a floating caption.
     * Each is a shared two-line action row with a two-row gap; the rule between rows sits on the
     * gap's lower row, five clear rows from the note above and from the name below.
     */
    private static final int TOOL_TOP = 42;
    private int toolRowHeight() { return MenuChrome.actionRowHeight(); }
    private int toolPitch() { return toolRowHeight() + 2; }
    private int toolCapacity() { return Math.max(1, (MenuChrome.FOOTER_Y - TOOL_TOP) / toolPitch()); }
    private int toolFirst(int count) { return Math.clamp(toolIndex - toolCapacity() + 1, 0, Math.max(0, count - toolCapacity())); }

    private List<ToolAction> toolActions() {
        var actions = new ArrayList<ToolAction>();
        actions.add(new ToolAction(UiMessages.text("hub.ui.playback_browser"), UiMessages.text("hub.ui.recordings_bk2_movies_and_rom_trace_replays"), MenuChrome.Icon.FILM,
                () -> openPlaybackBrowser("", PlaybackBrowser.Filter.ALL, false)));
        actions.replaceAll(this::endingSuspendedFirst);
        actions.add(new ToolAction(UiMessages.text("hub.ui.advanced_settings"), UiMessages.text("hub.ui.debug_discord_and_other_expert_settings"), MenuChrome.Icon.GEAR, () -> {
            settingsScreen = new EngineSettingsScreen(configService, font, EngineSettingsScreen.Scope.ADVANCED);
            markPausedGame(settingsScreen);
            childInputPending = true;
        }));
        actions.add(new ToolAction(UiMessages.text("hub.ui.controls_help"), UiMessages.text(
                InputHandlerInternalAccess.touchPresentation(menuInput) ? "touch.help.summary" : "hub.ui.how_the_menus_and_shortcuts_work"),
                MenuChrome.Icon.INFO, () -> helpOpen = true));
        var speed = speedSetup.get();
        // This closes the app, so a paused game is ended first.
        if (speed != null) actions.add(endingSuspendedFirst(new ToolAction(UiMessages.text("speed.title"),
                UiMessages.text("speed.note"), MenuChrome.Icon.PLAY, () -> {
                    toolsOpen = true;
                    speedPage = new SpeedSetupPage(speed);
                    childInputPending = true;
                })));
        var host = com.openggf.platform.PerformanceReport.host();
        if (host != null) actions.add(new ToolAction(UiMessages.text("performance.title"),
                UiMessages.text("performance.note"), MenuChrome.Icon.INFO, () -> {
                    toolsOpen = true;
                    reportPage = new ReportPage(host);
                }));
        // Desktop players press P. A phone has no key for the same panel.
        if (host != null) {
            var overlay = GameServices.debugOverlay();
            boolean shown = overlay.isEnabled(com.openggf.debug.DebugOverlayToggle.PERFORMANCE);
            actions.add(new ToolAction(UiMessages.text("performance.panel"),
                    UiMessages.text(shown ? "launch.ui.on" : "launch.ui.off"), MenuChrome.Icon.INFO, () -> {
                        toolsOpen = true;
                        overlay.setEnabled(com.openggf.debug.DebugOverlayToggle.PERFORMANCE, !shown);
                    }));
        }
        if (editorProjectsOpenHandler != null) actions.add(endingSuspendedFirst(new ToolAction(UiMessages.text("hub.ui.editor_projects"), UiMessages.text("hub.ui.create_open_and_edit_level_projects"), MenuChrome.Icon.FOLDER, editorProjectsOpenHandler)));
        if (contentImportOpenHandler != null) actions.add(endingSuspendedFirst(new ToolAction(UiMessages.text("hub.ui.import_content"), UiMessages.text("hub.ui.review_and_import_projects_or_mod_packages"), MenuChrome.Icon.DOWNLOAD, contentImportOpenHandler)));
        return actions;
    }

    private ToolAction endingSuspendedFirst(ToolAction tool) {
        return new ToolAction(tool.label(), tool.note(), tool.icon(), () -> {
            if (!askToEndSuspended(UiMessages.text("hub.opening_ends_game", java.util.Map.of("tool", tool.label())),
                    tool.callback())) tool.callback().run();
        });
    }

    /** Opens Game Setup for the selected stock game, optionally focused on one row. */
    private boolean openLaunchOptions(com.openggf.game.launch.LaunchProfile.Row focusRow) {
        MasterTitleEntry.Stock stock = stockOf(selectedEntry());
        if (stock == null || !isEntryAvailable(selectedEntry()) && !(selectedEntry() instanceof MasterTitleEntry.Suspended)) return false;
        launchConfigPanel = new LaunchConfigPanel(stock.game(), launchProfileStore.load(stock.game()),
                launchProfileStore, configService, font, renderer);
        launchConfigPanel.setTeamMedia(romCatalogue, availableTeamMedia());
        launchConfigPanel.setEnabledMods(enabledModsByGame.getOrDefault(stock.game(), List.of()));
        if (selectedEntry() instanceof MasterTitleEntry.Suspended paused) launchConfigPanel.setPausedGame(paused.inLevel());
        if (focusRow != null) launchConfigPanel.focus(focusRow);
        playConfirmSound();
        childInputPending = true;
        return true;
    }

    private java.util.Set<GameId> availableTeamMedia() {
        var available = java.util.EnumSet.noneOf(GameId.class);
        stockAvailability.forEach((game, found) -> {
            if (found) available.add(GameId.fromCode(game.gameId));
        });
        hostedAvailability.forEach((game, media) -> {
            if (media.available()) available.add(game);
        });
        return available;
    }

    private boolean missingTeamMedia(MasterTitleEntry entry) {
        var stock = stockOf(entry);
        LaunchProfile profile;
        if (entry instanceof MasterTitleEntry.ModGame card && !card.hostLeaders().isEmpty()) {
            profile = new LaunchProfileStore(configService).loadForCard(GameEntry.fromGameId(card.baseGame()), card);
        } else if (stock != null) {
            profile = launchProfileStore.load(stock.game());
        } else return false;
        var plan = profile.donations();
        if (plan == null) return false;
        var available = availableTeamMedia();
        var missing = plan.donors().stream().filter(id -> !available.contains(id))
                .map(id -> LaunchConfigPanel.borrowLabel(id.code())).toList();
        if (missing.isEmpty()) return false;
        showUnavailableAction(UiMessages.text("launch.item.team") + " · " + String.join(", ", missing));
        return true;
    }

    private void startSelectedEntry() {
        MasterTitleEntry entry = selectedEntry();
        if (entry == null) { showActionError(UiMessages.text("hub.ui.start_game"), true); return; }
        if (entry instanceof MasterTitleEntry.Library) { openGameLibrary(); return; }
        if (entry instanceof MasterTitleEntry.ModGame card && !isEntryAvailable(card)) {
            if ("any".equals(card.baseGame())) onboarding = new MenuGameOnboarding(configService);
            else openRomLocator(new MasterTitleEntry.Stock(GameEntry.fromGameId(card.baseGame())));
            return;
        }
        if (entry instanceof MasterTitleEntry.Suspended) { requestResume(); return; }
        // A missing donor should be repairable from Setup before a suspended game is ended.
        if (isEntryAvailable(entry) && missingTeamMedia(entry)) return;
        // The notice comes before ending a suspended game, so backing out of it loses nothing.
        if (isEntryAvailable(entry) && entry instanceof MasterTitleEntry.Stock stock && openSupportNotice(stock)) return;
        if (isEntryAvailable(entry) && askToEndSuspended(UiMessages.text("hub.starting_ends_game", java.util.Map.of("game", localizedMenuLabel(entry))),
                this::startSelectedEntry)) return;
        if (entry instanceof MasterTitleEntry.ModGame card && card.titleScene()) {
            state = State.EXITING;
            rememberPlayed(card);
            playConfirmSound();
            modTitleOpener.accept(card.owner());
        } else if (canLocate(entry)) {
            openRomLocator(stockOf(entry));
        } else if (!isEntryAvailable(entry)) {
            errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
            launchErrorTitle = null;
            teamReduction = null;
            launchErrorDetail = entry instanceof MasterTitleEntry.Hosted hosted ? hostedAvailability(hosted).detail() : null;
            state = State.ERROR_DISPLAY;
            playErrorSound();
        } else if (entry instanceof MasterTitleEntry.Standalone) {
            standaloneActionOpen = true;
            standaloneActionIndex = 0;
            playConfirmSound();
        } else confirmLaunch(new MasterTitleEntry.Launch(entry, MasterTitleEntry.Action.NEW_GAME), false);
    }

    /** Asks before starting a game whose support is unfinished, unless the player hid that notice. */
    private boolean openSupportNotice(MasterTitleEntry.Stock stock) {
        var profile = launchProfileStore.load(stock.game());
        var request = new com.openggf.game.patch.GameplayLaunchRequest(stock.gameId(), profile.mainCharacter(),
                profile.sidekickCodes());
        var stage = supportNotices.pendingNotice(stock.gameId(),
                () -> profile.donations() != null && !profile.donations().needsHostPatch() ? Optional.empty()
                        : com.openggf.game.session.BuiltInPatches.launchNotice(request, () -> romCatalogue != null
                        ? romCatalogue : RomImageCatalogue.forCurrentWorkingDirectory(configService)));
        if (stage.isEmpty()) return false;
        supportNotice = new GameSupportNoticeDialog(localizedDisplayName(stock), stage.get());
        supportNoticeEntry = stock;
        childInputPending = true;
        playConfirmSound();
        return true;
    }

    private void openCoop(MasterTitleEntry.Stock stock) {
        var preview = GameModuleRegistry.stockTeamPreview(GameId.fromCode(stock.gameId()));
        var game = GameId.fromCode(stock.gameId());
        coopLobby = workshopAvailable()
                ? WorkshopCast.open(game, localizedMenuLabel(stock), new CharacterLibrary(PlatformRuntime.storage()))
                : new com.openggf.game.coop.CoopLobby(stock.gameId(), localizedMenuLabel(stock));
        if (projects != null) coopLobby.addStarts(projects.list(game, PlatformRuntime.storage()));
        coopLobby.rememberStarts(coopStarts);
        if (romCatalogue != null) coopLobby.loadPortraits(preview.sprites(), configService, romCatalogue);
    }

    /** A one-act editor run ends at the same game's join screen. */
    public void returnToCoop(GameId game, String problem) {
        for (int i = 0; i < entries.size(); i++) {
            if (!game.code().equals(entries.get(i).gameId()) || !(entries.get(i) instanceof MasterTitleEntry.Stock stock)) continue;
            setSelectedIndex(i);
            state = State.ACTIVE;
            openCoop(stock);
            if (problem != null) coopLobby.refuseStart(problem);
            return;
        }
    }

    private void updateSupportNotice(InputHandler input) {
        supportNotice.setViewportWidth(viewportWidth);
        supportNotice.update(input, pointer);
        switch (supportNotice.consumeResult()) {
            case BACK -> { coopNotice = false; supportNotice = null; supportNoticeEntry = null; childInputPending = true; }
            case CONTINUE -> {
                MasterTitleEntry.Stock stock = supportNoticeEntry;
                if (supportNotice.dontShowAgain()) supportNotices.dismiss(stock.gameId(), supportNotice.stage());
                supportNotice = null;
                supportNoticeEntry = null;
                if (coopNotice) {
                    coopNotice = false;
                    openCoop(stock);
                    return;
                }
                var launch = new MasterTitleEntry.Launch(stock, MasterTitleEntry.Action.NEW_GAME);
                if (!askToEndSuspended(UiMessages.text("hub.starting_ends_game", java.util.Map.of("game", localizedMenuLabel(stock))),
                        () -> confirmLaunch(launch, false))) {
                    confirmLaunch(launch, false);
                }
            }
            // The address stays on screen, so a failed opener still leaves the player a way there.
            case OPEN_LINK -> supportNotice.focusedLink().ifPresent(link -> {
                if (com.openggf.util.ExternalBrowser.open(link, supportLinkLauncher)) playConfirmSound();
                else playErrorSound();
            });
            case NONE -> { }
        }
    }

    private void showUnavailableAction(String detail) {
        launchErrorTitle = UiMessages.text("hub.ui.action_unavailable_caps");
        teamReduction = null;
        launchErrorDetail = detail;
        state = State.ERROR_DISPLAY;
        playErrorSound();
    }

    /**
     * Rescans the user's images. Availability comes from the ROM catalogue
     * (size and header, never filename), so a game whose only image is a
     * lock-on dump or a pair of separate cartridges is offered like any other.
     */
    private void refreshStockAvailability() {
        romCatalogue = RomImageCatalogue.forCurrentWorkingDirectory(configService);
        for (GameEntry game : GameEntry.values()) {
            if (!game.cartridge()) continue;
            stockAvailability.put(game, romCatalogue.isAvailable(logicalRomFor(game)));
        }
        // Hosted-media games: only the listed ones, through their own media service (header, no hashing).
        for (MasterTitleEntry entry : entries) {
            if (entry instanceof MasterTitleEntry.Hosted hosted) {
                hostedAvailability.put(hosted.game(), GameModuleRegistry.hostedMedia(hosted.game()).probe(configService));
            }
        }
    }

    private static RomIdentity logicalRomFor(GameEntry game) {
        return GameId.fromCode(game.gameId).romGame().identity();
    }

    private void refreshRomPreviews() {
        refreshStockAvailability();
        loadHostedPreviews();
        for (GameEntry game : GameEntry.values()) {
            if (!game.cartridge()) continue;
            Optional<RomImageCatalogue.Resolution> resolution = romCatalogue.resolve(logicalRomFor(game));
            boolean listed = entries.stream().anyMatch(entry -> entry instanceof MasterTitleEntry.Stock stock && stock.game() == game);
            String source = resolution.isPresent() && listed ? resolution.get().changeToken() : null;
            if (Objects.equals(source, previewSources.get(game))) continue;
            RomPreviewState removed = romPreviews.remove(game);
            if (removed != null) {
                PngTextureLoader.deleteTexture(removed.textureId);
            }
            previewSources.remove(game);
            if (renderer != null && source != null) loadRomPreview(game, resolution.get(), source);
        }
    }

    private void updateStandaloneActionChooser(InputHandler input) {
        List<MasterTitleEntry.Action> actions = standaloneActionsForTest();
        if (navigation.back() || backClicked()) { standaloneActionOpen = false; playCancelSound(); return; }
        int previous = standaloneActionIndex;
        if (navigation.up()) standaloneActionIndex = Math.max(0, standaloneActionIndex - 1);
        if (navigation.down()) standaloneActionIndex = Math.min(actions.size() - 1, standaloneActionIndex + 1);
        boolean clickedAction = false;
        int start = chooserStart(actions.size(), standaloneActionIndex);
        for (int i = start; pointer != null && i < Math.min(actions.size(), start + chooserVisible()); i++) {
            if (pointer.over(viewportWidth / 2 - 90, 76 + (i - start) * chooserStep(), 180, chooserStep() - 5) && (pointer.moved() || pointer.click())) {
                standaloneActionIndex = i;
                clickedAction |= pointer.click();
            }
        }
        if (standaloneActionIndex != previous) playNavigateSound();
        if (navigation.accept() || clickedAction) {
            confirmLaunch(new MasterTitleEntry.Launch(selectedEntry(), actions.get(standaloneActionIndex)), false);
            standaloneActionOpen = false;
        }
    }

    private void confirmLaunch(MasterTitleEntry.Launch launch, boolean programmatic) {
        if (!programmatic) rememberPlayed(launch.entry());
        else hubProgress.flush();
        coopSetup = null;
        localParty = com.openggf.game.coop.LocalParty.EMPTY;
        soloSetup = null;
        selectedLaunch = launch;
        state = State.CONFIRMING;
        if (!programmatic) playConfirmSound();
        programmaticSelection = programmatic;
        gameSelected = true;
    }

    private void rememberPlayed(MasterTitleEntry card) {
        try {
            library.rememberPlayed(card);
        } catch (java.io.IOException error) {
            LOGGER.warning("Could not save recently played game: " + error.getMessage());
        }
        hubProgress.rememberGame(card.gameId());
        hubProgress.flush();
    }

    /**
     * Draws the title screen. Called once per frame from Engine.draw().
     */
    public void draw() {
        if (modManagerScreen != null && romLocator == null) {
            drawNativePage(this::drawModManager);
            return;
        }
        if (renderer == null) return;

        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);

        drawContent();
        drawSuspendZoom();
    }

    /**
     * Runs the title draw body without touching OpenGL blend state.
     * Package-private for command-recording tests that use recording renderers
     * without a live context.
     */
    void drawForRecording() {
        if (renderer != null) {
            drawContent();
        }
    }

    private void drawModManager() {
        modManagerScreen.renderOn(renderer);
        Image next = modManagerScreen.screenshot();
        boolean detailCover = false;
        if (next == null) {
            next = modManagerScreen.detailCover();
            detailCover = next != null;
        }
        if (next != modScreenshot) releaseModScreenshot();
        if (next == null || renderer == null) return;
        if (modScreenshotTexture == 0) {
            modScreenshotTexture = MasterTitleRomPreview.uploadTexture(next);
            modScreenshot = next;
        }
        int height = MenuStyle.footerTop() - 34 - Math.max(30, MenuChrome.compactLineHeight() + 17);
        PreviewLayout layout = detailCover
                ? cardLogoLayout(next.width(), next.height(), 206, 54, 96, 66)
                : modManagerScreen.showingCover()
                ? cardLogoLayout(next.width(), next.height(), 13, 40, 104, 60)
                : cardLogoLayout(next.width(), next.height(), 21, 34, SCREEN_W - 42, height);
        renderer.drawTexture(modScreenshotTexture, layout.x(), layout.y(), layout.width(), layout.height());
    }

    private void releaseModScreenshot() {
        if (modScreenshotTexture != 0) PngTextureLoader.deleteTexture(modScreenshotTexture);
        modScreenshotTexture = 0;
        modScreenshot = null;
    }

    private void drawNativePage(Runnable page) {
        if (renderer == null || font == null) { page.run(); return; }
        int margin = Math.max(0, (viewportWidth - SCREEN_W) / 2);
        if (margin > 0) MenuChrome.widePageFrame(font, viewportWidth, margin);
        if (margin == 0 || currentProjection == null) { page.run(); return; }
        float[] centered = OrthoMatrix.ortho2D(-margin, viewportWidth - margin, 0, SCREEN_H);
        renderer.setProjectionMatrix(centered);
        try { page.run(); }
        finally { renderer.setProjectionMatrix(currentProjection); }
    }

    private void drawContent() {
        if (showingScreensaver()) {
            branding.drawScreensaver(renderer, viewportWidth, idle.seconds());
            return;
        }
        if (catalogLoad != null) {
            MenuStyle.page(font, viewportWidth, catalogLoadingTitle, UiMessages.text("hub.ui.reading_catalog"));
            MenuStyle.label(font, UiMessages.text("hub.loading", java.util.Map.of("dots", ".".repeat((frameCounter / 20) % 4))), 14, 84, viewportWidth - 28, 1, 1, 1);
            MenuChrome.footer(font, viewportWidth, UiMessages.text("hub.ui.reading_files_caps"), List.of(MenuChrome.hint(MenuChrome.backKey(menuInput), UiMessages.text("hub.ui.cancel_caps"))),
                    MenuChrome.controller(menuInput), frameCounter);
            return;
        }
        if (achievementPage != null) {
            font.beginMegaBatch();
            try { achievementPage.draw(font, viewportWidth, frameCounter, menuInput); }
            finally { font.endMegaBatch(); }
            return;
        }
        if (updatePage != null) {
            font.beginMegaBatch();
            updatePage.draw(font, viewportWidth, frameCounter, menuInput);
            font.endMegaBatch();
            return;
        }
        if (speedPage != null) {
            font.beginMegaBatch();
            speedPage.draw(font, viewportWidth, frameCounter, menuInput);
            font.endMegaBatch();
            return;
        }
        if (workshop != null) { workshop.render(font, viewportWidth); return; }
        if (setupGuide != null) { setupGuide.render(font, viewportWidth); return; }
        if (licences != null) { licences.render(font, viewportWidth); return; }
        if (onboarding != null) { onboarding.render(font, viewportWidth); return; }
        if (romLocator != null) { romLocator.render(font, viewportWidth); return; }

        if (playbackBrowser != null) {
            drawNativePage(playbackBrowser::render);
            return;
        }

        if (settingsScreen != null) {
            settingsScreen.render(viewportWidth);
            return;
        }
        if (coopLobby != null) {
            font.beginMegaBatch();
            coopLobby.draw(font, viewportWidth, frameCounter);
            font.endMegaBatch();
            return;
        }
        drawHub();
        if (quitPrompt) {
            drawQuitPrompt();
            return;
        }
        if (supportNotice != null) {
            supportNotice.setViewportWidth(viewportWidth);
            supportNotice.render(font, menuInput);
            return;
        }
        if (endPrompt) {
            drawChoicePrompt(endGameQuestion(),
                    endPromptDetail, new String[] { UiMessages.text("hub.ui.keep_it_paused"), UiMessages.text("hub.ui.end_game") }, endSelected, UiMessages.text("hub.ui.back_caps"));
            return;
        }

        if (launchConfigPanel != null) {
            renderer.drawTexture(solidWhiteTextureId, 0, 0, viewportWidth, SCREEN_H,
                    0.02f, 0.07f, 0.23f, 1f);
            launchConfigPanel.render(viewportWidth);
            return;
        }

        if (state == State.ERROR_DISPLAY) {
            font.beginMegaBatch();
            MasterTitleEntry entry = selectedEntry();
            MenuStyle.page(font, viewportWidth, errorPageTitle, entry == null ? UiMessages.text("hub.ui.no_game_selected") : localizedDisplayName(entry));
            ErrorPageLayout page = errorPageLayout();
            Rect panel = page.panel();
            MenuStyle.panel(font, panel.x(), panel.y(), panel.w(), panel.h());
            MenuStyle.label(font, hubPageLabel(launchErrorHeading(entry), viewportWidth - 2 * ERROR_TEXT_X),
                    ERROR_TEXT_X, page.headlineY(), viewportWidth - 2 * ERROR_TEXT_X, 1f, .35f, .35f);
            var reduction = reducibleTeam();
            var recovery = errorAction;
            boolean locatable = page.locate() != null && reduction == null && recovery == null;
            for (int row = 0; row < page.detail().size(); row++) {
                MenuStyle.text(font, page.detail().get(row), ERROR_TEXT_X, page.detailY() + MenuChrome.compactMetrics().above() + row * Math.max(ERROR_DETAIL_PITCH, MenuChrome.compactLineHeight()),
                        viewportWidth - 2 * ERROR_TEXT_X, .85f, .9f, 1);
            }
            if (locatable) {
                Rect locate = page.locate();
                MenuChrome.button(font, locate.x(), locate.y(), locate.w(), locate.h(), UiMessages.text("hub.ui.locate_rom"), true, true, frameCounter);
                MenuChrome.compact(font, hubPageCompact(UiMessages.text("hub.ui.or_set_its_path_in_settings_files"), viewportWidth - 2 * ERROR_TEXT_X),
                        ERROR_TEXT_X, page.noteY(), MenuChrome.MUTED);
            }
            if (reduction != null) {
                Rect reduce = page.locate();
                MenuChrome.button(font, reduce.x(), reduce.y(), reduce.w(), reduce.h(), UiMessages.text("hub.team_art_capacity.reduce",
                        java.util.Map.of("count", reduction.fittingSidekicks())), true, true, frameCounter);
            }
            if (recovery != null) {
                Rect button = page.locate();
                MenuChrome.button(font, button.x(), button.y(), button.w(), button.h(), recovery.buttonLabel(), true, true, frameCounter);
            }
            String action = locatable ? UiMessages.text("hub.action.locate_rom")
                    : reduction != null ? UiMessages.text("hub.action.reduce_team")
                    : recovery != null ? recovery.footerHint() : null;
            MenuChrome.footer(font, viewportWidth, null, action != null
                    ? List.of(MenuChrome.hint(MenuChrome.confirmKey(menuInput), action), MenuChrome.hint(MenuChrome.backKey(menuInput), UiMessages.text("hub.ui.back_to_games_caps")))
                    : List.of(MenuChrome.hint(MenuChrome.confirmKey(menuInput), UiMessages.text("hub.ui.back_to_games_caps"))),
                    MenuChrome.controller(menuInput));
            font.endMegaBatch();
        }
    }

    private void drawQuitPrompt() {
        String detail = fixedLibrary ? "Esc / II  >  " + UiMessages.text("touch.help.pause")
                : suspended == null ? UiMessages.text("hub.ui.openggf_will_close") : UiMessages.text("hub.ui.your_paused_game_will_end");
        drawChoicePrompt(UiMessages.text(fixedLibrary ? "hub.ui.quit_caps" : "hub.ui.quit_openggf_caps"),
                detail, choiceOptions(), quitSelected, UiMessages.text("hub.ui.stay_caps"));
    }

    /** Top of the two choice-prompt options; the pointer hit-tests the same rows. */
    private static final int CHOICE_Y = 92, CHOICE_PITCH = 26, CHOICE_W = 160, CHOICE_H = 20;

    /**
     * Two-row confirmation over the dimmed hub; the second row is the consequential one. The detail
     * is the title's subtitle (four clear rows under it, five above the first option's frame), and
     * each option leads with the icon of what it does to the game: a check where nothing is lost (the
     * Keep changes check of the display prompt), a warning where something is (the ROM MISSING
     * warning), so the consequence is never carried by the amber lettering alone.
     */
    private void drawChoicePrompt(String title, String detail, String[] options, boolean secondSelected, String backVerb) {
        int w = viewportWidth;
        font.beginMegaBatch();
        MenuChrome.fill(font, 0, 0, w, SCREEN_H, new float[] {0, 0, 0}, .62f);
        int bw = Math.min(w - 24, Math.max(192, choiceOptionBounds(0).w() + 32));
        int bx = (w - bw) / 2;
        Rect last = choiceOptionBounds(options.length - 1);
        int bottom = last.y() + last.h() + 10;
        MenuChrome.fill(font, bx, 56, bw, bottom - 56, MenuChrome.NAVY, .98f);
        MenuChrome.outline(font, bx, 56, bw, bottom - 56, MenuChrome.GOLD, 1f, 1);
        title = hubControlText(title, bw - 16, true, true);
        MenuChrome.label(font, title, (w - MenuChrome.labelWidth(title)) / 2, 65
                + Math.max(0, MenuChrome.labelLineHeight() - 10), MenuChrome.GOLD);
        detail = hubControlText(detail, bw - 8, true, false);
        MenuChrome.compact(font, detail, (w - MenuChrome.compactWidth(detail)) / 2,
                77 + Math.max(0, MenuChrome.labelLineHeight() - 10) + MenuChrome.compactMetrics().above(), MenuChrome.MUTED);
        for (int i = 0; i < options.length; i++) {
            Rect row = choiceOptionBounds(i);
            int y = row.y();
            boolean sel = secondSelected == (i == 1);
            if (sel) MenuChrome.focus(font, row.x(), y, row.w(), row.h(), frameCounter);
            else MenuChrome.panel(font, row.x(), y, row.w(), row.h());
            String option = hubControlText(options[i], row.w() - MenuChrome.ICON_SIZE - 20, sel, false);
            // Icon and label centred as one run; the consequential choice keeps amber lettering too.
            int run = MenuChrome.ICON_SIZE + 4 + MenuChrome.compactWidth(option);
            int x = (w - run) / 2;
            MenuChrome.icon(font, i == 1 ? MenuChrome.Icon.WARNING : MenuChrome.Icon.CHECK, x, y + 7,
                    i == 1 ? MenuChrome.AMBER : MenuChrome.GREEN);
            MenuChrome.compact(font, option, x + MenuChrome.ICON_SIZE + 4, y + 7 + MenuChrome.compactMetrics().above(),
                    i == 1 ? MenuChrome.AMBER : sel ? MenuChrome.WHITE : MenuChrome.TEXT);
        }
        MenuChrome.footer(font, w, null, List.of(MenuChrome.hint(MenuChrome.confirmKey(menuInput), UiMessages.text("hub.ui.select_caps")),
                MenuChrome.hint(MenuChrome.backKey(menuInput), backVerb)), MenuChrome.controller(menuInput), frameCounter);
        font.endMegaBatch();
    }

    private int choiceX() { return viewportWidth / 2 - CHOICE_W / 2; }

    /** The choice prompt's option {@code option} (0 keeps, 1 is the consequential one), as drawn. */
    Rect choiceOptionBounds(int option) {
        int extra = Math.max(0, MenuChrome.compactLineHeight() - 9);
        int height = CHOICE_H + extra;
        int top = CHOICE_Y + Math.max(0, MenuChrome.labelLineHeight() - 10) + extra;
        int natural = java.util.Arrays.stream(choiceOptions()).mapToInt(MenuChrome::compactWidth).max().orElse(0)
                + MenuChrome.ICON_SIZE + 4 + 20;
        int width = Math.min(viewportWidth - 48, Math.max(CHOICE_W, natural));
        return new Rect((viewportWidth - width) / 2, top + option * (height + 6), width, height);
    }

    private String[] choiceOptions() {
        if (fixedLibrary && !endPrompt) return new String[] { UiMessages.text("hub.ui.stay_in_openggf") };
        return endPrompt ? new String[] { UiMessages.text("hub.ui.keep_it_paused"), UiMessages.text("hub.ui.end_game") }
                : new String[] { UiMessages.text("hub.ui.stay_in_openggf"), UiMessages.text("hub.ui.quit_to_desktop") };
    }

    private String confirmHint() { return menuInput == null ? "Enter" : MenuInput.confirmLabel(menuInput); }
    private String backHint() { return menuInput == null ? "Esc" : MenuInput.backLabel(menuInput); }

    // -------------------------------------------------------------------------
    // Cartridge-shelf hub
    // -------------------------------------------------------------------------

    private static final int HUB_HEADER_H = 24;
    private static final int CARD_SPACING = 118;
    private static final int CARD_CENTER_Y = 72;
    private static final int CARD_W = 132, CARD_H = 84, SIDE_W = 100, SIDE_H = 64;
    /**
     * The details under the shelf keep one rhythm: four clear rows between the focused card's
     * frame and the title, the title and the chips, the Start frame and the line under it, that
     * line and the legend, and the legend and the footer; three either side of the page dots.
     */
    private static final int NAME_Y = 119, CHIP_Y = 131, DOTS_Y = 146, ACTION_Y = 156, SUMMARY_Y = 182, LEGEND_Y = 194;
    /** Page dots: 4-pixel dots, the selected one 8 wide, each ringed so it reads over sky and cloud. */
    private static final int DOT = 4, SELECTED_DOT = 8, DOT_GAP = 4;
    private static final int ACTION_H = 20;
    /** How long a tall script's help line shows before the legend takes its row. */
    private static final int HELP_TURN_TICKS = 180;

    // Tall scripts need deeper chips and help lines, so the rows between the name and the footer
    // close up around the buttons; with the native face these are the constants above.
    private static int chipTop() { return CHIP_Y - Math.clamp(MenuChrome.chipHeight() - 16, 0, 3); }

    private static int dotsTop() { return Math.clamp(chipTop() + MenuChrome.chipHeight() + 1, DOTS_Y, DOTS_Y + 2); }

    private static int actionTop() {
        int clearOfHelp = SUMMARY_Y - MenuChrome.compactMetrics().above() - 2 - ACTION_H;
        return Math.max(dotsTop() + DOT + 3, Math.min(ACTION_Y, clearOfHelp));
    }

    /** Hit-test rectangle in menu pixels (top-left origin). */
    record Rect(int x, int y, int w, int h) {
        boolean contains(MasterTitlePointer p) {
            return p != null && p.over(x, y, w, h);
        }
    }

    /** A card on the shelf: its offset from the selected game and its eased geometry. */
    record CardSlot(int offset, int index, Rect rect, float distance) { }

    record HubLayout(List<Rect> tabs, List<CardSlot> cards, List<Rect> chips, List<Rect> actions, Rect dots) { }

    /** Sub-pixel carousel offset: eases to zero after each change of game. */
    private float slide;
    private int confirmTicks;

    /** Native-pixel layout; preview art keeps its source aspect ratio inside a card. */
    static PreviewLayout cardLogoLayout(int sourceWidth, int sourceHeight, int boxX, int boxY, int boxW, int boxH) {
        double scale = Math.min((double) boxW / Math.max(1, sourceWidth), (double) boxH / Math.max(1, sourceHeight));
        int width = Math.max(1, (int) Math.floor(sourceWidth * scale));
        int height = Math.max(1, (int) Math.floor(sourceHeight * scale));
        return new PreviewLayout(width, height, boxX + (boxW - width) / 2f,
                SCREEN_H - (boxY + (boxH - height) / 2f) - height);
    }

    private List<TitleHubNavigation.Action> hubActions() {
        if (selectedEntry() instanceof MasterTitleEntry.Suspended paused)
            return stockOf(paused.game()) != null
                    ? List.of(TitleHubNavigation.Action.RESUME, TitleHubNavigation.Action.SETUP, TitleHubNavigation.Action.END)
                    : List.of(TitleHubNavigation.Action.RESUME, TitleHubNavigation.Action.END);
        if (selectedEntry() instanceof MasterTitleEntry.Standalone
                || selectedEntry() instanceof MasterTitleEntry.ModGame || selectedEntry() instanceof MasterTitleEntry.Library)
            return List.of(TitleHubNavigation.Action.START);
        boolean coop = com.openggf.game.coop.CoopSession.enabled(configService);
        if (selectedEntry() instanceof MasterTitleEntry.Hosted)
            return coop ? List.of(TitleHubNavigation.Action.START, TitleHubNavigation.Action.SETUP, TitleHubNavigation.Action.COOP)
                    : List.of(TitleHubNavigation.Action.START, TitleHubNavigation.Action.SETUP);
        return coop ? List.of(TitleHubNavigation.Action.START, TitleHubNavigation.Action.SETUP,
                        TitleHubNavigation.Action.RECORDINGS, TitleHubNavigation.Action.COOP)
                : List.of(TitleHubNavigation.Action.START, TitleHubNavigation.Action.SETUP, TitleHubNavigation.Action.RECORDINGS);
    }

    /** Chips for the selected game, read from the saved profile so they never go stale. */
    List<HubSetupChips.Chip> hubChips() {
        MasterTitleEntry.Stock stock = hubSetupStock();
        if (stock == null) return List.of();
        return HubSetupChips.forStock(stock.game(), launchProfileStore.load(stock.game()), launchProfileStore,
                configService, enabledModsByGame.getOrDefault(stock.game(), List.of()).size());
    }

    private MasterTitleEntry.Stock hubSetupStock() {
        MasterTitleEntry entry = selectedEntry();
        return entry instanceof MasterTitleEntry.Suspended || !isEntryAvailable(entry) ? null : stockOf(entry);
    }

    private void refreshHubRows() {
        navigation.setActionCount(hubActions().size());
    }

    List<HubSetupChips.Chip> visibleHubChips() {
        return HubSetupChips.fit(hubChips(), viewportWidth - 16);
    }

    private String tabLabel(TitleHubNavigation.Tab tab) {
        if (navigation.tabs().length > 4 && viewportWidth < 380) {
            if (tab == TitleHubNavigation.Tab.ADVANCED) return UiMessages.text("hub.tab.more");
            if (tab == TitleHubNavigation.Tab.MODS) return UiMessages.text("hub.tab.mods") + (modsToGetBack ? " !" : "");
        }
        String label = UiMessages.text("hub.tab." + tab.name().toLowerCase(java.util.Locale.ROOT));
        if (tab == TitleHubNavigation.Tab.MODS) {
            long count = enabledModsByGame.values().stream().flatMap(List::stream).distinct().count();
            if (count != 0) label = UiMessages.text("hub.tab.mods_count", java.util.Map.of("count", count));
            if (modsToGetBack) label += " !";
        }
        return label;
    }

    private String actionLabel(TitleHubNavigation.Action action) {
        if (action == TitleHubNavigation.Action.START && selectedEntry() instanceof MasterTitleEntry.Library)
            return UiMessages.text("hub.library.title");
        if (action == TitleHubNavigation.Action.START && selectedEntry() instanceof MasterTitleEntry.ModGame card
                && !isEntryAvailable(card)) return UiMessages.text("hub.action.locate_rom");
        if (action == TitleHubNavigation.Action.START && canLocate(selectedEntry())) return UiMessages.text("hub.action.locate_rom");
        return action == TitleHubNavigation.Action.RECORDINGS ? UiMessages.text("hub.ui.playback_caps")
                : UiMessages.text("hub.action." + action.name().toLowerCase(java.util.Locale.ROOT));
    }

    private int naturalActionWidth(TitleHubNavigation.Action action, boolean compact) {
        return primary(action) && !compact
                ? MenuChrome.labelWidth(actionLabel(action)) + 16 + PRIMARY_ICON_ROOM
                : MenuChrome.compactWidth(actionLabel(action)) + 12;
    }

    private boolean compactActions() {
        List<TitleHubNavigation.Action> actions = hubActions();
        return actions.size() > 3 || actions.stream().mapToInt(action -> naturalActionWidth(action, false)).sum()
                + (actions.size() - 1) * 4 > viewportWidth - 16;
    }

    private int actionWidth(TitleHubNavigation.Action action) {
        List<TitleHubNavigation.Action> actions = hubActions();
        boolean compact = compactActions();
        int natural = naturalActionWidth(action, compact);
        int available = viewportWidth - 16 - (actions.size() - 1) * 4;
        int total = actions.stream().mapToInt(item -> naturalActionWidth(item, compact)).sum();
        return total <= available ? natural : Math.min(natural, Math.max(24, available / actions.size()));
    }

    /** Fit inactive labels; the focused control pages through every measured part of a long label. */
    private String hubPageCompact(String value, int width) { return MenuStyle.pageText(value, width, MenuStyle.COMPACT, frameCounter); }
    private String hubPageLabel(String value, int width) { return MenuStyle.pageText(value, width, 1, frameCounter); }
    private static int chooserStep() { return Math.max(28, MenuChrome.labelLineHeight() + 12); }
    private static int chooserVisible() { return Math.max(1, (MenuChrome.FOOTER_Y - 76) / chooserStep()); }
    private static int chooserStart(int count, int selected) {
        return Math.max(0, Math.min(selected - chooserVisible() + 1, count - chooserVisible()));
    }


    private String hubControlText(String value, int width, boolean focused, boolean labelFace) {
        if (!focused) return labelFace ? hubPageLabel(value, width) : hubPageCompact(value, width);
        return MenuStyle.marquee(value, Math.max(0, width), labelFace ? 1f : MenuStyle.COMPACT, frameCounter / 8);
    }

    /** The full-size gold button leads with its verb's glyph: play to start or resume, a folder to locate. */
    private static final int PRIMARY_ICON_ROOM = MenuChrome.ICON_SIZE + 4;

    /** Start and Resume are the gold buttons. */
    private static boolean primary(TitleHubNavigation.Action action) {
        return action == TitleHubNavigation.Action.START || action == TitleHubNavigation.Action.RESUME;
    }

    /** The least room a hub tab keeps beside its word. */
    private static final int TAB_PADDING = 6;

    HubLayout hubLayout() {
        int w = viewportWidth;
        List<Rect> tabs = new ArrayList<>();
        // The player draws Pause over the worker's top-right corner and owns the last 25 pixels.
        int x = w - (fixedLibrary ? 28 : 8);
        TitleHubNavigation.Tab[] visibleTabs = navigation.tabs();
        int[] tabX = new int[visibleTabs.length];
        int[] tabWidths = java.util.Arrays.stream(visibleTabs).mapToInt(tab -> MenuChrome.compactWidth(tabLabel(tab)) + 10).toArray();
        int tabGap = 4;
        int excess = java.util.Arrays.stream(tabWidths).sum() + (tabWidths.length - 1) * tabGap - (x - 80); // reserve the native branding area
        if (excess > 0) {
            // Long translated words: the frames close up and the logo gives way a little first.
            tabGap = 2;
            for (int i = 0; i < tabWidths.length; i++) tabWidths[i] -= 10 - TAB_PADDING;
            excess -= (10 - TAB_PADDING) * tabWidths.length + 2 * (tabWidths.length - 1) + 16;
        }
        for (; excess > 0; excess--) {
            // Only the longest word then shows in parts.
            int widest = 0;
            for (int i = 1; i < tabWidths.length; i++) if (tabWidths[i] > tabWidths[widest]) widest = i;
            tabWidths[widest]--;
        }
        for (int i = visibleTabs.length - 1; i >= 0; i--) {
            x -= tabWidths[i];
            tabX[i] = x;
            x -= tabGap;
        }
        for (int i = 0; i < visibleTabs.length; i++) {
            tabs.add(new Rect(tabX[i], 5, tabWidths[i], Math.max(14, MenuChrome.compactLineHeight() + 6)));
        }

        List<CardSlot> cards = new ArrayList<>();
        int n = entries.size();
        if (n > 0) {
            int left = Math.min(2, (n - 1) / 2);
            int right = Math.min(2, n - 1 - (n - 1) / 2);
            // Draw far cards first so the selected card overlaps its neighbours.
            List<Integer> offsets = new ArrayList<>();
            for (int k = -left; k <= right; k++) offsets.add(k);
            offsets.sort((a, b) -> Float.compare(Math.abs(b * CARD_SPACING + slide), Math.abs(a * CARD_SPACING + slide)));
            for (int k : offsets) {
                float centre = w / 2f + k * CARD_SPACING + slide;
                float t = Math.min(1f, Math.abs(k * CARD_SPACING + slide) / CARD_SPACING);
                int cw = Math.round(CARD_W + (SIDE_W - CARD_W) * t);
                int ch = Math.round(CARD_H + (SIDE_H - CARD_H) * t);
                Rect rect = new Rect(Math.round(centre - cw / 2f), CARD_CENTER_Y - ch / 2, cw, ch);
                cards.add(new CardSlot(k, Math.floorMod(selectedIndex + k, n), rect, t));
            }
        }

        List<Rect> chips = new ArrayList<>();
        List<HubSetupChips.Chip> chipModels = visibleHubChips();
        int total = 0;
        for (HubSetupChips.Chip chip : chipModels) total += MenuChrome.chipWidth(chip.label()) + 4;
        int cx = (w - Math.max(0, total - 4)) / 2;
        for (HubSetupChips.Chip chip : chipModels) {
            int cwid = MenuChrome.chipWidth(chip.label());
            chips.add(new Rect(cx, chipTop(), cwid, MenuChrome.chipHeight()));
            cx += cwid + 4;
        }

        List<Rect> actions = new ArrayList<>();
        List<TitleHubNavigation.Action> actionModels = hubActions();
        int atotal = 0;
        for (TitleHubNavigation.Action action : actionModels) atotal += actionWidth(action) + 4;
        int ax = (w - (atotal - 4)) / 2;
        for (TitleHubNavigation.Action action : actionModels) {
            actions.add(new Rect(ax, actionTop(), actionWidth(action), ACTION_H));
            ax += actionWidth(action) + 4;
        }
        // The dots' rings, or the "1 / 13" counter's line when there are more games than dots.
        int dotsWidth = n > 12 ? MenuChrome.compactWidth(pageCount(n)) : dotsWidth(n);
        Rect dots = new Rect((w - dotsWidth) / 2 - 1, dotsTop() - 1, dotsWidth + 2, DOT + 2);
        return new HubLayout(List.copyOf(tabs), List.copyOf(cards), List.copyOf(chips), List.copyOf(actions), dots);
    }

    private static int dotsWidth(int n) {
        return n <= 1 ? 0 : (n - 1) * (DOT + DOT_GAP) + SELECTED_DOT;
    }

    private String pageCount(int n) { return (selectedIndex + 1) + " / " + n; }

    /**
     * One page dot whose fill's top-left is ({@code x}, {@code y}): a dark one-pixel ring with open
     * corners, then the fill with its own corners open, so the dot is round at native size. Over
     * the darkened sky the light fill carries it, over cloud the ring: at least 3:1 either way.
     */
    private void pageDot(int x, int y, int width, boolean selected) {
        MenuChrome.fill(font, x, y - 1, width, DOT + 2, MenuChrome.INK, .85f);
        MenuChrome.fill(font, x - 1, y, 1, DOT, MenuChrome.INK, .85f);
        MenuChrome.fill(font, x + width, y, 1, DOT, MenuChrome.INK, .85f);
        float[] c = selected ? MenuChrome.GOLD : MenuChrome.MUTED;
        MenuChrome.fill(font, x + 1, y, width - 2, DOT, c);
        MenuChrome.fill(font, x, y + 1, width, DOT - 2, c);
    }

    private void advanceHubAnimation() {
        slide *= 0.78f;
        if (Math.abs(slide) < 0.5f) slide = 0;
        if (state == State.CONFIRMING) confirmTicks++;
        else confirmTicks = 0;
    }

    private void drawHub() {
        int w = viewportWidth;
        renderer.drawTexture(bgTextureId, 0, 0, w, SCREEN_H);
        for (CloudSprite cloud : clouds) {
            renderer.drawTexture(cloud.textureId, cloud.x, SCREEN_H - cloud.y - cloud.height,
                    cloud.width, cloud.height, 1f, 1f, 1f, 0.65f);
        }
        if (toolsOpen || helpOpen) {
            drawToolsAndHelp();
            return;
        }
        if (extrasOpen) {
            drawChooser(UiMessages.text("hub.ui.extras_caps"), UiMessages.text(extrasIncludeBuiltIns || setupGuideSession != null
                    ? "hub.ui.extra_modes" : "hub.ui.modes_added_by_your_mods"), extrasRows().stream()
                    .toList(), extrasIndex, UiMessages.text("hub.ui.open_caps"));
            return;
        }
        if (standaloneActionOpen) {
            drawChooser(UiMessages.text("hub.ui.start_game_caps"), localizedMenuLabel(selectedEntry()), standaloneActionsForTest().stream()
                    .map(a -> a == MasterTitleEntry.Action.NEW_GAME ? UiMessages.text("hub.ui.new_game_caps") : UiMessages.text("hub.ui.continue_caps")).toList(),
                    standaloneActionIndex, UiMessages.text("hub.ui.start_caps"));
            return;
        }
        // Darken the sky slightly so cards and text keep their contrast over bright clouds.
        box(0, 0, w, SCREEN_H, 0.02f, 0.07f, 0.23f, 0.34f);
        drawTwinkles(w);
        if (libraryOpen) { drawGameLibrary(w); return; }
        HubLayout layout = hubLayout();
        drawHubHeader(w, layout);
        for (CardSlot card : layout.cards()) drawCard(card);
        drawHubDetails(w, layout);
    }

    private void openGameLibrary() {
        if (libraryOpen) return;
        MasterTitleEntry from = selectedEntry();
        String preferred = from instanceof MasterTitleEntry.Library ? hubProgress.lastGame()
                : from == null ? "" : from.gameId();
        library.open(preferred);
        libraryOpen = true;
        childInputPending = true;
        playConfirmSound();
    }

    /** Selects a mod's card, in All cards when the short shelf leaves it out. The player still starts it. */
    private void showCard(String owner) {
        childInputPending = true;
        navigation.focus(TitleHubNavigation.Zone.CARD);
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).gameId().equals(owner)) { setSelectedIndex(i); return; }
        }
        library.open(owner);
        libraryOpen = true;
    }

    private void closeGameLibrary() {
        libraryOpen = false;
        refreshShelf();
        navigation.focus(TitleHubNavigation.Zone.CARD);
        playCancelSound();
    }

    private void updateGameLibrary(InputHandler input) {
        if (navigation.back() || backClicked() || HubMenuInput.library(input)) {
            closeGameLibrary();
            return;
        }
        MasterTitleEntry card = library.selected();
        int before = library.index();
        boolean tabs = library.tabs();
        boolean keepFocused = library.keepFocused();
        if (HubMenuInput.libraryAction(input)) library.focusKeepAction();
        if (input.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN)) library.page(1);
        if (input.isKeyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP)) library.page(-1);
        var filter = library.filter();
        if (navigation.left()) library.horizontal(-1);
        if (navigation.right()) library.horizontal(1);
        if (navigation.up()) library.vertical(-1);
        if (navigation.down()) library.vertical(1);
        int swipe = TouchMenuPointer.horizontalSwipe(input);
        if (swipe != 0) library.page(-Integer.signum(swipe));
        if (pointer != null && pointer.wheel() != 0)
            library.select(library.index() - pointer.wheel() * TitleGameLibrary.COLUMNS);
        if (clicked()) {
            for (var value : TitleGameLibrary.Filter.values()) {
                if (libraryTab(value, viewportWidth).contains(pointer)) {
                    library.filter(value);
                    playNavigateSound();
                    return;
                }
            }
            int first = library.firstRow() * TitleGameLibrary.COLUMNS;
            int end = Math.min(library.filtered().size(), first + TitleGameLibrary.COLUMNS * TitleGameLibrary.VISIBLE_ROWS);
            for (int i = first; i < end; i++) {
                if (!libraryCard(i - first, viewportWidth).contains(pointer)) continue;
                if (i == library.index() && !library.tabs()) startSelectedEntry();
                else { library.select(i); playNavigateSound(); }
                return;
            }
            if (card != null && libraryAction(viewportWidth, false).contains(pointer)) { startSelectedEntry(); return; }
            if (TitleGameLibrary.isMod(card) && libraryAction(viewportWidth, true).contains(pointer)) {
                toggleKeepOnShelf(card);
                return;
            }
            if (pointer.over(viewportWidth - 76, MenuChrome.FOOTER_Y, 76, MenuChrome.FOOTER_H)) {
                closeGameLibrary();
                return;
            }
        }
        if (navigation.accept()) {
            if (library.tabs()) library.select(library.index());
            else if (library.keepFocused()) toggleKeepOnShelf(library.selected());
            else if (library.selected() != null) startSelectedEntry();
            return;
        }
        if (before != library.index() || tabs != library.tabs() || keepFocused != library.keepFocused()
                || filter != library.filter()) playNavigateSound();
    }

    private void toggleKeepOnShelf(MasterTitleEntry card) {
        try {
            library.toggleKept(card);
            playConfirmSound();
        } catch (java.io.IOException error) {
            LOGGER.warning("Could not save shelf: " + error.getMessage());
            showUnavailableAction(UiMessages.text("launch.ui.save_failed_try_again"));
        }
    }

    private static Rect libraryTab(TitleGameLibrary.Filter filter, int w) {
        return new Rect(w / 2 - 98 + filter.ordinal() * 66, 29, 64, 16);
    }

    private static Rect libraryCard(int index, int w) {
        int grid = Math.min(w - 24, 416);
        int gap = 6;
        int cw = (grid - gap * (TitleGameLibrary.COLUMNS - 1)) / TitleGameLibrary.COLUMNS;
        int col = index % TitleGameLibrary.COLUMNS;
        int row = index / TitleGameLibrary.COLUMNS;
        return new Rect((w - grid) / 2 + col * (cw + gap), 51 + row * 43, cw, 38);
    }

    private static Rect libraryAction(int w, boolean keep) {
        return new Rect(w / 2 + (keep ? 3 : -148), 188, 145, 17);
    }

    private void drawGameLibrary(int w) {
        var cards = library.filtered();
        int first = library.firstRow() * TitleGameLibrary.COLUMNS;
        int end = Math.min(cards.size(), first + TitleGameLibrary.COLUMNS * TitleGameLibrary.VISIBLE_ROWS);
        font.beginMegaBatch();
        MenuChrome.header(font, w, UiMessages.text("hub.library.title"),
                cards.isEmpty() ? "" : UiMessages.text("hub.library.range",
                        Map.of("first", first + 1, "last", end, "total", cards.size())));
        for (var filter : TitleGameLibrary.Filter.values()) {
            Rect tab = libraryTab(filter, w);
            boolean active = filter == library.filter();
            if (active && library.tabs()) MenuChrome.focus(font, tab.x(), tab.y(), tab.w(), tab.h(), frameCounter);
            else MenuChrome.panel(font, tab.x(), tab.y(), tab.w(), tab.h());
            String label = hubPageCompact(switch (filter) {
                case ALL -> UiMessages.text("hub.library.all");
                case SONIC -> "Sonic";
                case MODS -> UiMessages.text("launch.item.mods");
            }, tab.w() - 8);
            MenuChrome.compact(font, label, tab.x() + (tab.w() - MenuChrome.compactWidth(label)) / 2,
                    tab.y() + 4, active ? MenuChrome.GOLD : MenuChrome.TEXT);
        }
        font.endMegaBatch();
        for (int i = first; i < end; i++) {
            drawCard(cards.get(i), libraryCard(i - first, w), i == library.index(), 0, !library.tabs() && !library.keepFocused());
        }
        font.beginMegaBatch();
        MasterTitleEntry card = library.selected();
        if (card == null) {
            String empty = UiMessages.text("hub.library.empty");
            MenuChrome.compact(font, empty, (w - MenuChrome.compactWidth(empty)) / 2, 112, MenuChrome.DIM);
        } else {
            String subtitle = card instanceof MasterTitleEntry.ModCard mod
                    ? UiMessages.text("hub.library.detail", Map.of("title", localizedDisplayName(card), "subtitle", modCardSubtitle(mod)))
                    : localizedDisplayName(card);
            subtitle = MenuStyle.marquee(subtitle, w - 16, MenuStyle.COMPACT, frameCounter / 8);
            MenuChrome.compact(font, subtitle, (w - MenuChrome.compactWidth(subtitle)) / 2, 177,
                    isEntryAvailable(card) ? MenuChrome.TEXT : MenuChrome.AMBER);
            drawLibraryAction(libraryAction(w, false), actionLabel(TitleHubNavigation.Action.START), false);
            if (TitleGameLibrary.isMod(card)) drawLibraryAction(libraryAction(w, true),
                    UiMessages.text(library.kept(card) ? "hub.library.kept" : "hub.library.unkept"),
                    library.keepFocused());
        }
        var hints = new ArrayList<MenuChrome.Hint>();
        hints.add(MenuChrome.hint(MenuChrome.confirmKey(menuInput), UiMessages.text("hub.ui.select_caps")));
        if (TitleGameLibrary.isMod(card))
            hints.add(MenuChrome.hint(HubMenuInput.libraryActionLabel(menuInput), UiMessages.text("hub.library.pin")));
        hints.add(MenuChrome.hint(MenuChrome.backKey(menuInput), UiMessages.text("hub.ui.back_caps")));
        MenuChrome.footer(font, w, null, hints, MenuChrome.controller(menuInput), frameCounter);
        font.endMegaBatch();
    }

    private void drawLibraryAction(Rect rect, String title, boolean focused) {
        if (focused) MenuChrome.focus(font, rect.x(), rect.y(), rect.w(), rect.h(), frameCounter);
        else MenuChrome.panel(font, rect.x(), rect.y(), rect.w(), rect.h());
        String label = hubPageCompact(title, rect.w() - 12);
        MenuChrome.compact(font, label, rect.x() + (rect.w() - MenuChrome.compactWidth(label)) / 2,
                rect.y() + 4, MenuChrome.TEXT);
    }

    private static String modBaseName(MasterTitleEntry.ModGame card) {
        GameEntry game = GameEntry.fromGameId(card.baseGame());
        return game.localizedMenuLabel();
    }

    private String modCardSubtitle(MasterTitleEntry.ModCard entry) {
        if (entry instanceof MasterTitleEntry.Standalone standalone) {
            return UiMessages.text(standalone.continueAvailable() ? "hub.ui.a_saved_game_is_ready_to_continue"
                    : "hub.ui.a_standalone_game_from_your_mods");
        }
        var card = (MasterTitleEntry.ModGame) entry;
        boolean available = isEntryAvailable(card);
        if ("any".equals(card.baseGame())) return UiMessages.text("launch.item.mods");
        return available ? modBaseName(card) : UiMessages.text("hub.choose_game_rom", Map.of("game", modBaseName(card)));
    }

    private void drawHubHeader(int w, HubLayout layout) {
        font.beginMegaBatch();
        box(0, 0, w, HUB_HEADER_H, 0.04f, 0.14f, 0.36f, 1f);
        box(0, HUB_HEADER_H - 2, w, 1, 1f, 0.84f, 0.3f, 1f);
        box(0, HUB_HEADER_H - 1, w, 1, 0.4f, 0.27f, 0.02f, 1f);
        font.endMegaBatch();
        int room = layout.tabs().isEmpty() ? w - 16 : layout.tabs().getFirst().x() - 16;
        branding.drawLogo(renderer, room, idle.nowNanos());
        font.beginMegaBatch();
        TitleHubNavigation.Tab[] tabs = navigation.tabs();
        for (int i = 0; i < tabs.length; i++) {
            Rect r = layout.tabs().get(i);
            boolean focused = navigation.zone() == TitleHubNavigation.Zone.TABS && navigation.tabIndex() == i;
            if (focused) MenuChrome.focus(font, r.x(), r.y(), r.w(), r.h(), frameCounter);
            else MenuChrome.panel(font, r.x(), r.y(), r.w(), r.h());
            String word = tabLabel(tabs[i]);
            String label = hubControlText(word, r.w() - TAB_PADDING, focused, false);
            boolean mods = tabs[i] == TitleHubNavigation.Tab.MODS && enabledModsByGame.values().stream().anyMatch(names -> !names.isEmpty());
            int inset = Math.max(TAB_PADDING, r.w() - MenuChrome.compactWidth(word)) / 2;
            MenuChrome.compact(font, label, r.x() + inset, r.y() + 3 + MenuChrome.compactMetrics().above(), focused ? MenuChrome.WHITE
                    : tabs[i] == TitleHubNavigation.Tab.MODS && modsToGetBack ? MenuChrome.AMBER : mods ? MenuChrome.CYAN : MenuChrome.TEXT);
        }
        font.endMegaBatch();
    }

    private void drawTwinkles(int w) {
        font.beginMegaBatch();
        for (int i = 0; i < 9; i++) {
            int phase = Math.floorMod(frameCounter + i * 53, 150);
            if (phase >= 30) continue;
            float a = phase < 15 ? phase / 15f : (30 - phase) / 15f;
            int cycle = Math.floorDiv(frameCounter + i * 53, 150);
            int x = Math.floorMod(i * 97 + cycle * 61 + 23, Math.max(1, w - 16)) + 8;
            int y = HUB_HEADER_H + 6 + Math.floorMod(i * 41 + cycle * 29, 96);
            MenuChrome.fill(font, x, y, 1, 1, MenuChrome.WHITE, a);
            if (a > .5f) {
                MenuChrome.fill(font, x - 1, y, 3, 1, MenuChrome.WHITE, a * .6f);
                MenuChrome.fill(font, x, y - 1, 1, 3, MenuChrome.WHITE, a * .6f);
            }
            if (a > .85f) {
                MenuChrome.fill(font, x - 2, y, 5, 1, MenuChrome.WHITE, a * .25f);
                MenuChrome.fill(font, x, y - 2, 1, 5, MenuChrome.WHITE, a * .25f);
            }
        }
        font.endMegaBatch();
    }

    private void drawCard(CardSlot card) {
        drawCard(entries.get(card.index()), card.rect(), card.offset() == 0,
                card.distance(), navigation.zone() == TitleHubNavigation.Zone.CARD);
    }

    private void drawCard(MasterTitleEntry entry, Rect r, boolean selected, float distance, boolean cardFocus) {
        boolean available = isEntryAvailable(entry);
        var caption = libraryOpen ? MenuStyle.wrap(localizedMenuLabel(entry), r.w() - 6, MenuStyle.COMPACT) : List.<String>of();
        int captionHeight = caption.isEmpty() ? 0 : Math.min(caption.size(), 2) * MenuChrome.compactLineHeight() + 2;
        // Card body with a one-pixel drop shadow.
        font.beginMegaBatch();
        box(r.x() + 2, r.y() + 2, r.w(), r.h(), 0f, 0.01f, 0.06f, 0.55f);
        box(r.x(), r.y(), r.w(), r.h(), 0.02f, 0.06f, 0.2f, 0.78f);
        font.endMegaBatch();
        RomPreviewState preview = previewFor(entry);
        boolean modCard = TitleGameLibrary.isMod(entry);
        RomPreviewState custom = modCard ? customCardPreview(entry) : null;
        if (custom != null) drawCardImage(custom, r, available ? 1f : .2f, captionHeight);
        if (preview != null && preview.textureId != 0 && preview.sequence != null && available) {
            if (selected) updateSelectedRomPreviewTexture();
            // Keep the original ROM texture: the final viewport samples its texels directly.
            drawCardImage(preview, r, 1f, captionHeight);
        }
        if (entry instanceof MasterTitleEntry.Suspended && suspendedImage != null) {
            if (suspendedTextureId == 0) suspendedTextureId = MasterTitleRomPreview.uploadTexture(suspendedImage);
            PreviewLayout layout = cardLogoLayout(suspendedImage.width(), suspendedImage.height(),
                    r.x() + 3, r.y() + 3, r.w() - 6, r.h() - 6);
            renderer.drawTexture(suspendedTextureId, layout.x(), layout.y(), layout.width(), layout.height());
        }
        font.beginMegaBatch();
        if (libraryOpen) {
            drawLibraryCardTitle(caption, r, available);
        } else if (modCard || entry instanceof MasterTitleEntry.Library) {
            if (custom == null || !available) drawCardTitle(localizedDisplayName(entry), r);
        } else if (r.h() < MISSING_BLOCK_H && entry instanceof MasterTitleEntry.Hosted && (!available || preview == null)) {
            if (!available) {
                MenuChrome.icon(font, MenuChrome.Icon.WARNING,
                        r.x() + (r.w() - MenuChrome.ICON_SIZE) / 2, r.y() + 5, MenuChrome.AMBER);
                drawCardTitle(localizedMenuLabel(entry), new Rect(r.x(), r.y() + 10, r.w(), r.h() - 10));
            } else drawCardTitle(localizedMenuLabel(entry), r);
        } else if (r.h() < MISSING_BLOCK_H && (!available || preview == null)) {
            String title = hubPageCompact(localizedMenuLabel(entry), r.w() - 8);
            MenuChrome.compact(font, title, r.x() + (r.w() - MenuChrome.compactWidth(title)) / 2,
                    r.y() + 15, available ? MenuChrome.TEXT : MenuChrome.DIM);
        } else if (!available && entry instanceof MasterTitleEntry.Stock stock) {
            // Icon, title, game and hint read as one block centred in the card: 7 icon rows, 5 clear,
            // then three lines on a 10-row pitch (the hint's descender ends the block).
            int top = r.y() + (r.h() - MISSING_BLOCK_H) / 2;
            String title = UiMessages.text("hub.ui.rom_missing_caps");
            MenuChrome.icon(font, MenuChrome.Icon.WARNING, r.x() + (r.w() - MenuChrome.ICON_SIZE) / 2, top, MenuChrome.AMBER);
            MenuChrome.compact(font, title, r.x() + (r.w() - MenuChrome.compactWidth(title)) / 2, top + 12, MenuChrome.AMBER);
            String file = stock.game().localizedMenuLabel();
            MenuChrome.compact(font, file, r.x() + (r.w() - MenuChrome.compactWidth(file)) / 2, top + 22, MenuChrome.TEXT);
            String hint = UiMessages.text("hub.ui.locate_rom_below");
            MenuChrome.compact(font, hubPageCompact(hint, r.w() - 6),
                    r.x() + Math.max(3, (r.w() - MenuChrome.compactWidth(hint)) / 2), top + 32, MenuChrome.DIM);
        } else if (entry instanceof MasterTitleEntry.Suspended) {
            if (suspendedImage == null) {
                String name = localizedMenuLabel(entry);
                MenuChrome.label(font, hubPageLabel(name, r.w() - 8),
                        r.x() + Math.max(4, (r.w() - MenuChrome.labelWidth(name)) / 2), r.y() + r.h() / 2 - 12, MenuChrome.WHITE);
            }
            // The shared pause icon, the partner of Resume's play icon; its bars span columns 1-5
            // of the icon cell, so the badge keeps three clear columns either side of the label run.
            String badge = UiMessages.text("hub.ui.paused_caps");
            int bw = 3 + MenuChrome.ICON_SIZE + 2 + MenuChrome.compactWidth(badge) + 3;
            int bx = r.x() + (r.w() - bw) / 2;
            int by = r.y() + r.h() - 16;
            MenuChrome.fill(font, bx, by, bw, 11, MenuChrome.NAVY);
            MenuChrome.outline(font, bx, by, bw, 11, MenuChrome.GOLD, 1f, 1);
            MenuChrome.icon(font, MenuChrome.Icon.PAUSE, bx + 3, by + 2, MenuChrome.GOLD);
            MenuChrome.compact(font, badge, bx + 3 + MenuChrome.ICON_SIZE + 2, by + 2, MenuChrome.GOLD);
        } else if (!available && entry instanceof MasterTitleEntry.Hosted hosted) {
            // The missing-ROM block's layout, for a disc: icon, title, game and hint.
            int top = r.y() + (r.h() - MISSING_BLOCK_H) / 2;
            String title = UiMessages.text("hub.ui.disc_missing_caps");
            MenuChrome.icon(font, MenuChrome.Icon.WARNING, r.x() + (r.w() - MenuChrome.ICON_SIZE) / 2, top, MenuChrome.AMBER);
            MenuChrome.compact(font, title, r.x() + (r.w() - MenuChrome.compactWidth(title)) / 2, top + 12, MenuChrome.AMBER);
            String game = localizedMenuLabel(hosted);
            MenuChrome.compact(font, game, r.x() + (r.w() - MenuChrome.compactWidth(game)) / 2, top + 22, MenuChrome.TEXT);
            String hint = UiMessages.text(canLocate(entry) ? "hub.ui.locate_rom_below" : "hub.ui.start_for_details");
            MenuChrome.compact(font, hubPageCompact(hint, r.w() - 6),
                    r.x() + Math.max(3, (r.w() - MenuChrome.compactWidth(hint)) / 2), top + 32, MenuChrome.DIM);
        } else if (preview == null && (entry instanceof MasterTitleEntry.Stock || entry instanceof MasterTitleEntry.Hosted)) {
            String name = localizedMenuLabel(entry);
            MenuChrome.label(font, hubPageLabel(name, r.w() - 8), r.x() + Math.max(4, (r.w() - MenuChrome.labelWidth(name)) / 2),
                    r.y() + r.h() / 2 - 5, MenuChrome.WHITE);
        }
        // Neighbours recede: darker the further they sit from the centre.
        float dim = Math.min(1f, distance);
        if (dim > 0f && !modCard && !(entry instanceof MasterTitleEntry.Library)) box(r.x(), r.y(), r.w(), r.h(), 0.01f, 0.03f, 0.12f, 0.5f * dim);
        boolean focused = selected && distance < 0.5f && cardFocus;
        if (focused) {
            float glow = MenuChrome.pulse(frameCounter);
            float[] c = MenuChrome.mix(MenuChrome.GOLD, MenuChrome.WHITE, glow * .35f);
            // The shared focus border, with open outer corners, around the card art.
            MenuChrome.fill(font, r.x() - 1, r.y() - 2, r.w() + 2, 2, c);
            MenuChrome.fill(font, r.x() - 1, r.y() + r.h(), r.w() + 2, 2, c);
            MenuChrome.fill(font, r.x() - 2, r.y() - 1, 2, r.h() + 2, c);
            MenuChrome.fill(font, r.x() + r.w(), r.y() - 1, 2, r.h() + 2, c);
        } else if (selected && distance < 0.5f) {
            outlineBox(r.x() - 1, r.y() - 1, r.w() + 2, r.h() + 2, new float[] {.62f, .52f, .2f}, 1);
        } else {
            outlineBox(r.x(), r.y(), r.w(), r.h(), MenuChrome.EDGE, 1);
        }
        font.endMegaBatch();
    }

    private void drawCardImage(RomPreviewState art, Rect card, float opacity, int captionHeight) {
        if (!libraryOpen) {
            PreviewLayout layout = cardLogoLayout(art.width, art.height, card.x() + 4, card.y() + 4,
                    card.w() - 8, card.h() - 8);
            renderer.drawTexture(art.textureId, layout.x(), layout.y(), layout.width(), layout.height(),
                    1, 1, 1, opacity);
            return;
        }
        int room = Math.max(1, card.h() - captionHeight - 1);
        int divisor = Math.ceilDiv(art.width, card.w() - 4);
        if (art.sequence != null) divisor = Math.max(divisor, Math.ceilDiv(art.height, room));
        int width = art.width / divisor;
        int height = Math.min(room, art.height / divisor);
        if (width == 0 || height == 0) return;
        renderer.drawTextureRegion(art.textureId, card.x() + (card.w() - width) / 2,
                SCREEN_H - card.y() - height - 1 - (room - height) / 2, width, height, 0, 0,
                (float) (width * divisor) / art.width, (float) (height * divisor) / art.height,
                1, 1, 1, opacity);
    }

    private void drawLibraryCardTitle(List<String> lines, Rect card, boolean available) {
        int pitch = MenuChrome.compactLineHeight();
        int count = Math.min(lines.size(), 2);
        int top = card.y() + card.h() - count * pitch - 2;
        MenuChrome.fill(font, card.x() + 1, top, card.w() - 2, count * pitch + 1, MenuChrome.NAVY, .96f);
        if (lines.size() > count) {
            lines = java.util.List.of(lines.getFirst(),
                    MenuStyle.marquee(String.join(" ", lines.subList(1, lines.size())), card.w() - 6,
                            MenuStyle.COMPACT, frameCounter / 8));
        }
        for (int i = 0; i < count; i++) {
            String line = lines.get(i);
            MenuChrome.compact(font, line, card.x() + (card.w() - MenuChrome.compactWidth(line)) / 2,
                    top + 1 + i * pitch,
                    available ? MenuChrome.TEXT : MenuChrome.AMBER);
        }
    }

    /** Rows from the missing-ROM card's icon to the hint's descender. */
    private static final int MISSING_BLOCK_H = 40;

    private void outlineBox(int x, int y, int w, int h, float[] c, int t) {
        box(x, y, w, t, c[0], c[1], c[2], 1f);
        box(x, y + h - t, w, t, c[0], c[1], c[2], 1f);
        box(x, y + t, t, h - 2 * t, c[0], c[1], c[2], 1f);
        box(x + w - t, y + t, t, h - 2 * t, c[0], c[1], c[2], 1f);
    }

    private void drawHubDetails(int w, HubLayout layout) {
        MasterTitleEntry entry = selectedEntry();
        font.beginMegaBatch();
        String name = entry == null ? UiMessages.text("hub.ui.no_games_available_caps") : localizedDisplayName(entry);
        if (!(entry instanceof MasterTitleEntry.ModCard || entry instanceof MasterTitleEntry.Library))
            name = name.toUpperCase(java.util.Locale.ROOT);
        name = carouselName(name, w - 16);
        MenuChrome.label(font, name, (w - MenuChrome.labelWidth(name)) / 2, NAME_Y,
                isEntryAvailable(entry) || entry instanceof MasterTitleEntry.ModCard ? MenuChrome.WHITE : MenuChrome.DIM);

        List<HubSetupChips.Chip> chips = visibleHubChips();
        boolean anyAmber = hubChips().stream().anyMatch(HubSetupChips.Chip::thisGameOnly);
        for (int i = 0; i < chips.size(); i++) {
            Rect r = layout.chips().get(i);
            HubSetupChips.Chip chip = chips.get(i);
            anyAmber |= chip.thisGameOnly();
            MenuChrome.chip(font, r.x(), r.y(), chip.label(), chip.thisGameOnly());
        }
        if (chips.isEmpty() && entry instanceof MasterTitleEntry.Stock stock && !isEntryAvailable(stock)) {
            String help = hubPageCompact(UiMessages.text("hub.choose_game_rom", java.util.Map.of("game", stock.game().localizedMenuLabel())), w - 16);
            MenuChrome.compact(font, help, (w - MenuChrome.compactWidth(help)) / 2, CHIP_Y + 2, MenuChrome.AMBER);
        } else if (chips.isEmpty() && entry instanceof MasterTitleEntry.Hosted hosted && !isEntryAvailable(hosted)) {
            String help = hubPageCompact(canLocate(entry) ? UiMessages.text("menu.onboarding.choose_a_rom_file_any_filename")
                    : UiMessages.text("hub.choose_game_disc", java.util.Map.of("game", localizedMenuLabel(hosted))), w - 16);
            MenuChrome.compact(font, help, (w - MenuChrome.compactWidth(help)) / 2, CHIP_Y + 2, MenuChrome.AMBER);
        } else if (entry instanceof MasterTitleEntry.ModCard card) {
            String subtitle = hubPageCompact(modCardSubtitle(card), w - 16);
            MenuChrome.compact(font, subtitle, (w - MenuChrome.compactWidth(subtitle)) / 2, CHIP_Y + 2,
                    isEntryAvailable(card) ? MenuChrome.CYAN : MenuChrome.AMBER);
        } else if (entry instanceof MasterTitleEntry.Suspended paused) {
            String where = hubPageCompact(paused.location().isBlank() ? UiMessages.text("hub.ui.paused_where_you_left_it")
                    : UiMessages.text("hub.paused_in", java.util.Map.of("location", paused.location())), w - 16);
            MenuChrome.compact(font, where, (w - MenuChrome.compactWidth(where)) / 2, CHIP_Y + 2, MenuChrome.CYAN);
        }

        int n = entries.size();
        if (n > 1 && n <= 12) {
            // The selected game's dot is a wider gold pill; the others are quiet round dots.
            int dx = layout.dots().x() + 1;
            for (int i = 0; i < n; i++) {
                int dw = i == selectedIndex ? SELECTED_DOT : DOT;
                pageDot(dx, layout.dots().y() + 1, dw, i == selectedIndex);
                dx += dw + DOT_GAP;
            }
        } else if (n > 12) {
            String pos = pageCount(n);
            MenuChrome.compact(font, pos, layout.dots().x() + 1, layout.dots().y(), MenuChrome.MUTED);
        }

        List<TitleHubNavigation.Action> actions = hubActions();
        boolean available = isEntryAvailable(entry);
        for (int i = 0; i < actions.size(); i++) {
            Rect r = layout.actions().get(i);
            TitleHubNavigation.Action action = actions.get(i);
            boolean focused = navigation.zone() == TitleHubNavigation.Zone.ACTIONS && navigation.actionIndex() == i;
            int compactY = r.y() + (r.h() - MenuChrome.compactLineHeight()) / 2 + MenuChrome.compactMetrics().above();
            if (primary(action)) {
                if (focused) MenuChrome.focus(font, r.x(), r.y(), r.w(), r.h(), frameCounter);
                float[] gold = MenuChrome.GOLD;
                MenuChrome.fill(font, r.x() + (focused ? 2 : 0), r.y() + (focused ? 2 : 0),
                        r.w() - (focused ? 4 : 0), r.h() - (focused ? 4 : 0), gold);
                MenuChrome.fill(font, r.x() + (focused ? 2 : 0), r.y() + r.h() - (focused ? 3 : 1),
                        r.w() - (focused ? 4 : 0), 1, new float[] {.6f, .42f, .05f});
                if (available) drawShimmer(r);
                if (compactActions()) MenuChrome.compact(font, hubControlText(actionLabel(action), r.w() - 12, focused, false), r.x() + 6, compactY, MenuChrome.GOLD_INK);
                else {
                    MenuChrome.icon(font, available ? MenuChrome.Icon.PLAY : MenuChrome.Icon.FOLDER, r.x() + 8, r.y() + (r.h() - 8) / 2,
                            MenuChrome.GOLD_INK);
                    MenuChrome.label(font, hubControlText(actionLabel(action), r.w() - 16 - PRIMARY_ICON_ROOM, focused, true), r.x() + 8 + PRIMARY_ICON_ROOM,
                            r.y() + (r.h() - MenuChrome.labelLineHeight()) / 2 + MenuChrome.labelMetrics().above(), MenuChrome.GOLD_INK);
                }
            } else {
                if (focused) MenuChrome.focus(font, r.x(), r.y(), r.w(), r.h(), frameCounter);
                else MenuChrome.panel(font, r.x(), r.y(), r.w(), r.h());
                MenuChrome.compact(font, hubControlText(actionLabel(action), r.w() - 12, focused, false),
                        r.x() + 6, compactY,
                        available ? (focused ? MenuChrome.WHITE : MenuChrome.TEXT) : MenuChrome.DIM);
            }
        }

        List<HelpRow> help = new ArrayList<>();
        List<List<HubSetupChips.Segment>> status = HubSetupChips.lines(hubStatus(), w - 16);
        if (status.isEmpty()) {
            String summary = hubSummary(entry, chips);
            help.add(new HelpRow(SUMMARY_Y, y -> MenuChrome.compact(font, hubPageCompact(summary, w - 16),
                    (w - Math.min(w - 16, MenuChrome.compactWidth(summary))) / 2, y, MenuChrome.MUTED)));
        }
        for (List<HubSetupChips.Segment> line : status) {
            help.add(new HelpRow(SUMMARY_Y + help.size() * 10, y -> drawStatusLine(line, w, y)));
        }
        String pausedLegend = pausedLegend(entry);
        if (pausedLegend != null) {
            String legend = hubPageCompact(pausedLegend, w - 16);
            help.add(new HelpRow(LEGEND_Y, y -> MenuChrome.compact(font, legend, (w - MenuChrome.compactWidth(legend)) / 2, y, MenuChrome.DIM)));
        }
        if (anyAmber && entry != null && status.size() < 2) { // a second status line takes the legend's row; markers remain
            String legend = hubPageCompact(UiMessages.text("hub.set_game_only", java.util.Map.of("game", localizedMenuLabel(entry))), w - 24);
            int legendWidth = MenuChrome.compactWidth(legend);
            int lx = (w - legendWidth - 8) / 2;
            boolean fromRight = readsFromRight(legend);
            help.add(new HelpRow(LEGEND_Y, y -> {
                MenuChrome.changedMarker(font, fromRight ? lx + legendWidth + 3 : lx, y + 2);
                MenuChrome.compact(font, legend, fromRight ? lx : lx + 8, y, MenuChrome.AMBER);
            }));
        }
        if (MenuChrome.compactLineHeight() <= LEGEND_Y - SUMMARY_Y + 1) for (HelpRow row : help) row.draw().accept(row.y());
        else help.get(frameCounter / HELP_TURN_TICKS % help.size()).draw().accept(SUMMARY_Y); // tall scripts fit one row: take turns
        String pending = restartPending() ? EngineSettingsScreen.restartStatus() : null;
        boolean touch = TouchMenuFooter.labelsOnly();
        var hints = touch ? List.of(hubHints().get(2))
                : hubHints();
        MenuChrome.footer(font, w, pending, hints, MenuChrome.controller(menuInput), frameCounter);
        if (touch && n > 1 && pending == null) {
            int room = w - 24 - MenuChrome.touchHintWidth(hints.getFirst());
            int top = MenuStyle.contentY(MenuChrome.FOOTER_Y, MenuChrome.FOOTER_H, MenuChrome.compactLineHeight());
            MenuChrome.compact(font, hubPageCompact(UiMessages.text("touch.shelf.browse"), room), 8,
                    top + MenuChrome.compactMetrics().above(), MenuChrome.MUTED);
        }
        if (state == State.CONFIRMING && confirmTicks < 14) {
            // A quick white flash as the game is chosen, before GameLoop's fade.
            box(0, 0, w, SCREEN_H, 1f, 1f, 1f, 0.55f * (1f - confirmTicks / 14f));
        }
        font.endMegaBatch();
    }

    /** One line under the buttons: its row with the native face, and how it draws at any y. */
    private record HelpRow(int y, java.util.function.IntConsumer draw) { }

    /** A soft light sweep across Start every few seconds. */
    private void drawShimmer(Rect r) {
        int period = 180;
        int t = Math.floorMod(frameCounter, period);
        if (t > 26) return;
        int x = r.x() - 6 + (r.w() + 12) * t / 26;
        for (int i = 0; i < 4; i++) {
            int px = x - i;
            if (px < r.x() + 1 || px >= r.x() + r.w() - 1) continue;
            MenuChrome.fill(font, px, r.y() + 1, 1, r.h() - 2, MenuChrome.WHITE, .45f - i * .1f);
        }
    }

    /**
     * The status line on the card and on Start: what Start uses that the chips do not show
     * (the save-screen team, and every chip cut to "+N MORE"). Empty elsewhere and when the
     * chips already say everything.
     */
    List<HubSetupChips.Segment> hubStatus() {
        MasterTitleEntry.Stock stock = hubSetupStock();
        if (stock == null) return List.of();
        boolean card = navigation.zone() == TitleHubNavigation.Zone.CARD;
        boolean start = navigation.zone() == TitleHubNavigation.Zone.ACTIONS
                && focusedAction() == TitleHubNavigation.Action.START;
        if (!card && !start) return List.of();
        return HubSetupChips.status(hubChips(), visibleHubChips(),
                launchProfileStore.load(stock.game()).teamChosenOnSaveScreen(stock.game()));
    }

    /** One centred status line; runs set for this game only are amber after the legend's marker. */
    private void drawStatusLine(List<HubSetupChips.Segment> line, int w, int y) {
        int x = (w - HubSetupChips.statusWidth(line)) / 2;
        boolean fromRight = readsFromRight(HubSetupChips.plain(line));
        for (HubSetupChips.Segment segment : fromRight ? line.reversed() : line) {
            int width = MenuChrome.compactWidth(segment.text());
            if (segment.thisGameOnly()) {
                MenuChrome.changedMarker(font, fromRight ? x + width + 2 : x, y + 2);
                width += HubSetupChips.MARKER_ROOM;
            }
            MenuChrome.compact(font, segment.text(), segment.thisGameOnly() && !fromRight ? x + HubSetupChips.MARKER_ROOM : x, y,
                    segment.thisGameOnly() ? MenuChrome.AMBER : MenuChrome.MUTED);
            x += width;
        }
    }

    /** Arabic and Urdu lines: their first run and its marker stand on the right. */
    private static boolean readsFromRight(String line) {
        return HostText.shared().shape(line, TextFace.COMPACT, HostTextContext.current()).rightToLeft();
    }

    /** Settings says some changes reach the paused game; the legend under it names which. */
    private String pausedLegend(MasterTitleEntry entry) {
        return entry instanceof MasterTitleEntry.Suspended paused && navigation.zone() == TitleHubNavigation.Zone.TABS
                && navigation.tab() == TitleHubNavigation.Tab.SETTINGS ? resumeTiming(paused) : null;
    }

    /** The line under the buttons and the legend below it (null when none), as drawn. */
    List<String> hubSummaryLinesForTest() {
        java.util.ArrayList<String> lines = new java.util.ArrayList<>();
        lines.add(hubSummary(selectedEntry(), visibleHubChips()));
        lines.add(pausedLegend(selectedEntry()));
        return lines;
    }

    /** What a paused game takes when it resumes (LiveSettings: the aspect only when paused in a level). */
    private static String resumeTiming(MasterTitleEntry.Suspended paused) {
        return paused.inLevel() ? UiMessages.text("hub.ui.aspect_rewind_debug_and_controls_apply_on_resume")
                : UiMessages.text("hub.ui.rewind_debug_and_controls_apply_on_resume");
    }

    private String hubSummary(MasterTitleEntry entry, List<HubSetupChips.Chip> chips) {
        if (fixedLibrary && entry == null)
            return UiMessages.text(titleEntries.isEmpty() ? "menu.isolated.none" : "hub.ui.extras");
        if (entry == null) return UiMessages.text("hub.ui.add_a_game_in_settings_files_or_mods");
        String game = localizedMenuLabel(entry);
        if (entry instanceof MasterTitleEntry.Library) return UiMessages.text("hub.library.title");
        if (canLocate(entry)) return UiMessages.text(entry instanceof MasterTitleEntry.Hosted
                ? "menu.setup.games.cd_check_note" : "hub.ui.locate_your_game_file_any_filename_is_accepted");
        if (entry instanceof MasterTitleEntry.Suspended paused && navigation.zone() != TitleHubNavigation.Zone.TABS) {
            TitleHubNavigation.Action action = navigation.zone() == TitleHubNavigation.Zone.ACTIONS ? focusedAction() : null;
            // One status line under the buttons: the button already says Resume, so the card says
            // what resuming applies; End says what ending costs.
            if (action == TitleHubNavigation.Action.END) return UiMessages.text("hub.ui.ending_it_loses_its_progress");
            if (action == TitleHubNavigation.Action.SETUP)
                return UiMessages.text(paused.inLevel() ? "hub.resume_setup_in_level" : "hub.resume_setup");
            return resumeTiming(paused);
        }
        return switch (navigation.zone()) {
            case CARD -> entry instanceof MasterTitleEntry.Stock && isEntryAvailable(entry)
                    ? UiMessages.text("hub.ui.game_setup_changes_players_screen_and_extras") : UiMessages.text("hub.start_game", java.util.Map.of("game", game));
            case ACTIONS -> switch (focusedAction()) {
                case START -> UiMessages.text("hub.start_game", java.util.Map.of("game", game));
                case SETUP -> UiMessages.text("hub.setup_for_game", java.util.Map.of("game", game));
                case COOP -> UiMessages.text("coop.summary");
                case RECORDINGS -> UiMessages.text("hub.playback_for_game", java.util.Map.of("game", game));
                case RESUME, END -> "";
            };
            case TABS -> switch (navigation.tab()) {
                case MODS -> UiMessages.text("hub.ui.turn_mods_on_or_off_for_all_games");
                case SETTINGS -> restartPending() ? UiMessages.text("hub.ui.restart_openggf_to_finish_applying_saved_settings")
                        : suspended != null ? UiMessages.text("hub.ui.for_all_games_some_reach_your_paused_game")
                        : UiMessages.text("hub.ui.display_sound_controls_and_more_for_all_games");
                case EXTRAS -> UiMessages.text(extrasIncludeBuiltIns || setupGuideSession != null
                        ? "hub.ui.extra_modes" : "hub.ui.extra_modes_added_by_your_mods");
                case ADVANCED -> UiMessages.text("hub.ui.playback_browser_advanced_settings_and_tools");
                case QUIT -> UiMessages.text("hub.ui.close_openggf");
            };
        };
    }

    private List<MenuChrome.Hint> hubHints() {
        String ok = MenuChrome.confirmKey(menuInput);
        String back = MenuChrome.backKey(menuInput);
        List<MenuChrome.Hint> hints = switch (navigation.zone()) {
            case CARD -> List.of(MenuChrome.leftRight(menuInput, UiMessages.text("hub.ui.game_caps")), MenuChrome.hint(ok,
                    selectedEntry() instanceof MasterTitleEntry.Suspended ? UiMessages.text("hub.ui.resume_caps") : actionLabel(TitleHubNavigation.Action.START)), MenuChrome.hint(MenuChrome.detailsKey(menuInput), UiMessages.text("hub.ui.help_caps")), MenuChrome.hint(back, UiMessages.text("hub.ui.quit_caps")));
            case ACTIONS -> List.of(MenuChrome.leftRight(menuInput, UiMessages.text("hub.ui.button_caps")), MenuChrome.hint(ok, switch (focusedAction()) {
                case START -> actionLabel(TitleHubNavigation.Action.START);
                // On a card whose ROM is missing, Setup and Playback open the ROM locator first.
                case SETUP -> canLocate(selectedEntry()) ? UiMessages.text("hub.action.locate_rom") : UiMessages.text("hub.ui.open_setup_caps");
                case COOP -> actionLabel(TitleHubNavigation.Action.COOP);
                case RECORDINGS -> canLocate(selectedEntry()) ? UiMessages.text("hub.action.locate_rom") : UiMessages.text("hub.ui.open_playback");
                case RESUME -> UiMessages.text("hub.ui.resume_caps");
                case END -> UiMessages.text("hub.ui.end_game_caps");
            }), MenuChrome.hint(MenuChrome.detailsKey(menuInput), UiMessages.text("hub.ui.help_caps")), MenuChrome.hint(back, UiMessages.text("hub.ui.games_caps")));
            case TABS -> List.of(MenuChrome.leftRight(menuInput, UiMessages.text("hub.ui.tab_caps")), MenuChrome.hint(ok, UiMessages.text("hub.open_tab", java.util.Map.of("tab", tabLabel(navigation.tab())))),
                    MenuChrome.hint(MenuChrome.detailsKey(menuInput), UiMessages.text("hub.ui.help_caps")), MenuChrome.hint(back, UiMessages.text("hub.ui.games_caps")));
        };
        if (!library.hasMods()) return hints;
        var withLibrary = new ArrayList<>(hints);
        withLibrary.set(2, MenuChrome.hint(HubMenuInput.libraryLabel(menuInput), UiMessages.text("hub.library.title")));
        return withLibrary;
    }

    Rect helpHintBounds() {
        List<MenuChrome.Hint> shown = hubHints();
        MenuChrome.Hint help = shown.get(2);
        int left = 6;
        if (restartPending()) left += MenuChrome.compactWidth(EngineSettingsScreen.restartStatus()) + 18;
        while (!shown.isEmpty() && MenuChrome.hintsWidth(shown) > viewportWidth - 8 - left)
            shown = shown.subList(1, shown.size());
        int x = viewportWidth - 8 - MenuChrome.hintsWidth(shown);
        for (var hint : shown) {
            int width = MenuChrome.hintsWidth(List.of(hint));
            if (hint == help) return new Rect(x - 2, MenuChrome.FOOTER_Y + 2, width + 4, 15);
            x += width + 12;
        }
        return null;
    }

    private String carouselName(String name, int maxWidth) {
        return MenuStyle.marquee(name, maxWidth, 1f, previewAnimationFrame / 8);
    }

    /** Shared list page for Extras and the standalone New Game / Continue chooser. */
    private void drawChooser(String title, String subtitle, List<String> rows, int selected, String verb) {
        int w = viewportWidth;
        font.beginMegaBatch();
        MenuChrome.background(font, w);
        MenuChrome.header(font, w, title, null);
        MenuChrome.compact(font, hubPageCompact(subtitle, w - 18), 9, 36, MenuChrome.MUTED);
        int start = chooserStart(rows.size(), selected);
        for (int i = start; i < Math.min(rows.size(), start + chooserVisible()); i++) {
            int y = 76 + (i - start) * chooserStep();
            if (i == selected) MenuChrome.focus(font, w / 2 - 90, y, 180, chooserStep() - 5, frameCounter);
            else MenuChrome.panel(font, w / 2 - 90, y, 180, chooserStep() - 5);
            String label = hubPageLabel(rows.get(i), 170);
            MenuChrome.label(font, label, (w - MenuChrome.labelWidth(label)) / 2, y + 7,
                    i == selected ? MenuChrome.WHITE : MenuChrome.TEXT);
        }
        MenuChrome.footer(font, w, null, List.of(MenuChrome.hint(MenuChrome.confirmKey(menuInput), verb),
                MenuChrome.hint(MenuChrome.backKey(menuInput), UiMessages.text("hub.ui.back_caps"))), MenuChrome.controller(menuInput), frameCounter);
        font.endMegaBatch();
    }

    private void drawToolsAndHelp() {
        int w = viewportWidth;
        font.beginMegaBatch();
        if (reportPage != null) {
            reportPage.draw(font, w, frameCounter, menuInput);
            font.endMegaBatch();
            return;
        }
        MenuChrome.background(font, w);
        MenuChrome.header(font, w, toolsOpen ? UiMessages.text("hub.ui.advanced_caps") : UiMessages.text("hub.ui.controls_and_help_caps"), toolsOpen ? UiMessages.text("hub.ui.all_games_caps") : null);
        if (toolsOpen) {
            var tools = toolActions();
            int first = toolFirst(tools.size());
            for (int i = first; i < Math.min(tools.size(), first + toolCapacity()); i++) {
                int y = TOOL_TOP + (i - first) * toolPitch();
                boolean focused = i == toolIndex;
                if (focused) MenuChrome.focus(font, 10, y, w - 20, toolRowHeight(), frameCounter);
                else MenuChrome.fill(font, 10, y + toolPitch() - 1, w - 20, 1, MenuChrome.EDGE, .45f);
                String label = hubControlText(tools.get(i).label(), w - 46, focused, false);
                String note = hubControlText(tools.get(i).note(), w - 46, focused, false);
                MenuChrome.actionRowText(font, tools.get(i).icon(), 17, y, label, note, w - 46, focused);
            }
            MenuChrome.footer(font, w, null, List.of(MenuChrome.hint(MenuChrome.confirmKey(menuInput), UiMessages.text("hub.ui.open_caps")),
                    MenuChrome.hint(MenuChrome.backKey(menuInput), UiMessages.text("hub.ui.back_caps"))), MenuChrome.controller(menuInput), frameCounter);
        } else {
            String back = MenuChrome.backKey(menuInput);
            boolean pad = MenuChrome.controller(menuInput);
            List<HelpGroup> groups = helpGroups();
            HelpLayout layout = helpLayout();
            helpScroll = Math.clamp(helpScroll, 0, helpMaxScroll());
            int rowIndex = 0;
            int pitch = helpPitch();
            for (int groupIndex = 0; groupIndex < groups.size(); groupIndex++) {
                HelpGroup group = groups.get(groupIndex);
                int captionY = layout.captionY().get(groupIndex) - helpScroll;
                if (helpLineVisible(captionY)) MenuChrome.section(font, group.title(), 12, captionY, w - 24);
                for (String[] row : group.rows()) {
                    int y = layout.rowY().get(rowIndex++) - helpScroll;
                    if (helpLineVisible(y)) MenuChrome.hints(font, 18, y, List.of(MenuChrome.hint(row[0], "")), pad, MenuChrome.TEXT);
                    int lineY = y + 2;
                    for (int part = 1; part < row.length; part++) {
                        for (String line : MenuStyle.wrap(row[part], w - layout.descriptionX() - 12, MenuStyle.COMPACT)) {
                            if (helpLineVisible(lineY)) MenuChrome.compact(font, line, layout.descriptionX(),
                                    lineY + MenuChrome.compactMetrics().above(), part == 1 ? MenuChrome.TEXT : MenuChrome.MUTED);
                            lineY += pitch;
                        }
                    }
                }
            }
            int legendY = layout.legendY() - helpScroll;
            if (helpLineVisible(legendY + 1)) {
                MenuChrome.changedMarker(font, 18, legendY + 3);
                MenuChrome.compact(font, hubPageCompact(UiMessages.text("hub.ui.amber_values_are_set_for_one_game_only"), w - 38),
                        26, legendY + 1 + MenuChrome.compactMetrics().above(), MenuChrome.AMBER);
            }
            List<MenuChrome.Hint> helpHints = new ArrayList<>();
            if (helpMaxScroll() > 0) helpHints.add(MenuChrome.upDown(menuInput, UiMessages.text("hub.ui.scroll_caps")));
            helpHints.add(MenuChrome.hint(back, UiMessages.text("hub.ui.back_caps")));
            MenuChrome.footer(font, w, null, helpHints, MenuChrome.controller(menuInput));
        }
        font.endMegaBatch();
    }

    private static final int HELP_ROW = 15;

    /** One captioned group of help rows: {key, what it does, quieter note lines...}. */
    record HelpGroup(String title, List<String[]> rows) { }

    /**
     * The help page in reading order: moving, then selecting, then shortcuts. Move rows say where
     * the focus goes; only Select rows act. A pad has no Tab or M key, so its one Up/Down row names
     * where Game Setup and Mods sit instead of repeating the same D-pad cap for each destination;
     * its help button is its one shortcut, as F1 is on a keyboard.
     */
    List<HelpGroup> helpGroups() {
        if (InputHandlerInternalAccess.touchPresentation(menuInput)) {
            return List.of(new HelpGroup(UiMessages.text("touch.help.menus"), List.of(
                    new String[] { UiMessages.text("touch.help.swipe"), UiMessages.text("touch.help.browse") },
                    new String[] { UiMessages.text("touch.help.tap"), UiMessages.text("touch.help.select") },
                    new String[] { UiMessages.text("touch.help.back"), UiMessages.text("touch.help.return") })),
                    new HelpGroup(UiMessages.text("touch.help.play"), List.of(
                    new String[] { UiMessages.text("touch.help.steer"), UiMessages.text("touch.help.move") },
                    new String[] { UiMessages.text("touch.help.jump"), UiMessages.text("touch.help.action") },
                    new String[] { UiMessages.text("touch.help.pause"), UiMessages.text("touch.help.pause_menu") },
                    new String[] { UiMessages.text("touch.help.rewind"), UiMessages.text("touch.help.hold_rewind") })));
        }
        boolean pad = MenuChrome.controller(menuInput);
        String ok = MenuChrome.confirmKey(menuInput);
        String back = MenuChrome.backKey(menuInput);
        List<HelpGroup> groups = new ArrayList<>();
        String[] vertical = pad
                ? new String[] { MenuChrome.verticalKey(menuInput), UiMessages.text("hub.ui.move_between_tabs_game_and_buttons"),
                        UiMessages.text("hub.ui.mods_in_the_top_tabs"), UiMessages.text("hub.ui.game_setup_below_the_game") }
                : new String[] { MenuChrome.verticalKey(menuInput), UiMessages.text("hub.ui.move_between_tabs_game_and_buttons") };
        groups.add(new HelpGroup(UiMessages.text("hub.ui.move"), List.of(
                new String[] { MenuChrome.horizontalKey(menuInput), UiMessages.text("hub.ui.next_or_previous_game_button_or_tab") }, vertical)));
        groups.add(new HelpGroup(UiMessages.text("hub.ui.select_caps"), List.of(
                new String[] { ok, UiMessages.text("hub.ui.start_the_game_or_open_the_selection") },
                new String[] { back, UiMessages.text("hub.ui.go_back_or_quit_from_the_game_card") })));
        groups.add(new HelpGroup(UiMessages.text("hub.ui.shortcuts"), pad
                ? List.<String[]>of(new String[] { MenuChrome.detailsKey(menuInput), UiMessages.text("hub.ui.this_help_from_any_hub_row") })
                : List.of(new String[] { "Tab", UiMessages.text("hub.ui.game_setup_for_the_selected_game") },
                        new String[] { "M", UiMessages.text("hub.ui.mod_manager") },
                        new String[] { MenuChrome.detailsKey(menuInput), UiMessages.text("hub.ui.this_help") })));
        return groups;
    }

    /** Where the help page draws: group captions, key rows and note lines, and the legend's top. */
    record HelpLayout(List<Integer> captionY, List<Integer> rowY, int legendY, int descriptionX) { }

    /** The help page's measured geometry, the same walk {@link #drawToolsAndHelp} draws. */
    HelpLayout helpLayout() {
        int w = viewportWidth;
        List<HelpGroup> groups = helpGroups();
        int descriptionX = Math.min(w / 2, 18 + groups.stream().flatMap(group -> group.rows().stream())
                .mapToInt(row -> MenuChrome.keyCapWidth(row[0])).max().orElse(36) + 10);
        List<Integer> captions = new ArrayList<>(), rows = new ArrayList<>();
        int y = 35;
        for (HelpGroup group : groups) {
            captions.add(y);
            y += Math.max(12, MenuChrome.compactLineHeight() + 4);
            for (String[] row : group.rows()) {
                rows.add(y);
                int lines = 0;
                for (int part = 1; part < row.length; part++)
                    lines += MenuStyle.wrap(row[part], w - descriptionX - 12, MenuStyle.COMPACT).size();
                y += Math.max(HELP_ROW, MenuChrome.compactLineHeight() + 7) + Math.max(0, lines - 1) * helpPitch();
            }
            y += 4;
        }
        return new HelpLayout(List.copyOf(captions), List.copyOf(rows), y, descriptionX);
    }

    private int helpPitch() { return Math.max(10, MenuChrome.compactLineHeight() + 2); }
    private boolean helpLineVisible(int y) { return y >= 35 && y + MenuChrome.compactLineHeight() <= MenuChrome.FOOTER_Y - 2; }
    private int helpMaxScroll() { return Math.max(0, helpLayout().legendY() + MenuChrome.compactLineHeight() + 3 - MenuChrome.FOOTER_Y); }

    private void textFitted(String text, int x, int y, int maxWidth, float preferredScale,
                            float r, float g, float b) {
        if (preferredScale >= 1f && MenuChrome.labelWidth(text) <= maxWidth) {
            font.drawText(text, x, y, 1f, r, g, b, 1f);
        } else {
            MenuStyle.text(font, hubPageCompact(text, maxWidth), x, y, maxWidth, r, g, b);
        }
    }

    private void box(int x, int y, int width, int height, float r, float g, float b, float alpha) {
        MenuStyle.fill(font, x, y, width, height, r, g, b, alpha);
    }


    private void drawCardTitle(String name, Rect rect) {
        int room = rect.w() - 8;
        int pitch = MenuChrome.labelLineHeight() + 1;
        var lines = MenuStyle.wrap(name, room, 1);
        int count = Math.min(lines.size(), Math.max(1, (rect.h() - 4) / pitch));
        int top = rect.y() + (rect.h() - count * pitch) / 2;
        int page = Math.floorMod(frameCounter / 150, Math.max(1, (lines.size() + count - 1) / count));
        for (int i = 0; i < count && page * count + i < lines.size(); i++) {
            String line = lines.get(page * count + i);
            int x = rect.x() + (rect.w() - MenuChrome.labelWidth(line)) / 2;
            MenuChrome.label(font, line, x + 1, top + i * pitch + 1, MenuChrome.INK);
            MenuChrome.label(font, line, x, top + i * pitch, MenuChrome.WHITE);
        }
    }

    private RomPreviewState customCardPreview(MasterTitleEntry entry) {
        RomPreviewState result = modPreviews.computeIfAbsent(entry.gameId(), id -> {
            try {
                Image image = modCovers.load(id);
                return image == null ? new RomPreviewState() : cardPreview(image);
            } catch (IOException failure) {
                LOGGER.warning("Cannot load card art for " + id + ": " + failure.getMessage());
                return new RomPreviewState();
            }
        });
        return result.textureId == 0 ? null : result;
    }

    private static RomPreviewState cardPreview(Image image) {
        var result = new RomPreviewState();
        result.textureId = MasterTitleRomPreview.uploadTexture(image);
        result.width = image.width();
        result.height = image.height();
        return result;
    }

    private void loadHostedPreviews() {
        if (hostedPreviewLoad != null) {
            hostedPreviewLoad.cancel();
            hostedPreviewLoad = null;
        }
        hostedPreviews.values().forEach(preview -> PngTextureLoader.deleteTexture(preview.textureId));
        hostedPreviews.clear();
        if (renderer == null) return;
        List<GameId> available = entries.stream().filter(MasterTitleEntry.Hosted.class::isInstance)
                .map(MasterTitleEntry.Hosted.class::cast).filter(this::isEntryAvailable)
                .map(MasterTitleEntry.Hosted::game).toList();
        if (available.isEmpty()) return;
        hostedPreviewLoad = new MenuLoadTask<>(() -> {
            Map<GameId, Sequence> sequences = new EnumMap<>(GameId.class);
            for (GameId game : available) {
                try {
                    GameModuleRegistry.hostedMedia(game).titlePreview(configService)
                            .ifPresent(sequence -> sequences.put(game, sequence));
                } catch (IOException failure) {
                    LOGGER.warning("Cannot load hosted title preview: " + failure.getMessage());
                }
            }
            return sequences;
        });
    }

    private void finishHostedPreviews() {
        if (hostedPreviewLoad == null || !hostedPreviewLoad.done()) return;
        try {
            hostedPreviewLoad.result().forEach((game, sequence) -> {
                var preview = new RomPreviewState();
                preview.sequence = sequence;
                Image image = sequence.imageAt(0);
                preview.textureId = MasterTitleRomPreview.uploadTexture(image);
                preview.width = image.width();
                preview.height = image.height();
                hostedPreviews.put(game, preview);
            });
        } catch (java.util.concurrent.ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("Cannot load hosted title previews", cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            hostedPreviewLoad = null;
        }
    }

    private void loadRomPreviews() {
        loadHostedPreviews();
        if (romCatalogue == null) refreshStockAvailability();
        for (MasterTitleEntry entry : entries) {
            if (!(entry instanceof MasterTitleEntry.Stock stock) || !isEntryAvailable(entry)) continue;
            GameEntry game = stock.game();
            romCatalogue.resolve(logicalRomFor(game))
                    .ifPresent(resolution -> loadRomPreview(game, resolution, resolution.changeToken()));
        }
    }

    private void loadRomPreview(GameEntry game, RomImageCatalogue.Resolution resolution, String source) {
        // Remember even a failed decode: unrelated Apply must not retry disk work.
        previewSources.put(game, source);
        Optional<Path> wholeImage = resolution.wholeImagePath();
        Optional<Sequence> decoded;
        if (wholeImage.isPresent()) {
            decoded = MasterTitleRomPreview.loadSequenceFor(game, wholeImage.get());
        } else {
            // A window of a lock-on dump or a composite has no file of its own:
            // decode from the catalogue's in-memory view instead.
            try {
                decoded = MasterTitleRomPreview.loadSequenceFor(game,
                        Rom.fromReader(romCatalogue.open(resolution.rom()), resolution.describe()));
            } catch (IOException e) {
                LOGGER.warning("Could not open " + resolution.describe() + " for its title preview: " + e.getMessage());
                decoded = Optional.empty();
            }
        }
        decoded.ifPresent(sequence -> {
            RomPreviewState preview = new RomPreviewState();
            preview.sequence = sequence;
            Image firstFrame = sequence.imageAt(0);
            preview.textureId = MasterTitleRomPreview.uploadTexture(firstFrame);
            preview.width = firstFrame.width();
            preview.height = firstFrame.height();
            romPreviews.put(game, preview);
        });
    }

    private void updateSelectedRomPreviewTexture() {
        RomPreviewState preview = selectedPreview();
        if (preview == null) return;
        int token = preview.sequence.frameTokenAt(previewAnimationFrame);
        if (preview.frameToken == token) return;
        Image frame = preview.sequence.imageAt(previewAnimationFrame);
        MasterTitleRomPreview.updateTexture(preview.textureId, frame);
        preview.frameToken = token;
    }

    private void playNavigateSound() { audioSink.play(AudioCue.NAVIGATE); }
    private void playConfirmSound()  { audioSink.play(AudioCue.CONFIRM); }
    private void playCancelSound()   { audioSink.play(AudioCue.CANCEL); }
    private void playErrorSound()    { audioSink.play(AudioCue.ERROR); }

    /**
     * Returns true when the user has selected a game and confirmed.
     */
    public boolean isGameSelected() {
        return gameSelected;
    }

    /**
     * Programmatic selection for trace playback and development mods.
     * Select the cartridge or hosted game card. Must be called while state is
     * {@code ACTIVE}. Seeds the internal "selected" state so
     * {@link #isGameSelected()} returns true on the next tick.
     */
    public void selectEntry(GameEntry entry) {
        Objects.requireNonNull(entry, "entry");
        int index = indexOfStock(entry);
        if (index < 0) throw new IllegalArgumentException("Stock entry is not present: " + entry.gameId);
        setSelectedIndex(index, false);
        if (!isEntryAvailable(selectedEntry())) {
            throw new IllegalStateException("Selected game media is unavailable: " + entry.gameId);
        }
        confirmLaunch(new MasterTitleEntry.Launch(selectedEntry(), MasterTitleEntry.Action.NEW_GAME), true);
    }

    public void showRomLoadError(String gameId) {
        showRomLoadError(gameId, null);
    }

    /** As above; a non-null {@code detail} (a refused disc's reason) replaces the configured ROM path. */
    public void showRomLoadError(String gameId, String detail) {
        errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
        launchErrorTitle = null;
        teamReduction = null;
        errorAction = null;
        launchErrorDetail = detail;
        selectErrorGame(gameId);
    }

    public void showControllerConflict(String gameId, String existing, String incoming) {
        errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
        launchErrorTitle = UiMessages.text("menu.mods.ui.possible_conflict_caps");
        teamReduction = null;
        launchErrorDetail = existing + " · " + incoming;
        selectErrorGame(gameId);
    }

    public void showModLaunchError(String gameId) {
        showModLaunchError(gameId, null, null);
    }

    public void showModLaunchError(String gameId, String detail, ErrorAction recoveryAction) {
        errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
        launchErrorTitle = UiMessages.text("hub.ui.mod_launch_failed_caps");
        teamReduction = null;
        errorAction = recoveryAction;
        launchErrorDetail = detail != null && !detail.isBlank()
                ? detail : UiMessages.text("hub.ui.disabled_for_next_launch_caps");
        selectErrorGame(gameId);
    }

    /**
     * A mod's code failed and the engine turned the mod off. Names the mod and where its report
     * was saved; {@code reportLocation} is {@code null} when the report could not be written.
     */
    public void showModFault(String gameId, String modName, String reportLocation) {
        errorPageTitle = UiMessages.text("hub.mod_fault.page_caps");
        launchErrorTitle = UiMessages.text("hub.mod_fault.title_caps");
        teamReduction = null;
        launchErrorDetail = reportLocation == null
                ? UiMessages.text("hub.mod_fault.detail_unsaved", java.util.Map.of("mod", modName))
                : UiMessages.text("hub.mod_fault.detail", java.util.Map.of("mod", modName, "report", reportLocation));
        selectErrorGame(gameId);
    }

    /** The last session ended on a fault the crash page could not show; names its saved report. */
    public void showPreviousExit(String reportLocation) {
        errorPageTitle = UiMessages.text("hub.previous_exit.page_caps");
        launchErrorTitle = UiMessages.text("hub.previous_exit.title_caps");
        teamReduction = null;
        launchErrorDetail = UiMessages.text("hub.previous_exit.detail", java.util.Map.of("report", reportLocation));
        selectErrorGame(null);
    }

    /** The player's mod choices could not be read, so this launch uses the defaults. */
    public void showModChoicesUnread(String detail) {
        errorPageTitle = UiMessages.text("hub.tab.mods");
        launchErrorTitle = "modstate.json";
        teamReduction = null;
        launchErrorDetail = detail;
        selectErrorGame(null);
    }

    public void showTeamUnavailable(String gameId) {
        errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
        launchErrorTitle = UiMessages.text("settings.value.unavailable");
        launchErrorDetail = UiMessages.text("hub.ui.game_setup") + " · " + UiMessages.text("launch.item.team");
        teamReduction = null;
        errorAction = null;
        selectErrorGame(gameId);
    }

    public void showTeamArtCapacityError(String gameId) {
        showTeamArtCapacityError(gameId, null);
    }

    /**
     * TEAM ART LIMIT. When {@code reduction} says how many leading sidekicks fit, the detail
     * names that count; an editable source also gets a button that trims the team there.
     */
    public void showTeamArtCapacityError(String gameId, com.openggf.game.launch.TeamCapacityReduction.Offer reduction) {
        errorPageTitle = UiMessages.text("hub.ui.unable_to_start_caps");
        launchErrorTitle = UiMessages.text("hub.team_art_capacity.title_caps");
        errorAction = null;
        int fit = reduction == null ? -1 : reduction.fittingSidekicks();
        launchErrorDetail = fit < 0 ? UiMessages.text("hub.team_art_capacity.detail")
                : UiMessages.text(reduction.reducible() ? "hub.team_art_capacity.detail_reducible"
                        : "hub.team_art_capacity.detail_fixed", java.util.Map.of("count", fit));
        selectErrorGame(gameId);
        teamReduction = fit < 0 ? null : reduction;
    }

    private void selectErrorGame(String gameId) {
        if (gameId != null) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).gameId().equalsIgnoreCase(gameId)) {
                    setSelectedIndex(i);
                    break;
                }
            }
        }
        if (this.state != State.ERROR_DISPLAY) {
            playErrorSound();
            traceFailureAnnounced = configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED);
            if (playbackBrowser != null) playbackBrowser.markFailureFeedbackAnnounced();
        }
        this.state = State.ERROR_DISPLAY;
        this.gameSelected = false;
    }

    /**
     * Sets the projection (viewport) width for widescreen-aware layout.
     * Must be called each frame before {@link #draw()} when the engine is
     * running at a width other than native 320. At native width (320) this is
     * a no-op because the default already equals SCREEN_W.
     *
     * @param width projection width in pixels (e.g. 320, 400, 528)
     */
    public void setViewportWidth(int width) {
        viewportWidth = Math.max(SCREEN_W, width);
    }

    static String expectedRomFilename(GameEntry entry) {
        return entry.expectedRomFilename;
    }

    private MasterTitleEntry selectedEntry() {
        return libraryOpen ? library.selected() : entries.isEmpty() ? null : entries.get(selectedIndex);
    }

    private boolean isEntryAvailable(MasterTitleEntry entry) {
        if (entry instanceof MasterTitleEntry.ModGame card) {
            if (card.titleScene()) return true;
            if ("any".equals(card.baseGame())) return !availableStockGames().isEmpty();
            GameEntry host = GameEntry.fromGameId(card.baseGame());
            return host.cartridge() ? stockAvailability.getOrDefault(host, false)
                    : hostedAvailability(MasterTitleEntry.Hosted.of(GameId.fromCode(host.gameId))).available();
        }
        return entry instanceof MasterTitleEntry.Library || entry instanceof MasterTitleEntry.Standalone || entry instanceof MasterTitleEntry.Suspended
                || entry instanceof MasterTitleEntry.Stock stock
                && stockAvailability.getOrDefault(stock.game(), false)
                || entry instanceof MasterTitleEntry.Hosted hosted && hostedAvailability(hosted).available();
    }

    private com.openggf.game.internal.HostedGameMedia.Availability hostedAvailability(MasterTitleEntry.Hosted hosted) {
        return hostedAvailability.getOrDefault(hosted.game(),
                new com.openggf.game.internal.HostedGameMedia.Availability(false, null));
    }

    private RomPreviewState previewFor(MasterTitleEntry entry) {
        if (entry instanceof MasterTitleEntry.Stock stock) return romPreviews.get(stock.game());
        if (entry instanceof MasterTitleEntry.Hosted hosted) return hostedPreviews.get(hosted.game());
        return null;
    }

    private RomPreviewState selectedPreview() {
        RomPreviewState preview = previewFor(selectedEntry());
        return preview == null || preview.textureId == 0 || preview.sequence == null ? null : preview;
    }

    private int indexOfStock(GameEntry game) {
        for (int i = 0; i < entries.size(); i++) {
            MasterTitleEntry entry = entries.get(i);
            if ((entry instanceof MasterTitleEntry.Stock || entry instanceof MasterTitleEntry.Hosted)
                    && entry.gameId().equals(game.gameId)) return i;
        }
        return -1;
    }

    private int rememberedSelectionIndex(List<MasterTitleEntry> entries) {
        for (int i = 0; i < entries.size(); i++)
            if (entries.get(i).gameId().equals(hubProgress.lastGame())) return i;
        if (TitleGameLibrary.isMod(library.find(hubProgress.lastGame()))) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i) instanceof MasterTitleEntry.Library) return i;
            }
        }
        return defaultSelectionIndex(entries);
    }

    private static int defaultSelectionIndex(List<MasterTitleEntry> entries) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i) instanceof MasterTitleEntry.Stock stock
                    && stock.game() == GameEntry.SONIC_2) return i;
        }
        return 0;
    }

    private boolean cycleSelectedEntry(int direction) {
        boolean changed = entries.size() > 1 && setSelectedIndex(Math.floorMod(selectedIndex + direction, entries.size()));
        // The newly selected card starts where it sat on the shelf and eases into the centre.
        if (changed) slide += direction * CARD_SPACING;
        return changed;
    }

    void bindEntrySource(java.util.function.Supplier<List<MasterTitleEntry>> source) {
        entrySource = Objects.requireNonNull(source, "source");
    }

    /** Reconcile a host catalog snapshot by game identity, never by an obsolete slot. */
    void replaceEntries(List<MasterTitleEntry> replacement) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (MasterTitleEntry entry : replacement) {
            if (!ids.add(entry.gameId())) throw new IllegalArgumentException("Duplicate title game: " + entry.gameId());
        }
        library.catalog(replacement);
        var retainedArt = replacement.stream().map(MasterTitleEntry::gameId).collect(java.util.stream.Collectors.toSet());
        modPreviews.entrySet().removeIf(entry -> {
            if (retainedArt.contains(entry.getKey())) return false;
            PngTextureLoader.deleteTexture(entry.getValue().textureId);
            return true;
        });
        boolean shelfChanged = refreshShelf();
        if (shelfChanged && renderer != null) refreshRomPreviews();
    }

    /** Returns whether the visible cards changed. Pinning leaves the loaded ROM and disc previews intact. */
    private boolean refreshShelf() {
        List<MasterTitleEntry> next = withSuspendedFirst(library.shelf());
        if (entries.equals(next)) return false;
        MasterTitleEntry selected = entries.isEmpty() ? null : entries.get(selectedIndex);
        String selectedId = selected == null ? null : selected.gameId();
        int previousIndex = selectedIndex;
        entries = next;
        selectedIndex = Math.max(0, Math.min(previousIndex, entries.size() - 1));
        int match = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).equals(selected)) { match = i; break; }
            if (match < 0 && entries.get(i).gameId().equals(selectedId)) match = i;
        }
        if (match >= 0) selectedIndex = match;
        previewAnimationFrame = 0;
        return true;
    }

    boolean setSelectedIndex(int newIndex) { return setSelectedIndex(newIndex, true); }

    private boolean setSelectedIndex(int newIndex, boolean remember) {
        int clamped = Math.max(0, Math.min(entries.size() - 1, newIndex));
        if (clamped == selectedIndex) {
            return false;
        }
        selectedIndex = clamped;
        previewAnimationFrame = 0;
        if (remember && !(selectedEntry() instanceof MasterTitleEntry.Suspended)
                && !(selectedEntry() instanceof MasterTitleEntry.Library)) hubProgress.rememberGame(getSelectedGameId());
        return true;
    }

    void advancePreviewAnimationFrame() {
        if (previewAnimationFrame < Integer.MAX_VALUE) {
            previewAnimationFrame++;
        }
    }

    int previewAnimationFrameForTest() {
        return previewAnimationFrame;
    }

    public void setSelectedIndexForTest(int newIndex) {
        setSelectedIndex(newIndex);
    }

    public void setStateForTest(State state) {
        this.state = state;
    }

    public boolean isLaunchConfigPanelOpenForTest() {
        return launchConfigPanel != null;
    }

    LaunchProfile currentLaunchProfileForTest() {
        if (launchConfigPanel != null) {
            return launchConfigPanel.currentProfile();
        }
        if (selectedEntry() instanceof MasterTitleEntry.Stock stock) {
            return launchProfileStore.load(stock.game());
        }
        return null;
    }

    com.openggf.game.launch.LaunchProfile.Row launchPanelRowForTest() {
        return launchConfigPanel == null ? null : launchConfigPanel.selectedRowForTest();
    }

    boolean helpOpenForTest() { return helpOpen; }

    TitleHubNavigation.Zone hubZoneForTest() {
        return navigation.zone();
    }

    TitleHubNavigation.Tab focusedTabForTest() {
        return navigation.tab();
    }

    public void setRomAvailableForTest(GameEntry entry, boolean available) {
        stockAvailability.put(entry, available);
    }

    void setHostedAvailabilityForTest(GameId game, boolean available, String detail) {
        hostedAvailability.put(game, new com.openggf.game.internal.HostedGameMedia.Availability(available, detail));
    }

    List<MasterTitleEntry> entriesForTest() { return entries; }

    List<MasterTitleEntry.Action> standaloneActionsForTest() {
        if (!(selectedEntry() instanceof MasterTitleEntry.Standalone standalone)) return List.of();
        return standalone.continueAvailable()
                ? List.of(MasterTitleEntry.Action.NEW_GAME, MasterTitleEntry.Action.CONTINUE)
                : List.of(MasterTitleEntry.Action.NEW_GAME);
    }

    public MasterTitleEntry.Launch getSelectedLaunch() { return selectedLaunch; }

    /**
     * Shows a suspended game first on the shelf and selects it. {@code rgba} is its last frame,
     * top row first, or null for a card without a picture.
     */
    public void setSuspendedGame(MasterTitleEntry.Suspended card, int width, int height, byte[] rgba) {
        suspended = Objects.requireNonNull(card, "card");
        releaseSuspendFrame();
        suspendFrame = rgba == null ? null : new Image(width, height, rgba);
        suspendedImage = suspendFrame == null ? null : fitThumbnail(suspendFrame, CARD_W - 6, CARD_H - 6);
        deleteSuspendedTexture();
        entries = withSuspendedFirst(entries);
        selectedIndex = 0;
        navigation.focus(TitleHubNavigation.Zone.CARD);
    }

    /** Called only on entry from gameplay; reopening the hub must not replay the zoom. */
    public void animateSuspendedGame() {
        if (suspendFrame == null) return;
        suspendZoomTicks = 0;
        childInputPending = true;
    }

    PreviewLayout suspendZoomLayout() {
        PreviewLayout start = cardLogoLayout(suspendFrame.width(), suspendFrame.height(),
                0, 0, viewportWidth, SCREEN_H);
        Rect card = hubLayout().cards().stream().filter(slot -> slot.offset() == 0).findFirst().orElseThrow().rect();
        PreviewLayout end = cardLogoLayout(suspendedImage.width(), suspendedImage.height(),
                card.x() + 3, card.y() + 3, card.w() - 6, card.h() - 6);
        float t = suspendZoomTicks / (float) SUSPEND_ZOOM_TICKS;
        float eased = t * t * (3 - 2 * t);
        return new PreviewLayout(Math.round(start.width() + (end.width() - start.width()) * eased),
                Math.round(start.height() + (end.height() - start.height()) * eased),
                start.x() + (end.x() - start.x()) * eased, start.y() + (end.y() - start.y()) * eased);
    }

    private void drawSuspendZoom() {
        if ((!resumeZooming && suspendZoomTicks >= SUSPEND_ZOOM_TICKS) || suspendFrame == null) return;
        if (suspendFrameTextureId == 0) {
            suspendFrameTextureId = MasterTitleRomPreview.uploadTexture(suspendFrame);
            glBindTexture(GL_TEXTURE_2D, suspendFrameTextureId);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            com.openggf.platform.gl.GL.glGenerateMipmap(GL_TEXTURE_2D);
            glBindTexture(GL_TEXTURE_2D, 0);
        }
        float t = suspendZoomTicks / (float) SUSPEND_ZOOM_TICKS;
        renderer.drawTexture(solidWhiteTextureId, 0, 0, viewportWidth, SCREEN_H, 0, 0, 0, 1 - t);
        PreviewLayout r = suspendZoomLayout();
        renderer.drawTexture(suspendFrameTextureId, r.x(), r.y(), r.width(), r.height());
    }

    private void releaseSuspendTexture() {
        if (suspendFrameTextureId != 0) PngTextureLoader.deleteTexture(suspendFrameTextureId);
        suspendFrameTextureId = 0;
    }

    private void releaseSuspendFrame() {
        releaseSuspendTexture();
        suspendFrame = null;
        suspendZoomTicks = SUSPEND_ZOOM_TICKS;
        resumeZooming = false;
        resumeZoomFinished = false;
    }

    /** Ends the suspended game in the host; the card is then removed. */
    public void setSuspendedGameEndHandler(Runnable handler) {
        suspendedGameEndHandler = Objects.requireNonNull(handler, "handler");
    }

    public boolean hasSuspendedGame() {
        return suspended != null;
    }

    /** True once after the resume zoom finishes; the host restores gameplay between frames. */
    public boolean consumeResumeRequest() {
        boolean requested = resumeRequested;
        resumeRequested = false;
        return requested;
    }

    private void requestResume() {
        hubProgress.flush();
        if (suspendFrame == null) resumeRequested = true;
        else {
            suspendZoomTicks = SUSPEND_ZOOM_TICKS;
            resumeZooming = true;
            resumeZoomFinished = false;
        }
        state = State.CONFIRMING;
        playConfirmSound();
    }

    /**
     * Asks before an action that would end the suspended game, then runs {@code then} once it has
     * ended. Returns false (and asks nothing) when no game is suspended, so the caller proceeds.
     */
    private boolean askToEndSuspended(String detail, Runnable then) {
        if (suspended == null) return false;
        endPrompt = true;
        endSelected = false;
        endPromptDetail = detail;
        endPromptThen = then;
        playConfirmSound();
        return true;
    }

    private void updateEndPrompt() {
        if (navigation.back() || backClicked()) { endPrompt = false; playCancelSound(); return; }
        if (pointer != null) {
            for (int option = 0; option < 2; option++) {
                if (!choiceOptionBounds(option).contains(pointer)) continue;
                boolean end = option == 1;
                if (pointer.moved() && endSelected != end) { endSelected = end; playNavigateSound(); }
                if (pointer.click()) { endSelected = end; confirmEndPrompt(); return; }
            }
        }
        if (navigation.left() || navigation.right() || navigation.up() || navigation.down()) {
            endSelected = !endSelected;
            playNavigateSound();
        } else if (navigation.accept()) {
            confirmEndPrompt();
        }
    }

    String endGameQuestion() {
        return UiMessages.text("hub.end_game_question", java.util.Map.of("game", localizedMenuLabel(suspended)));
    }

    private void confirmEndPrompt() {
        endPrompt = false;
        if (!endSelected) { playCancelSound(); return; }
        Runnable then = endPromptThen;
        endPromptThen = null;
        suspendedGameEndHandler.run();
        clearSuspendedGame();
        playConfirmSound();
        then.run();
    }

    /** Removes the suspended card once its game has ended, selecting the same stock game. */
    void clearSuspendedGame() {
        if (suspended == null) return;
        MasterTitleEntry game = suspended.game();
        boolean wasSelected = selectedEntry() instanceof MasterTitleEntry.Suspended;
        suspended = null;
        releaseSuspendFrame();
        suspendedImage = null;
        deleteSuspendedTexture();
        entries = entries.stream().filter(entry -> !(entry instanceof MasterTitleEntry.Suspended)).toList();
        int stock = entries.indexOf(game);
        selectedIndex = wasSelected && stock >= 0 ? stock
                : Math.clamp(selectedIndex - 1, 0, Math.max(0, entries.size() - 1));
        navigation.focus(TitleHubNavigation.Zone.CARD);
    }

    private List<MasterTitleEntry> withSuspendedFirst(List<MasterTitleEntry> catalog) {
        List<MasterTitleEntry> next = new ArrayList<>();
        if (suspended != null) next.add(suspended);
        catalog.stream().filter(entry -> !(entry instanceof MasterTitleEntry.Suspended)).forEach(next::add);
        return List.copyOf(next);
    }

    private void deleteSuspendedTexture() {
        if (suspendedTextureId != 0) PngTextureLoader.deleteTexture(suspendedTextureId);
        suspendedTextureId = 0;
    }

    /** Area-averages the frame down to the card so the shelf shows a clean miniature. */
    static Image fitThumbnail(Image source, int maxWidth, int maxHeight) {
        double scale = Math.min(1.0, Math.min((double) maxWidth / source.width(), (double) maxHeight / source.height()));
        int width = Math.max(1, (int) Math.floor(source.width() * scale));
        int height = Math.max(1, (int) Math.floor(source.height() * scale));
        if (width == source.width() && height == source.height()) return source;
        byte[] out = new byte[width * height * 4];
        byte[] in = source.rgba();
        for (int y = 0; y < height; y++) {
            int y0 = y * source.height() / height, y1 = Math.max(y0 + 1, (y + 1) * source.height() / height);
            for (int x = 0; x < width; x++) {
                int x0 = x * source.width() / width, x1 = Math.max(x0 + 1, (x + 1) * source.width() / width);
                long[] sum = new long[4];
                for (int sy = y0; sy < y1; sy++) {
                    for (int sx = x0; sx < x1; sx++) {
                        int i = (sy * source.width() + sx) * 4;
                        for (int c = 0; c < 4; c++) sum[c] += in[i + c] & 0xFF;
                    }
                }
                int count = (y1 - y0) * (x1 - x0);
                int o = (y * width + x) * 4;
                for (int c = 0; c < 4; c++) out[o + c] = (byte) (sum[c] / count);
            }
        }
        return new Image(width, height, out);
    }

    public void setModManagerOpenHandler(Runnable handler) {
        modManagerOpenHandler = Objects.requireNonNull(handler, "handler");
    }

    public void setModManagerScreenFactory(ModManagerScreenFactory factory) {
        modManagerScreenFactory = Objects.requireNonNull(factory, "factory");
    }

    public void setModManagerApplyHandler(Runnable handler) {
        modManagerApplyHandler = Objects.requireNonNull(handler, "handler");
    }

    /** Starts the levels of the mod with the given id, which the player chose in the mod manager. */
    public void setModLevelsPlayHandler(Consumer<String> handler) {
        modLevelsPlayHandler = Objects.requireNonNull(handler, "handler");
    }

    /** Supplies host-owned settings for enabled mods inside {@link EngineSettingsScreen}. */
    public void setModSettingsHostSupplier(java.util.function.Supplier<ModSettingsHost> supplier) {
        modSettingsHostSupplier = Objects.requireNonNull(supplier, "supplier");
    }

    public void setEnabledModsByGame(Map<GameEntry, List<String>> namesByGame) {
        Objects.requireNonNull(namesByGame, "namesByGame");
        Map<GameEntry, List<String>> copy = new EnumMap<>(GameEntry.class);
        namesByGame.forEach((game, names) -> copy.put(Objects.requireNonNull(game),
                List.copyOf(Objects.requireNonNull(names))));
        enabledModsByGame = Map.copyOf(copy);
    }

    /** Marks MODS, which says more when the player opens it. */
    public void setModsToGetBack(boolean waiting) { modsToGetBack = waiting; }

    /** Called after GameLoop finishes using this title instance for the frame. */
    public void finishPendingModApply() {
        if (pendingModLevels != null) {
            String levels = pendingModLevels;
            pendingModLevels = null;
            modLevelsPlayHandler.accept(levels);
            return;
        }
        if (!modApplyPending) return;
        modApplyPending = false;
        try {
            modManagerApplyHandler.run();
        } catch (RuntimeException failure) {
            if (modManagerScreen != null) modManagerScreen.activationFailed(
                    failure.getMessage() == null
                            ? failure.getClass().getSimpleName() : failure.getMessage());
        }
    }

    void openModManager() {
        openModManager(null);
    }

    String modReloadSelection() {
        return modManagerScreen == null ? null : modManagerScreen.reloadSelection();
    }

    void showInMods(String id) {
        if (modManagerScreen == null) openModManager();
        if (modManagerScreen != null) modManagerScreen.focusInstalled(id);
    }

    void reopenModManager(String selectedId) {
        openModManager();
        if (modManagerScreen != null) modManagerScreen.focusInstalled(selectedId);
    }

    /** Opens the page of one package in the mod manager. */
    void openModFile(java.nio.file.Path file) {
        if (askToEndSuspended(UiMessages.text("hub.ui.changing_mods_ends_it"), () -> openModFile(file))) return;
        if (modManagerScreen == null) openModManager(null);
        if (modManagerScreen != null) modManagerScreen.openFile(file);
    }

    /** The game whose mods a card lists: a mod's own card uses its base game. Null lists every mod. */
    private static String modFilterFor(MasterTitleEntry entry) {
        return switch (entry) {
            case MasterTitleEntry.ModGame card -> "any".equals(card.baseGame()) ? null : card.baseGame();
            case MasterTitleEntry.Standalone ignored -> null;
            case MasterTitleEntry.Library ignored -> null;
            case null -> null;
            default -> entry.gameId();
        };
    }

    private void openModManager(String gameId) {
        if (!com.openggf.platform.PlatformRuntime.capabilities().modManager()) return;
        if (askToEndSuspended(UiMessages.text("hub.ui.changing_mods_ends_it"), () -> openModManager(gameId))) return;
        if (modManagerScreenFactory != null) {
            modManagerScreen = Objects.requireNonNull(
                    modManagerScreenFactory.create(font), "mod manager screen");
            modManagerScreen.setGameFilter(gameId);
            updateModCartridges();
            // Game Setup resumes when the manager closes, so its visits stay in the manager.
            if (launchConfigPanel == null) modManagerScreen.setModCards(library.mods());
            modManagerScreen.suppressInputUntilNeutral();
        } else {
            modManagerOpenHandler.run();
        }
        playConfirmSound();
    }

    boolean isModsFocusedForTest() {
        return navigation.zone() == TitleHubNavigation.Zone.TABS && navigation.tab() == TitleHubNavigation.Tab.MODS;
    }

    private void updateModCartridges() {
        Map<String, Boolean> availability = new java.util.HashMap<>();
        for (MasterTitleEntry entry : entries) {
            if (entry instanceof MasterTitleEntry.Stock stock && stock.game().cartridge()) {
                availability.put(stock.gameId(), isEntryAvailable(stock));
            } else if (entry instanceof MasterTitleEntry.Hosted hosted) {
                availability.put(hosted.gameId(), isEntryAvailable(hosted));
            }
        }
        modManagerScreen.setCartridgeAvailability(Map.copyOf(availability));
    }

    boolean isModManagerOpenForTest() {
        return modManagerScreen != null;
    }

    public boolean playingIsolatedSession() {
        return modManagerScreen != null && modManagerScreen.playing();
    }

    public com.openggf.control.TouchControlContext sessionControls() {
        return modManagerScreen.sessionControls();
    }

    public boolean sessionRewindAvailable() {
        return playingIsolatedSession() && modManagerScreen.sessionRewindAvailable();
    }

    public void suspendModSession() {
        if (modManagerScreen != null) modManagerScreen.suspend();
    }

    public void setUserRecordingPlaybackStarter(UserRecordingMenu.PlaybackStarter playbackStarter) {
        this.userRecordingPlaybackStarter = Objects.requireNonNull(playbackStarter, "playbackStarter");
    }

    public void setPlaybackLibrarySourceForTest(java.util.concurrent.Callable<PlaybackLibrary> source) {
        this.playbackLibrarySource = Objects.requireNonNull(source, "source");
    }

    public void setPlaybackSelectionMemory(PlaybackBrowser.SelectionMemory memory) {
        playbackSelection = Objects.requireNonNull(memory, "memory");
    }

    public PlaybackBrowser playbackBrowserForTest() {
        return playbackBrowser;
    }

    public PixelFont pixelFont() {
        return font;
    }

    private void resetRomPreviewTextureFrames() {
        romPreviews.values().forEach(preview -> preview.frameToken = Integer.MIN_VALUE);
        hostedPreviews.values().forEach(preview -> preview.frameToken = Integer.MIN_VALUE);
    }

    public void setProjectionMatrix(float[] projectionMatrix) {
        if (renderer != null && projectionMatrix != null) {
            currentProjection = projectionMatrix.clone();
            renderer.setProjectionMatrix(projectionMatrix);
        }
    }

    /**
     * Returns the stable selected game ID, or null when the effective catalog is empty.
     */
    public String getSelectedGameId() {
        return selectedEntry() == null ? null : selectedEntry().gameId();
    }

    public boolean isProgrammaticSelection() {
        return programmaticSelection;
    }

    /** The profile store this hub offers, with its patch-backed characters; Start applies profiles through it. */
    public LaunchProfileStore launchProfileStore() {
        return launchProfileStore;
    }

    public boolean tryOpenUserRecordingMenuForSelectedGame() {
        if (state != State.ACTIVE
                || configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED)
                || launchConfigPanel != null) {
            return false;
        }
        if (!(selectedEntry() instanceof MasterTitleEntry.Stock stock)
                || !isEntryAvailable(stock)) return false;
        openPlaybackBrowser(stock.game().gameId, PlaybackBrowser.Filter.ALL, false);
        playConfirmSound();
        return true;
    }

    public boolean handleUserRecordingMenuRequest(boolean recordingMenuRequested) {
        if (!recordingMenuRequested) {
            return false;
        }
        return tryOpenUserRecordingMenuForSelectedGame();
    }

    /** Cleans up all GL resources. */
    public void cleanup() {
        if (settingsScreen != null) settingsScreen.close();
        hubProgress.flush();
        cancelCatalogLoad();
        if (modManagerScreen != null) modManagerScreen.close();
        releaseModScreenshot();
        if (hostedPreviewLoad != null) {
            hostedPreviewLoad.cancel();
            hostedPreviewLoad = null;
        }
        if (font != null) font.cleanup();
        PngTextureLoader.deleteTexture(bgTextureId);
        PngTextureLoader.deleteTexture(solidWhiteTextureId);
        branding.cleanup();
        idle.reset();
        PngTextureLoader.deleteTexture(cloudLargeTextureId);
        PngTextureLoader.deleteTexture(cloudSmallTextureId);
        romPreviews.values().forEach(preview -> {
            PngTextureLoader.deleteTexture(preview.textureId);
        });
        hostedPreviews.values().forEach(preview -> PngTextureLoader.deleteTexture(preview.textureId));
        hostedPreviews.clear();
        modPreviews.values().forEach(image -> PngTextureLoader.deleteTexture(image.textureId));
        modPreviews.clear();
        deleteSuspendedTexture();
        releaseSuspendFrame();
        if (renderer != null) renderer.cleanup();
        playbackBrowser = null;
        if (romLocator != null) romLocator.cancel();
        romLocator = null;
        if (onboarding != null) onboarding.cancel();
        onboarding = null;
        if (workshop != null) workshop.close();
        workshop = null;
        if (setupGuide != null) setupGuide.close();
        setupGuide = null;
        licences = null;
        achievementPage = null;
        if (hubMusic != null) hubMusic.close();
        hubMusic = null;
        settingsScreen = null;
        toolsOpen = false;
        reportPage = null;
        speedPage = null;
        updatePage = null;
        helpOpen = false;
        modManagerScreen = null;
        state = State.INACTIVE;
        LOGGER.info("Master title screen cleaned up");
    }

    @FunctionalInterface
    public interface ModManagerScreenFactory {
        ModManagerView create(PixelFont font);
    }

    boolean showingScreensaver() { return idle.showing() && onShelf(); }

    boolean screensaverOwnsInput() { return idle.ownsInput(); }

    private boolean onShelf() {
        return !childOwnsInput() && !endPrompt && !libraryOpen && !resumeZooming && suspendZoomTicks == SUSPEND_ZOOM_TICKS;
    }

    private boolean childOwnsInput() {
        return coopLobby != null || state != State.ACTIVE || quitPrompt || childInputPending || supportNotice != null
                || settingsScreen != null || launchConfigPanel != null || modManagerScreen != null
                || playbackBrowser != null || standaloneActionOpen || extrasOpen || toolsOpen || helpOpen
                || romLocator != null || onboarding != null || updatePage != null || speedPage != null || workshop != null || setupGuide != null
                || achievementPage != null || licences != null || catalogLoad != null || configService.getBoolean(SonicConfiguration.TEST_MODE_ENABLED);
    }

    /** Menu ownership is intentionally separate from the exported title-screen API. */
    boolean blocksGlobalShortcuts() {
        return screensaverOwnsInput() || navigation.zone() != TitleHubNavigation.Zone.CARD || childOwnsInput();
    }

    boolean acceptsContentDrop() {
        return state == State.ACTIVE && !quitPrompt && supportNotice == null && !childInputPending
                && romLocator == null && onboarding == null && updatePage == null && speedPage == null && workshop == null && setupGuide == null && achievementPage == null && licences == null && settingsScreen == null && launchConfigPanel == null
                && (modManagerScreen == null || modManagerScreen.acceptsDrop())
                && playbackBrowser == null && catalogLoad == null;
    }

    boolean acceptsContentDropLater() {
        return state == State.INACTIVE || state == State.FADE_IN
                || state == State.ACTIVE && (workshop != null || setupGuide != null || onboarding != null || childInputPending);
    }

    public interface ModManagerView {
        default void close() { }
        default boolean showingCover() { return false; }
        default Image screenshot() { return null; }
        default Image detailCover() { return null; }
        default String reloadSelection() { return null; }
        default void focusInstalled(String id) { }
        /** Shows what can be done with a package that is not installed. */
        default void openFile(java.nio.file.Path file) { }
        /** Whether a file can be dropped on the window while this is open. */
        default boolean acceptsDrop() { return false; }
        default void setGameFilter(String gameId) { }
        default void setCartridgeAvailability(Map<String, Boolean> availability) { }
        default String consumeLocateRomRequest() { return null; }
        /** The mod whose levels are to be played now, or null. */
        default String consumePlayRequest() { return null; }
        /** The mods whose card {@link #consumeCardRequest} may ask for. */
        default void setModCards(java.util.Set<String> ids) { }
        default String consumeCardRequest() { return null; }
        void update(InputHandler input);
        void render();
        default void renderOn(com.openggf.graphics.TexturedQuadRenderer renderer) { render(); }
        default boolean playing() { return false; }
        default com.openggf.control.TouchControlContext sessionControls() {
            return com.openggf.control.TouchControlContext.SCENE;
        }
        default boolean sessionRewindAvailable() { return false; }
        default void suspend() { }
        boolean consumeCloseRequested();
        void suppressInputUntilNeutral();
        /** This frame's mouse in the manager's 320-pixel page, before {@link #update}. */
        default void pointer(int x, int y, boolean moved, boolean click, boolean backClick, int wheel) { }
        default boolean consumeActivationRequested() { return false; }
        default void activationFailed(String message) { }
    }
}
