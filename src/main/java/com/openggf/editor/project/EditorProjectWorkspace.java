package com.openggf.editor.project;

import com.openggf.game.modzone.ModLevelSettings.Rule;

import com.openggf.i18n.UiMessages;
import java.util.Map;



import com.openggf.control.InputHandler;
import com.openggf.editor.FileDialogs;
import com.openggf.editor.EditorCommand;
import com.openggf.editor.EditorCommandPalette;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.editor.share.ShareUserMessages;
import com.openggf.editor.welcome.EditorGuidedTour;
import com.openggf.editor.welcome.EditorLevelCheckScreen;
import com.openggf.editor.welcome.EditorStarterTemplates;
import com.openggf.editor.welcome.NewProjectScreen;
import com.openggf.editor.welcome.PlaytestTrail;
import com.openggf.editor.welcome.ProjectHubIndex;
import com.openggf.editor.welcome.ProjectHubScreen;
import com.openggf.editor.welcome.ProjectSafetyService;
import com.openggf.editor.welcome.SavedVersionsScreen;
import com.openggf.editor.welcome.ShareLevelCheckBridge;
import com.openggf.editor.welcome.StartingPointPictures;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.internal.NativeProjectHost;
import com.openggf.game.internal.StageReader;
import com.openggf.game.internal.StockActs;
import com.openggf.game.session.EditorCursorState;
import com.openggf.game.sonic3k.Sonic3kLevel;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.MenuTextEditor;
import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.level.Level;
import com.openggf.mods.code.BakedLevelRef;
import com.openggf.mods.code.ModLevelDefinitionParser;
import com.openggf.mods.code.ModLevelDefinition;
import com.openggf.mods.code.ModLevelExportStagingValidator;
import com.openggf.mods.code.ModZoneLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Owns project workflow independently of disposable editor/playtest runtime managers. */
public final class EditorProjectWorkspace {
    public interface Host {
        GameModule selectGame(GameId game) throws IOException;
        GameModule currentModule();
        Level loadLibrary(int zone, int act) throws IOException;
        /** Reads stages of a game from the player's ROM; the game that runs stays as it is. */
        default StageReader stages() { return new StageReader(game -> { throw new IOException("No ROM of " + game.code()); }); }
        String sourceFingerprint();
        EditorCursorState cursor();
        void finishPendingEdits();
        void showDocument(EditorProjectDocument document) throws IOException;
        void playtest(EditorProjectDocument document, boolean fromCursor) throws IOException;
        void closeDocument();
        void menuClosed(EditorProjectDocument document);
        void execute(EditorCommand command);
        void status(String message);
        default void metadataChanged(EditorProjectDocument document) { }
        default boolean isPaletteCellEditable(int line, int color) { return false; }
        default void refreshPalette(int line) { }
        default void artImported(EditorProjectDocument document, List<Integer> patternIndices) { }
        default boolean nativeLayoutAvailable() { return false; }
        default boolean nativeLayoutModified() { return false; }
        default void saveNativeLayout() throws IOException { }
        default void cloneNativeLayout() throws IOException { }
        default void modInstalled(Path installedJar) { }
        default boolean canPlayAsFriend() { return false; }
        default void playAsFriend(Path installedJar, String modId, String localKey) throws IOException {
            throw new UnsupportedOperationException("Play as friend is unavailable");
        }
        /** Whether this build opens files from others, and so a finished level, only outside its own process. */
        default boolean sharesIsolated() { return false; }
        default boolean canPlayIsolated() { return false; }
        default void openIsolated(Path sharedJar, boolean play) {
            throw new UnsupportedOperationException("This host opens packages itself");
        }
        default void focusWorld(int x, int y) { }
        default void previewStockMusic(int engineId) { }
        default void previewCustomMusic(Path audioFile, boolean loop) throws IOException { }
        default boolean previewCustomMusic(Path audioFile, boolean loop, long loopStartFrame,
                                           java.util.OptionalLong loopEndFrame, boolean joinPreview,
                                           java.util.function.Consumer<String> onError, Runnable onReady) {
            try {
                previewCustomMusic(audioFile, loop);
                if (onReady != null) onReady.run();
                return true;
            } catch (IOException | IllegalArgumentException | IllegalStateException failure) {
                if (onError != null) onError.accept(ShareUserMessages.toUserMessage(failure));
                return true;
            }
        }
        default java.util.Optional<com.openggf.editor.share.ShareMenuFlow.AudioTiming> probeAudioTiming(Path audioFile) {
            return java.util.Optional.empty();
        }
        default void previewSoundEffect(Path audioFile, java.util.function.Consumer<String> onError) { }
        default void stopMusicPreview() { }
    }

    private final Host host;
    private final EditorProjectStore store = new EditorProjectStore();
    private final EditorProjectMenu menu = new EditorProjectMenu();
    private final com.openggf.editor.share.ShareMenuFlow shareFlow;
    private final ProjectHubIndex hubIndex;
    private final ProjectSafetyService safety;
    private final EditorGuidedTour tour;
    private final PlaytestTrail playtestTrail = new PlaytestTrail();
    private EditorProjectDocument document;
    /** Kept while the editor runs, so that a zone is only read once. */
    private final StartingPointPictures startingPoints;
    /** What the acts read last have to teach; it holds for every project made with their art. */
    private ZoneLessons lessons;
    private long lastObservedAutosaveMillis;
    private boolean autosaveToAnnounce;

    public EditorProjectWorkspace(Host host) {
        this(host, com.openggf.platform.PlatformRuntime.storage().projects(),
                com.openggf.platform.PlatformRuntime.storage().saves().resolve("editor-hub"));
    }

    public EditorProjectWorkspace(Host host, Path projectsRoot) {
        this(host, projectsRoot, projectsRoot.resolve(".openggf-hub"));
    }

    public EditorProjectWorkspace(Host host, Path projectsRoot, Path hubRoot) {
        this.host = Objects.requireNonNull(host);
        this.startingPoints = new StartingPointPictures(host.stages());
        this.hubIndex = new ProjectHubIndex(projectsRoot, hubRoot);
        this.safety = new ProjectSafetyService(hubIndex.hubRoot());
        this.tour = new EditorGuidedTour(hubIndex.hubRoot().resolve("tour.json"));
        this.shareFlow = new com.openggf.editor.share.ShareMenuFlow(new com.openggf.editor.share.ShareMenuFlow.Host() {
            @Override public EditorProjectMenu menu() { return menu; }
            @Override public EditorProjectDocument requireDocument() { return EditorProjectWorkspace.this.requireDocument(); }
            @Override public GameModule currentModule() { return host.currentModule(); }
            @Override public Path exportsDirectory() { return com.openggf.platform.PlatformRuntime.storage().runtimePath("exports/shared"); }
            @Override public Path modsDirectory() { return com.openggf.platform.PlatformRuntime.storage().mods(); }
            @Override public com.openggf.editor.share.SharePreferences preferences() {
                return new com.openggf.editor.share.SharePreferences(
                        com.openggf.platform.PlatformRuntime.storage().runtimePath("editor/share-preferences.json"));
            }
            @Override public void finishPendingEdits() { host.finishPendingEdits(); }
            @Override public void saveDocument(EditorProjectDocument current) throws IOException {
                saveOwnFile(current);
            }
            @Override public void applyMusicAndMedia(EditorProjectDocument current,
                                                     FullLevelExporter.ExportMusic music,
                                                     EditorProjectMedia media) {
                EditorProjectWorkspace.this.applyMusicAndMedia(current, music, media);
            }
            @Override public void status(String message) { host.status(message); }
            @Override public void levelShared() { recordLevelShared(); }
            @Override public void modInstalled(Path installedJar) {
                recordLevelShared();
                host.modInstalled(installedJar);
            }
            @Override public boolean canPlayAsFriend() { return host.canPlayAsFriend(); }
            @Override public void playAsFriend(Path installedJar, String modId, String localKey) throws IOException {
                recordLevelShared();
                host.playAsFriend(installedJar, modId, localKey);
            }
            @Override public boolean sharesIsolated() { return host.sharesIsolated(); }
            @Override public boolean canPlayIsolated() { return host.canPlayIsolated(); }
            @Override public void openIsolated(Path sharedJar, boolean play) {
                recordLevelShared();
                host.openIsolated(sharedJar, play);
            }
            @Override public int[] currentViewCenter() {
                EditorCursorState cursor = host.cursor();
                return cursor == null ? null : new int[]{cursor.x(), cursor.y()};
            }
            @Override public void previewStockMusic(int engineId) { host.previewStockMusic(engineId); }
            @Override public void previewCustomMusic(Path audioFile, boolean loop) throws IOException {
                host.previewCustomMusic(audioFile, loop);
            }
            @Override public boolean previewCustomMusic(Path audioFile, boolean loop, long loopStartFrame,
                                                        java.util.OptionalLong loopEndFrame, boolean joinPreview,
                                                        java.util.function.Consumer<String> onError, Runnable onReady) {
                return host.previewCustomMusic(audioFile, loop, loopStartFrame, loopEndFrame, joinPreview, onError, onReady);
            }
            @Override public java.util.Optional<com.openggf.editor.share.ShareMenuFlow.AudioTiming> probeAudioTiming(Path audioFile) {
                return host.probeAudioTiming(audioFile);
            }
            @Override public void previewSoundEffect(Path audioFile, java.util.function.Consumer<String> onError) {
                host.previewSoundEffect(audioFile, onError);
            }
            @Override public void stopMusicPreview() { host.stopMusicPreview(); }
            @Override public void saveProjectFirst(Runnable afterSaved) {
                if (document != null && !hasOwnFile(document)) saveAsThen(afterSaved);
                else afterSaved.run();
            }
        });
    }

    /** Called by the share lane or export paths once a playable level/bundle was actually shared. */
    public void recordLevelShared() {
        tour.recordLevelSharedOrExported();
        String tourDone = tour.consumeCompletionToast();
        if (tourDone != null) host.status(tourDone);
    }

    /** Triggers the one-time warm celebration when a creator finishes a starter template in playtest. */
    public void handlePlaytestCompleted(EditorProjectDocument completedDocument) {
        if (completedDocument != null && completedDocument.isStartedFromTemplate()) {
            tour.triggerFirstTemplateClear();
        }
    }

    public com.openggf.editor.share.ShareMenuFlow shareFlow() { return shareFlow; }
    public EditorProjectDocument document() { return document; }

    /** How the zone the open project's art comes from draws its ground, or null when it was not read from there. */
    public com.openggf.editor.terrain.GroundKit ground() { return lessons == null ? null : lessons.ground().join(); }
    /** Whether the game of the level on screen lets ground use a palette line. */
    public boolean groundMayUse(int paletteLine) { return com.openggf.game.modzone.ModZoneStockObjects.of(host.currentModule()).groundMayUse(paletteLine); }
    /** Pieces of the game's own acts that belong to the open project's art. */
    public com.openggf.editor.stamp.ReadyPieces readyPieces() { return lessons == null ? com.openggf.editor.stamp.ReadyPieces.NONE : lessons.pieces(); }

    /** Reads an act for a project to be made of, and what can be learned from it and its neighbours. */
    private Level loadLibrary(GameModule module, int zone, int act) throws IOException {
        var taught = ZoneLessons.learn(module, new ZoneLessons.Source(module.getGameId(), zone, act), other -> host.loadLibrary(zone, other));
        lessons = taught.lessons();
        return taught.level();
    }

    public EditorProjectMenu menu() { return menu; }
    public ProjectHubIndex hubIndex() { return hubIndex; }
    public ProjectSafetyService safety() { return safety; }
    public EditorGuidedTour tour() { return tour; }
    public PlaytestTrail playtestTrail() { return playtestTrail; }

    private GameModule cachedPaletteModule;
    private com.openggf.editor.EditorStockObjectPalette cachedObjectPalette;

    private com.openggf.editor.EditorStockObjectPalette currentObjectPalette() {
        GameModule mod = host.currentModule();
        if (mod == null) return null;
        if (mod != cachedPaletteModule) {
            cachedPaletteModule = mod;
            cachedObjectPalette = new com.openggf.editor.EditorStockObjectPalette(mod.createObjectRegistry());
        }
        return cachedObjectPalette;
    }

    /** Releases background autosave and thumbnail worker resources on shutdown. */
    public void close() {
        safety.close();
        hubIndex.close();
    }

    /** Periodic editor-loop tick for off-thread autosave and tour completion notifications. */
    public void tickWelcome(int editGeneration) {
        tickWelcome(editGeneration, true);
    }

    /**
     * Periodic editor-loop tick callable from any editor page (level view, Sprite Studio,
     * Stageplay, route tapes). A copy made in the level view may be announced by
     * {@link #announceAutosave}; a copy that fails is reported at once, on every page.
     */
    public void tickWelcome(int editGeneration, boolean showSavedToast) {
        shareFlow.pollSoundImport();
        if (document != null) {
            safety.maybeAutosave(document, editGeneration, System.currentTimeMillis(), currentObjectPalette());
            if (safety.consumeAutosaveFailureNotice()) {
                host.status(UiMessages.text("editor.welcome.autosave.failed"));
            }
            long completed = safety.lastCompletedAutosaveMillis();
            if (completed > lastObservedAutosaveMillis) {
                lastObservedAutosaveMillis = completed;
                autosaveToAnnounce = true;
            }
            autosaveToAnnounce &= showSavedToast;
        }
        String tourDone = tour.consumeCompletionToast();
        if (tourDone != null && showSavedToast) host.status(tourDone);
    }

    /** Says once that a backup was saved. The HUD asks when no other message is showing, so this one replaces none. */
    public void announceAutosave() {
        if (!autosaveToAnnounce) return;
        autosaveToAnnounce = false;
        host.status(UiMessages.text("editor.welcome.autosave.done"));
    }

    public List<com.openggf.game.modzone.ModLevelSettingsProvider.StockScrollOption> backgroundOptions() {
        return host.currentModule().getModLevelSettingsProvider().stockScrollSources();
    }
    public boolean supportsWater() { return host.currentModule().getModLevelSettingsProvider().supportsWater(); }
    public List<EditorLevelTeams.Choice> teamChoices() {
        boolean sidekicks = host.currentModule().supportsSidekick();
        return EditorLevelTeams.choices().stream().filter(choice -> sidekicks
                || choice.team() == null || choice.team().sidekicks().isEmpty()).toList();
    }

    /** One settings edit is one ordinary undo command; a queued edit cannot cross documents. */
    public void applySettings(EditorProjectDocument expected, com.openggf.game.modzone.ModLevelSettings settings) {
        var current = requireDocument();
        if (current != expected) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.the_edited_project_changed_before_applying_settings_miv0nd"));
        com.openggf.game.modzone.ModLevelSettingsValidation.validate(host.currentModule(), settings);
        var previous = current.metadata();
        var replacement = previous.withSettings(settings);
        if (previous.equals(replacement)) return;
        host.finishPendingEdits();
        host.execute(new EditorCommand() {
            @Override public void apply() { changeMetadata(current, replacement); }
            @Override public void undo() { changeMetadata(current, previous); }
        });
        host.status(UiMessages.text("editor.editor_project_workspace.level_settings_updated_playtest_to_preview_the_runtime_1kftc2p"));
    }

    /** Where the player starts, how far the camera goes and the water surface, for the level view. */
    public com.openggf.editor.canvas.LevelMarks levelMarks() {
        if (document == null) return null;
        var m = document.metadata();
        var level = document.level();
        return new com.openggf.editor.canvas.LevelMarks(m.startX(), m.startY(), m.minX(), m.maxX(), m.minY(), m.maxY(),
                m.settings().waterHeight(), level.getMap().getWidth() * level.getBlockPixelSize(),
                level.getMap().getHeight() * level.getBlockPixelSize());
    }

    /** One undo step for marks dragged in the level view. */
    public void applyLevelMarks(com.openggf.editor.canvas.LevelMarks marks) {
        var current = requireDocument();
        var before = current.metadata();
        var moved = before.withBounds(marks.minX(), marks.maxX(), marks.minY(), marks.maxY()).withStart(marks.startX(), marks.startY());
        var after = java.util.Objects.equals(marks.water(), before.settings().waterHeight()) ? moved
                : moved.withSettings(before.settings().withWaterHeight(marks.water()));
        if (after.equals(before)) return;
        host.execute(new EditorCommand() {
            @Override public void apply() { changeMetadata(current, after); }
            @Override public void undo() { changeMetadata(current, before); }
        });
    }

    private static String ruleLabel(Rule rule) {
        return switch (rule) {
            case TIME -> UiMessages.text("editor.creation.rule_time");
            case START_RINGS -> UiMessages.text("editor.creation.rule_start_rings");
            case FINISH_RINGS -> UiMessages.text("editor.creation.rule_finish_rings");
            case FINISH_ENEMIES -> UiMessages.text("editor.creation.rule_finish_enemies");
            case WEATHER -> UiMessages.text("editor.creation.rule_weather");
            case INTENSITY -> UiMessages.text("editor.creation.rule_intensity");
            case WIND -> UiMessages.text("editor.creation.rule_wind");
            case DARKNESS -> UiMessages.text("editor.creation.rule_darkness");
            case LOW_GRAVITY -> UiMessages.text("editor.creation.rule_low_gravity");
            case SPIN_DASH -> UiMessages.text("editor.creation.rule_spin_dash");
            case SHIELD_MOVES -> UiMessages.text("editor.creation.rule_shield_moves");
            case FLIGHT -> UiMessages.text("editor.creation.rule_flight");
            case GLIDE -> UiMessages.text("editor.creation.rule_glide");
            case SUPER -> UiMessages.text("editor.creation.rule_super");
        };
    }

    private static String ruleValue(Rule rule,int n) {
        String off = UiMessages.text("editor.creation.off");
        String on = UiMessages.text("editor.creation.on");
        String nativeValue = UiMessages.text("editor.creation.native");
        return switch (rule) {
            case TIME -> n<0 ? off : n==0 ? nativeValue : String.format(java.util.Locale.ROOT,"%d:%02d",n/60,n%60);
            case WEATHER -> switch (n) { case 0 -> UiMessages.text("editor.creation.weather0"); case 1 -> UiMessages.text("editor.creation.weather1"); case 2 -> UiMessages.text("editor.creation.weather2"); case 3 -> UiMessages.text("editor.creation.weather3"); case 4 -> UiMessages.text("editor.creation.weather4"); case 5 -> UiMessages.text("editor.creation.weather5"); default -> throw new IllegalArgumentException(); };
            case INTENSITY -> switch (n) { case 0 -> UiMessages.text("editor.creation.strength0"); case 1 -> UiMessages.text("editor.creation.strength1"); case 2 -> UiMessages.text("editor.creation.strength2"); default -> throw new IllegalArgumentException(); };
            case WIND -> n==0 ? off : n<0 ? UiMessages.text("editor.creation.left") : UiMessages.text("editor.creation.right");
            case DARKNESS, LOW_GRAVITY -> n==0 ? off : on;
            case START_RINGS, FINISH_RINGS, FINISH_ENEMIES -> String.valueOf(n);
            default -> n==0 ? nativeValue : n==1 ? off : on;
        };
    }

    private int stepRule(Rule rule,int n,int direction) {
        int step=Integer.signum(direction);
        return switch (rule) {
            case TIME -> step>0 ? n<0 ? 0 : n>=600 ? -1 : Math.min(600,n+30)
                    : n<0 ? 600 : n==0 ? -1 : Math.max(0,n-30);
            case WEATHER -> Math.floorMod(n+step,6);
            case INTENSITY -> Math.floorMod(n+step,3);
            case WIND -> Math.floorMod(n+1+step,3)-1;
            case DARKNESS, LOW_GRAVITY -> 1-n;
            case START_RINGS, FINISH_RINGS, FINISH_ENEMIES -> Math.clamp(n+step,0,999);
            default -> Math.floorMod(n+step,com.openggf.game.modzone.ModLevelSettingsValidation.supports(host.currentModule(),rule) ? 3 : 2);
        };
    }

    public record SettingRow(String label, String value) { }
    /** The name of the background the open project has. */
    public String backgroundLabel() {
        var background = requireDocument().metadata().settings().background();
        if (background == null) return UiMessages.text("editor.editor_project_workspace.flat_1azkp");
        return backgroundOptions().stream().filter(option -> option.source().equals(background)).map(this::backgroundName).findFirst()
                .orElse(UiMessages.text("editor.menu.editor_project_workspace.unavailable_source"));
    }

    public List<SettingRow> settingsRows() {
        var settings = requireDocument().metadata().settings();
        var rows = new java.util.ArrayList<>(List.of(new SettingRow(UiMessages.text("editor.editor_project_workspace.background_axpbv2"), backgroundLabel()),
                new SettingRow(UiMessages.text("editor.editor_project_workspace.liquid_11n8b4s"), (settings.waterHeight() == null ? UiMessages.text("editor.editor_project_workspace.off_1p3j") : UiMessages.text("editor.editor_project_workspace.water_1dmhvb"))),
                new SettingRow(UiMessages.text("editor.editor_project_workspace.water_height_1lbg5tc"), (settings.waterHeight() == null ? UiMessages.text("editor.editor_project_workspace.disabled_5jsqzg") : settings.waterHeight().toString())),
                new SettingRow(UiMessages.text("editor.editor_project_workspace.allowed_team_1v8wstx"), EditorLevelTeams.label(settings.team()))));
        for (Rule rule:Rule.values()) rows.add(new SettingRow(ruleLabel(rule),ruleValue(rule,settings.value(rule))));
        // The last row, so the ones before it keep their places.
        if (settings.source() != null && SourceStages.moves(document.metadata().gameId(), settings.source()))
            rows.add(new SettingRow(UiMessages.text("editor.level_settings.moving_tiles"),
                    settings.source().movingTiles() ? UiMessages.text("editor.creation.on") : UiMessages.text("editor.creation.off")));
        return rows;
    }

    private EditorProjectDocument asked;
    private final java.util.BitSet working = new java.util.BitSet();

    /** Whether a thing of the game works, with its picture, wherever it is placed in the open project when that is played and shared. */
    public boolean works(int objectId) {
        if (document == null || document.nativeSource() != null) return true;
        if (asked != document) {
            asked = document;
            working.clear();
            var stage = SourceStages.of(document);
            for (int id = 0; id < 256; id++) working.set(id, SourceStages.worksAnywhere(host.currentModule(), document.metadata().objectZoneSet(), stage, id));
        }
        return working.get(objectId);
    }

    /** Whether the game cycles this colour of the open level in play. One that the creator changed stays as it is. */
    public boolean colorMoves(int line, int color) {
        if (document == null) return false;
        int bit = 1 << color;
        return (SourceStages.colorsInMotion(document.metadata().gameId(), document.metadata().settings())[line] & bit) != 0
                && (com.openggf.level.LevelObjectArt.changedColors(document.level())[line] & bit) == 0;
    }

    /** The act a background belongs to, by the name the New project page gives it. */
    private String backgroundName(com.openggf.game.modzone.ModLevelSettingsProvider.StockScrollOption option) {
        var stock = host.currentModule().getGameService(StockActs.class);
        var acts = stock == null ? List.<StockActs.Act>of() : stock.all().stream().filter(StockActs.Act::moving).toList();
        return acts.stream().filter(act -> act.zone() == option.source().zone() && act.act() == option.source().act())
                .map(act -> NewProjectScreen.name(act, acts)).findFirst().orElse(option.label());
    }

    public void stepSetting(int row, int direction) {
        var current = requireDocument();
        var value = current.metadata().settings();
        switch (row) {
            case 0 -> {
                var choices = backgroundOptions();
                int index = -1;
                for (int i = 0; i < choices.size(); i++) if (choices.get(i).source().equals(value.background())) index = i;
                index = Math.floorMod(index + 1 + Integer.signum(direction), choices.size() + 1) - 1;
                value = value.withBackground(index < 0 ? null : choices.get(index).source());
            }
            case 1 -> value = value.withWaterHeight(value.waterHeight() == null
                    ? Math.clamp(current.metadata().startY() + 128, (int) Short.MIN_VALUE, (int) Short.MAX_VALUE) : null);
            case 2 -> value = value.withWaterHeight(Math.clamp((value.waterHeight() == null
                    ? current.metadata().startY() : value.waterHeight()) + direction * 16,
                    (int) Short.MIN_VALUE, (int) Short.MAX_VALUE));
            case 3 -> {
                var choices = teamChoices();
                int index = 0;
                for (int i = 0; i < choices.size(); i++) if (Objects.equals(choices.get(i).team(), value.team())) index = i;
                value = value.withTeam(choices.get(Math.floorMod(index + Integer.signum(direction), choices.size())).team());
            }
            default -> {
                if (row - 4 == Rule.values().length) {
                    value = value.withSource(value.source().withMovingTiles(!value.source().movingTiles()));
                    break;
                }
                Rule rule=Rule.values()[row-4];
                if (rule==Rule.WIND && value.value(Rule.WEATHER)!=1 && value.value(Rule.WEATHER)!=2) {
                    host.status(UiMessages.text("editor.creation.wind_needs_weather"));
                    return;
                }
                value=value.withRule(rule,stepRule(rule,value.value(rule),direction));
                if (rule==Rule.WEATHER && value.value(rule)!=1 && value.value(rule)!=2) value=value.withRule(Rule.WIND,0);
            }
        }
        applySettings(current, value);
    }

    /** Import sources are bounded to the selected folder and never become runtime dependencies. */
    public void importArt(EditorProjectDocument expected, Path folder, Path png, Path sheet,
            boolean importPalette) throws IOException {
        var current = requireDocument();
        if (current != expected) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.the_edited_project_changed_before_importing_art_1gmxf4q"));
        host.finishPendingEdits();
        var prepared = current.prepareArtImport(folder, png, sheet, importPalette,
                host::isPaletteCellEditable, host::refreshPalette, indices -> host.artImported(current, indices));
        host.execute(new EditorCommand() {
            private void requireCurrent() {
                if (document != current) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.the_imported_project_is_no_longer_active_9qayf4"));
            }
            @Override public void apply() { requireCurrent(); prepared.command().apply(); }
            @Override public void undo() { requireCurrent(); prepared.command().undo(); }
        });
        host.status(UiMessages.text("editor.editor_project_workspace.imported_tiles_from_frames_first_tile_awoxi9", Map.of("value0", String.valueOf(prepared.patternIndices().size()), "value1", String.valueOf(prepared.frameCount()), "value2", String.valueOf(prepared.patternIndices().getFirst()))));
    }

    public void importArtForm() {
        var current = requireDocument();
        String folder = current.path() == null ? "projects/" : current.path().getParent().toString();
        menu.showForm(UiMessages.text("editor.editor_project_workspace.import_art_1w396dk"), List.of(path("folder", UiMessages.text("editor.editor_project_workspace.art_folder_v5pa7f"), folder),
                path("png", UiMessages.text("editor.editor_project_workspace.png_within_folder_15zby0c"), "art.png"), path("sheet", UiMessages.text("editor.editor_project_workspace.sheet_yaml_within_folder_18zxggb"), "sheet.yaml"),
                integer("palette", UiMessages.text("editor.editor_project_workspace.import_palette_0_1_1kn28an"), 0)), UiMessages.text("editor.editor_project_workspace.import_tiles_fpixka"), values -> io(() -> {
                    int palette = number(values, "palette");
                    if (palette != 0 && palette != 1) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_workspace.import_palette_must_be_0_or_1_cmoh8q"));
                    importArt(current, Path.of(values.get("folder")), Path.of(values.get("png")),
                            Path.of(values.get("sheet")), palette == 1);
                    menu.close();
                }));
        menu.setSubtitle(UiMessages.text("editor.editor_project_workspace.png_and_sheet_yaml_must_both_be_inside_the_chosen_folde_1wj2uyj"));
        menu.setFileChoice("folder", FileDialogs.Kind.FOLDER, "");
        menu.setFileChoice("png", FileDialogs.Kind.OPEN, UiMessages.text("editor.desktop.files.pictures"), "png");
        menu.setFileChoice("sheet", FileDialogs.Kind.OPEN, "", "yaml", "yml");
    }

    /** A shared import can stage another host before validation; cancellation restores this document's view. */
    public void restoreView() { if (!menu.isOpen()) host.menuClosed(document); }

    public boolean update(InputHandler input) { return watching(() -> menu.update(input)); }

    /** Runs a step that may close the page, and gives the level its view back when it does. */
    public boolean watching(java.util.function.BooleanSupplier step) {
        boolean wasOpen = menu.isOpen();
        boolean owned = step.getAsBoolean();
        if (wasOpen && !menu.isOpen()) host.menuClosed(document);
        return owned;
    }

    /** Keeps the open project's unsaved work in a recovery copy right now. Returns false when there is some and it could not be kept. */
    public boolean rescue() { return document == null || !document.isModified() || safety.rescue(document, System.currentTimeMillis()); }

    /** Every project command, including its own two playtest entry points. */
    public List<EditorCommandPalette.HostCommand> commands() {
        if (document == null) return fileCommands();
        var commands = new java.util.ArrayList<>(fileCommands());
        commands.add(commands.size() - 1, new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.playtest_from_level_start_qbtxze"), () -> playtest(false)));
        commands.add(commands.size() - 1, new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.playtest_from_cursor_1o3u636"), () -> playtest(true)));
        return List.copyOf(commands);
    }

    /**
     * The project's file commands, without playtest: the editor menu's Playtest group already reaches
     * these playtests through the host's playtest actions, which delegate to {@link #playtest} while a
     * project is open. An act of the game that is open without a project only has the ways to one.
     */
    public List<EditorCommandPalette.HostCommand> fileCommands() {
        var toProjects = List.of(new EditorCommandPalette.HostCommand(UiMessages.text("editor.welcome.hub.title"), this::openHub),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.editor_projects_stvulp"), this::openMenu));
        if (document == null) return toProjects;
        var commands = new ArrayList<>(toProjects);
        commands.addAll(List.of(
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.welcome.check.menu_label"), this::openLevelCheck),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.save_project_as_1nvrvuk"), this::saveAs),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.level_properties_j6i9nz"), this::properties),
                new EditorCommandPalette.HostCommand(UiMessages.text("share.menu.music_command"), this::levelMusic)));
        if (document.nativeSource() == null) {
            commands.add(new EditorCommandPalette.HostCommand(UiMessages.text("share.effects.title"), shareFlow::openSoundEffects));
        }
        commands.addAll(List.of(
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.resize_level_qdn41k"), this::resize),
                new EditorCommandPalette.HostCommand(UiMessages.text("share.menu.command"), this::shareLevel),
                new EditorCommandPalette.HostCommand(UiMessages.text("share.menu.bundle_command"), this::shareBundle),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.campaign_levels_jo1x7j"), this::campaign),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.export_playable_campaign_e6xafq"), this::exportCampaign),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.import_art_1w396dk"), this::importArtForm),
                new EditorCommandPalette.HostCommand(UiMessages.text("editor.editor_project_workspace.close_project_qnwtld"), this::requestClose)));
        return List.copyOf(commands);
    }

    /** Front page when a creator opens the editor from the title or chooses Project hub. */
    public void openHub() {
        host.finishPendingEdits();
        var recent = hubIndex.listProjects();
        var recoveries = safety.leftBehind();
        int trashCount = hubIndex.listTrash().size();
        menu.showCustom(UiMessages.text("editor.welcome.hub.title"),
                new ProjectHubScreen(recent, recoveries, trashCount, new ProjectHubScreen.Callbacks() {
                    @Override public void onNewProject() { beforeReplace(EditorProjectWorkspace.this::openNewProjectWizard); }
                    @Override public void onOpenFile() { beforeReplace(() -> openProjectForm(EditorProjectWorkspace.this::openHub)); }
                    @Override public void onOpenProject(ProjectHubIndex.ProjectEntry entry) {
                        if (!entry.reachable() && !Files.isRegularFile(entry.path())) {
                            openHubCardOptions(entry);
                            return;
                        }
                        beforeReplace(() -> openFromHub(entry, EditorProjectWorkspace.this::openHub));
                    }
                    @Override public void onCardOptions(ProjectHubIndex.ProjectEntry entry) { openHubCardOptions(entry); }
                    @Override public void onOpenTrash() { openHubTrash(); }
                    @Override public void onRestoreRecovery(ProjectSafetyService.RecoveryInfo info) {
                        beforeReplace(() -> welcomeIo("editor.welcome.error.restore_failed",
                                problem -> hubProblem(info.projectName(), problem), () -> restoreRecoverySnapshot(info)));
                    }
                    @Override public void onDiscardRecovery(ProjectSafetyService.RecoveryInfo info) {
                        confirmDiscardRecovery(info);
                    }
                    @Override public void onQuickCreateTemplate(GameId game, EditorStarterTemplates.Template template) {
                        beforeReplace(() -> createFromStarter(game, null, template, template.defaultName(),
                                problem -> hubProblem(template.defaultName(), problem)));
                    }
                }));
    }

    private void openFromHub(ProjectHubIndex.ProjectEntry entry, Runnable onBack) {
        Path abs = entry.path().toAbsolutePath().normalize();
        var pendingRecovery = safety.findRecoveryForPath(abs);
        if (pendingRecovery.isPresent()) {
            var info = pendingRecovery.get();
            String when = ProjectHubIndex.formatRelativeTime(info.savedAtMillis(), System.currentTimeMillis());
            menu.showActions(UiMessages.text("editor.welcome.recovery.prompt_title"), List.of(
                    action(UiMessages.text("editor.welcome.recovery.prompt_restore"),
                            UiMessages.text("editor.welcome.recovery.prompt_restore_note", Map.of("when", when)),
                            () -> welcomeIo("editor.welcome.error.restore_failed",
                                    problem -> hubProblem(info.projectName(), problem), () -> {
                                restoreRecoverySnapshot(info);
                                tour.ensureStartedForNewSession();
                            })),
                    action(UiMessages.text("editor.welcome.recovery.prompt_open_saved"),
                            UiMessages.text("editor.welcome.recovery.prompt_open_saved_note"),
                            () -> openSavedFromHubDirectly(entry, abs))));
            menu.setSubtitle(UiMessages.text("editor.welcome.recovery.prompt_subtitle",
                    Map.of("name", info.projectName(), "when", when)));
            menu.onBack(onBack);
            return;
        }
        openSavedFromHubDirectly(entry, abs);
    }

    private void openSavedFromHubDirectly(ProjectHubIndex.ProjectEntry entry, Path abs) {
        welcomeIo("editor.welcome.error.open_failed", problem -> {
            openHubCardOptions(entry);
            menu.setStatusLine(problem, EditorProjectMenu.Tone.ERROR);
        }, () -> {
            var opened = store.open(abs);
            publishProject(opened);
            hubIndex.recordOpened(opened, abs, currentObjectPalette());
            tour.ensureStartedForNewSession();
        });
    }

    /** Says what went wrong on the hub, where a page of its own has no line for it. */
    private void hubProblem(String name, String problem) {
        menu.showActions(name, List.of(action(UiMessages.text("editor.welcome.hub.title"), this::openHub)));
        menu.setStatusLine(problem, EditorProjectMenu.Tone.ERROR);
        menu.onBack(this::openHub);
    }

    private void openSavedProjectWithRecoveryCheck(Path projectFile, Runnable onBack, boolean friendlyErrors) {
        Path abs = projectFile.toAbsolutePath().normalize();
        var pendingRecovery = safety.findRecoveryForPath(abs);
        if (pendingRecovery.isPresent()) {
            var info = pendingRecovery.get();
            String when = ProjectHubIndex.formatRelativeTime(info.savedAtMillis(), System.currentTimeMillis());
            menu.showActions(UiMessages.text("editor.welcome.recovery.prompt_title"), List.of(
                    action(UiMessages.text("editor.welcome.recovery.prompt_restore"),
                            UiMessages.text("editor.welcome.recovery.prompt_restore_note", Map.of("when", when)),
                            () -> welcomeIo("editor.welcome.error.restore_failed", () -> {
                                restoreRecoverySnapshot(info);
                                tour.ensureStartedForNewSession();
                            })),
                    action(UiMessages.text("editor.welcome.recovery.prompt_open_saved"),
                            UiMessages.text("editor.welcome.recovery.prompt_open_saved_note"),
                            () -> openSavedProjectDirectly(abs, friendlyErrors))));
            menu.setSubtitle(UiMessages.text("editor.welcome.recovery.prompt_subtitle",
                    Map.of("name", info.projectName(), "when", when)));
            menu.onBack(onBack);
            return;
        }
        openSavedProjectDirectly(abs, friendlyErrors);
    }

    private void openSavedProjectDirectly(Path abs, boolean friendlyErrors) {
        IoAction work = () -> {
            var opened = store.open(abs);
            publishProject(opened);
            hubIndex.recordOpened(opened, abs, currentObjectPalette());
            tour.ensureStartedForNewSession();
        };
        if (friendlyErrors) {
            welcomeIo("editor.welcome.error.open_failed", work);
        } else {
            io(work);
        }
    }

    private void openHubCardOptions(ProjectHubIndex.ProjectEntry entry) {
        var actions = new ArrayList<EditorProjectMenu.Action>();
        boolean reachable = entry.reachable() || Files.isRegularFile(entry.path());
        if (!reachable) {
            actions.add(action(UiMessages.text("editor.welcome.hub.unreachable_retry"),
                    UiMessages.text("editor.welcome.hub.card_open_note"), () -> {
                        if (Files.isRegularFile(entry.path())) {
                            beforeReplace(() -> openSavedProjectWithRecoveryCheck(entry.path(), this::openHub, true));
                        } else {
                            openHubCardOptions(entry);
                            menu.setStatusLine(UiMessages.text("editor.welcome.hub.unreachable_subtitle"), EditorProjectMenu.Tone.WARNING);
                        }
                    }));
            actions.add(action(UiMessages.text("editor.welcome.hub.card_versions"),
                    UiMessages.text("editor.welcome.hub.card_versions_note"), () -> openSavedVersions(entry)));
            actions.add(action(UiMessages.text("editor.welcome.hub.unreachable_forget"),
                    UiMessages.text("editor.welcome.hub.unreachable_forget_note"), () -> {
                        hubIndex.forgetEntry(entry.path());
                        openHub();
                    }));
            menu.showActions(entry.name(), actions);
            menu.setSubtitle(UiMessages.text("editor.welcome.hub.unreachable_subtitle"));
            menu.onBack(this::openHub);
            return;
        }
        actions.add(action(UiMessages.text("editor.welcome.hub.card_open"),
                UiMessages.text("editor.welcome.hub.card_open_note"),
                () -> beforeReplace(() -> openFromHub(entry, () -> openHubCardOptions(entry)))));
        actions.add(action(UiMessages.text("editor.welcome.hub.card_rename"),
                UiMessages.text("editor.welcome.hub.card_rename_note"), () -> renameHubProject(entry)));
        actions.add(action(UiMessages.text("editor.welcome.hub.card_duplicate"),
                UiMessages.text("editor.welcome.hub.card_duplicate_note"), () -> welcomeIo("editor.welcome.error.rename_failed", () -> {
                    hubIndex.duplicate(entry);
                    openHub();
                })));
        actions.add(action(UiMessages.text("editor.welcome.hub.card_versions"),
                UiMessages.text("editor.welcome.hub.card_versions_note"), () -> openSavedVersions(entry)));
        if (hubIndex.canShowInFolder()) {
            actions.add(action(UiMessages.text("editor.welcome.hub.card_show_folder"),
                    UiMessages.text("editor.welcome.hub.card_show_folder_note"), () -> {
                        hubIndex.showInFolder(entry.path());
                        openHub();
                    }));
        }
        actions.add(action(UiMessages.text("editor.welcome.hub.card_delete"),
                UiMessages.text("editor.welcome.hub.card_delete_note"), () -> confirmDeleteHubProject(entry)));
        menu.showActions(entry.name(), actions);
        menu.setSubtitle(entry.path().getFileName().toString());
        menu.onBack(this::openHub);
    }

    private void renameHubProject(ProjectHubIndex.ProjectEntry entry) {
        menu.showForm(UiMessages.text("editor.welcome.hub.rename_title"),
                List.of(text("name", UiMessages.text("editor.welcome.new.field_name"), entry.name())),
                UiMessages.text("editor.welcome.hub.rename_apply"), values -> welcomeIo("editor.welcome.error.rename_failed", () -> {
                    String nextName = values.get("name");
                    if (nextName == null || nextName.isBlank()) {
                        throw new IllegalArgumentException(UiMessages.text("editor.welcome.error.name_blank"));
                    }
                    String trimmed = nextName.strip();
                    claiming(entry, () -> {
                        if (!isOpen(entry)) {
                            hubIndex.rename(entry, trimmed);
                            return;
                        }
                        // The file gets its new name and nothing that is still unsaved here.
                        EditorProjectStore.requireUnchanged(entry.path(), document.revision());
                        var saved = store.open(entry.path());
                        saved.setMetadata(saved.metadata().withName(trimmed));
                        store.save(entry.path(), saved, document.revision());
                        document.renamedInFile(saved);
                        host.metadataChanged(document);
                        hubIndex.recordSaved(saved, entry.path(), currentObjectPalette());
                    });
                    openHub();
                }));
        menu.onBack(() -> openHubCardOptions(entry));
    }

    private boolean isOpen(ProjectHubIndex.ProjectEntry entry) {
        return document != null && document.ownsFile(entry.path());
    }

    /** Changes a project file from the hub, unless another editor is known to have it open. */
    private void claiming(ProjectHubIndex.ProjectEntry entry, IoAction change) throws IOException {
        if (!safety.claim(entry.path())) throw new IOException("Another editor has " + entry.path() + " open");
        try { change.run(); }
        finally { safety.keepOnly(document == null ? null : document.path()); }
    }

    private void confirmDeleteHubProject(ProjectHubIndex.ProjectEntry entry) {
        String asked = revision(entry.path());
        menu.showActions(UiMessages.text("editor.welcome.hub.delete_confirm_title"), List.of(
                action(UiMessages.text("editor.welcome.hub.delete_keep"), this::openHub),
                action(UiMessages.text("editor.welcome.hub.delete_confirm"),
                        UiMessages.text("editor.welcome.hub.card_delete_note"), () -> welcomeIo("editor.welcome.error.trash_failed", () -> {
                            boolean isOpen = isOpen(entry);
                            claiming(entry, () -> {
                                hubIndex.moveToTrash(entry, asked);
                                if (isOpen) document.detachFromFile();
                            });
                            if (isOpen) {
                                host.metadataChanged(document);
                                host.status(UiMessages.text("editor.welcome.hub.deleted_open_notice"));
                            }
                            openHub();
                        }))));
        menu.setSubtitle(UiMessages.text("editor.welcome.hub.delete_confirm_subtitle", Map.of("name", entry.name())));
        menu.onBack(() -> openHubCardOptions(entry));
    }

    private void openHubTrash() {
        var trashed = hubIndex.listTrash();
        if (trashed.isEmpty()) {
            openHub();
            host.status(UiMessages.text("editor.welcome.hub.trash_empty"));
            return;
        }
        var actions = new ArrayList<EditorProjectMenu.Action>();
        for (var item : trashed) {
            String when = ProjectHubIndex.formatRelativeTime(item.deletedAtMillis(), System.currentTimeMillis());
            actions.add(action(item.name(), UiMessages.text("editor.welcome.hub.trash_restore_note", Map.of("when", when)),
                    () -> welcomeIo("editor.welcome.error.trash_failed", () -> {
                        hubIndex.restoreFromTrash(item);
                        openHub();
                    })));
        }
        menu.showActions(UiMessages.text("editor.welcome.hub.trash_title"), actions);
        menu.setSubtitle(UiMessages.text("editor.welcome.hub.trash_subtitle"));
        menu.onBack(this::openHub);
    }

    private void openSavedVersions(ProjectHubIndex.ProjectEntry entry) {
        var versions = safety.listVersions(entry.path());
        if (versions.isEmpty()) {
            openHubCardOptions(entry);
            menu.setStatusLine(UiMessages.text("editor.welcome.hub.versions_empty"), EditorProjectMenu.Tone.INFO);
            return;
        }
        menu.showCustom(UiMessages.text("editor.welcome.hub.versions_title"),
                new SavedVersionsScreen(entry.name(), entry.gameId(), versions,
                        version -> beforeReplace(() -> welcomeIo("editor.welcome.error.restore_failed",
                                problem -> hubProblem(entry.name(), problem), () -> {
                            var restored = safety.openVersionAsUnsaved(version);
                            publishProject(restored);
                            host.status(UiMessages.text("editor.welcome.autosave.restored"));
                        })),
                        () -> openHubCardOptions(entry)));
    }

    private void restoreRecoverySnapshot(ProjectSafetyService.RecoveryInfo info) throws IOException {
        EditorProjectDocument restored = safety.restoreRecovery(info);
        publishProject(restored);
        host.status(UiMessages.text("editor.welcome.autosave.restored"));
    }

    private void confirmDiscardRecovery(ProjectSafetyService.RecoveryInfo info) {
        menu.showActions(UiMessages.text("editor.welcome.hub.recovery_discard_title"), List.of(
                action(UiMessages.text("editor.welcome.hub.delete_keep"), this::openHub),
                action(UiMessages.text("editor.welcome.hub.recovery_discard"),
                        UiMessages.text("editor.welcome.hub.recovery_discard_note"), () -> {
                            safety.discard(info);
                            openHub();
                        })));
        menu.setSubtitle(info.projectName());
        menu.onBack(this::openHub);
    }

    /** A new project: the game, the zone it looks like, its name and a starting point from picture cards. */
    public void openNewProjectWizard() {
        GameId initialGame = document != null ? document.metadata().gameId() : GameId.S2;
        String title = UiMessages.text("editor.welcome.new.title");
        NewProjectScreen[] page = new NewProjectScreen[1];
        page[0] = new NewProjectScreen(initialGame, startingPoints, (entries, selected, chosen) -> {
            var actions = new ArrayList<EditorProjectMenu.Action>();
            for (int i = 0; i < entries.size(); i++) {
                int index = i;
                actions.add(action(entries.get(i), () -> {
                    chosen.accept(index);
                    menu.showCustom(title, page[0]);
                }));
            }
            menu.showActions(UiMessages.text("editor.welcome.new.choose_zone"), actions, selected);
            menu.onBack(() -> menu.showCustom(title, page[0]));
        }, (game, look, template, chosenName) -> createFromStarter(game, look, template, chosenName, page[0]::setError), this::openHub);
        menu.showCustom(title, page[0]);
    }

    /** @param look the act whose look it takes or that is copied; null for the first one */
    private void createFromStarter(GameId game, StockActs.Act look, EditorStarterTemplates.Template template, String chosenName,
            java.util.function.Consumer<String> onError) {
        if (template == EditorStarterTemplates.Template.STOCK_COPY && look == null) {
            chooseStage(game, chosenName);
            return;
        }
        int zone = look == null ? 0 : look.zone(), act = look == null ? 0 : look.act();
        welcomeIo("editor.welcome.error.create_failed", onError, () -> {
            var module = host.selectGame(game);
            if (template == EditorStarterTemplates.Template.STOCK_COPY) copyStage(module, zone, act, chosenName, this::openNewProjectWizard);
            else begin(EditorStarterTemplates.build(
                    module, loadLibrary(module, zone, act), zone, act, host.sourceFingerprint(), template, chosenName));
        });
    }

    private void begin(EditorProjectDocument created) throws IOException {
        replaceDocument(created);
        menu.close();
        tour.ensureStartedForNewSession();
    }

    /** Copies an act; says so first when it only works in its own game and a fresh level takes its place. */
    private void copyStage(GameModule module, int zone, int act, String name, Runnable another) throws IOException {
        var result = EditorStarterTemplates.buildPlayableStockCopy(
                module, loadLibrary(module, zone, act), zone, act, host.sourceFingerprint(), name);
        if (result.outcome() != EditorStarterTemplates.StockCopyOutcome.FRESH) {
            begin(result.document());
            return;
        }
        String stage = adoptedName(module, zone, act);
        menu.showActions(UiMessages.text("editor.welcome.stock_copy.fresh_title"), List.of(
                action(UiMessages.text("editor.welcome.stock_copy.fresh_confirm"),
                        UiMessages.text("editor.welcome.stock_copy.fresh_confirm_note", Map.of("stage", stage)),
                        () -> io(() -> begin(result.document()))),
                action(UiMessages.text("editor.welcome.stock_copy.fresh_choose_other"),
                        UiMessages.text("editor.welcome.stock_copy.fresh_choose_other_note"), another)));
        menu.setSubtitle(UiMessages.text("editor.welcome.stock_copy.fresh_subtitle", Map.of("stage", stage)));
        menu.onBack(another);
    }

    /** The stages of a game that are read from its own disc, zone by zone. */
    private void chooseStage(GameId game, String name) {
        io(() -> {
            var module = host.selectGame(game);
            var zones = module.getZoneRegistry();
            var choices = new ArrayList<EditorProjectMenu.Action>();
            for (int z = 0; z < zones.getZoneCount(); z++) {
                int zone = z;
                choices.add(action(zones.getZoneName(zone), () -> chooseStage(module, zone, name)));
            }
            menu.showActions(UiMessages.text("editor.welcome.new.choose_zone"), choices);
            menu.setSubtitle(UiMessages.text("editor.welcome.template.stock_copy_note"));
            menu.onBack(this::openNewProjectWizard);
        });
    }

    private void chooseStage(GameModule module, int zone, String name) {
        var choices = new ArrayList<EditorProjectMenu.Action>();
        var nativeHost = module.getGameService(NativeProjectHost.class);
        for (int a = 0; a < module.getZoneRegistry().getActCount(zone); a++) {
            int act = a;
            String label = nativeHost == null
                    ? UiMessages.text("editor.editor_project_workspace.act_1ffngk1", Map.of("value0", String.valueOf(a + 1)))
                    : nativeHost.stageLabel(zone, act);
            choices.add(action(label, () -> io(() -> copyStage(module, zone, act, name, () -> chooseStage(module, zone, name)))));
        }
        menu.showActions(module.getZoneRegistry().getZoneName(zone), choices);
        menu.onBack(() -> chooseStage(module.getGameId(), name));
    }

    /** Runs the unified Level Check (playability + share checks) and lets the creator jump to and flash any spot. */
    public void openLevelCheck() {
        host.finishPendingEdits();
        var current = requireDocument();
        var report = ShareLevelCheckBridge.unifiedCheck(current, host.currentModule());
        showLevelCheckReport(report);
    }

    /** Displays any {@link EditorLevelCheck.Report} on the unified Level Check screen with "Take me there" jumping. */
    public void showLevelCheckReport(EditorLevelCheck.Report report) {
        Objects.requireNonNull(report, "report");
        menu.showCustom(UiMessages.text("editor.welcome.check.title"),
                new EditorLevelCheckScreen(report, finding -> {
                    if (finding.hasLocation()) {
                        host.focusWorld(finding.jumpX(), finding.jumpY());
                        host.status(UiMessages.text("editor.welcome.check.jumped_status",
                                Map.of("issue", finding.title())));
                    }
                }));
    }

    /** What is done most often comes first: keeping the level, sharing it, what goes into it, and only then other levels. */
    public void openMenu() {
        host.finishPendingEdits();
        var actions = new ArrayList<EditorProjectMenu.Action>();
        var importLevel = action(UiMessages.text("editor.editor_project_workspace.import_exported_level_y9qo8i"), UiMessages.text("editor.menu.editor_project_workspace.bring_back_a_level_exported_from_the_editor"), () -> beforeReplace(this::chooseImportGame));
        if (document != null) {
            boolean shareable = document.nativeSource() == null;
            actions.add(action(UiMessages.text("editor.editor_project_workspace.save_project_1tfh0gm"), UiMessages.text("editor.menu.editor_project_workspace.write_changes_to_the_project_file"), this::save));
            actions.add(action(UiMessages.text("editor.editor_project_workspace.save_project_as_1nvrvuk"), UiMessages.text("editor.menu.editor_project_workspace.save_to_a_new_file_and_keep_editing_it"), this::saveAs));
            if (shareable) {
                actions.add(action(UiMessages.text("share.menu.command"), UiMessages.text("share.menu.command_note"), this::shareLevel));
                actions.add(action(UiMessages.text("share.menu.music_command"), UiMessages.text("share.menu.music_note"), this::levelMusic));
                actions.add(action(UiMessages.text("share.effects.title"), UiMessages.text("share.effects.note"), shareFlow::openSoundEffects));
                actions.add(action(UiMessages.text("share.menu.bundle_command"), UiMessages.text("share.menu.bundle_note"), this::shareBundle));
            }
            actions.add(action(UiMessages.text("editor.editor_project_workspace.level_properties_j6i9nz"), UiMessages.text("editor.menu.editor_project_workspace.name_start_position_and_camera_limits"), this::properties));
            actions.add(action(UiMessages.text("editor.editor_project_workspace.resize_level_qdn41k"), UiMessages.text("editor.menu.editor_project_workspace.width_and_height_in_blocks_undo_restores_it"), this::resize));
            actions.add(action(UiMessages.text("editor.editor_project_workspace.campaign_levels_jo1x7j"), UiMessages.text("editor.menu.editor_project_workspace.order_the_levels_a_campaign_plays"), this::campaign));
            actions.add(action(UiMessages.text("editor.editor_project_workspace.export_playable_campaign_e6xafq"), UiMessages.text("editor.menu.editor_project_workspace.validate_and_package_the_campaign_as_a_mod_jar"), this::exportCampaign));
            if (shareable) actions.add(action(UiMessages.text("editor.editor_project_workspace.export_level_zarsqg"),
                    UiMessages.text("editor.menu.editor_project_workspace.validate_and_write_a_playable_level_folder"), this::export));
            else actions.add(action(UiMessages.text("editor.project.export_native"),
                    UiMessages.text("editor.project.export_native_description"), this::export));
            actions.add(action(UiMessages.text("editor.editor_project_workspace.import_art_1w396dk"), UiMessages.text("editor.menu.editor_project_workspace.add_tiles_from_a_png_and_sheet_yaml"), this::importArtForm));
            actions.add(importLevel);
        }
        actions.add(action(UiMessages.text("editor.welcome.new.title"), UiMessages.text("editor.menu.editor_project_workspace.choose_a_game_zone_and_act_to_start_from"), () -> beforeReplace(this::openNewProjectWizard)));
        actions.add(action(UiMessages.text("editor.editor_project_workspace.open_project_10m6ezn"), UiMessages.text("editor.menu.editor_project_workspace.load_a_saved_ogfproject_file"), () -> beforeReplace(() -> openProjectForm(null))));
        if (document == null) actions.add(importLevel);
        if (document == null && host.nativeLayoutAvailable())
            actions.add(action(UiMessages.text("editor.editor_project_workspace.clone_native_layout_as_project_1yhjycb"), UiMessages.text("editor.menu.editor_project_workspace.copy_the_level_on_screen_into_a_new_project"), () -> io(host::cloneNativeLayout)));
        if (document != null) {
            actions.add(action(UiMessages.text("editor.editor_project_workspace.clone_this_layout_1r5xy89"), UiMessages.text("editor.menu.editor_project_workspace.start_a_new_project_from_a_copy_of_this_one"), () -> beforeReplace(this::cloneCurrent)));
            actions.add(action(UiMessages.text("editor.editor_project_workspace.close_project_qnwtld"), UiMessages.text("editor.menu.editor_project_workspace.asks_to_save_unsaved_changes_first"), this::requestClose));
        }
        menu.showActions(UiMessages.text("editor.editor_project_workspace.editor_projects_stvulp"), actions);
        if (document != null) menu.setSubtitle((document.isModified() ? String.valueOf((String.valueOf((UiMessages.text("editor.editor_project_workspace.unsaved_changes_8hklc1", Map.of("value0", String.valueOf(document.metadata().name()))))))) : String.valueOf((String.valueOf((UiMessages.text("editor.editor_project_workspace.saved_1xvuzx3", Map.of("value0", String.valueOf(document.metadata().name())))))))));
    }

    /** What became of the level on screen when a project was asked for. */
    public enum Adoption { NONE, COPIED, TRIMMED, FRESH }

    /** Set while a project that must be playable at once is being made; it is told what became of the level. */
    private Consumer<Adoption> adopting;

    /**
     * Makes a project from the level on screen straight away, ready to be played. Objects that need the
     * original stage around them are left out. A level that only works as its game built it, such as one
     * with Sonic 1 loops, becomes a fresh one in its style. A creator who has changed the level since it was
     * last saved is asked first whenever something of it stays behind. {@code made} hears what became of the
     * level, or nothing when the creator goes back to it.
     */
    public void adoptLevelOnScreen(Consumer<Adoption> made) {
        if (document != null || !host.nativeLayoutAvailable()) { made.accept(Adoption.NONE); return; }
        adopting = made;
        try { io(host::cloneNativeLayout); }
        finally { adopting = null; }
    }

    private void adoptPlayable(GameModule module, Level level, int zone, int act, Consumer<Adoption> made) throws IOException {
        String name = adoptedName(module, zone, act);
        var result = EditorStarterTemplates.buildPlayableStockCopy(module, level, zone, act, host.sourceFingerprint(), name);
        var adoption = switch (result.outcome()) {
            case COPIED -> Adoption.COPIED;
            case TRIMMED -> Adoption.TRIMMED;
            case FRESH -> Adoption.FRESH;
        };
        Runnable adopt = () -> io(() -> { adoptCopy(module, zone, act, result.document()); made.accept(adoption); });
        // Only a whole copy has every change to the level in it. What stays behind may be the creator's own.
        if (adoption == Adoption.COPIED || !host.nativeLayoutModified()) { adopt.run(); return; }
        beforeReplace(adopt);
        menu.setSubtitle(adoption == Adoption.TRIMMED ? UiMessages.text("editor.welcome.template.trimmed_copy_note")
                : UiMessages.text("editor.welcome.stock_copy.fresh_subtitle", Map.of("stage", name)));
    }

    private static String adoptedName(GameModule module, int zone, int act) {
        return UiMessages.text("editor.project.zone_act", Map.of("zone", module.getZoneRegistry().getZoneName(zone), "act", act + 1));
    }

    /** Explicitly copies a compatible loaded layout into a portable authored project. */
    public void adoptLoadedLevel(GameModule module, Level level, int zone, int act) throws IOException {
        if (adopting == null) adoptCopy(module, zone, act, copy(module, level, zone, act));
        else adoptPlayable(module, level, zone, act, adopting);
    }

    private void adoptCopy(GameModule module, int zone, int act, EditorProjectDocument copy) throws IOException {
        // The level on screen may have been changed already; the pieces are read from the ROM.
        if (!taught(copy) && !ZoneLessons.places(module, zone, act).isEmpty()) {
            host.selectGame(module.getGameId());
            loadLibrary(module, zone, act);
        }
        replaceDocument(copy);
    }

    private EditorProjectDocument copy(GameModule module, Level level, int zone, int act) throws IOException {
        // First native entry uses complete ROM libraries; reopening authored data preserves its pixels.
        if (!(level instanceof com.openggf.game.internal.NativeProjectLevel) && !(level instanceof com.openggf.level.MutableLevel) && !(level instanceof EditorProjectLevel))
            level = com.openggf.level.LevelObjectArt.authoringLibrary(level, module.getObjectArtProvider());
        var zones = module.getZoneRegistry();
        int[] start = level instanceof com.openggf.game.internal.NativeProjectLevel nativeLevel
                ? nativeLevel.nativeProjectStart() : zones.getStartPosition(zone, act);
        ModObjectZoneSet family = module.getGameId() == GameId.S3K
                ? ModObjectZoneSet.valueOf((level instanceof Sonic3kLevel nativeLevel
                        ? nativeLevel.getObjectZoneSet() : S3kZoneSet.forZone(level.getZoneIndex())).name()) : null;
        var metadata = new EditorProjectMetadata(module.getGameId(), adoptedName(module, zone, act),
                zone, act, host.sourceFingerprint(), start[0], start[1], level.getMinX(), level.getMaxX(),
                level.getMinY(), level.getMaxY(), exportMusic(zones.getMusicReference(zone, act)), family,
                SourceStages.settings(module, level, zone, act, true));
        var imported = EditorProjectDocument.cloneLevel(metadata, level);
        imported.setCreations(com.openggf.level.LevelCreations.library(level));
        imported.setLooks(com.openggf.level.LevelCreations.looks(level));
        return imported;
    }

    private void cloneCurrent() {
        var source = requireDocument();
        menu.showForm(UiMessages.text("editor.editor_project_workspace.clone_layout_1kiocj1"), List.of(text("name", UiMessages.text("editor.editor_project_workspace.name_1fvl7"), source.metadata().name() + " Copy")),
                UiMessages.text("editor.editor_project_workspace.create_copy_ig7fuh"), values -> io(() -> replaceDocument(source.duplicate(
                        source.metadata().withName(values.get("name"))))));
    }

    /** {@code onBack}: the page to return to without a file, or null to close. */
    private void openProjectForm(Runnable onBack) {
        menu.showForm(UiMessages.text("editor.editor_project_workspace.open_editor_project_ewokws"), List.of(path("path", UiMessages.text("editor.editor_project_workspace.project_mexp15"), "projects/")), UiMessages.text("editor.editor_project_workspace.open_1gtii"), values ->
                openSavedProjectWithRecoveryCheck(Path.of(values.get("path")), () -> openProjectForm(onBack), false));
        menu.setFileChoice("path", FileDialogs.Kind.OPEN, UiMessages.text("editor.desktop.files.projects"), "ogfproject");
        menu.onBack(onBack);
        menu.chooseNow("path");
    }

    /** Opens an already validated import through the same unsaved-document barrier as the project menu. */
    public void openProject(EditorProjectDocument candidate) {
        Objects.requireNonNull(candidate, "candidate");
        beforeReplace(() -> io(() -> publishProject(candidate)));
    }

    /** Resolves the verified source only after the editor can replace the current project. */
    public void openNativeProject(NativeEditorProjectPackage candidate) {
        Objects.requireNonNull(candidate, "candidate");
        beforeReplace(() -> io(() -> {
            var module = host.selectGame(candidate.metadata().gameId());
            var nativeHost = requireNativeProjectHost(module);
            var target = nativeHost.target(candidate.source());
            var metadata = candidate.metadata();
            if (target.zone() != metadata.sourceZone() || target.act() != metadata.sourceAct())
                throw new IOException("Native project stage coordinates disagree with its source");
            var document = candidate.materialize(nativeHost.preview(candidate.source()));
            document.requireObjectPreviewLibrary();
            publishProject(document, module);
        }));
    }

    private static NativeProjectHost requireNativeProjectHost(GameModule module) throws IOException {
        var nativeHost = module.getGameService(NativeProjectHost.class);
        if (nativeHost == null) throw new IOException("The selected game cannot load a native editor project");
        return nativeHost;
    }

    private void publishProject(EditorProjectDocument candidate) throws IOException {
        publishProject(candidate, host.selectGame(candidate.metadata().gameId()));
    }

    private void publishProject(EditorProjectDocument candidate, GameModule module) throws IOException {
        // Deserialization marks missing presentation art; a prepared document can also have a save path.
        if (candidate.needsObjectPreviewLibrary()) {
            Level library = com.openggf.level.LevelObjectArt.authoringLibrary(loadLibrary(module, candidate.metadata().sourceZone(), candidate.metadata().sourceAct()), module.getObjectArtProvider());
            candidate.attachObjectPreviewLibrary(library);
        }
        replaceDocument(candidate);
        // The hub and the saved versions are pages of their own; forms and lists close by themselves.
        if (menu.customPage() != null) menu.close();
        host.status(safety.isOpenElsewhere(candidate.path()) ? UiMessages.text("editor.welcome.save.open_elsewhere") : (candidate.path() == null ? UiMessages.text("editor.editor_project_workspace.opened_17wjsre", Map.of("value0", String.valueOf((candidate.metadata().name())))) : UiMessages.text("editor.editor_project_workspace.opened_17wjsre", Map.of("value0", String.valueOf((candidate.path()))))));
    }

    /** Parsed assets are self-contained; no archive or input file survives this handoff. */
    public void importLevel(ModLevelDefinition parsed, GameId game) {
        Objects.requireNonNull(parsed, "parsed");
        Objects.requireNonNull(game, "game");
        beforeReplace(() -> io(() -> publishImportedLevel(parsed, game)));
    }

    private void publishImportedLevel(ModLevelDefinition parsed, GameId game) throws IOException {
        var module = host.selectGame(game);
        var data = ModZoneLoader.prepareHostData(parsed);
        module.getModZoneAdapter().validate("openggf-editor", data);
        Level level = module.getModZoneAdapter().load("openggf-editor", data);
        var music = parsed.music() instanceof ModLevelDefinition.StockMusic stock
                ? new FullLevelExporter.ExportMusic.Stock(stock.stockId())
                : new FullLevelExporter.ExportMusic.Track(
                        ((ModLevelDefinition.TrackMusic) parsed.music()).trackKey().modId(),
                        ((ModLevelDefinition.TrackMusic) parsed.music()).trackKey().localName());
        var metadata = new EditorProjectMetadata(game, parsed.zoneName(), 0, 0, host.sourceFingerprint(),
                parsed.start().x(), parsed.start().y(), parsed.bounds().minX(), parsed.bounds().maxX(),
                parsed.bounds().minY(), parsed.bounds().maxY(), music,
                parsed.hostMetadata().map(m -> m.objectZoneSet()).orElse(null), parsed.settings());
        var imported = EditorProjectDocument.cloneLevel(metadata, level);
        imported.setCreations(com.openggf.level.LevelCreations.library(level));
        imported.setLooks(com.openggf.level.LevelCreations.looks(level));
        // Its art came with it, whatever act it is filed under.
        lessons = null;
        replaceDocument(imported);
        host.status(UiMessages.text("editor.editor_project_workspace.imported_save_it_as_a_new_editor_project_15lojpa", Map.of("value0", String.valueOf(parsed.zoneName()))));
    }

    private void chooseImportGame() {
        menu.showActions(UiMessages.text("editor.editor_project_workspace.choose_import_host_1nfbgt6"), List.of(action(UiMessages.text("editor.editor_project_workspace.sonic_1_1t0f5st"), () -> importForm(GameId.S1)),
                action(UiMessages.text("editor.editor_project_workspace.sonic_2_1t0f5su"), () -> importForm(GameId.S2)), action(UiMessages.text("editor.editor_project_workspace.sonic_3_knuckles_138eayj"), () -> importForm(GameId.S3K))));
    }

    private void importForm(GameId game) {
        menu.showForm(UiMessages.text("editor.editor_project_workspace.import_exported_level_y9qo8i"), List.of(path("path", UiMessages.text("editor.editor_project_workspace.level_directory_level_json_1fjlnea"), "exports/editor/")),
                UiMessages.text("editor.editor_project_workspace.import_10a9v45"), values -> io(() -> {
                    Path supplied = Path.of(values.get("path")).toAbsolutePath().normalize();
                    Path root = Files.isDirectory(supplied) ? supplied : supplied.getParent();
                    String entry = Files.isDirectory(supplied) ? "level.json" : supplied.getFileName().toString();
                    try (var assets = ModAssetRoot.directory(root.getParent(), root, ModInputLimits.production(), DirectoryAccess.DEVELOPMENT)) {
                        var parsed = ModLevelDefinitionParser.read(assets, new BakedLevelRef(entry));
                        publishImportedLevel(parsed, game);
                    }
                    host.status(UiMessages.text("editor.editor_project_workspace.imported_save_it_as_a_new_editor_project_15lojpa", Map.of("value0", String.valueOf(supplied))));
                }));
        menu.setFileChoice("path", FileDialogs.Kind.OPEN, "", "json");
        menu.chooseNow("path");
    }

    private boolean taught(EditorProjectDocument project) { return lessons != null && lessons.about(project); }

    private void replaceDocument(EditorProjectDocument candidate) throws IOException {
        host.finishPendingEdits();
        if (document != candidate) playtestTrail.clear();
        if (!taught(candidate)) lessons = null;
        host.showDocument(candidate);
        if (document != null && !candidate.continues(document)) safety.leave(document);
        document = candidate;
        safety.keepOnly(candidate.path());
    }

    /** Whether a save goes to the file this is in. One that is known to be open in another editor is left to that one. */
    private boolean hasOwnFile(EditorProjectDocument current) {
        return current.path() != null && !safety.isOpenElsewhere(current.path());
    }

    /** Shows a rebuilt copy of the open level as one undo step. The level it replaces keeps its own steps. */
    private void replaceUndoably(EditorProjectDocument before, EditorProjectDocument after) {
        host.execute(new EditorCommand() {
            @Override public void apply() { show(before, after); }
            @Override public void undo() { show(after, before); }
            private void show(EditorProjectDocument from, EditorProjectDocument to) {
                to.carryFrom(from);
                io(() -> replaceDocument(to));
            }
        });
    }

    public void save() { saveThen(() -> {}); }

    /** {@code next} runs once the work is in a file, which can be after the creator has chosen one. */
    private void saveThen(Runnable next) {
        host.finishPendingEdits();
        var current = requireDocument();
        if (hasOwnFile(current)) persist(current.path(), current, current.revision(), next);
        else if (current.path() == null && current.originPath() != null && !safety.isOpenElsewhere(current.originPath())) promptRecoveredSave(current, next);
        else saveAsThen(next);
    }

    private void promptRecoveredSave(EditorProjectDocument current, Runnable next) {
        Path origin = current.originPath();
        String fileName = origin.getFileName().toString(), asked = revision(origin);
        menu.showActions(UiMessages.text("editor.welcome.save.recovered_title"), List.of(
                action(UiMessages.text("editor.welcome.save.overwrite_original"),
                        UiMessages.text("editor.welcome.save.overwrite_original_note", Map.of("file", fileName)),
                        () -> persist(origin, current, asked, next)),
                saveNew(next)));
        menu.setSubtitle(UiMessages.text("editor.welcome.save.recovered_subtitle", Map.of("file", fileName)));
    }

    private EditorProjectMenu.Action saveNew(Runnable next) {
        return action(UiMessages.text("editor.welcome.save.save_new"), UiMessages.text("editor.welcome.save.save_new_note"), () -> saveAsThen(next));
    }

    /** The file is not what the creator last saw of it, so it stays as it is and so does the work that is open. */
    private void promptChanged(ProjectChangedException changed, Path file, EditorProjectDocument current, Runnable next) {
        if (!current.ownsFile(file)) { promptReplace(file, current, next); return; }
        menu.showActions(UiMessages.text("editor.welcome.save.changed_title"), List.of(saveNew(next),
                action(UiMessages.text("editor.welcome.save.open_changed"), UiMessages.text("editor.menu.editor_project_workspace.your_unsaved_changes_are_lost"),
                        () -> openSavedProjectDirectly(file, true))));
        menu.setSubtitle(changed.getMessage());
    }

    private void promptReplace(Path target, EditorProjectDocument current, Runnable next) {
        String asked = revision(target);
        menu.showActions(UiMessages.text("editor.editor_project_workspace.replace_existing_project_1euwzan"), List.of(action(UiMessages.text("editor.editor_project_workspace.choose_another_path_160r4a3"), UiMessages.text("editor.menu.editor_project_workspace.keep_the_existing_file"), () -> saveAsThen(next)),
                action(UiMessages.text("editor.editor_project_workspace.replace_this_file_1t15oaa"), UiMessages.text("editor.menu.editor_project_workspace.overwrites_the_existing_file"), () -> persist(target, current, asked, next))));
        menu.setSubtitle(target.toString());
    }

    /** What a creator who is asked about {@code file} says yes or no to. */
    static String revision(Path file) {
        try { return EditorProjectStore.revision(file); }
        catch (IOException unreadable) { return null; }
    }

    public void saveAs() { saveAsThen(() -> {}); }

    private void saveAsThen(Runnable next) {
        host.finishPendingEdits();
        var current = requireDocument();
        String initial;
        if (hasOwnFile(current)) {
            initial = current.path().toString();
        } else if (current.originPath() != null && current.originPath().getParent() != null) {
            initial = ProjectHubIndex.uniqueProjectPath(current.originPath().getParent(), ProjectHubIndex.fileStem(current.metadata().name())).toString();
        } else {
            Path free = hubIndex.suggestProjectPath(current.metadata().name()), here = Path.of("").toAbsolutePath();
            initial = (free.startsWith(here) ? here.relativize(free) : free).toString();
        }
        menu.showForm(UiMessages.text("editor.editor_project_workspace.save_project_as_1nvrvuk"), List.of(path("path", UiMessages.text("editor.editor_project_workspace.project_file_hacc3n"), initial)), UiMessages.text("editor.editor_project_workspace.save_1j2ql"), values -> {
            Path target = projectPath(values.get("path"));
            String replacing = current.ownsFile(target) ? current.revision() : menu.agreedRevision(target);
            if (Files.exists(target) && replacing == null) promptReplace(target, current, next);
            else persist(target, current, replacing, next);
        });
        menu.setFileChoice("path", FileDialogs.Kind.SAVE, UiMessages.text("editor.desktop.files.projects"), "ogfproject");
        menu.chooseNow("path");
    }

    private void persist(Path path, EditorProjectDocument current, String replacing, Runnable next) {
        welcomeIo("editor.welcome.error.save_failed", () -> {
            try { saveDocumentFile(path, current, replacing); }
            catch (ProjectChangedException changed) {
                promptChanged(changed, path, current, next);
                return;
            }
            tour.recordProjectSaved();
            String tourDone = tour.consumeCompletionToast();
            host.status(tourDone != null ? tourDone
                    : UiMessages.text("editor.editor_project_workspace.saved_1lyob3w", Map.of("value0", String.valueOf(path))));
            next.run();
        });
    }

    /**
     * Canonical save routine shared by Save, Save As, and Export Campaign: backs up any previous
     * saved version, saves the project, updates the hub index/thumbnail and clears this session's
     * recovery slot. A file that holds anything but {@code replacing}, or that is known to be open in another
     * editor, stays as it is.
     */
    private void saveDocumentFile(Path target, EditorProjectDocument current, String replacing) throws IOException {
        Path normalized = target.toAbsolutePath().normalize();
        if (!safety.claim(normalized)) throw new IllegalStateException(UiMessages.text("editor.welcome.save.open_elsewhere"));
        try {
            EditorProjectStore.requireUnchanged(normalized, replacing);
            safety.backupBeforeOverwrite(normalized, currentObjectPalette());
            store.save(normalized, current, replacing);
        } finally { safety.keepOnly(current.path()); }
        hubIndex.recordSaved(current, normalized, currentObjectPalette());
        safety.clearRecoveryFor(current);
    }

    private void saveOwnFile(EditorProjectDocument current) throws IOException {
        saveDocumentFile(Objects.requireNonNull(current.path(), "Project path"), current, current.revision());
    }

    public void properties() {
        var current = requireDocument();
        var m = current.metadata();
        var fields = new ArrayList<>(List.of(text("name", UiMessages.text("editor.editor_project_workspace.name_1fvl7"), m.name()), integer("x", UiMessages.text("editor.editor_project_workspace.start_x_1v6o1kq"), m.startX()),
                integer("y", UiMessages.text("editor.editor_project_workspace.start_y_1v6o1kr"), m.startY()), integer("minX", UiMessages.text("editor.editor_project_workspace.camera_minimum_x_1tjagmj"), m.minX()), integer("maxX", UiMessages.text("editor.editor_project_workspace.camera_maximum_x_1grdkcd"), m.maxX()),
                integer("minY", UiMessages.text("editor.editor_project_workspace.camera_minimum_y_1tjagmk"), m.minY()), integer("maxY", UiMessages.text("editor.editor_project_workspace.camera_maximum_y_1grdkce"), m.maxY()),
                text("music", UiMessages.text("editor.editor_project_workspace.music_stock_id_or_owner_key_x49fgx"), musicText(m.music()))));
        if (m.gameId() == GameId.S3K) fields.add(text("family", UiMessages.text("editor.editor_project_workspace.object_family_s3kl_or_skl_1w9763"), m.objectZoneSet().name()));
        menu.showForm(UiMessages.text("editor.editor_project_workspace.level_properties_j6i9nz"), fields, UiMessages.text("editor.editor_project_workspace.apply_properties_42s405"), values -> io(() -> {
            var replacement = new EditorProjectMetadata(m.gameId(), values.get("name"), m.sourceZone(), m.sourceAct(), m.sourceFingerprint(),
                    number(values, "x"), number(values, "y"), number(values, "minX"), number(values, "maxX"),
                    number(values, "minY"), number(values, "maxY"), parseMusic(values.get("music")),
                    m.gameId() == GameId.S3K ? ModObjectZoneSet.valueOf(values.get("family").strip().toUpperCase(java.util.Locale.ROOT)) : null, m.settings(), m.campaign());
            host.execute(new EditorCommand() {
                @Override public void apply() { changeMetadata(current, replacement); }
                @Override public void undo() { changeMetadata(current, m); }
            });
            host.status(UiMessages.text("editor.editor_project_workspace.properties_applied_1h5chq"));
        }));
        menu.setSubtitle(UiMessages.text("editor.editor_project_workspace.bounds_limit_the_camera_keep_terrain_through_the_final_jiwqbu"));
    }

    public void resize() {
        var current = requireDocument();
        menu.showForm(UiMessages.text("editor.editor_project_workspace.resize_level_qdn41k"), List.of(integer("width", UiMessages.text("editor.editor_project_workspace.width_in_blocks_1693i07"), current.level().getMap().getWidth()),
                integer("height", UiMessages.text("editor.editor_project_workspace.height_in_blocks_pvahc8"), current.level().getMap().getHeight()),
                text("crop", UiMessages.text("editor.editor_project_workspace.allow_cropping_yes_no_rgb160"), "no")), UiMessages.text("editor.editor_project_workspace.resize_level_qdn41k"), values -> io(() -> {
            String crop = values.get("crop").strip().toLowerCase(java.util.Locale.ROOT);
            if (!crop.equals("yes") && !crop.equals("no")) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_workspace.crop_must_be_yes_or_no_3q8jf3"));
            int width = number(values, "width");
            int height = number(values, "height");
            if (current.nativeSource() != null) {
                requireNativeProjectHost(host.currentModule()).preview(current.nativeSource())
                        .validateProjectDimensions(width, height);
            }
            var candidate = current.copyForReplacement();
            candidate.resize(width, height, crop.equals("yes"));
            replaceUndoably(current, candidate);
            host.status(UiMessages.text("editor.editor_project_workspace.level_resized"));
        }));
    }

    public void playtest(boolean fromCursor) {
        host.finishPendingEdits();
        var current = requireDocument();
        safety.autosaveBeforePlaytest(current, System.identityHashCode(current.level()), System.currentTimeMillis(), currentObjectPalette());
        playtestTrail.beginRun();
        io(() -> {
            host.playtest(current, fromCursor);
            tour.recordPlaytestStarted();
        });
    }

    public void export() {
        host.finishPendingEdits();
        var current = requireDocument();
        if (current.nativeSource() != null) {
            exportNativeProject(current);
            return;
        }
        menu.showForm(UiMessages.text("editor.editor_project_workspace.export_playable_level_11k1um6"), List.of(path("path", UiMessages.text("editor.editor_project_workspace.new_export_directory_1fpj4pt"), "exports/editor/"
                + current.metadata().gameId().code() + "/" + ProjectHubIndex.fileStem(current.metadata().name()))), UiMessages.text("editor.editor_project_workspace.validate_and_export_1cta3wn"), values -> io(() -> {
            GameModule module = host.currentModule();
            var m = current.metadata();
            var exporter = new FullLevelExporter(new ModLevelExportStagingValidator(module));
            var result = exporter.export(current.level(), EditorProjectRuntimeModule.request(current,
                    Path.of(values.get("path")), m.startX(), m.startY()));
            recordLevelShared();
            host.status(UiMessages.text("editor.editor_project_workspace.exported_6a0trk", Map.of("value0", String.valueOf(result.directory()))));
        }));
        menu.setNewFolderChoice("path", ProjectHubIndex.fileStem(current.metadata().name()));
        menu.chooseNow("path");
    }

    private void exportNativeProject(EditorProjectDocument current) {
        String suggestion = "exports/editor/" + current.metadata().gameId().code() + "/" + ProjectHubIndex.fileStem(current.metadata().name()) + ".zip";
        menu.showForm(UiMessages.text("editor.project.export_native"), List.of(path("path",
                UiMessages.text("editor.project.export_native_destination"), suggestion)),
                UiMessages.text("editor.editor_project_workspace.validate_and_export_1cta3wn"), values -> io(() -> {
            var source = requireNativeProjectHost(host.currentModule()).preview(current.nativeSource());
            Path destination = NativeEditorProjectPackage.export(Path.of(values.get("path")), current, source);
            recordLevelShared();
            host.status(UiMessages.text("editor.editor_project_workspace.exported_6a0trk",
                    Map.of("value0", destination.toString())));
        }));
        menu.setFileChoice("path", FileDialogs.Kind.SAVE, "", "zip");
        menu.chooseNow("path");
    }

    public void applyCampaign(EditorProjectDocument expected, EditorCampaign value) {
        var current = requireDocument();
        if (current != expected) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.the_edited_project_changed_101xm5h"));
        var before = current.metadata(); var after = before.withCampaign(value);
        if (before.equals(after)) return;
        host.finishPendingEdits();
        host.execute(new EditorCommand() {
            @Override public void apply() { changeMetadata(current, after); }
            @Override public void undo() { changeMetadata(current, before); }
        });
    }

    public void campaign() {
        var current = requireDocument();
        var actions = new ArrayList<EditorProjectMenu.Action>();
        var paths = current.metadata().campaign().projectPaths();
        actions.add(action(UiMessages.text("editor.editor_project_workspace.add_level_to_sequence_1wfny2z"), () -> {
            menu.showForm(UiMessages.text("editor.editor_project_workspace.add_campaign_level_2sku7n"), List.of(
                    path("level", UiMessages.text("editor.editor_project_workspace.relative_project_path_kcm5j4"), current.path() == null ? "level.ogfproject" : current.path().getFileName().toString())),
                    UiMessages.text("editor.editor_project_workspace.append_level_75vry"), values -> {
                        var list = new ArrayList<>(paths); list.add(values.get("level"));
                        applyCampaign(current, new EditorCampaign(list)); campaign();
                    });
            if (current.path() == null) return;
            // Levels of a campaign are named from the folder of this project.
            menu.setFileChoiceFrom(current.path().toAbsolutePath().normalize().getParent(), "level",
                    UiMessages.text("editor.desktop.files.projects"), "ogfproject");
        }));
        for (int i = 0; i < paths.size(); i++) { int index = i;
            actions.add(action((i + 1) + ". " + paths.get(i), () -> campaignLevel(current, index)));
        }
        actions.add(action(UiMessages.text("editor.editor_project_workspace.export_playable_campaign_e6xafq"), this::exportCampaign));
        menu.showActions(UiMessages.text("editor.editor_project_workspace.campaign_levels_jo1x7j"), actions);
        menu.setSubtitle(UiMessages.text("editor.editor_project_workspace.ordered_relative_ogfproject_files_empty_uses_this_level_msz5rt"));
    }
    private void campaignLevel(EditorProjectDocument current, int index) {
        var paths = current.metadata().campaign().projectPaths();
        var actions = new ArrayList<EditorProjectMenu.Action>();
        if (index > 0) actions.add(action(UiMessages.text("editor.editor_project_workspace.move_earlier_zcsp3l"), () -> {
            var list = new ArrayList<>(paths); java.util.Collections.swap(list, index, index - 1);
            applyCampaign(current, new EditorCampaign(list)); campaign();
        }));
        if (index + 1 < paths.size()) actions.add(action(UiMessages.text("editor.editor_project_workspace.move_later_1hkzul9"), () -> {
            var list = new ArrayList<>(paths); java.util.Collections.swap(list, index, index + 1);
            applyCampaign(current, new EditorCampaign(list)); campaign();
        }));
        actions.add(action(UiMessages.text("editor.editor_project_workspace.remove_level_zcx3pk"), () -> {
            var list = new ArrayList<>(paths); list.remove(index);
            applyCampaign(current, new EditorCampaign(list)); campaign();
        }));
        menu.showActions(paths.get(index), actions);
    }
    public void shareLevel() {
        host.finishPendingEdits();
        var current = requireDocument();
        var shareReport = ShareLevelCheckBridge.unifiedCheck(current, host.currentModule()).forSharing();
        if (!shareReport.readyToShare()) {
            showLevelCheckReport(shareReport);
            return;
        }
        shareFlow.openShareLevel();
    }
    public void shareBundle() {
        var current = requireDocument();
        if (!hasOwnFile(current)) { saveAsThen(shareFlow::openShareBundle); return; }
        shareFlow.openShareBundle();
    }
    public void levelMusic() { shareFlow.openLevelMusic(); }
    public void openDroppedMusic(Path audioFile) { shareFlow.openDroppedMusic(audioFile); }

    /** Updates the level's selected music and attached project media as one undoable command. */
    public void applyMusicAndMedia(EditorProjectDocument expected,
                                   FullLevelExporter.ExportMusic music,
                                   EditorProjectMedia media) {
        var current = requireDocument();
        if (current != expected) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.the_edited_project_changed_101xm5h"));
        var previousMeta = current.metadata();
        var nextMeta = previousMeta.withMusic(Objects.requireNonNull(music, "music"));
        var previousMedia = current.media();
        var nextMedia = Objects.requireNonNull(media, "media");
        if (previousMeta.equals(nextMeta) && previousMedia.equals(nextMedia)) return;
        host.finishPendingEdits();
        host.execute(new EditorCommand() {
            @Override public void apply() { current.setMedia(nextMedia); changeMetadata(current, nextMeta); }
            @Override public void undo() { current.setMedia(previousMedia); changeMetadata(current, previousMeta); }
        });
    }

    public void exportCampaign() {
        host.finishPendingEdits();
        var current = requireDocument();
        if (!hasOwnFile(current)) { saveAsThen(this::exportCampaign); return; }
        menu.showForm(UiMessages.text("editor.editor_project_workspace.export_playable_campaign_e6xafq"), List.of(
                path("path", UiMessages.text("editor.editor_project_workspace.new_mod_jar_1uhiq0t"), "exports/" + ProjectHubIndex.fileStem(current.metadata().name()) + ".jar"),
                text("id", UiMessages.text("editor.editor_project_workspace.mod_id_127amft"), "editor-" + com.openggf.editor.share.LevelShareService.sanitiseLocalKey(current.metadata().name())),
                text("name", UiMessages.text("editor.editor_project_workspace.campaign_title_31sodk"), current.metadata().name()),
                text("version", UiMessages.text("editor.editor_project_workspace.content_version_r9qwi9"), "1.0.0"), text("author", UiMessages.text("editor.editor_project_workspace.author_wmdne3"), "Level author")),
                UiMessages.text("editor.editor_project_workspace.save_and_export_campaign_p4kxww"), values -> io(() -> {
                    if (document != current) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.the_edited_project_changed_101xm5h"));
                    saveOwnFile(current);
                    var request = new EditorCampaignExportService.Request(Path.of(values.get("path")), values.get("id"),
                            values.get("name"), values.get("version"), values.get("author"), "campaign");
                    var result = new EditorCampaignExportService().export(current.metadata().campaign().resolve(current.path()), request, host.currentModule());
                    recordLevelShared();
                    host.status(UiMessages.text("editor.editor_project_workspace.exported_campaign_levels_to_jy6a7q", Map.of("value0", String.valueOf(result.levels()), "value1", String.valueOf(result.outputJar()))));
                }));
        menu.setSubtitle(UiMessages.text("editor.editor_project_workspace.other_projects_use_their_saved_state_every_level_must_u_i7hggm"));
        menu.setFileChoice("path", FileDialogs.Kind.SAVE, UiMessages.text("editor.desktop.files.shared"), "jar");
    }

    public void requestClose() { beforeReplace(this::closeNow); }

    private void closeNow() {
        var closing = document;
        host.closeDocument();
        safety.clearRecoveryFor(closing);
        safety.keepOnly(null);
        playtestTrail.clear();
        document = null;
        lessons = null;
    }

    /** Leaves the editor for the title after the unsaved-work prompt; Keep editing changes nothing. */
    public void requestExit() {
        beforeReplace(this::closeNow,
                UiMessages.text("editor.menu.exit.keep_editing"), UiMessages.text("editor.menu.exit.save_and_exit"),
                UiMessages.text("editor.menu.exit.exit_without_saving"));
    }

    /** Keep the document alive until the host actually tears down the application. */
    public void requestQuit(Runnable quit) {
        Objects.requireNonNull(quit, "quit");
        beforeReplace(quit, UiMessages.text("editor.editor_project_workspace.cancel_quit_mm1p1"), UiMessages.text("editor.editor_project_workspace.save_and_quit_13adesb"), UiMessages.text("editor.editor_project_workspace.quit_without_saving_roc6cj"));
    }

    private void beforeReplace(Runnable next) {
        beforeReplace(next, UiMessages.text("editor.editor_project_workspace.continue_editing_1v87oe7"), UiMessages.text("editor.editor_project_workspace.save_and_continue_1cnrwxf"), UiMessages.text("editor.editor_project_workspace.discard_changes_and_continue_12z0qjz"));
    }

    private void beforeReplace(Runnable next, String cancel, String save, String discard) {
        host.finishPendingEdits();
        if (document == null && host.nativeLayoutModified()) {
            menu.showActions(UiMessages.text("editor.editor_project_workspace.unsaved_native_edits_1n39tqq"), List.of(action(cancel, () -> {}),
                    action(save, () -> io(() -> { host.saveNativeLayout(); next.run(); })),
                    action(discard, UiMessages.text("editor.menu.editor_project_workspace.your_unsaved_layout_edits_are_lost"), next)));
            return;
        }
        if (document == null || !document.isModified()) { next.run(); return; }
        menu.showActions(UiMessages.text("editor.editor_project_workspace.unsaved_project_1jta9nr"), List.of(action(cancel, () -> {}),
                action(save, () -> saveThen(next)), action(discard, UiMessages.text("editor.menu.editor_project_workspace.your_unsaved_changes_are_lost"), next)));
        menu.setSubtitle(document.metadata().name());
    }

    private EditorProjectDocument requireDocument() {
        if (document == null) throw new IllegalStateException(UiMessages.text("editor.editor_project_workspace.open_or_create_a_project_first_19gay25"));
        return document;
    }

    private void changeMetadata(EditorProjectDocument current, EditorProjectMetadata replacement) {
        var previous = current.metadata();
        current.setMetadata(replacement);
        try { host.metadataChanged(current); }
        catch (RuntimeException failure) {
            current.setMetadata(previous);
            try { host.metadataChanged(current); }
            catch (RuntimeException restoreFailure) { failure.addSuppressed(restoreFailure); }
            throw failure;
        }
    }

    private static Path projectPath(String text) {
        if (text.isBlank()) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_workspace.choose_a_project_file_1pmo80b"));
        return Path.of(text.toLowerCase(java.util.Locale.ROOT).endsWith(".ogfproject") ? text : text + ".ogfproject").toAbsolutePath().normalize();
    }
    private static int number(Map<String, String> values, String key) {
        try { return Integer.parseInt(values.get(key).strip()); }
        catch (NumberFormatException failure) { throw new IllegalArgumentException(UiMessages.text("editor.editor_project_workspace.invalid_integer_for_1r56zj9", Map.of("value0", String.valueOf(key)))); }
    }
    private static FullLevelExporter.ExportMusic parseMusic(String text) {
        String[] key = text.strip().split(":", 2);
        if (key.length != 2) throw new IllegalArgumentException(UiMessages.text("editor.editor_project_workspace.music_must_be_stock_id_or_owner_key_wexeqj"));
        return key[0].equals("stock") ? new FullLevelExporter.ExportMusic.Stock(Integer.parseInt(key[1]))
                : new FullLevelExporter.ExportMusic.Track(key[0], key[1]);
    }
    private static String musicText(FullLevelExporter.ExportMusic music) {
        return music instanceof FullLevelExporter.ExportMusic.Stock stock ? "stock:" + stock.id()
                : ((FullLevelExporter.ExportMusic.Track) music).owner() + ":" + ((FullLevelExporter.ExportMusic.Track) music).localName();
    }
    private static FullLevelExporter.ExportMusic exportMusic(MusicReference music) {
        return music instanceof MusicReference.Stock stock ? new FullLevelExporter.ExportMusic.Stock(Math.max(0, stock.musicId()))
                : new FullLevelExporter.ExportMusic.Track(((MusicReference.Namespaced) music).owner(), ((MusicReference.Namespaced) music).localName());
    }
    private static EditorProjectMenu.Action action(String label, Runnable callback) { return new EditorProjectMenu.Action(label, callback); }
    private static EditorProjectMenu.Action action(String label, String note, Runnable callback) { return new EditorProjectMenu.Action(label, note, callback); }
    private static EditorProjectMenu.Field text(String key, String label, String value) { return new EditorProjectMenu.Field(key, label, value, MenuTextEditor.Mode.TEXT); }
    private static EditorProjectMenu.Field integer(String key, String label, int value) { return new EditorProjectMenu.Field(key, label, Integer.toString(value), MenuTextEditor.Mode.INTEGER); }
    private static EditorProjectMenu.Field path(String key, String label, String value) { return new EditorProjectMenu.Field(key, label, value, MenuTextEditor.Mode.PATH); }
    private static void io(IoAction action) {
        try { action.run(); }
        catch (IOException failure) { throw new IllegalStateException(failure.getMessage(), failure); }
    }

    private static final java.util.logging.Logger LOGGER =
            java.util.logging.Logger.getLogger(EditorProjectWorkspace.class.getName());

    /** Runs a welcome-lane I/O action, logging technical details and surfacing only catalogued copy. */
    private static void welcomeIo(String errorKey, IoAction action) {
        try { action.run(); }
        catch (IOException failure) {
            LOGGER.warning("Project workspace I/O failure (" + errorKey + "): " + failure.getMessage());
            throw new IllegalStateException(failure instanceof ShareUserMessages.UserFacingIOException ? failure.getMessage() : friendlyWelcomeError(errorKey), failure);
        }
    }

    private static void welcomeIo(String errorKey, java.util.function.Consumer<String> onError, IoAction action) {
        try { action.run(); }
        catch (IOException failure) {
            LOGGER.warning("Project workspace I/O failure (" + errorKey + "): " + failure.getMessage());
            onError.accept(ShareUserMessages.poseMessage(failure, friendlyWelcomeError(errorKey)));
        }
    }

    private static String friendlyWelcomeError(String errorKey) {
        return switch (errorKey) {
            case "editor.welcome.error.open_failed" -> UiMessages.text("editor.welcome.error.open_failed");
            case "editor.welcome.error.save_failed" -> UiMessages.text("editor.welcome.error.save_failed");
            case "editor.welcome.error.create_failed" -> UiMessages.text("editor.welcome.error.create_failed");
            case "editor.welcome.error.restore_failed" -> UiMessages.text("editor.welcome.error.restore_failed");
            case "editor.welcome.error.trash_failed" -> UiMessages.text("editor.welcome.error.trash_failed");
            default -> UiMessages.text("editor.welcome.error.rename_failed");
        };
    }
    @FunctionalInterface private interface IoAction { void run() throws IOException; }
}
