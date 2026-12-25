package com.openggf.game;

import com.openggf.audio.GameAudioProfile;
import com.openggf.game.Game;
import com.openggf.data.RomByteReader;
import com.openggf.game.save.SaveSnapshotProvider;
import com.openggf.level.Level;
import com.openggf.level.LevelDescriptor;
import com.openggf.level.objects.*;
import java.io.IOException;
import java.util.*;
import java.util.function.Supplier;

/** Optional typed standalone assembly. Expert modules can still override every provider. */
@ModApi
public final class StandaloneGameSpec {
    @ModApi
    public record Act(int levelIndex, Level level, int startX, int startY, MusicReference music)
            implements LevelDescriptor {
        public Act {
            if (levelIndex < 0 || startX < 0 || startX > 65535 || startY < 0 || startY > 65535)
                throw new IllegalArgumentException("Invalid standalone act descriptor");
            Objects.requireNonNull(level, "level"); Objects.requireNonNull(music, "music");
        }
    }
    private record Zone(String name, List<Act> acts) { }
    private final String owner;
    private final List<Zone> zones;
    private final boolean sidekicks;
    private final Supplier<ObjectRegistry> objects;
    private final PhysicsProvider physics;
    private final com.openggf.game.rules.GamePolicies policies;
    private final GameAudioProfile audio;
    private final ObjectPlacementEncoding placements;
    private final LevelInitProfile init;
    private final SaveSnapshotProvider saves;
    private final byte[] touchResponses;

    private StandaloneGameSpec(Builder b) {
        owner=b.owner; zones=List.copyOf(b.zones); sidekicks=b.sidekicks;
        var factories=Collections.unmodifiableMap(new LinkedHashMap<>(b.objectFactories));
        objects=b.objects == null ? ()->new DeclaredObjects(owner,factories) : b.objects;
        physics=b.physics; policies=b.policies; audio=b.audio; placements=b.placements; init=b.init;
        saves=b.saves == null ? defaultSaves() : b.saves; touchResponses=b.touchResponses.clone();
        if (zones.isEmpty()) throw new IllegalArgumentException("Standalone game needs at least one zone");
        Set<Integer> indices=new HashSet<>();
        for (Zone z : zones) for (Act a : z.acts()) {
            if (!indices.add(a.levelIndex())) throw new IllegalArgumentException("Duplicate standalone level index: " + a.levelIndex());
        }
    }
    public static Builder builder(String owner) { return new Builder(owner); }
    public AbstractStandaloneGameModule module() { return new AbstractStandaloneGameModule(this) { }; }
    public String owner() { return owner; }
    public boolean supportsSidekick() { return sidekicks; }
    public PhysicsProvider physics() { return physics; }
    /** Game-wide behavioural policies; defaults to Sonic 2's rules. */
    public com.openggf.game.rules.GamePolicies policies() { return policies; }
    public GameAudioProfile audio() { return audio; }
    public LevelInitProfile levelInitProfile() { return init; }
    public SaveSnapshotProvider saveSnapshotProvider() { return saves; }
    public ObjectPlacementEncoding placementEncoding() { return placements; }
    public ObjectRegistry createObjectRegistry() { return Objects.requireNonNull(objects.get(), "Object registry factory returned null"); }
    public TouchResponseTable createTouchResponseTable() {
        return new TouchResponseTable(RomByteReader.fromBytes(touchResponses.clone()), 0, touchResponses.length / 2);
    }
    public Game createGame(GameDataSource source) {
        return new ModGame(owner, source) {
            @Override public Level loadLevel(int index) throws IOException {
                for (Zone zone : zones) for (Act act : zone.acts()) if (act.levelIndex()==index) return act.level();
                throw new IOException("Unknown standalone level index: " + index);
            }
            @Override public int getMusicId(int index) { return -1; }
        };
    }
    public ZoneRegistry zoneRegistry() {
        return new ZoneRegistry() {
            private Zone zone(int z) { return zones.get(z); }
            private Act act(int z, int a) { return zone(z).acts().get(a); }
            @Override public int getZoneCount() { return zones.size(); }
            @Override public int getActCount(int z) { return zone(z).acts().size(); }
            @Override public String getZoneName(int z) { return zone(z).name(); }
            @Override public int[] getStartPosition(int z, int a) { Act act=act(z,a); return new int[]{act.startX(),act.startY()}; }
            @Override public List<LevelDescriptor> getLevelDataForZone(int z) { return List.copyOf(zone(z).acts()); }
            @Override public List<List<LevelDescriptor>> getAllZones() { return java.util.stream.IntStream.range(0,zones.size()).mapToObj(this::getLevelDataForZone).toList(); }
            @Override public int getMusicId(int z, int a) { act(z,a); return -1; }
            @Override public MusicReference getMusicReference(int z, int a) { return act(z,a).music(); }
        };
    }
    private SaveSnapshotProvider defaultSaves() {
        return (reason, context) -> {
            int zone=context.currentZone();
            int act=context.currentAct();
            if (zone < 0 || zone >= zones.size() || act < 0 || act >= zones.get(zone).acts().size()) { zone=0; act=0; }
            return Map.of("zone",zone,"act",act,"mainCharacter",context.selectedTeam().mainCharacter(),
                    "sidekicks",context.selectedTeam().sidekicks(),"clear",false);
        };
    }
    @ModApi
    public static final class Builder {
        private final String owner;
        private final List<Zone> zones=new ArrayList<>();
        private boolean sidekicks;
        private Supplier<ObjectRegistry> objects;
        private final Map<String,ObjectFactory> objectFactories=new LinkedHashMap<>();
        private PhysicsProvider physics=PhysicsProvider.fixed(PhysicsProfile.SONIC_2_SONIC,
                PhysicsModifiers.STANDARD);
        private com.openggf.game.rules.GamePolicies policies=
                new com.openggf.game.rules.GamePolicies(
                        com.openggf.game.rules.GameRules.SONIC_2, com.openggf.audio.AudioRules.DEFAULT);
        private GameAudioProfile audio=GameAudioProfile.silentNative();
        private ObjectPlacementEncoding placements=(x,y,id,subtype,flags,tracked,index) -> new ObjectSpawn(x,y,id,subtype,flags,tracked,y,index);
        private LevelInitProfile init=new CoreInit();
        private SaveSnapshotProvider saves;
        private byte[] touchResponses=new byte[0];
        private Builder(String owner) { this.owner=ModKeySyntax.requireManifestId(owner); }
        public Builder zone(String name, Act... acts) {
            Objects.requireNonNull(name,"name"); List<Act> copy=List.of(acts);
            if (name.isBlank() || copy.isEmpty()) throw new IllegalArgumentException("Zone needs a name and acts");
            zones.add(new Zone(name,copy)); return this;
        }
        public Builder supportsSidekick(boolean supported) { sidekicks=supported; return this; }
        /** Selects an expert registry factory instead of the declarative object path. */
        public Builder objects(Supplier<ObjectRegistry> factory) {
            if (!objectFactories.isEmpty()) throw new IllegalStateException("Cannot mix expert and declarative objects");
            objects=Objects.requireNonNull(factory); return this;
        }
        /** Declares one namespaced key owned by this specification; create/known/browse share this definition. */
        public Builder object(String key, ObjectFactory factory) {
            if (objects!=null) throw new IllegalStateException("Cannot mix expert and declarative objects");
            String owned=ModKeySyntax.requireDisplayKey(key);
            if (!owned.startsWith(owner+":")) throw new IllegalArgumentException("Standalone object key belongs to another owner");
            Objects.requireNonNull(factory,"factory");
            if (objectFactories.containsKey(owned)) throw new IllegalArgumentException("Duplicate standalone object: "+owned);
            if (objectFactories.size()>=com.openggf.io.ModInputLimits.DEFAULT_MAX_COLLECTION_ENTRIES)
                throw new IllegalArgumentException("Too many standalone object factories");
            objectFactories.put(owned,factory); return this;
        }
        public Builder physics(PhysicsProvider provider) { physics=Objects.requireNonNull(provider); return this; }
        public Builder policies(com.openggf.game.rules.GamePolicies gamePolicies) { policies=Objects.requireNonNull(gamePolicies); return this; }
        public Builder audio(GameAudioProfile profile) { audio=Objects.requireNonNull(profile); return this; }
        public Builder placementEncoding(ObjectPlacementEncoding encoding) { placements=Objects.requireNonNull(encoding); return this; }
        public Builder levelInitProfile(LevelInitProfile profile) { init=Objects.requireNonNull(profile); return this; }
        public Builder saveSnapshotProvider(SaveSnapshotProvider provider) { saves=Objects.requireNonNull(provider); return this; }
        public Builder touchResponses(byte... dimensions) {
            if ((dimensions.length & 1)!=0) throw new IllegalArgumentException("Touch dimensions need width/height pairs");
            touchResponses=dimensions.clone(); return this;
        }
        public StandaloneGameSpec build() { return new StandaloneGameSpec(this); }
    }
    private static final class DeclaredObjects implements ObjectRegistry {
        private final String owner;
        private final Map<String,ObjectFactory> factories;
        private final List<String> keys;
        private DeclaredObjects(String owner,Map<String,ObjectFactory> factories) {
            this.owner=owner; this.factories=factories; keys=factories.keySet().stream().sorted().toList();
        }
        @Override public ObjectInstance create(ObjectSpawn spawn) {
            Objects.requireNonNull(spawn,"spawn");
            if (!owner.equals(spawn.ownerModId())) throw new IllegalArgumentException("Standalone object spawn owner mismatch");
            ObjectFactory factory=factories.get(spawn.objectKey());
            if (factory==null) throw new IllegalArgumentException("Unknown standalone object: "+spawn.objectKey());
            return Objects.requireNonNull(factory.create(spawn,this),"Standalone object factory returned null");
        }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int id) { return "Standalone object"; }
        @Override public boolean hasObjectKey(String key) { return factories.containsKey(key); }
        @Override public List<String> browsableObjectKeys() { return keys; }
    }
    private static final class CoreInit extends AbstractLevelInitProfile {
        @Override public List<InitStep> levelLoadSteps(LevelLoadContext context) {
            List<InitStep> steps=buildCoreSteps(context);
            if (context.isIncludePostLoadAssembly()) {
                steps.add(restoreCheckpointStep(context)); steps.add(spawnPlayerStep(context));
                steps.add(resetPlayerStateStep(context)); steps.add(initCameraStep()); steps.add(initLevelEventsStep());
                if (!isPreviewCapture(context)) steps.add(requestTitleCardStep(context));
            }
            return List.copyOf(steps);
        }
        @Override protected InitStep levelEventTeardownStep() { return new InitStep("ResetStandaloneLevelEvents","standalone",()->{}); }
        @Override protected InitStep perTestLeadStep() { return new InitStep("ResetStandaloneLevelEvents","standalone",()->{}); }
    }
}
