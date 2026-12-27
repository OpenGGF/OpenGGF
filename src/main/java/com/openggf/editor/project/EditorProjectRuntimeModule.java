package com.openggf.editor.project;

import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.MusicReference;
import com.openggf.game.ZoneKey;
import com.openggf.game.ZoneProgressionPlan;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.game.modzone.ModZoneRuntimeContribution;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.level.Level;
import com.openggf.level.LevelDescriptor;
import com.openggf.level.MutableLevel;
import com.openggf.mods.code.ModLevelExportStagingValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/** One immutable authored act; every load constructs fresh native gameplay data. */
public final class EditorProjectRuntimeModule extends DelegatingGameModule {
    private static final String OWNER = "openggf-editor";
    private static final ZoneKey KEY = ZoneKey.mod(OWNER, "project");
    public static final int LEVEL_INDEX = 0x400;
    public static final int DATA_ZONE_INDEX = 0x40;
    private final ModZoneLevelData data;
    private EditorProjectMetadata nativeMetadata;
    private com.openggf.game.internal.NativeProjectSource nativeSource;
    private Level nativeSnapshot;
    private int nativeStartX, nativeStartY;
    private com.openggf.game.internal.NativeProjectHost.Target nativeTarget;
    public int launchZone() { return nativeSource == null ? 0 : nativeTarget.zone(); }
    public int launchAct() { return nativeSource == null ? 0 : nativeTarget.act(); }
    private final ZoneRegistry zones;
    private final com.openggf.mods.code.AuthoredStageplayServices.Prepared scenes;

    public static EditorProjectRuntimeModule prepare(GameModule base, EditorProjectDocument document,
                                                     int spawnX, int spawnY) throws IOException {
        return prepare(base, document, spawnX, spawnY, false);
    }

    public static EditorProjectRuntimeModule prepare(GameModule base, EditorProjectDocument document,
                                                     int spawnX, int spawnY,
                                                     boolean useFallbackStockMusic) throws IOException {
        Objects.requireNonNull(base); Objects.requireNonNull(document);
        if (document.nativeSource() != null) {
            if (base.getGameId() != document.metadata().gameId()) throw new IOException("Project game does not match the active host");
            if (base.getGameService(com.openggf.game.internal.NativeProjectHost.class) == null)
                throw new IOException("This host cannot materialize native-source projects; flat substitution is forbidden");
            EditorProjectSpawnValidator.validateNative(document.level(), spawnX, spawnY);
            com.openggf.game.modzone.ModLevelSettingsValidation.validate(base, document.metadata().settings());
            return new EditorProjectRuntimeModule(base, document, spawnX, spawnY);
        }
        var metadata = document.metadata();
        if (base.getGameId() != metadata.gameId())
            throw new IOException("Project game does not match the active host");
        metadata.validateAgainst(document.level());
        com.openggf.game.modzone.ModLevelSettingsValidation.validate(base, metadata.settings());
        for (var object : document.level().getObjects()) {
            if (object.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.StageplayTrigger trigger && !trigger.blocking())
                throw new IOException("The public Stageplay player currently requires blocking playback");
            if (object.objectKey() != null && !base.createObjectRegistry().hasObjectKey(object.objectKey()))
                throw new IOException("Project requires unavailable object " + object.objectKey()
                        + ". Enable its dependency before playtesting; the saved object is retained.");
        }
        EditorProjectSpawnValidator.validate(document.level(), spawnX, spawnY);
        var request = request(document, com.openggf.platform.PlatformRuntime.storage().runtimePath("exports/editor/playtest"), spawnX, spawnY);
        var exporter = new FullLevelExporter(new ModLevelExportStagingValidator(base));
        ModZoneLevelData data = exporter.prepareHostData(MutableLevel.snapshot(document.snapshot()), request);
        base.getModZoneAdapter().validate(OWNER, data);
        var resources = document.level().getObjects().stream().map(com.openggf.level.objects.ObjectSpawn::authoredProperties)
                .filter(properties -> properties instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.StageplayTrigger)
                .map(properties -> ((com.openggf.level.objects.authored.AuthoredObjectProperties.StageplayTrigger)properties).resource()).distinct().toList();
        if (!resources.isEmpty() && document.assetDirectory() == null) throw new IOException("Save the project to resolve Stageplay resources");
        var scenes = resources.isEmpty() ? null : prepareScenes(document.assetDirectory(), metadata.gameId(), resources);
        return new EditorProjectRuntimeModule(base, metadata, data, spawnX, spawnY, scenes, useFallbackStockMusic);
    }

    /** Reads the scenes from a copy of just their own files; the project's folder may hold anything else. */
    private static com.openggf.mods.code.AuthoredStageplayServices.Prepared prepareScenes(Path folder, GameId game, List<String> scenes)
            throws IOException {
        Path copy = Files.createTempDirectory("openggf-scenes-").toRealPath();
        try {
            EditorCampaignResources.copy(folder, copy, scenes);
            return com.openggf.mods.code.AuthoredStageplayServices.prepareForEditor(copy, game.code(), scenes);
        } finally {
            try (var files = Files.walk(copy)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }

    public static FullLevelExporter.ExportRequest request(EditorProjectDocument document, Path output,
                                                           int startX, int startY) {
        if (document.nativeSource() != null)
            throw new IllegalArgumentException("Native-source projects cannot use flat level-directory export; retain the .ogfproject source contract");
        var m = document.metadata();
        return new FullLevelExporter.ExportRequest(output, m.name(), DATA_ZONE_INDEX, LEVEL_INDEX,
                startX, startY, m.music(), m.gameId(), m.objectZoneSet(), document.playSettings());
    }

    private EditorProjectRuntimeModule(GameModule base, EditorProjectDocument document, int x, int y) throws IOException {
        super(base, "editor-native-project");
        data = null; scenes = null;
        nativeMetadata = document.metadata(); nativeSource = document.nativeSource();
        nativeSnapshot = MutableLevel.snapshot(document.snapshot());
        nativeStartX = x; nativeStartY = y;
        nativeTarget = base.getGameService(com.openggf.game.internal.NativeProjectHost.class).target(nativeSource);
        zones = base.getZoneRegistry();
    }

    private EditorProjectRuntimeModule(GameModule base, EditorProjectMetadata metadata,
                                       ModZoneLevelData data, int startX, int startY,
                                       com.openggf.mods.code.AuthoredStageplayServices.Prepared scenes,
                                       boolean useFallbackStockMusic) {
        super(base, "editor-project");
        this.data = data;
        this.scenes = scenes;
        var descriptor = new ProjectAct(LEVEL_INDEX, startX, startY, metadata.name());
        var contribution = new ModZoneRuntimeContribution(OWNER, "project", data,
                base.getModZoneAdapter().runtimeProfile(OWNER, data));
        MusicReference music;
        if (metadata.music() instanceof FullLevelExporter.ExportMusic.Stock stock) {
            music = MusicReference.stock(stock.id());
        } else if (useFallbackStockMusic) {
            int srcZone = Math.clamp(metadata.sourceZone(), 0, base.getZoneRegistry().getZoneCount() - 1);
            int srcAct = Math.clamp(metadata.sourceAct(), 0, base.getZoneRegistry().getActCount(srcZone) - 1);
            music = base.getZoneRegistry().getMusicReference(srcZone, srcAct);
        } else {
            var track = (FullLevelExporter.ExportMusic.Track) metadata.music();
            music = MusicReference.namespaced(track.owner(), track.localName());
        }
        zones = new ZoneRegistry() {
            @Override public int getZoneCount() { return 1; }
            @Override public int getActCount(int zone) { check(zone, 0); return 1; }
            @Override public String getZoneName(int zone) { check(zone, 0); return metadata.name(); }
            @Override public int[] getStartPosition(int zone, int act) { check(zone, act); return new int[]{startX, startY}; }
            @Override public List<LevelDescriptor> getLevelDataForZone(int zone) {
                return zone == 0 ? List.of(descriptor) : List.of();
            }
            @Override public List<List<LevelDescriptor>> getAllZones() { return List.of(List.of(descriptor)); }
            @Override public int getMusicId(int zone, int act) {
                check(zone, act); return music instanceof MusicReference.Stock stock ? stock.musicId() : -1;
            }
            @Override public MusicReference getMusicReference(int zone, int act) { check(zone, act); return music; }
            @Override public ZoneKey zoneKey(int zone) { check(zone, 0); return KEY; }
            @Override public OptionalInt resolveZoneKey(ZoneKey key) { return KEY.equals(key) ? OptionalInt.of(0) : OptionalInt.empty(); }
            @Override public ModZoneRuntimeContribution modZoneRuntimeContribution(int index) {
                return index == LEVEL_INDEX ? contribution : null;
            }
            @Override public ZoneProgressionPlan.ZoneTopology progressionTopology() {
                return ZoneProgressionPlan.ZoneTopology.of(List.of(new ZoneProgressionPlan.ZoneMetadata(
                        1, ZoneProgressionPlan.Completion.TERMINAL)));
            }
            private void check(int zone, int act) {
                if (zone != 0 || act != 0) throw new IllegalArgumentException("An editor playtest owns exactly one act");
            }
        };
    }

    /** Session-local required team; no configuration or durable save is rewritten. */
    public com.openggf.game.save.SaveSessionContext launchContext() {
        var team = data == null ? nativeMetadata.settings().team() : data.settings().team();
        return team == null ? null : com.openggf.game.save.SaveSessionContext.noSave(getGameId().code(),
                new com.openggf.game.save.SelectedTeam(team.main().persisted(),
                        team.sidekicks().stream().map(com.openggf.game.CharacterKey::persisted).toList()), 0, 0);
    }

    @Override public <T> T getGameService(Class<T> type) {
        return scenes != null && type == com.openggf.level.objects.authored.AuthoredStageplayService.class
                ? type.cast(scenes.service()) : super.getGameService(type);
    }
    @Override public com.openggf.game.mode.GameplayFrameController gameplayFrameController() {
        return scenes == null ? super.gameplayFrameController() : scenes.controller();
    }
    @Override public java.util.List<com.openggf.game.rewind.RewindSnapshottable<?>> rewindAdapters() {
        if (scenes == null) return super.rewindAdapters();
        return java.util.stream.Stream.concat(super.rewindAdapters().stream(), scenes.adapters().stream()).toList();
    }

    @Override public ZoneRegistry getZoneRegistry() { return zones; }
    @Override public com.openggf.game.GameplayPolicyProvider getGameplayPolicyProvider() {
        var inherited = super.getGameplayPolicyProvider();
        return new com.openggf.game.GameplayPolicyProvider() {
            @Override public java.util.Optional<com.openggf.game.GameplayLaunchTeam> launchTeam(ZoneKey destination) {
                return data != null && KEY.equals(destination) && data.settings().team() != null
                        ? java.util.Optional.of(data.settings().team()) : inherited.launchTeam(destination);
            }
            @Override public java.util.Optional<com.openggf.game.GameplayInputFilter> inputFilter(ZoneKey destination) {
                return inherited.inputFilter(destination);
            }
            @Override public java.util.Optional<com.openggf.level.objects.HudProfile> hudProfile(ZoneKey destination) {
                return inherited.hudProfile(destination);
            }
        };
    }
    // This act owns a flat authored layout. Its logical zone zero is not the
    // base game's campaign zone zero and must not initialize stock cutscenes.
    @Override public com.openggf.game.LevelEventProvider getLevelEventProvider() { return nativeSource == null ? null : super.getLevelEventProvider(); }
    @Override public MusicReference getLevelMusicReference(int zone, int act) { return zones.getMusicReference(zone, act); }
    @Override public Level loadLevelOverride(int index) throws IOException {
        if (nativeSource != null) {
            int expected = nativeTarget.levelIndex();
            if (index != expected) throw new IOException("A native project playtest owns only its source stage");
            var loaded = base().getGameService(com.openggf.game.internal.NativeProjectHost.class)
                    .load(nativeSource, nativeSnapshot, nativeStartX, nativeStartY);
            if (loaded instanceof com.openggf.level.AbstractLevel level) {
                com.openggf.level.AuthoredRules.install(level,nativeMetadata.settings());
                com.openggf.level.LevelCreations.installLooks(level, com.openggf.level.LevelCreations.looks(nativeSnapshot));
                com.openggf.level.LevelCreations.install(level, com.openggf.level.LevelCreations.library(nativeSnapshot));
            }
            return loaded;
        }
        if (index != LEVEL_INDEX) throw new IOException("An editor playtest cannot load a stock campaign level");
        return base().getModZoneAdapter().load(OWNER, data);
    }
    @Override public int getRemappedFeatureZone(int zone, int act, int levelZone) { return nativeSource == null ? DATA_ZONE_INDEX : super.getRemappedFeatureZone(zone, act, levelZone); }
    @Override public int getRemappedFeatureAct(int zone, int act, int levelZone) { return nativeSource == null ? 0 : super.getRemappedFeatureAct(zone, act, levelZone); }
    @Override public int getRomAct(int zone, int act, int levelZone) { return nativeSource == null ? 0 : super.getRomAct(zone, act, levelZone); }
    private record ProjectAct(int levelIndex, int startX, int startY, String actName)
            implements LevelDescriptor, com.openggf.game.internal.NamedAct { }
}
