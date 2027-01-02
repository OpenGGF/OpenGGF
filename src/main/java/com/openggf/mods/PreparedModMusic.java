package com.openggf.mods;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.ModKeySyntax;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable resolver indexes that own an open {@link PreparedAudioSession} lease.
 * Close this value only after every resolver using it has been retired.
 */
public final class PreparedModMusic implements AutoCloseable {
    /** Independent manifest bindings available to the launch's character music adapter. */
    public enum CharacterSlot { TITLE, ALTERNATE_TITLE, SOUND_TEST }

    private final int outputRate;
    private PreparedAudioSession session;
    private Map<TrackKey, Integer> trackIndices;
    private Map<SfxKey, Integer> sfxIndices;
    private record EffectSlot(String game, String campaign, int act, String cue) { }
    private Map<EffectSlot, SfxKey> effects;
    public record EffectConflict(String game, String cue, List<SfxKey> sources) {
        public EffectConflict { sources = List.copyOf(sources); }
    }
    private List<EffectConflict> effectConflicts;
    private Map<String, Map<Integer, TrackKey>> overrides;
    private record OwnZones(String game, String owner) {}
    /** Overrides that apply only while a zone of their owner is played. */
    private Map<OwnZones, Map<Integer, TrackKey>> ownZoneOverrides;
    private record CharacterSong(String characterKey, CharacterSlot slot) {}
    private Map<CharacterSong, TrackKey> characterSongs;
    private List<OverrideTarget> overrideReport;
    private final boolean permanentEmpty;
    private boolean closed;

    private PreparedModMusic(int outputRate, PreparedAudioSession session,
                             Map<TrackKey, Integer> trackIndices,
                             Map<SfxKey, Integer> sfxIndices,
                             Map<String, Map<Integer, TrackKey>> overrides,
                             Map<OwnZones, Map<Integer, TrackKey>> ownZoneOverrides,
                             Map<CharacterSong, TrackKey> characterSongs,
                             Map<EffectSlot, SfxKey> effects, List<EffectConflict> effectConflicts,
                             List<OverrideTarget> overrideReport,
                             boolean permanentEmpty) {
        this.outputRate = outputRate;
        this.session = session;
        this.trackIndices = trackIndices;
        this.sfxIndices = sfxIndices;
        this.effects = Map.copyOf(effects);
        this.effectConflicts = List.copyOf(effectConflicts);
        this.overrides = overrides;
        this.ownZoneOverrides = ownZoneOverrides;
        this.characterSongs = Map.copyOf(characterSongs);
        this.overrideReport = List.copyOf(overrideReport);
        this.permanentEmpty = permanentEmpty;
    }

    static PreparedModMusic permanentEmpty() {
        return new PreparedModMusic(0, null, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), List.of(), true);
    }

    /**
     * Validates entirely in local state, then takes ownership of {@code session} on success.
     * A failure leaves the caller's session open and owned by the caller.
     */
    public static PreparedModMusic build(EffectiveModCatalog effective, ModTrackRegistry registry,
                                         PreparedAudioSession session, int outputRate) {
        return build(effective, registry, ModSfxRegistry.EMPTY, session, outputRate, null);
    }

    public static PreparedModMusic build(EffectiveModCatalog effective, ModTrackRegistry registry,
                                         ModSfxRegistry sfxRegistry, PreparedAudioSession session,
                                         int outputRate, String exposedOwner) {
        Objects.requireNonNull(effective, "effective");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(sfxRegistry, "sfxRegistry");
        Objects.requireNonNull(session, "session");
        if (outputRate < 8_000 || outputRate > 192_000) {
            throw new IllegalArgumentException("Output rate must be in 8000..192000");
        }
        synchronized (session) {
            if (session.isClosed()) throw new IllegalStateException("Prepared audio session is closed");
            List<PreparedTrack> preparedTracks = session.tracks();
            List<PreparedSfx> preparedSfx = session.sfx();
            List<ModDescriptor> descriptors = effective.orderedEnabled();
            LinkedHashSet<String> owners = validateEffectiveOrder(descriptors);
            for (String failed : session.failedOwners()) {
                if (!owners.contains(failed)) {
                    throw new IllegalArgumentException("Prepared session names unknown failed owner: " + failed);
                }
            }

            LinkedHashMap<TrackKey, Integer> localIndices = new LinkedHashMap<>();
            for (int index = 0; index < preparedTracks.size(); index++) {
                PreparedTrack track = preparedTracks.get(index);
                String owner = track.key().modId();
                if (!owners.contains(owner)) {
                    throw new IllegalArgumentException("Prepared track belongs to non-effective owner: " + owner);
                }
                if (session.failedOwners().contains(owner)) {
                    throw new IllegalArgumentException("Prepared track belongs to failed owner: " + owner);
                }
                if (track.pcm().sampleRate() != outputRate) {
                    throw new IllegalArgumentException("Prepared tracks do not share the fixed output rate");
                }
                if (registry.find(track.key()).isEmpty()) {
                    throw new IllegalArgumentException("Prepared track is absent from the validated registry: " + track.key());
                }
                if (exposedOwner == null || exposedOwner.equals(owner)) localIndices.putIfAbsent(track.key(), index);
                if (localIndices.get(track.key()) != null && !localIndices.get(track.key()).equals(index)) {
                    throw new IllegalArgumentException("Duplicate prepared track key: " + track.key());
                }
            }
            Map<CharacterSong, TrackKey> characterSongs = new LinkedHashMap<>();
            for (ModAudioTrack declaredTrack : registry.tracks()) {
                String owner = declaredTrack.key().modId();
                if (!owners.contains(owner) || session.failedOwners().contains(owner)
                        || (exposedOwner != null && !exposedOwner.equals(owner))) continue;
                if (declaredTrack.isSmpsPackage()) {
                    var song = session.smpsTracks().get(declaredTrack.key());
                    if (song == null) continue;
                    var title = song.alternateTitleOnly() ? CharacterSlot.ALTERNATE_TITLE : CharacterSlot.TITLE;
                    for (String name : declaredTrack.titleFor()) {
                        characterSongs.put(new CharacterSong(ModKeySyntax.requireOwnedKey(owner, name), title), song.key());
                    }
                    if (song.alternateTitleOnly()) continue;
                    for (String name : declaredTrack.soundTestFor()) {
                        characterSongs.put(new CharacterSong(ModKeySyntax.requireOwnedKey(owner, name),
                                CharacterSlot.SOUND_TEST), song.key());
                    }
                } else if (!localIndices.containsKey(declaredTrack.key())) {
                    throw new IllegalArgumentException(
                            "Effective registry track was not prepared: " + declaredTrack.key());
                }
            }

            LinkedHashMap<SfxKey, Integer> localSfxIndices = new LinkedHashMap<>();
            for (int index = 0; index < preparedSfx.size(); index++) {
                PreparedSfx value = preparedSfx.get(index);
                String owner = value.key().modId();
                if (!owners.contains(owner) || session.failedOwners().contains(owner)) {
                    throw new IllegalArgumentException("Prepared SFX belongs to ineligible owner: " + owner);
                }
                if (value.pcm().sampleRate() != outputRate || sfxRegistry.find(value.key()).isEmpty()) {
                    throw new IllegalArgumentException("Prepared SFX is inconsistent with the validated registry: " + value.key());
                }
                if (exposedOwner == null || exposedOwner.equals(owner)) {
                    if (localSfxIndices.putIfAbsent(value.key(), index) != null) {
                        throw new IllegalArgumentException("Duplicate prepared SFX key: " + value.key());
                    }
                }
            }
            for (ModAudioSfx declared : sfxRegistry.sfx()) {
                String owner = declared.key().modId();
                if (owners.contains(owner) && !session.failedOwners().contains(owner)
                        && (exposedOwner == null || exposedOwner.equals(owner))
                        && !localSfxIndices.containsKey(declared.key())) {
                    throw new IllegalArgumentException("Effective registry SFX was not prepared: " + declared.key());
                }
            }

            LinkedHashMap<String, LinkedHashMap<Integer, TrackKey>> mutableOverrides = new LinkedHashMap<>();
            LinkedHashMap<OwnZones, Map<Integer, TrackKey>> mutableOwnZones = new LinkedHashMap<>();
            Map<String, List<TrackKey>> successfulSources = new java.util.TreeMap<>();
            Map<EffectSlot, SfxKey> effects = new LinkedHashMap<>();
            Map<EffectSlot, List<SfxKey>> competing = new LinkedHashMap<>();
            for (String game : StockGameCatalog.stockCodes()) mutableOverrides.put(game, new LinkedHashMap<>());
            for (ModDescriptor descriptor : descriptors) {
                String owner = descriptor.manifest().id();
                if (session.failedOwners().contains(owner)) continue;
                var manifest = descriptor.manifest();
                if (exposedOwner == null) {
                    for (var binding : manifest.sfxOverrides().entrySet()) {
                        var clip = new SfxKey(owner, binding.getValue());
                        if (!localSfxIndices.containsKey(clip)) {
                            throw new IllegalArgumentException("Override effect was not prepared: " + clip);
                        }
                        var target = binding.getKey();
                        var slot = new EffectSlot(manifest.baseGame(), manifest.overridesOnlyItsOwnZones() ? owner : null,
                                target.act(), target.cue());
                        var previous = effects.put(slot, clip);
                        if (previous != null) {
                            competing.computeIfAbsent(slot, ignored -> new ArrayList<>(List.of(previous))).add(clip);
                        }
                    }
                }
                Map<Integer, String> declared = descriptor.manifest().audioOverrides();
                if (declared.isEmpty()) continue;
                if (descriptor.manifest().type() != ModType.PATCH) {
                    throw new IllegalArgumentException("Only patch mods may override stock music");
                }
                String baseGame = requireGameCode(descriptor.manifest().baseGame());
                ArrayList<Map.Entry<Integer, String>> ordered = new ArrayList<>(declared.entrySet());
                ordered.sort(Comparator.comparingInt(Map.Entry::getKey));
                for (Map.Entry<Integer, String> override : ordered) {
                    int musicId = override.getKey();
                    if (musicId < 0) throw new IllegalArgumentException("Stock music id must be nonnegative");
                    TrackKey target = new TrackKey(owner, override.getValue());
                    ModAudioTrack declaredTrack = registry.find(target).orElseThrow(() ->
                            new IllegalArgumentException("Override target is absent from validated registry: " + target));
                    if (!declaredTrack.key().modId().equals(owner)) {
                        throw new IllegalArgumentException("Override target owner differs from manifest owner");
                    }
                    if (declaredTrack.isSmpsPackage()) {
                        var song = session.smpsTracks().get(target);
                        if (song == null || song.alternateTitleOnly()) continue;
                    } else if (!localIndices.containsKey(target)) {
                        throw new IllegalArgumentException("Override target was not prepared: " + target);
                    }
                    if (descriptor.manifest().overridesOnlyItsOwnZones()) {
                        mutableOwnZones.computeIfAbsent(new OwnZones(baseGame, owner),
                                ignored -> new LinkedHashMap<>()).put(musicId, target);
                        continue;
                    }
                    // The later mod wins there too, as it does everywhere else.
                    mutableOwnZones.forEach((zones, values) -> {
                        if (zones.game().equals(baseGame)) values.remove(musicId);
                    });
                    mutableOverrides.get(baseGame).put(musicId, target);
                    successfulSources.computeIfAbsent(baseGame + "/" + musicId,
                            ignored -> new ArrayList<>()).add(target);
                }
            }

            Map<TrackKey, Integer> frozenIndices = immutableLinkedMap(localIndices);
            LinkedHashMap<String, Map<Integer, TrackKey>> frozenOverrides = new LinkedHashMap<>();
            mutableOverrides.forEach((game, values) -> frozenOverrides.put(game, immutableLinkedMap(values)));
            if (session.isClosed()) throw new IllegalStateException("Prepared audio session closed during build");
            List<OverrideTarget> report = successfulSources.entrySet().stream().map(entry -> {
                int slash = entry.getKey().indexOf('/');
                List<TrackKey> sources = entry.getValue();
                return new OverrideTarget(entry.getKey().substring(0, slash),
                        Integer.parseInt(entry.getKey().substring(slash + 1)), sources.getLast(),
                        sources.subList(0, sources.size() - 1), "later effective prepared owner wins",
                        "failed preparation excludes the owner's tracks; previous healthy override remains");
            }).toList();
            return new PreparedModMusic(outputRate, session, frozenIndices,
                    immutableLinkedMap(localSfxIndices),
                    immutableLinkedMap(frozenOverrides), immutableLinkedMap(mutableOwnZones),
                    characterSongs, effects, competing.entrySet().stream()
                            .map(e -> new EffectConflict(e.getKey().game(), e.getKey().cue(), e.getValue()))
                            .sorted(Comparator.comparing(EffectConflict::game).thenComparing(EffectConflict::cue))
                            .toList(), report, false);
        }
    }

    public synchronized List<EffectConflict> effectConflicts() {
        requireOpen();
        return effectConflicts;
    }

    public synchronized boolean hasEffectOverrides() {
        requireOpen();
        return !effects.isEmpty();
    }

    /** An act's own choice takes precedence over replacements from other installed packs. */
    public synchronized SfxKey effectOverride(String game, String campaign, int act, String cue) {
        requireOpen();
        if (campaign != null) {
            var own = effects.get(new EffectSlot(game, campaign, act, cue));
            if (own != null) return own;
        }
        return effects.get(new EffectSlot(game, null, 0, cue));
    }

    public synchronized int outputRate() {
        requireOpen();
        return outputRate;
    }

    /** Actual successful publication, distinct from declared or registered metadata. */
    public synchronized List<OverrideTarget> overrideReport() {
        requireOpen();
        return overrideReport;
    }

    public record OverrideTarget(String gameId, int musicId, TrackKey winner,
                                 List<TrackKey> shadowed, String policy, String failurePolicy) {
        public OverrideTarget { shadowed = List.copyOf(shadowed); }
    }

    synchronized PreparedTrack resolve(TrackKey key) {
        requireOpen();
        Integer index = trackIndices.get(key);
        if (index == null) return null;
        List<PreparedTrack> liveTracks = session.tracks();
        if (index < 0 || index >= liveTracks.size()) throw new IllegalStateException("Prepared track index is stale");
        PreparedTrack resolved = liveTracks.get(index);
        if (!resolved.key().equals(key)) throw new IllegalStateException("Prepared track index/key mismatch");
        return resolved;
    }

    private TrackKey override(String gameCode, int musicId, String playedOwner) {
        TrackKey own = playedOwner == null ? null
                : ownZoneOverrides.getOrDefault(new OwnZones(gameCode, playedOwner), Map.of()).get(musicId);
        return own != null ? own : overrides.getOrDefault(gameCode, Map.of()).get(musicId);
    }

    /** {@code playedOwner} is the mod whose zone is played, or null in the stock game. */
    synchronized ResolvedMusic resolveStockOverride(String gameCode, int musicId, String playedOwner) {
        requireOpen();
        TrackKey key = override(gameCode, musicId, playedOwner);
        if (key == null) return null;
        PreparedTrack track = resolve(key);
        if (track == null) return null;
        return new ResolvedMusic(musicId, track);
    }

    public synchronized PreparedSmpsTrack resolveSmpsOverride(String gameCode, int musicId, String playedOwner) {
        requireOpen();
        if (session == null) return null;
        TrackKey key = override(gameCode, musicId, playedOwner);
        return key == null ? null : session.smpsTracks().get(key);
    }

    public synchronized TrackKey characterSong(String characterKey, CharacterSlot slot) {
        requireOpen();
        return characterSongs.get(new CharacterSong(characterKey, slot));
    }

    /** Only packages admitted for this launch are addressable by a presentation. */
    public synchronized PreparedSmpsTrack resolveSmpsTrack(TrackKey key) {
        requireOpen();
        return session == null ? null : session.smpsTracks().get(key);
    }

    public synchronized java.util.Optional<PreparedSfx> resolveSfx(SfxKey key) {
        requireOpen();
        Integer index = sfxIndices.get(key);
        if (index == null) return java.util.Optional.empty();
        List<PreparedSfx> live = session.sfx();
        if (index < 0 || index >= live.size()) throw new IllegalStateException("Prepared SFX index is stale");
        PreparedSfx resolved = live.get(index);
        if (!resolved.key().equals(key)) throw new IllegalStateException("Prepared SFX index/key mismatch");
        return java.util.Optional.of(resolved);
    }

    synchronized Map<TrackKey, Integer> trackIndexSnapshot() {
        requireOpen();
        return trackIndices;
    }

    synchronized Map<String, Map<Integer, TrackKey>> overrideSnapshot() {
        requireOpen();
        return overrides;
    }

    public synchronized boolean isClosed() { return closed; }

    @Override
    public synchronized void close() {
        if (permanentEmpty || closed) return;
        closed = true;
        trackIndices = Map.of();
        sfxIndices = Map.of();
        effects = Map.of();
        effectConflicts = List.of();
        overrides = Map.of();
        ownZoneOverrides = Map.of();
        characterSongs = Map.of();
        overrideReport = List.of();
        PreparedAudioSession owned = session;
        session = null;
        owned.close();
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("Prepared mod music is closed");
    }

    private static LinkedHashSet<String> validateEffectiveOrder(List<ModDescriptor> descriptors) {
        LinkedHashSet<String> owners = new LinkedHashSet<>();
        for (ModDescriptor descriptor : descriptors) {
            String owner = descriptor.manifest().id();
            if (!owners.add(owner)) throw new IllegalArgumentException("Duplicate effective owner: " + owner);
        }
        Set<String> seen = new LinkedHashSet<>();
        for (ModDescriptor descriptor : descriptors) {
            for (ModDependency dependency : descriptor.manifest().dependencies()) {
                if (!owners.contains(dependency.id())) {
                    throw new IllegalArgumentException("Effective dependency is missing: " + dependency.id());
                }
                if (!seen.contains(dependency.id())) {
                    throw new IllegalArgumentException("Effective catalog is not dependency-first");
                }
            }
            seen.add(descriptor.manifest().id());
        }
        return owners;
    }

    private static String requireGameCode(String gameCode) {
        if (!StockGameCatalog.isStockCode(gameCode)) {
            throw new IllegalArgumentException("Base game must be one of " + String.join(", ", StockGameCatalog.stockCodes()));
        }
        return gameCode;
    }

    private static <K, V> Map<K, V> immutableLinkedMap(Map<K, V> source) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
