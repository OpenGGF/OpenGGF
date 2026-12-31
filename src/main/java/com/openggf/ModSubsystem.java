package com.openggf;

import com.openggf.platform.HexBytes;
import com.openggf.mods.code.ModExecutionHost;
import com.openggf.isolation.WorkerHost;
import com.openggf.platform.PlatformHost;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModCompatibilityReporter;
import com.openggf.mods.ModAudioPreparer;
import com.openggf.mods.ModSfxRegistry;
import com.openggf.mods.ModTrackRegistry;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.PreparedAudioSession;
import com.openggf.mods.PreparedModMusic;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.DevelopmentModSource;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.catalogue.CatalogueShelf;
import com.openggf.mods.marketplace.ModShelf;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.ui.ModManagerScreen;
import com.openggf.audio.AudioManager;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.data.Rom;
import com.openggf.io.ModInputLimits;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.function.Function;
import java.util.LinkedHashMap;
import com.openggf.level.objects.RewindClassResolver;
import com.openggf.game.session.PatternWindowState;
import com.openggf.mods.code.ModPatternWindowAllocator;
import com.openggf.graphics.PatternAtlasRange;

/**
 * Title-scoped mod catalog owner and the sole atomic owner of the session view.
 * Deterministic entry seams use the static boundary so they cannot accidentally scan.
 */
public final class ModSubsystem implements AutoCloseable {
    private static final AtomicReference<ModSubsystem> PROCESS = new AtomicReference<>(
            disabled(new ExternalContentPolicy(ExternalContentMode.STARTUP_DETERMINISTIC)));

    private final ModCatalog processCatalog;
    private final ModRuntimeFindingStore runtimeFindings;
    private final ModCompatibilityReporter compatibilityReporter;
    private volatile String compatibilityGameCode = "";
    private final SessionViewFactory sessionFactory;
    private final PendingModStateEditor pendingEditor;
    private final Set<String> trustedCodeOwners;
    private final SessionAudioBoundary audioBoundary;
    private final ModPatternWindowAllocator patternWindowAllocator;
    private ExternalContentPolicy policy;
    private SessionExternalContentView sessionView = SessionExternalContentView.EMPTY;
    private long sessionEpoch;
    private Supplier<Set<String>> launchOwners = () -> null;

    void bindLaunchOwners(Supplier<Set<String>> owners) {
        launchOwners = Objects.requireNonNull(owners);
    }
    private RewindClassResolver rewindClassResolver = RewindClassResolver.ENGINE_ONLY;
    private Object bootSource;
    private Runnable bootResourceClose = () -> { };
    private CatalogueClient catalogue;
    private CatalogueClient official;
    private ModShelf shelf;
    private java.util.Optional<String> unreadChoices = java.util.Optional.empty();
    private final ModState startupModState;
    private DeferredManagerState deferredManager;
    private List<ModCatalogEntry> validatedManagerEntries;
    private ModCatalog managerCatalog;
    private FutureTask<ModCatalog> managerPrepTask;
    private boolean closing;
    private boolean workerInFlight;
    private boolean closeBootResourceAfterWorker;
    private Runnable beforeManagerWorkerHook = () -> { };

    private record DeferredManagerState(Path root, ModInputLimits limits,
                                        ModCatalogValidator.StockMusicDomain stockMusicDomain,
                                        ModState reconciledState,
                                        List<ModCatalogEntry> userEntries, Set<String> eagerIds,
                                        Map<String, ModDescriptor> validatedEagerById) { }

    public ModSubsystem(ModCatalog processCatalog, ModRuntimeFindingStore runtimeFindings,
                        SessionViewFactory sessionFactory) {
        this(processCatalog, null, runtimeFindings, sessionFactory,
                new DirectSessionAudioBoundary(),
                new ExternalContentPolicy(ExternalContentMode.NORMAL), Set.of(), ModState.EMPTY);
    }

    public ModSubsystem(ModCatalog processCatalog, ModRuntimeFindingStore runtimeFindings,
                        SessionViewFactory sessionFactory, SessionAudioBoundary audioBoundary) {
        this(processCatalog, null, runtimeFindings, sessionFactory, audioBoundary,
                new ExternalContentPolicy(ExternalContentMode.NORMAL), Set.of(), ModState.EMPTY);
    }

    public ModSubsystem(ModCatalog processCatalog, PendingModStateEditor pendingEditor,
                        ModRuntimeFindingStore runtimeFindings,
                        SessionViewFactory sessionFactory) {
        this(processCatalog, Objects.requireNonNull(pendingEditor, "pendingEditor"),
                runtimeFindings, sessionFactory, new DirectSessionAudioBoundary(),
                new ExternalContentPolicy(ExternalContentMode.NORMAL), Set.of(), ModState.EMPTY);
    }

    public ModSubsystem(ModCatalog processCatalog, PendingModStateEditor pendingEditor,
                        ModRuntimeFindingStore runtimeFindings,
                        SessionViewFactory sessionFactory, SessionAudioBoundary audioBoundary) {
        this(processCatalog, Objects.requireNonNull(pendingEditor, "pendingEditor"),
                runtimeFindings, sessionFactory, audioBoundary,
                new ExternalContentPolicy(ExternalContentMode.NORMAL), Set.of(), ModState.EMPTY);
    }

    private ModSubsystem(ModCatalog processCatalog, PendingModStateEditor pendingEditor,
                         ModRuntimeFindingStore runtimeFindings,
                         SessionViewFactory sessionFactory, SessionAudioBoundary audioBoundary,
                         ExternalContentPolicy policy, Set<String> trustedCodeOwners,
                         ModState startupModState) {
        this.processCatalog = Objects.requireNonNull(processCatalog, "processCatalog");
        this.runtimeFindings = Objects.requireNonNull(runtimeFindings, "runtimeFindings");
        this.sessionFactory = Objects.requireNonNull(sessionFactory, "sessionFactory");
        this.pendingEditor = pendingEditor;
        this.audioBoundary = Objects.requireNonNull(audioBoundary, "audioBoundary");
        int firstFreePatternId = java.util.Arrays.stream(PatternAtlasRange.values())
                .mapToInt(PatternAtlasRange::endExclusive).max().orElse(0);
        this.patternWindowAllocator = new ModPatternWindowAllocator(
                processCatalog.effective(), firstFreePatternId);
        this.policy = Objects.requireNonNull(policy, "policy");
        this.trustedCodeOwners = Set.copyOf(Objects.requireNonNull(
                trustedCodeOwners, "trustedCodeOwners"));
        this.startupModState = Objects.requireNonNull(startupModState, "startupModState");
        // An editor supplies a real startup selection even when no mod is enabled.
        // Legacy fixed-catalog constructors may omit that selection entirely.
        ModState activeSelection = pendingEditor == null ? startupModState : pendingEditor.pendingState();
        Set<String> requestedOwners = pendingEditor == null && startupModState.entries().isEmpty()
                ? null : activeSelection.entries().stream()
                .filter(ModState.Entry::enabled).map(ModState.Entry::id)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        this.compatibilityReporter = new ModCompatibilityReporter(processCatalog, requestedOwners);
        runtimeFindings.beginCompatibilityContext(compatibilityReporter.contextFingerprint());
        runtimeFindings.replaceCompatibility("catalog", compatibilityReporter.catalogDiagnostics());
    }

    public static ModSubsystem current() { return PROCESS.get(); }

    /** Enabled mods as {@code id version}, comma separated, for crash reports; {@code none} when empty. */
    public synchronized String enabledModSummary() {
        if (processCatalog == null || processCatalog.effective().orderedEnabled().isEmpty()) return "none";
        return processCatalog.effective().orderedEnabled().stream()
                .map(com.openggf.mods.ModDescriptor::manifest)
                .map(manifest -> manifest.id() + " " + manifest.version())
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /**
     * Runs engine work (a course restore) with no creator callback owner in scope, for engine
     * packages that may not depend on the mod runtime directly. Engine callers only.
     */
    public static <T> T withoutCreatorOwner(java.util.function.Supplier<T> work) {
        Class<?> caller = com.openggf.util.EngineCallerAccess.callerOutside(ModSubsystem.class);
        if (caller.getClassLoader() != ModSubsystem.class.getClassLoader()) {
            throw new SecurityException("Creator code cannot suspend its own callback owner");
        }
        return com.openggf.mods.code.EngineOwnerScope.withoutCreatorOwner(work);
    }

    public static void installProcess(ModSubsystem replacement) {
        Objects.requireNonNull(replacement, "replacement");
        ModSubsystem previous = PROCESS.getAndSet(replacement);
        if (previous != replacement) previous.close();
    }

    /** The supplier owns all root resolution and discovery, so the disabled path invokes none of it. */
    public static void installAtBoot(ExternalContentPolicy policy,
                                     Supplier<ModSubsystem> normalBootLoader) {
        Objects.requireNonNull(policy, "policy");
        Objects.requireNonNull(normalBootLoader, "normalBootLoader");
        ModSubsystem replacement = policy.mayScanAtBoot()
                ? Objects.requireNonNull(normalBootLoader.get(), "normalBootLoader result")
                : disabled(policy);
        installProcess(replacement);
    }

    public static void disableCurrentSessionForDeterminism() {
        current().disableForDeterministicSession();
    }

    public static void clearProcess() {
        installProcess(disabled(new ExternalContentPolicy(
                ExternalContentMode.STARTUP_DETERMINISTIC)));
    }

    public synchronized ExternalContentPolicy policy() { return policy; }

    public ModCatalog processCatalog() { return processCatalog; }

    /** All installed and reserved mod IDs, including switched-off mods deferred at boot. */
    public synchronized Set<String> installedModIds() {
        Set<String> ids = new java.util.LinkedHashSet<>(bundledSource().reservedIds());
        for (ModCatalogEntry entry : processCatalog.scanned()) {
            if (entry instanceof ModDescriptor descriptor) {
                ids.add(descriptor.manifest().id());
            }
        }
        return Set.copyOf(ids);
    }

    /** Primitive identity bridge for game/session consumers; catalog types remain in the mod owner. */
    public String apiIdentity() { return com.openggf.mods.ModApiVersion.CURRENT.toString(); }

    /** Hashes the frozen enabled catalog in activation order, without creator-reported identities. */
    public String modContentSha256() {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            for (var descriptor : processCatalog.effective().orderedEnabled()) {
                digest.update(descriptor.manifest().id().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(descriptor.sha256().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                digest.update((byte) '\n');
            }
            return HexBytes.format(digest.digest());
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public ModState startupModState() { return startupModState; }

    public Set<String> trustedCodeOwners() { return trustedCodeOwners; }

    ModRuntime createRuntime() throws java.io.IOException {
        transferDevelopmentSourceOwnership();
        ModRuntime runtime = new ModClassLoaderFactory(ModSubsystem.class.getClassLoader())
                .create(processCatalog.effective(), trustedCodeOwners, bundledSource(),
                        official == null ? descriptor -> false : official::owns);
        if (com.openggf.platform.PlatformRuntime.host() instanceof WorkerHost && !runtime.rejectedOwners().isEmpty()) {
            runtime.close();
            throw new java.io.IOException("One or more selected code owners could not load");
        }
        return runtime;
    }

    /** Official mods and data packs on one shelf, or null while this build has no official feed. */
    public ModShelf shelf() { return shelf; }

    /** Whether the marketplace can give back a mod the player has on, which an older version of the game included. */
    public boolean modsToGetBack() {
        return shelf instanceof CatalogueShelf both && both.missesBundled(startupModState, processCatalog.scanned());
    }

    private BundledModSource bundledSource() {
        return bootSource instanceof BundledModSource source ? source : BundledModSource.EMPTY;
    }

    public synchronized RewindClassResolver rewindClassResolver() { return rewindClassResolver; }

    public synchronized void installRewindClassResolver(RewindClassResolver resolver) {
        rewindClassResolver = Objects.requireNonNull(resolver, "resolver");
    }

    public ModRuntimeFindingStore runtimeFindings() { return runtimeFindings; }

    /**
     * The base game of the patch mod loaded by {@code ggfmod run}, so a development run can open
     * that game directly; empty for ordinary runs and for standalone development mods.
     */
    public synchronized java.util.Optional<String> developmentBaseGame() {
        if (!DevelopmentModSource.isConfigured() || processCatalog == null) {
            return java.util.Optional.empty();
        }
        return processCatalog.effective().orderedEnabled().stream()
                .map(com.openggf.mods.ModDescriptor::manifest)
                .filter(manifest -> manifest.type() == com.openggf.mods.ModType.PATCH && manifest.baseGame() != null)
                .map(com.openggf.mods.ModManifest::baseGame)
                .map(game -> "any".equals(game) ? availableDevelopmentGame() : game)
                .filter(java.util.Objects::nonNull)
                .findFirst();
    }

    private static String availableDevelopmentGame() {
        String preferred = com.openggf.game.GameServices.configuration().getString(
                com.openggf.configuration.SonicConfiguration.DEFAULT_ROM);
        java.util.LinkedHashSet<String> games = new java.util.LinkedHashSet<>();
        if (StockGameCatalog.isStockCode(preferred)) games.add(preferred);
        games.addAll(StockGameCatalog.stockCodes());
        for (String game : games) if (gameAvailable(game)) return game;
        return null;
    }

    /** Whether the player has added this stock game. */
    private static boolean gameAvailable(String game) {
        var hosted = com.openggf.game.launch.HostedMediaLaunch.hostedGame(game);
        if (hosted.isPresent()) {
            var module = com.openggf.game.GameModuleRegistry.createStockModule(hosted.get());
            return com.openggf.game.internal.HostedGameMedia.of(module)
                    .probe(com.openggf.game.GameServices.configuration()).available();
        }
        com.openggf.data.RomIdentity rom = switch (game) {
            case "s1" -> com.openggf.data.RomIdentity.S1;
            case "s2" -> com.openggf.data.RomIdentity.S2;
            default -> com.openggf.data.RomIdentity.S3K;
        };
        return com.openggf.game.GameServices.rom().isLogicalRomAvailable(rom);
    }

    /** Transfers the explicit dev snapshot from boot ownership to ModRuntime construction. */
    public synchronized void transferDevelopmentSourceOwnership() {
        if (bootSource instanceof DevelopmentModSource development) {
            development.transferOwnership();
            bootSource = null;
            bootResourceClose = () -> { };
        }
    }

    /** Engine-owned callback boundary factory used by later object/provider registration wrappers. */
    public synchronized com.openggf.mods.code.ModFaultBoundary createFaultBoundary(
            com.openggf.mods.code.ModRuntime runtime) {
        Objects.requireNonNull(runtime, "runtime");
        runtimeFindings.replaceCompatibility("runtime-load", compatibilityReporter.runtimeRejections(runtime.rejectedOwners()));
        // Immutable reports project into the independent store. This observer runs
        // under the runtime monitor and must not acquire this subsystem's monitor.
        runtime.installPreparationObserver((report, failures) -> {
            runtimeFindings.replaceCompatibility("registration", compatibilityReporter.preparedContributions(report));
            runtimeFindings.replaceCompatibility("registration-blockers", compatibilityReporter.registrationFailures(failures));
        });
        com.openggf.mods.ModAudioPreparer.FailureStateSink sink = owners -> {
            if (pendingEditor == null) return new com.openggf.mods.ModStateSaveResult.Saved();
            pendingEditor.setEnabledCascade(owners, false);
            ModStateSaveResult result = pendingEditor.save();
            refreshManagerCatalogAfterFailure();
            return result;
        };
        return new com.openggf.mods.code.ModFaultBoundary(runtime.ownerDependencies(),
                runtimeFindings, sink, runtime::disableOwnersForProcess,
                (owner, failure) -> {
                    // Runs inside the failing boundary, so the caller's frame is still on the stack.
                    reportModFault(owner, "callback", callbackSite(), failure);
                    runtimeFindings.upsertCompatibility("callbacks",
                            compatibilityReporter.callbackFailure(owner, failure,
                                    runtime.registrationPlans().keySet(), compatibilityGameCode));
                });
    }

    /**
     * Saves a crash report and queues the player's notice for a mod the engine turned off. The
     * catalogue is final and read without this subsystem's monitor: the callback observer must
     * not take it. A failure here reaches the fault boundary's own observer handling.
     */
    private void reportModFault(String owner, String stage, String callback, Throwable failure) {
        com.openggf.mods.ModDescriptor descriptor = processCatalog == null ? null
                : processCatalog.scanned().stream()
                        .filter(com.openggf.mods.ModDescriptor.class::isInstance)
                        .map(com.openggf.mods.ModDescriptor.class::cast)
                        .filter(candidate -> candidate.manifest().id().equals(owner))
                        .findFirst().orElse(null);
        com.openggf.game.crash.ModFaultReports.report(new com.openggf.game.crash.ModFaultReports.Mod(owner,
                descriptor == null ? null : descriptor.displayName(),
                descriptor == null ? null : descriptor.manifest().version().toString()), stage, callback, failure);
    }

    /** The engine frame that entered the fault boundary, read while the boundary is on the stack. */
    private static String callbackSite() {
        String boundary = com.openggf.mods.code.ModFaultBoundary.class.getName();
        boolean reached = false;
        for (var frame : new Throwable().getStackTrace()) {
            if (frame.getClassName().startsWith(boundary)) reached = true;
            else if (reached) return frame.getClassName().substring(frame.getClassName().lastIndexOf('.') + 1)
                    + "." + frame.getMethodName() + "(" + frame.getFileName() + ":" + frame.getLineNumber() + ")";
        }
        return null;
    }

    /** Publishes one launch-preparation failure batch and pending-disables its owners. */
    public synchronized void recordRegistrationFailures(Map<String, Throwable> failures) {
        Objects.requireNonNull(failures, "failures");
        // A player requested this exact group. Do not continue as an apparently successful
        // vanilla game or a smaller group under its save profile.
        if (!failures.isEmpty() && com.openggf.platform.PlatformRuntime.host() instanceof WorkerHost) {
            throw new IllegalStateException("Selected package failed to register", failures.values().iterator().next());
        }
        runtimeFindings.replaceCompatibility("registration-blockers", compatibilityReporter.registrationFailures(failures));
        failures.forEach((owner, failure) -> {
            java.util.logging.Logger.getLogger(ModSubsystem.class.getName()).log(
                    java.util.logging.Level.SEVERE, "Compiled-mod registration failed for " + owner,
                    failure);
            reportModFault(owner, "registration", null, failure);
            runtimeFindings.replaceOwner(owner, List.of(registrationFinding(failure)));
        });
        if (failures.isEmpty() || pendingEditor == null) return;
        pendingEditor.setEnabledCascade(failures.keySet(), false);
        com.openggf.mods.ModStateSaveResult saved = pendingEditor.save();
        refreshManagerCatalogAfterFailure();
        if (saved instanceof com.openggf.mods.ModStateSaveResult.Failed failed) {
            failures.keySet().forEach(owner -> runtimeFindings.replaceOwner(owner, List.of(
                    registrationFinding(failures.get(owner)),
                    new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.ERROR,
                            "MOD_REGISTRATION_DISABLE_SAVE_FAILED", failed.message(), null))));
        }
    }

    private static com.openggf.mods.ModFinding registrationFinding(Throwable failure) {
        if (failure instanceof com.openggf.mods.code.ModRegistrationException structured) {
            return new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.ERROR,
                    structured.findingCode(), structured.getMessage(), structured.path());
        }
        return new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.ERROR,
                "MOD_REGISTRATION_FAILED", "Compiled-mod registration failed", null);
    }

    /** Publishes a patch/runtime failure closure and pending-disables every affected mod owner. */
    public synchronized void recordOwnerFailures(Set<String> owners, Throwable failure,
                                                   String findingCode) {
        Set<String> affected = Set.copyOf(Objects.requireNonNull(owners, "owners"));
        Objects.requireNonNull(failure, "failure");
        Objects.requireNonNull(findingCode, "findingCode");
        if (!affected.isEmpty()) runtimeFindings.upsertCompatibility("patch-failures",
                compatibilityReporter.ownerFailure(affected, failure, findingCode));
        java.util.logging.Logger.getLogger(ModSubsystem.class.getName()).log(
                java.util.logging.Level.SEVERE, "Compiled-mod owner failure: " + affected, failure);
        affected.forEach(owner -> reportModFault(owner, "patch (" + findingCode + ")", null, failure));
        affected.forEach(owner -> runtimeFindings.replaceOwner(owner, List.of(
                new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.ERROR,
                        findingCode, "Compiled-mod owner failed; re-enable and Apply at title", null))));
        if (affected.isEmpty() || pendingEditor == null) return;
        pendingEditor.setEnabledCascade(affected, false);
        com.openggf.mods.ModStateSaveResult saved = pendingEditor.save();
        refreshManagerCatalogAfterFailure();
        if (saved instanceof com.openggf.mods.ModStateSaveResult.Failed failed) {
            affected.forEach(owner -> runtimeFindings.replaceOwner(owner, List.of(
                    new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.ERROR,
                            findingCode, "Compiled-mod owner failed; re-enable and Apply at title", null),
                    new com.openggf.mods.ModFinding(com.openggf.mods.ModFindingSeverity.ERROR,
                            "MOD_DISABLE_SAVE_FAILED", failed.message(), null))));
        }
    }

    /** Package-private accessor for tests verifying single-editor ownership across failure sinks and Mods UI. */
    PendingModStateEditor pendingEditorForTest() { return pendingEditor; }

    /** Package-private test hook invoked on the background preparation worker before materializing deferred mods. */
    synchronized void setBeforeManagerWorkerHookForTest(Runnable hook) {
        beforeManagerWorkerHook = Objects.requireNonNull(hook, "hook");
    }

    private synchronized void refreshManagerCatalogAfterFailure() {
        if (validatedManagerEntries != null && pendingEditor != null) {
            managerCatalog = new EffectiveCatalogBuilder().build(validatedManagerEntries, pendingEditor.startupState());
        }
    }

    public synchronized ModManagerScreenHost createManager(PixelFont font) {
        if (pendingEditor == null && !policy().mayScanAtBoot()) {
            throw new IllegalStateException("The disabled subsystem has no pending-state editor");
        }
        ModShelf market = font != null && pendingEditor != null && pendingEditor.editable() ? shelf() : null;
        if (deferredManager == null) {
            return new ModManagerScreenHost(buildManagerScreen(font), font, market);
        }
        FutureTask<ModCatalog> ready = startManagerPreparation();
        return ModManagerScreenHost.loading(font, ready, () -> buildManagerScreen(font), market);
    }

    private synchronized ModManagerScreen buildManagerScreen(PixelFont font) {
        ModCatalog catalogForManager = managerCatalog != null ? managerCatalog : processCatalog;
        PendingModStateEditor managerEditor = pendingEditor != null ? pendingEditor
                : PendingModStateEditor.readOnly(startupModState, catalogForManager.scanned());
        ModManagerScreen.TextSink text = font == null ? null : ModManagerScreenHost.textSink(font);
        BundledModSource bundled = bundledSource();
        return new ModManagerScreen(
                catalogForManager, managerEditor, runtimeFindings, text, patternWindowAllocator,
                entry -> entry instanceof ModDescriptor descriptor ? bundled.owns(descriptor)
                        : bundled.sourcePaths().contains(entry.sourcePath()), catalogue);
    }

    /**
     * Starts (or reuses) one background worker that materializes and validates switched-off mods
     * deferred at boot. Runs no GL or font calls on the worker; results are absorbed into the
     * single {@link #pendingEditor} and kept for subsequent opens even if the player backs out.
     */
    private synchronized FutureTask<ModCatalog> startManagerPreparation() {
        if (managerPrepTask != null) return managerPrepTask;
        DeferredManagerState pending = deferredManager;
        if (pending == null) {
            ModCatalog readyCatalog = managerCatalog != null ? managerCatalog : processCatalog;
            FutureTask<ModCatalog> completed = new FutureTask<>(() -> readyCatalog);
            completed.run();
            return completed;
        }
        workerInFlight = true;
        BundledModSource bundled = bundledSource();
        CatalogueClient activeCatalogue = catalogue, activeOfficial = official;
        Runnable hook = beforeManagerWorkerHook;
        FutureTask<ModCatalog> task = new FutureTask<>(() -> {
            Runnable deferredClose = null;
            boolean completedOk = false;
            try {
                hook.run();
                if (bundled.hasDeferred()) {
                    bundled.materializeDeferred(pending.limits());
                }
                List<ModCatalogEntry> installed = new java.util.ArrayList<>(pending.userEntries());
                if (activeOfficial != null) installed.addAll(activeOfficial.scanInstalled());
                if (activeCatalogue != null) installed.addAll(activeCatalogue.scanInstalled());
                List<ModCatalogEntry> allScanned = bundled.withUserEntries(installed,
                        activeOfficial == null ? Map.of() : activeOfficial.trusted(installed));
                Set<String> deferredIds = new java.util.HashSet<>();
                List<ModCatalogEntry> toValidate = new java.util.ArrayList<>(allScanned.size());
                for (ModCatalogEntry entry : allScanned) {
                    if (entry instanceof ModDescriptor descriptor) {
                        ModDescriptor alreadyValidated = pending.validatedEagerById().get(descriptor.manifest().id());
                        if (alreadyValidated != null && alreadyValidated.sha256().equals(descriptor.sha256())
                                && alreadyValidated.sourcePath().equals(descriptor.sourcePath())) {
                            toValidate.add(alreadyValidated);
                        } else {
                            deferredIds.add(descriptor.manifest().id());
                            toValidate.add(descriptor);
                        }
                    } else {
                        toValidate.add(entry);
                    }
                }
                List<ModCatalogEntry> validatedEntries = deferredIds.isEmpty()
                        ? toValidate
                        : new ModCatalogValidator(pending.root(), pending.limits(), pending.stockMusicDomain())
                                .validate(toValidate, deferredIds).entries();
                synchronized (ModSubsystem.this) {
                    if (closing) {
                        completedOk = true;
                        return processCatalog;
                    }
                    Map<String, String> signed = activeOfficial == null ? Map.of() : activeOfficial.trusted(validatedEntries);
                    ModState fullStartup = bundled.applyStartupDefaults(pending.reconciledState(), validatedEntries, signed);
                    var derivedTrust = new LinkedHashMap<>(bundled.trustedSha256ById());
                    if (activeOfficial != null) {
                        derivedTrust.putAll(signed);
                        fullStartup = CatalogueClient.trust(fullStartup, signed);
                    }
                    if (pendingEditor != null) {
                        pendingEditor.absorbDeferred(fullStartup, validatedEntries, derivedTrust);
                    }
                    ModState effectiveStartup = pendingEditor != null ? pendingEditor.startupState() : fullStartup;
                    validatedManagerEntries = List.copyOf(validatedEntries);
                    managerCatalog = new EffectiveCatalogBuilder().build(validatedManagerEntries, effectiveStartup);
                    deferredManager = null;
                    completedOk = true;
                    return managerCatalog;
                }
            } finally {
                synchronized (ModSubsystem.this) {
                    workerInFlight = false;
                    if (!completedOk) {
                        managerPrepTask = null;
                    }
                    if (closeBootResourceAfterWorker) {
                        closeBootResourceAfterWorker = false;
                        deferredClose = bootResourceClose;
                        bootSource = null;
                        bootResourceClose = () -> { };
                    }
                }
                if (deferredClose != null) {
                    deferredClose.run();
                }
            }
        });
        managerPrepTask = task;
        com.openggf.platform.EngineThreads.start("mod-manager-prepare", task);
        return task;
    }

    /** Catalog source paths of mods bundled with this engine build, for presentation. */
    public synchronized Set<Path> bundledSourcePaths() { return bundledSource().sourcePaths(); }

    /** Whether the mod {@code id} is switched on and brings levels that stand beside the stock game. */
    synchronized boolean bringsOwnLevels(String id) {
        return id != null && processCatalog.effective().orderedEnabled().stream().map(ModDescriptor::manifest)
                .anyMatch(mod -> mod.id().equals(id) && mod.overridesOnlyItsOwnZones());
    }

    /** The first mod that is switched on with levels of its own for the game {@code code}. */
    synchronized java.util.Optional<String> ownLevelsFor(String code) {
        return processCatalog.effective().orderedEnabled().stream().map(ModDescriptor::manifest)
                .filter(mod -> mod.overridesOnlyItsOwnZones() && mod.baseGame().equals(code))
                .map(com.openggf.mods.ModManifest::id).findFirst();
    }

    public synchronized SessionExternalContentView sessionView() { return sessionView; }

    public synchronized PatternWindowState patternWindowStateForSession() {
        return policy.mayUseInSession() ? patternWindowAllocator : PatternWindowState.EMPTY;
    }

    public void beginNormalSession(int outputRate, String gameCode) {
        long expectedEpoch;
        synchronized (this) {
            if (!policy.mayUseInSession()) return;
            expectedEpoch = sessionEpoch;
        }
        SessionExternalContentView replacement = Objects.requireNonNull(
                sessionFactory.prepare(outputRate, gameCode, launchOwners.get()), "prepared session view");
        synchronized (this) {
            if (sessionEpoch != expectedEpoch || !policy.mayUseInSession()) {
                replacement.close();
                return;
            }
            SessionExternalContentView previous = sessionView;
            sessionView = SessionExternalContentView.EMPTY;
            previous.close();
            try {
                replacement.transferTo(audioBoundary);
                sessionView = replacement;
                compatibilityGameCode = gameCode;
                publishAudioCompatibility(replacement.musicResolver(), gameCode);
                policy = new ExternalContentPolicy(ExternalContentMode.NORMAL);
            } catch (RuntimeException error) {
                replacement.close();
                throw error;
            }
        }
    }

    public synchronized void disableForDeterministicSession() {
        sessionEpoch++;
        compatibilityGameCode = "";
        runtimeFindings.replaceCompatibility("audio", List.of());
        SessionExternalContentView previous = sessionView;
        sessionView = SessionExternalContentView.EMPTY;
        policy = new ExternalContentPolicy(ExternalContentMode.SESSION_DETERMINISTIC);
        previous.close();
    }

    private void publishAudioCompatibility(com.openggf.mods.ModMusicResolver resolver, String gameCode) {
        try {
            runtimeFindings.replaceCompatibility("audio", compatibilityReporter.audioOverrides(resolver.overrideReport(), gameCode));
        } catch (RuntimeException diagnosticFailure) {
            runtimeFindings.replaceCompatibility("audio", List.of());
            java.util.logging.Logger.getLogger(ModSubsystem.class.getName()).log(
                    java.util.logging.Level.WARNING, "Unable to publish audio compatibility evidence", diagnosticFailure);
        }
    }

    /** Return-to-title retires leases; Apply can then replace the catalog. */
    public synchronized void returnToTitle() {
        sessionEpoch++;
        compatibilityGameCode = "";
        runtimeFindings.replaceCompatibility("audio", List.of());
        SessionExternalContentView previous = sessionView;
        sessionView = SessionExternalContentView.EMPTY;
        if (policy.mode() == ExternalContentMode.SESSION_DETERMINISTIC) {
            policy = new ExternalContentPolicy(ExternalContentMode.NORMAL);
        }
        previous.close();
    }

    /** Retires presentation resources without changing the selected session policy. */
    public synchronized void invalidateSessionPresentation() {
        compatibilityGameCode = "";
        runtimeFindings.replaceCompatibility("audio", List.of());
        sessionEpoch++;
        SessionExternalContentView previous = sessionView;
        sessionView = SessionExternalContentView.EMPTY;
        previous.close();
    }

    @Override public void close() {
        Runnable toClose = null;
        synchronized (this) {
            returnToTitle();
            closing = true;
            if (workerInFlight) {
                closeBootResourceAfterWorker = true;
            } else {
                toClose = bootResourceClose;
                bootSource = null;
                bootResourceClose = () -> { };
            }
        }
        if (toClose != null) {
            toClose.run();
        }
    }

    static boolean isPlayer(PlatformHost host) {
        return ModExecutionHost.isPlayer(host);
    }

    static ExternalContentPolicy livePolicy(PlatformHost host, ExternalContentMode mode) {
        if (host instanceof WorkerHost) return new ExternalContentPolicy(ExternalContentMode.NORMAL);
        var capabilities = host == null ? com.openggf.platform.HostCapabilities.DESKTOP : host.capabilities();
        return new ExternalContentPolicy(isPlayer(host) || !capabilities.modManager()
                ? ExternalContentMode.STARTUP_DETERMINISTIC : mode);
    }

    static Supplier<ModSubsystem> liveLoader(PlatformHost host, AudioManager audio, Supplier<Rom> loadedRom) {
        var boundary = SessionAudioBoundary.audioManager(audio);
        if (host instanceof WorkerHost worker) return () -> isolated(worker, boundary, loadedRom);
        if (isPlayer(host)) return () -> { throw new IllegalStateException("Mod discovery in player"); };
        return normalBootLoader(() -> com.openggf.platform.PlatformRuntime.storage().mods().toAbsolutePath().normalize(),
                ModInputLimits.production(), StockMusicDomains::containsSupported, boundary,
                BundledModSource.Locator.production(), loadedRom);
    }

    /** A worker has one fixed selection. There is no persisted enable list, bundled overlay or directory scan. */
    private static ModSubsystem isolated(WorkerHost worker, SessionAudioBoundary boundary, Supplier<Rom> loadedRom) {
        var limits = ModInputLimits.production();
        Path root = worker.storage().mods();
        var validated = new ModCatalogValidator(root, limits, StockMusicDomains::containsSupported)
                .validate(new java.util.ArrayList<ModCatalogEntry>(worker.mods()));
        var enabled = new java.util.ArrayList<ModState.Entry>();
        for (ModDescriptor descriptor : worker.mods()) {
            enabled.add(new ModState.Entry(descriptor.manifest().id(), true, enabled.size(), descriptor.containsCode(),
                    descriptor.containsCode() ? descriptor.sha256() : null));
        }
        var state = new ModState(ModState.CURRENT_FORMAT_VERSION, enabled);
        var catalog = new EffectiveCatalogBuilder().build(validated.entries(), state);
        if (catalog.effective().orderedEnabled().size() != enabled.size()) {
            throw new IllegalStateException("Incomplete mod selection or incompatible dependency");
        }
        var findings = new ModRuntimeFindingStore();
        var preparer = new ModAudioPreparer(root, limits, findings, ignored -> new ModStateSaveResult.Saved());
        return new ModSubsystem(catalog, null, findings, preparedAudioFactory(preparer, catalog.effective(),
                validated.registry(), validated.sfxRegistry(), loadedRom), boundary,
                new ExternalContentPolicy(ExternalContentMode.NORMAL), state.trustedCodeOwners(validated.entries()), state);
    }

    private static ModSubsystem disabled(ExternalContentPolicy policy) {
        return new ModSubsystem(new ModCatalog(List.of(), EffectiveModCatalog.EMPTY),
                null, new ModRuntimeFindingStore(),
                (rate, game) -> SessionExternalContentView.EMPTY,
                new DirectSessionAudioBoundary(),
                policy, Set.of(), ModState.EMPTY);
    }

    /** Production preparation path: decode, build immutable indexes, then transfer the lease. */
    public static SessionViewFactory preparedAudioFactory(ModAudioPreparer preparer,
                                                          EffectiveModCatalog effective,
                                                          ModTrackRegistry registry) {
        return preparedAudioFactory(preparer, effective, registry, ModSfxRegistry.EMPTY);
    }

    public static SessionViewFactory preparedAudioFactory(ModAudioPreparer preparer,
                                                          EffectiveModCatalog effective,
                                                          ModTrackRegistry registry,
                                                          ModSfxRegistry sfxRegistry) {
        return preparedAudioFactory(preparer, effective, registry, sfxRegistry, () -> null);
    }

    /** Uses the session's already-open cartridge for portable SMPS stock references. */
    public static SessionViewFactory preparedAudioFactory(ModAudioPreparer preparer,
                                                          EffectiveModCatalog effective,
                                                          ModTrackRegistry registry,
                                                          ModSfxRegistry sfxRegistry,
                                                          Supplier<Rom> loadedRom) {
        Objects.requireNonNull(preparer, "preparer");
        Objects.requireNonNull(effective, "effective");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(sfxRegistry, "sfxRegistry");
        return new SessionViewFactory() {
            @Override public SessionExternalContentView prepare(int rate, String game) {
                return prepare(rate, game, null);
            }

            @Override public SessionExternalContentView prepare(int rate, String game, Set<String> owners) {
                if (owners == null) return prepareAudio(preparer, effective, registry, sfxRegistry, loadedRom, rate, game);
                var selected = new EffectiveModCatalog(effective.orderedEnabled().stream()
                        .filter(mod -> owners.contains(mod.manifest().id())).toList());
                var tracks = new ModTrackRegistry(registry.tracks().stream()
                        .filter(track -> owners.contains(track.key().modId())).toList());
                var effects = new ModSfxRegistry(sfxRegistry.sfx().stream()
                        .filter(effect -> owners.contains(effect.key().modId())).toList());
                return prepareAudio(preparer, selected, tracks, effects, loadedRom, rate, game);
            }
        };
    }

    private static SessionExternalContentView prepareAudio(ModAudioPreparer preparer, EffectiveModCatalog effective,
            ModTrackRegistry registry, ModSfxRegistry sfxRegistry, Supplier<Rom> loadedRom, int outputRate, String gameCode) {
        boolean cartridge = StockGameCatalog.isCartridgeCode(gameCode);
        boolean stock = StockGameCatalog.isStockCode(gameCode);
        boolean selectedTrack = stock ? !registry.tracks().isEmpty() : registry.tracks().stream()
                .anyMatch(track -> track.key().modId().equals(gameCode));
        boolean selectedSfx = stock ? !sfxRegistry.sfx().isEmpty() : sfxRegistry.sfx().stream()
                .anyMatch(sfx -> sfx.key().modId().equals(gameCode));
        if (!selectedTrack && !selectedSfx) return SessionExternalContentView.EMPTY;
        PreparedAudioSession audio = preparer.prepare(effective, registry, sfxRegistry, outputRate,
                gameCode, cartridge ? loadedRom.get() : null);
        PreparedModMusic music;
        try {
            music = PreparedModMusic.build(effective, registry, sfxRegistry, audio, outputRate,
                    stock ? null : gameCode);
        } catch (RuntimeException error) {
            audio.close();
            throw error;
        }
        return SessionExternalContentView.fromPreparedMusic(music, gameCode);
    }

    /**
     * Builds the normal-boot loader. Root resolution and every filesystem operation
     * remain inside the returned supplier, after {@link #installAtBoot} applies policy.
     */
    public static Supplier<ModSubsystem> normalBootLoader(
            Supplier<Path> rootSupplier, ModInputLimits limits,
            ModCatalogValidator.StockMusicDomain stockMusicDomain,
            SessionAudioBoundary audioBoundary) {
        return normalBootLoader(rootSupplier, limits, stockMusicDomain, audioBoundary,
                BundledModSource.Locator.NONE);
    }

    /**
     * Normal-boot loader that also offers the mods bundled with this engine build. The locator
     * runs inside the returned supplier, so deterministic boots never discover or extract them;
     * explicit development runs skip them so the development mod stays the sole owner.
     */
    public static Supplier<ModSubsystem> normalBootLoader(
            Supplier<Path> rootSupplier, ModInputLimits limits,
            ModCatalogValidator.StockMusicDomain stockMusicDomain,
            SessionAudioBoundary audioBoundary, BundledModSource.Locator bundledLocator) {
        return normalBootLoader(rootSupplier, limits, stockMusicDomain, audioBoundary, bundledLocator, () -> null);
    }

    static Supplier<ModSubsystem> normalBootLoader(
            Supplier<Path> rootSupplier, ModInputLimits limits,
            ModCatalogValidator.StockMusicDomain stockMusicDomain,
            SessionAudioBoundary audioBoundary, BundledModSource.Locator bundledLocator,
            Supplier<Rom> loadedRom) {
        Objects.requireNonNull(rootSupplier, "rootSupplier");
        Objects.requireNonNull(limits, "limits");
        Objects.requireNonNull(stockMusicDomain, "stockMusicDomain");
        Objects.requireNonNull(audioBoundary, "audioBoundary");
        Objects.requireNonNull(bundledLocator, "bundledLocator");
        Objects.requireNonNull(loadedRom, "loadedRom");
        return () -> {
            Path declared = Objects.requireNonNull(rootSupplier.get(), "mod root");
            Path root = declared.toAbsolutePath().normalize();
            if (!declared.equals(root)) {
                throw new IllegalArgumentException("Mod root supplier must return an absolute normalized path");
            }
            DevelopmentModSource development = null;
            var normal = new ExternalContentPolicy(ExternalContentMode.NORMAL);
            boolean external = normal.mayImportMods();
            java.util.Optional<Path> developmentPath = external
                    ? DevelopmentModSource.configuredPath() : java.util.Optional.empty();
            if (developmentPath.isPresent()) {
                try {
                    development = DevelopmentModSource.snapshot(developmentPath.orElseThrow(), limits);
                } catch (java.io.IOException failure) {
                    throw new IllegalStateException("Unable to snapshot explicit development mod", failure);
                }
            }
            ModStateStore stateStore = development == null ? new ModStateStore(root, limits) : null;
            ModStateStore.LoadResult loaded = stateStore == null ? null : stateStore.load();
            ModState loadedState = loaded == null ? ModState.EMPTY : loaded.state();
            Set<String> enabledInState = new java.util.HashSet<>();
            Set<String> disabledInState = new java.util.HashSet<>();
            for (ModState.Entry entry : loadedState.entries()) {
                if (entry.enabled()) enabledInState.add(entry.id());
                else disabledInState.add(entry.id());
            }
            BundledModSource bundled = BundledModSource.EMPTY;
            boolean completed=false;
            try {
            if (development == null) {
                bundled = Objects.requireNonNull(
                        bundledLocator.openForBoot(limits, enabledInState, disabledInState),
                        "bundled mod source");
            }
            Set<String> activeIds = new java.util.HashSet<>(enabledInState);
            for (String bundledId : bundled.reservedIds()) {
                if (bundled.isEnabledByDefault(bundledId) && !disabledInState.contains(bundledId)) {
                    activeIds.add(bundledId);
                }
            }
            CatalogueClient catalogue = null;
            CatalogueClient official = null;
            List<ModCatalogEntry> userInstalled = List.of();
            List<ModCatalogEntry> scanned;
            boolean hasDeferredMarketplace = false;
            Map<String, String> signed = Map.of();
            if (development != null) {
                scanned = development.scan();
            } else {
                var installed = new java.util.ArrayList<ModCatalogEntry>();
                if (external) installed.addAll(new DefaultModRepositoryScanner(limits).scan(root));
                userInstalled = List.copyOf(installed);
                if (normal.mayImportCatalogueData()) {
                    var reserved = new java.util.HashSet<String>();
                    for (var entry : installed)
                        if (entry instanceof ModDescriptor item) reserved.add(item.manifest().id());
                    official = CatalogueClient.official(root, reserved, external);
                    reserved.addAll(bundled.reservedIds());
                    if (official != null) {
                        var builtIn = new LinkedHashMap<String, com.openggf.mods.marketplace.ModShelf.Version>();
                        for (var own : bundled.shipped()) builtIn.put(own.id(),
                                new com.openggf.mods.marketplace.ModShelf.Version(own.version().toString(), own.size(), own.sha256()));
                        official = official.withBuiltIn(builtIn);
                        // Our own mods which are switched off are not read until the Mods page opens.
                        var ours = official.scanInstalled(activeIds);
                        installed.addAll(ours);
                        signed = official.trusted(ours);
                        reserved.addAll(signed.keySet());
                    }
                    catalogue = CatalogueClient.configured(root, reserved, external);
                    if (catalogue != null) {
                        installed.addAll(catalogue.scanInstalled(activeIds));
                    }
                }
                hasDeferredMarketplace = installed.stream().skip(userInstalled.size())
                        .anyMatch(entry -> entry instanceof ModDescriptor descriptor
                                && !activeIds.contains(descriptor.manifest().id()));
                scanned = bundled.withUserEntries(installed, signed);
                // If an active mod declares a dependency on a switched-off bundled mod, materialize
                // that bundled entry now so EffectiveCatalogBuilder reports DEPENDENCY_DISABLED
                // (and version/baseGame checks) rather than DEPENDENCY_MISSING.
                while (bundled.hasDeferred()) {
                    Set<String> deferredBundled = bundled.deferredIds();
                    Set<String> needed = new java.util.HashSet<>();
                    for (ModCatalogEntry entry : scanned) {
                        if (entry instanceof ModDescriptor descriptor
                                && activeIds.contains(descriptor.manifest().id())) {
                            for (com.openggf.mods.ModDependency dep : descriptor.manifest().dependencies()) {
                                if (deferredBundled.contains(dep.id())) needed.add(dep.id());
                            }
                        }
                    }
                    if (needed.isEmpty()) break;
                    bundled.materializeDeferredIds(needed, limits);
                    scanned = bundled.withUserEntries(installed, signed);
                }
            }
            Set<String> eagerValidationIds = development == null ? activeIds : null;
            ModCatalogValidator.ValidationResult validated = new ModCatalogValidator(
                    root, limits, stockMusicDomain).validate(scanned, eagerValidationIds);
            BootTrustReconciliation trust;
            ModState startup;
            var derivedTrust = new LinkedHashMap<>(bundled.trustedSha256ById());
            if (development == null) {
                trust = reconcileBootTrust(loadedState, validated.entries(), stateStore::save);
                signed = official == null ? Map.of() : official.trusted(validated.entries());
                startup = bundled.applyStartupDefaults(trust.state(), validated.entries(), signed);
                if (official != null) {
                    derivedTrust.putAll(signed);
                    startup = CatalogueClient.trust(startup, signed);
                }
            } else {
                ModDescriptor descriptor = validated.entries().stream()
                        .filter(ModDescriptor.class::isInstance).map(ModDescriptor.class::cast)
                        .findFirst().orElseThrow(() -> new IllegalStateException("Development descriptor invalid"));
                startup = new ModState(ModState.CURRENT_FORMAT_VERSION,List.of(new ModState.Entry(
                        descriptor.manifest().id(),true,0,descriptor.containsCode(),
                        descriptor.containsCode()?descriptor.sha256():null)));
                trust = new BootTrustReconciliation(startup,
                        descriptor.containsCode()?Set.of(descriptor.manifest().id()):Set.of(),Map.of());
            }
            ModCatalog catalog = new EffectiveCatalogBuilder().build(validated.entries(), startup);
            if(development!=null&&catalog.effective().orderedEnabled().size()!=1)
                throw new IllegalStateException("Development mod must be the sole effective owner");
            PendingModStateEditor editor = development == null ? new PendingModStateEditor(
                    startup, catalog.scanned(), stateStore, derivedTrust, bundled.deferredIds()) : null;
            ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
            trust.findings().forEach(findings::replaceOwner);
            ModAudioPreparer preparer = new ModAudioPreparer(root, limits, findings,
                    editor == null ? owners -> new ModStateSaveResult.Saved()
                            : ModAudioPreparer.FailureStateSink.pending(editor));
            Set<String> trustedOwners = development == null
                    ? startup.trustedCodeOwners(validated.entries())
                    : validated.entries().stream().filter(entry -> entry instanceof com.openggf.mods.ModDescriptor)
                    .map(entry -> ((com.openggf.mods.ModDescriptor) entry).manifest().id())
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            ModSubsystem subsystem = new ModSubsystem(catalog, editor, findings,
                    preparedAudioFactory(preparer, catalog.effective(), validated.registry(),
                            validated.sfxRegistry(), loadedRom),
                    audioBoundary, new ExternalContentPolicy(ExternalContentMode.NORMAL),
                    trustedOwners, startup);
            if (development != null) {
                subsystem.bootSource = development;
                subsystem.bootResourceClose = development::close;
            } else {
                subsystem.bootSource = bundled;
                subsystem.bootResourceClose = bundled::close;
            }
            if (loaded != null) subsystem.unreadChoices = unreadChoices(loaded);
            subsystem.catalogue = catalogue;
            subsystem.official = official;
            if (official != null)
                subsystem.shelf = new CatalogueShelf(official, catalogue, root, ModSubsystem::gameAvailable);
            if (development == null) {
                boolean hasUnvalidatedDescriptor = false;
                Map<String, ModDescriptor> validatedEagerById = new LinkedHashMap<>();
                for (ModCatalogEntry entry : validated.entries()) {
                    if (entry instanceof ModDescriptor descriptor) {
                        if (activeIds.contains(descriptor.manifest().id())) {
                            validatedEagerById.put(descriptor.manifest().id(), descriptor);
                        } else {
                            hasUnvalidatedDescriptor = true;
                        }
                    }
                }
                if (bundled.hasDeferred() || hasDeferredMarketplace || hasUnvalidatedDescriptor) {
                    subsystem.deferredManager = new DeferredManagerState(root, limits, stockMusicDomain,
                            trust.state(), userInstalled, Set.copyOf(activeIds),
                            Map.copyOf(validatedEagerById));
                }
            }
            completed=true;
            return subsystem;
            } finally {
                if(!completed&&development!=null)development.close();
                if(!completed)bundled.close();
            }
        };
    }

    /** What to tell the player when their mod choices could not be read. A damaged file was set aside. */
    private static java.util.Optional<String> unreadChoices(ModStateStore.LoadResult loaded) {
        return loaded.message().map(reason -> com.openggf.i18n.UiMessages.text(loaded.quarantinedPath().isPresent()
                ? "settings.mods.recovered_all_notice" : "menu.mods.settings_unreadable"));
    }

    /** The message about unread mod choices, once per game start. */
    synchronized java.util.Optional<String> takeUnreadChoices() {
        var message = unreadChoices;
        unreadChoices = java.util.Optional.empty();
        return message;
    }

    static BootTrustReconciliation reconcileBootTrust(
            ModState loaded, List<? extends ModCatalogEntry> scanned,
            Function<ModState, ModStateSaveResult> saver) {
        Objects.requireNonNull(loaded, "loaded");
        Objects.requireNonNull(scanned, "scanned");
        Objects.requireNonNull(saver, "saver");
        ModState reconciled = loaded.revokeMismatchedTrust(scanned);
        Map<String, List<ModFinding>> findings = new LinkedHashMap<>();
        if (!reconciled.equals(loaded)) {
            ModStateSaveResult saveResult = Objects.requireNonNull(
                    saver.apply(reconciled), "trust revocation save result");
            if (saveResult instanceof ModStateSaveResult.Failed failed) {
                Map<String, ModState.Entry> reconciledById = new LinkedHashMap<>();
                reconciled.entries().forEach(entry -> reconciledById.put(entry.id(), entry));
                for (ModState.Entry previous : loaded.entries()) {
                    ModState.Entry current = reconciledById.get(previous.id());
                    if (previous.trusted() && current != null && !current.trusted()) {
                        findings.put(previous.id(), List.of(new ModFinding(
                                ModFindingSeverity.WARNING, "TRUST_REVOCATION_SAVE_FAILED",
                                "Jar hash changed; trust was revoked in memory but modstate.json "
                                        + "could not be updated: " + failed.message(), null)));
                    }
                }
            }
        }
        return new BootTrustReconciliation(reconciled,
                reconciled.trustedCodeOwners(scanned), findings);
    }

    record BootTrustReconciliation(ModState state, Set<String> trustedCodeOwners,
                                   Map<String, List<ModFinding>> findings) {
        BootTrustReconciliation {
            state = Objects.requireNonNull(state, "state");
            trustedCodeOwners = Set.copyOf(Objects.requireNonNull(
                    trustedCodeOwners, "trustedCodeOwners"));
            Map<String, List<ModFinding>> copied = new LinkedHashMap<>();
            Objects.requireNonNull(findings, "findings")
                    .forEach((owner, ownerFindings) -> copied.put(owner, List.copyOf(ownerFindings)));
            findings = Map.copyOf(copied);
        }
    }

    @FunctionalInterface
    public interface SessionViewFactory {
        SessionExternalContentView prepare(int outputRate, String gameCode);

        default SessionExternalContentView prepare(int outputRate, String gameCode, Set<String> owners) {
            return prepare(outputRate, gameCode);
        }
    }

    public interface SessionAudioBoundary {
        void install(StreamedMusicPort port);
        void clear();

        static SessionAudioBoundary audioManager(AudioManager audio) {
            Objects.requireNonNull(audio, "audio");
            audio.setStreamedMusicSessionInvalidator(
                    () -> ModSubsystem.current().invalidateSessionPresentation());
            return new SessionAudioBoundary() {
                @Override public void install(StreamedMusicPort port) {
                    audio.installStreamedMusicPort(port);
                }
                @Override public void clear() {
                    audio.resetStreamedMusicPort();
                }
            };
        }
    }

    private static final class DirectSessionAudioBoundary implements SessionAudioBoundary {
        private StreamedMusicPort owned = StreamedMusicPort.EMPTY;
        @Override public synchronized void install(StreamedMusicPort port) {
            owned = Objects.requireNonNull(port, "port");
        }
        @Override public synchronized void clear() {
            StreamedMusicPort previous = owned;
            owned = StreamedMusicPort.EMPTY;
            previous.close();
        }
    }
}
