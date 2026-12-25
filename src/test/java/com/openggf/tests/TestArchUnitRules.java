package com.openggf.tests;

import com.openggf.architecture.CompositionRoot;
import com.openggf.camera.Camera;
import com.openggf.game.GameStateManager;
import com.openggf.game.CheckpointState;
import com.openggf.game.GameServices;
import com.openggf.game.EngineOnly;
import com.openggf.game.ModApi;
import com.openggf.game.animation.AnimatedTileChannelGraph;
import com.openggf.game.dataselect.CrossGameDataSelectPresentations;
import com.openggf.game.mutation.ZoneLayoutMutationPipeline;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.render.SpecialRenderEffectRegistry;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.Sonic2LevelAnimationManager;
import com.openggf.game.sonic3k.Sonic3kLevelAnimationManager;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.sonic3k.dataselect.S3kDataSelectManager;
import com.openggf.game.session.EditorModeContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.game.zone.ZoneRuntimeRegistry;
import com.openggf.graphics.FadeManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelRenderer;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectServices;
import com.openggf.physics.CollisionSystem;
import com.openggf.physics.TerrainCollisionManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.timer.TimerManager;
import com.openggf.level.ParallaxManager;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.CacheMode;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.freeze.FreezingArchRule;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bytecode-level architectural invariants.
 *
 * <p>Source-text hazards that should also fail on comments, unused imports, or
 * string literals stay in {@link TestArchitecturalReviewGuard}.
 */
@AnalyzeClasses(
        locations = SharedArchUnitClasses.ProductionLocations.class,
        cacheMode = CacheMode.FOREVER)
class TestArchUnitRules {
    private static final String GAME_SERVICES = GameServices.class.getName();
    private static final String SESSION_MANAGER = SessionManager.class.getName();
    private static final String ENGINE_SERVICES = EngineServices.class.getName();
    private static final String WORLD_SESSION = WorldSession.class.getName();
    private static final String GAMEPLAY_MODE_CONTEXT = GameplayModeContext.class.getName();
    private static final String EDITOR_MODE_CONTEXT = EditorModeContext.class.getName();
    private static final String ZONE_RUNTIME_REGISTRY = ZoneRuntimeRegistry.class.getName();
    private static final String PALETTE_OWNERSHIP_REGISTRY = PaletteOwnershipRegistry.class.getName();
    private static final String ANIMATED_TILE_CHANNEL_GRAPH = AnimatedTileChannelGraph.class.getName();
    private static final String ZONE_LAYOUT_MUTATION_PIPELINE = ZoneLayoutMutationPipeline.class.getName();
    private static final String SPECIAL_RENDER_EFFECT_REGISTRY = SpecialRenderEffectRegistry.class.getName();
    private static final String ADVANCED_RENDER_MODE_CONTROLLER = AdvancedRenderModeController.class.getName();
    private static final String REWIND_REGISTRY = RewindRegistry.class.getName();
    // Chaos consumers interpret immutable policy values and callback-scoped API ports.
    // Exact names keep concrete mod hosts, catalogues and future unrelated contracts
    // outside this exception; neither an entire package nor every @ModApi type is allowed.
    private static final Set<String> GAME_MUTATOR_CONTRACT_TYPES = Set.of(
            "MutatorPolicy", "MutatorPolicy$DrySonicGravity", "MutatorPolicy$PlayerStealth",
            "MutatorPolicy$Ringfall", "MutatorPolicy$BigHead", "MutatorPolicy$MonitorFilter",
            "MutatorPolicy$NoCheckpoints", "MutatorPolicy$NoRings", "MutatorPolicy$GameplaySpeed",
            "MutatorPolicy$NoSpecialStages", "MutatorPolicy$NoBonusStages",
            "MutatorPolicy$DefeatKnockback", "MutatorPolicy$Target", "MutatorPolicy$HeadTarget",
            "AudioEffectPolicy", "AudioEffectPolicy$Mode",
            "ChallengePolicy", "ChallengePolicy$Kind",
            "EncounterPolicy", "EncounterPolicy$Kind", "EncounterPolicy$Side",
            "EnemyRulePolicy", "EnemyRulePolicy$Kind", "FluidContextPolicy", "GameplayHoldPolicy",
            "HudPresentationPolicy", "HudPresentationPolicy$Mode",
            "InputControlPolicy", "InputControlPolicy$Mode",
            "NativePowerupPolicy", "NativePowerupPolicy$Kind",
            "ObjectFieldPolicy", "ObjectFieldPolicy$Target", "ObjectFieldPolicy$Mode",
            "OverlayPolicy", "OverlayPolicy$Mode", "PlayerMotionPolicy", "PlayerMotionPolicy$Mode",
            "ProjectileRulePolicy", "ProjectileRulePolicy$Kind",
            "RelocationPolicy", "RelocationPolicy$Kind", "RingEconomyPolicy", "RingEconomyPolicy$Kind",
            "ScenePresentationPolicy", "ScenePresentationPolicy$Mode", "SignedGravityPolicy",
            "SpringResponsePolicy", "SpritePresentationPolicy", "SpritePresentationPolicy$Mode",
            "SpritePresentationPolicy$Target", "TransportPolicy", "TransportPolicy$Kind",
            "MutatorCapability", "MutatorSupportProfile", "TemporaryMutators",
            "TemporaryMutators$ActivationResult", "TemporaryMutators$ActiveActivation",
            "TemporaryMutators$Availability", "TemporaryMutators$ActivationOutcome");
    private static final Set<String> LEVEL_MUTATOR_CONTRACT_TYPES = Set.of(
            "MutatorPolicy", "ObjectFieldPolicy", "ObjectFieldPolicy$Target", "ObjectFieldPolicy$Mode",
            "ScenePresentationPolicy", "ScenePresentationPolicy$Mode");
    private static final java.util.Set<String> CORE_RUNTIME_CYCLE_CLUSTER_SLICES = java.util.Set.of(
            "audio",
            "camera",
            "control",
            "data",
            "debug",
            "editor",
            "game",
            "graphics",
            "level",
            "physics",
            "sprites",
            "testmode",
            "timer",
            "tools",
            "trace",
            "util");
    private static final Set<String> CORE_RUNTIME_TOP_LEVEL_DEPENDENCY_EDGES = Set.of(
            // The session composition root owns the player screen, inputs, selected ROM
            // bytes and worker save handoff. Core consumers never select a worker.
            "isolation -> audio",
            "isolation -> control",
            "isolation -> data",
            "isolation -> game",
            "isolation -> graphics",
            // Cross-host services and portable primitives are a dependency-free leaf.
            "audio -> platform",
            "control -> platform",
            "data -> platform",
            "debug -> platform",
            "editor -> platform",
            "game -> platform",
            "graphics -> platform",
            "level -> platform",
            "sprites -> platform",
            "tools -> platform",
            // Offscreen capture contexts share the desktop window's OpenGL version fallback.
            "tools -> desktop",
            "trace -> platform",
            "util -> platform",
            // Factory-only Jackson setup is shared across hosts, without engine callbacks.
            "editor -> serialization",
            "game -> serialization",
            "graphics -> serialization",
            "tools -> serialization",
            "trace -> serialization",
            // Stock game IDs and media kinds are data shared with configuration and Stageplay.
            // The Stageplay owner rule verifies the catalogue has no engine dependencies.
            "editor -> catalog",
            "game -> catalog",
            "tools -> catalog",
            "trace -> catalog",
            // Host wording is shared by menus, editor and trace UI. The locale owner
            // activates only the graphics text context; it owns no gameplay service.
            "editor -> i18n",
            "game -> i18n",
            "testmode -> i18n",
            "i18n -> graphics",
            "audio -> configuration",
            "audio -> data",
            "audio -> debug",
            "audio -> game",
            // Exact-owner native audio intake reuses stateless caller provenance;
            // this grants no runtime lookup and introduces no audio -> mods edge.
            "audio -> util",
            // Offline benchmark harness. `bench` is a leaf: it consumes the
            // profiler's raw-sample interface from `debug` and depends on
            // nothing else in the runtime, and only the CLI tools consume it.
            // Nothing in the engine may depend on `bench` — measurement code
            // must never become something gameplay code reaches for.
            "bench -> debug",
            "tools -> bench",
            "camera -> configuration",
            "camera -> game",
            "camera -> sprites",
            // Live button labels share the stateless GLFW key-name codec. Control
            // consumes no configuration service; this leaf has no runtime dependencies.
            "control -> configuration",
            "capture -> audio",
            "data -> configuration",
            "data -> game",
            "debug -> camera",
            "debug -> configuration",
            "debug -> control",
            "debug -> game",
            "debug -> graphics",
            "debug -> level",
            "debug -> physics",
            "debug -> sprites",
            "editor -> camera",
            "editor -> control",
            "editor -> debug",
            "editor -> game",
            "editor -> graphics",
            "editor -> level",
            // Authored import/export reuses bounded assets and the strict baked-level
            // data contract; editor_host_data_dependencies_use_only_explicit_owners
            // keeps these two edges closed to general creator execution/registration.
            "editor -> io",
            "editor -> mods",
            // Reuse the canonical art converter, no-clobber package publisher and pure
            // screenplay compiler/decompiler; editor_host_data_dependencies_use_only_explicit_owners
            // permits only those tool contracts, each from its named editor owner.
            "editor -> tools",
            // Authoring consumes the shared directing values/controller; its menus stay in editor.
            // stageplay_boundaries_have_explicit_owners keeps these new edges narrow and rejects
            // any runtime dependency back on editor or the offline capture tool.
            "editor -> stageplay",
            "tools -> stageplay",
            // Route tapes (shared route planner, 2026-11-02): the core owns the lossless row
            // codec and script grammar at the controller boundary, so it reads the recorded
            // input records. tools composes the engine host and the authoring front-ends; the
            // core never reaches the gameplay runtime.
            "route -> debug",
            "route -> game",
            // Point goals steer through the one numeric owner, NativeRouteSteering.
            "route -> sprites",
            "tools -> route",
            // The trusted engine route host reads native facing (physics.Direction) into samples.
            "tools -> physics",
            // Both editors present route tapes through the planner facade and value types only.
            "editor -> route",
            "stageplay -> audio",
            "stageplay -> camera",
            "stageplay -> physics",
            "stageplay -> control",
            "stageplay -> data",
            "stageplay -> game",
            "stageplay -> graphics",
            "stageplay -> level",
            "stageplay -> sprites",
            // Frozen input tracks reach the live world through the lossless recorded-input conversion.
            "stageplay -> debug",
            // Only the bounded world presenter consumes the shared FBO binding helper.
            "stageplay -> util",
            "game -> architecture",
            "game -> audio",
            "game -> camera",
            "game -> configuration",
            "game -> control",
            "game -> data",
            "game -> debug",
            "game -> ghost",
            "game -> graphics",
            "game -> level",
            // GameplayObserver ports and host-interpreted policy values are canonical
            // Mod API contracts. The exact-target guard below rejects mod host types.
            "game -> mods",
            "game -> physics",
            "game -> sprites",
            "game -> testmode",
            "game -> timer",
            "game -> tools",
            "game -> trace",
            "game -> util",
            "game -> version",
            "graphics -> camera",
            "graphics -> configuration",
            "graphics -> control",
            "graphics -> debug",
            "graphics -> game",
            "graphics -> level",
            "graphics -> sprites",
            "graphics -> util",
            "integration -> game",
            "integration -> level",
            "level -> audio",
            "level -> camera",
            "level -> configuration",
            "level -> data",
            "level -> debug",
            "level -> editor",
            "level -> game",
            "level -> graphics",
            "level -> io",
            // Ring fields and scene composition consume only the explicitly listed
            // immutable semantic policies; creator host implementations stay outside.
            "level -> mods",
            "level -> physics",
            "level -> sprites",
            "level -> testmode",
            "level -> tools",
            "level -> trace",
            "level -> util",
            // Standalone mod audio (PreparedSfxCursor) plays through the audio-owned
            // StreamedMusicPort.SfxRef seam; audio never depends back on mods. Phase 3's
            // prepared one-shot SFX cursor implements the same audio-owned boundary used
            // by standalone and patched games.
            "mods -> audio",
            // Mod API 0.7's GameplayInputFilter intentionally consumes the canonical
            // control-owned PlayerInputState value. Reusing the immutable engine input
            // vocabulary avoids a second mod-only input model; control does not depend
            // back on mods.
            "mods -> control",
            // OwnerAwareStandaloneModule reads engine ROM/data (com.openggf.data) to
            // build bounded creator asset roots; data never depends back on mods. Phase 3's
            // standalone fault boundary wraps the legacy Game/Rom return surface so creator
            // callbacks stay bounded and ROM exposure is rejected.
            "mods -> data",
            // Phase 2's creator-facing ModContext intentionally accepts GamePatch;
            // the engine-owned ModRuntime then freezes PatchOwner/RegisteredPatch
            // plans for ModuleResolutionService without exposing mutable state.
            "mods -> game",
            // EmptyObjectArtProvider (the mod-gap-fixes standalone object-art overlay
            // fallback) implements the engine's ObjectArtProvider contract, whose
            // ensurePatternsCached signature takes the graphics-owned GraphicsManager
            // and whose getAnimations returns the sprites-owned SpriteAnimationSet;
            // graphics and sprites never depend back on mods. (PatternSpriteRenderer
            // is level-owned and rides the pre-existing mods -> level edge.)
            "mods -> graphics",
            // Phase 2 explicitly chooses mods -> level: creator registrations retain
            // the canonical ObjectFactory vocabulary instead of defining a parallel
            // mod-only object abstraction that would drift from engine behavior.
            "mods -> level",
            // See the "mods -> graphics" note above: EmptyObjectArtProvider's
            // ObjectArtProvider implementation also references sprites.animation's
            // SpriteAnimationSet.
            "mods -> sprites",
            // Mod API 0.7's ROM-art intake (RomArtMaterializer) deliberately reuses the
            // engine's existing decompression pipeline (util.PatternDecompressor,
            // util.DplcStaticFlattener) instead of duplicating parsers; util is a leaf
            // utility package and never depends back on mods.
            "mods -> util",
            "physics -> camera",
            "physics -> game",
            "physics -> level",
            "physics -> sprites",
            "render -> debug",
            "render -> game",
            "sprites -> audio",
            "sprites -> camera",
            "sprites -> configuration",
            "sprites -> control",
            "sprites -> data",
            "sprites -> game",
            "sprites -> graphics",
            "sprites -> level",
            "sprites -> physics",
            "sprites -> timer",
            "sprites -> trace",
            // Engine-only motion bindings share the same stateless caller check as
            // audio; the helper supplies provenance, never mutable runtime services.
            "sprites -> util",
            "testmode -> camera",
            "testmode -> configuration",
            "testmode -> control",
            "testmode -> debug",
            "testmode -> game",
            "testmode -> graphics",
            "testmode -> sprites",
            "testmode -> trace",
            "timer -> audio",
            "timer -> game",
            "timer -> level",
            "timer -> sprites",
            "tools -> audio",
            "tools -> camera",
            "tools -> capture",
            "tools -> configuration",
            "tools -> control",
            "tools -> data",
            "tools -> debug",
            "tools -> game",
            "tools -> graphics",
            // Mod-support Phase 2 Task 16 keeps the SDK validator thin by reusing
            // the engine's bounded asset-root and canonical mod validation contracts.
            "tools -> io",
            "tools -> level",
            "tools -> mods",
            // The bundled-mod packager checks each build's default master address with the
            // engine's own parser (MasterDiscoveryCheck), so build and runtime cannot disagree;
            // net has no back-edge to tools and does not join the cycle cluster.
            "tools -> net",
            "tools -> sprites",
            "tools -> trace",
            // Offline capture provenance consumes the leaf build-identity package;
            // version has no runtime back-edge and does not join the cycle cluster.
            "tools -> version",
            "trace -> camera",
            "trace -> configuration",
            "trace -> debug",
            "trace -> game",
            "trace -> level",
            "trace -> physics",
            "trace -> sprites",
            "util -> data",
            "util -> game",
            "util -> level");
    private static final String[] RUNTIME_MANAGER_SINGLETONS = {
            Camera.class.getName(),
            LevelManager.class.getName(),
            SpriteManager.class.getName(),
            GameStateManager.class.getName(),
            TimerManager.class.getName(),
            FadeManager.class.getName(),
            CollisionSystem.class.getName(),
            TerrainCollisionManager.class.getName(),
            WaterSystem.class.getName(),
            ParallaxManager.class.getName()
    };

    private static DescribedPredicate<JavaConstructorCall> targetOwnerNamed(String... fullyQualifiedNames) {
        return new DescribedPredicate<>("target owner named " + String.join(", ", fullyQualifiedNames)) {
            @Override
            public boolean test(JavaConstructorCall input) {
                String targetOwnerName = input.getTargetOwner().getName();
                for (String fullyQualifiedName : fullyQualifiedNames) {
                    if (targetOwnerName.equals(fullyQualifiedName)) {
                        return true;
                    }
                }
                return false;
            }
        };
    }

    private static DescribedPredicate<JavaMethodCall> targetMethodNamedOnOwner(
            String methodName, String... fullyQualifiedNames) {
        return new DescribedPredicate<>(
                "target method named " + methodName + " on " + String.join(", ", fullyQualifiedNames)) {
            @Override
            public boolean test(JavaMethodCall input) {
                if (!input.getTarget().getName().equals(methodName)) {
                    return false;
                }
                String targetOwnerName = input.getTargetOwner().getName();
                for (String fullyQualifiedName : fullyQualifiedNames) {
                    if (targetOwnerName.equals(fullyQualifiedName)) {
                        return true;
                    }
                }
                return false;
            }
        };
    }

    private static DescribedPredicate<JavaClass> inTopLevelSlice(String slice) {
        return new DescribedPredicate<>("top-level com.openggf." + slice + " slice") {
            @Override
            public boolean test(JavaClass input) {
                return slice.equals(topLevelCoreRuntimeSlice(input));
            }
        };
    }

    private static DescribedPredicate<JavaClass> modApiMarkerType() {
        return new DescribedPredicate<>("the @ModApi and @EngineOnly compatibility markers") {
            @Override
            public boolean test(JavaClass input) {
                return isCompatibilityMarker(input);
            }
        };
    }

    private static boolean isCompatibilityMarker(JavaClass input) {
        return input.getName().equals(ModApi.class.getName())
                || input.getName().equals(EngineOnly.class.getName());
    }

    private static boolean approvedGameplayModContractTarget(String originSlice, JavaClass target) {
        String name = target.getName();
        if (originSlice.equals("game") && Set.of(
                "com.openggf.mods.ui.PixelCanvas", "com.openggf.mods.scene.SceneImage").contains(name)) {
            return true;
        }
        String prefix = "com.openggf.mods.mutators.";
        if (!name.startsWith(prefix)) {
            return false;
        }
        String type = name.substring(prefix.length());
        return switch (originSlice) {
            case "game" -> GAME_MUTATOR_CONTRACT_TYPES.contains(type);
            case "level" -> LEVEL_MUTATOR_CONTRACT_TYPES.contains(type);
            default -> false;
        };
    }

    private static DescribedPredicate<JavaClass> gameplayModContractTargets(String originSlice) {
        return new DescribedPredicate<>("explicit " + originSlice + "-owned Mod API contract targets") {
            @Override
            public boolean test(JavaClass input) {
                return approvedGameplayModContractTarget(originSlice, input);
            }
        };
    }

    private static DescribedPredicate<JavaClass> modApiDocumentationTool() {
        return new DescribedPredicate<>("the two release-only Mod API tools") {
            @Override
            public boolean test(JavaClass input) {
                return Set.of(
                        "com.openggf.tools.modsdk.ModApiJavadocTool",
                        "com.openggf.tools.modsdk.ModApiSdkPackager").contains(input.getName());
            }
        };
    }

    private static DescribedPredicate<JavaClass> modApiInventoryType() {
        return new DescribedPredicate<>("the canonical Mod API inventory") {
            @Override
            public boolean test(JavaClass input) {
                return input.getName().equals("com.openggf.mods.code.ModApiSurfaceInventory");
            }
        };
    }

    private static DescribedPredicate<JavaConstructorCall> targetIsConcreteSonicProvider() {
        return new DescribedPredicate<>(
                "target is a concrete Sonic module, detector, profile, art, or object provider class") {
            @Override
            public boolean test(JavaConstructorCall input) {
                String packageName = input.getTargetOwner().getPackageName();
                if (!packageName.startsWith("com.openggf.game.sonic1")
                        && !packageName.startsWith("com.openggf.game.sonic2")
                        && !packageName.startsWith("com.openggf.game.sonic3k")) {
                    return false;
                }
                String simpleName = input.getTargetOwner().getSimpleName();
                return (simpleName.startsWith("Sonic1")
                        || simpleName.startsWith("Sonic2")
                        || simpleName.startsWith("Sonic3k")
                        || simpleName.startsWith("S3k"))
                        && (simpleName.contains("GameModule")
                        || simpleName.contains("RomDetector")
                        || simpleName.contains("Profile")
                        || simpleName.contains("ObjectArt")
                        || simpleName.contains("PlayerArt")
                        || simpleName.contains("DustArt")
                        || simpleName.contains("ObjectRegistry")
                        || simpleName.contains("ObjectPlacement")
                        || simpleName.contains("ObjectInstance"));
            }
        };
    }

    @ArchTest
    static final ArchRule sonic2_level_animation_manager_exposes_rewind_snapshots =
            classes().that().haveFullyQualifiedName(Sonic2LevelAnimationManager.class.getName())
                    .should().beAssignableTo(RewindSnapshottable.class);

    @ArchTest
    static final ArchRule sonic3k_level_animation_manager_exposes_rewind_snapshots =
            classes().that().haveFullyQualifiedName(Sonic3kLevelAnimationManager.class.getName())
                    .should().beAssignableTo(RewindSnapshottable.class);

    @ArchTest
    static final ArchRule object_services_interface_does_not_depend_on_game_services =
            noClasses().that().haveFullyQualifiedName(ObjectServices.class.getName())
                    .should().dependOnClassesThat().haveFullyQualifiedName(GameServices.class.getName());

    @ArchTest
    static final ArchRule checkpoint_state_does_not_depend_on_sonic3k_level_events =
            noClasses().that().haveFullyQualifiedName(CheckpointState.class.getName())
                    .should().dependOnClassesThat().haveFullyQualifiedName(Sonic3kLevelEventManager.class.getName());

    @ArchTest
    static final ArchRule shared_level_layer_does_not_depend_on_sonic3k_zone_constants =
            noClasses().that().haveFullyQualifiedName(LevelManager.class.getName())
                    .or().haveFullyQualifiedName(LevelRenderer.class.getName())
                    .should().dependOnClassesThat().haveFullyQualifiedName(Sonic3kZoneIds.class.getName());

    @ArchTest
    static final ArchRule sonic_one_and_two_modules_do_not_depend_on_s3k_data_select_manager =
            noClasses().that().haveFullyQualifiedName(Sonic1GameModule.class.getName())
                    .or().haveFullyQualifiedName(Sonic2GameModule.class.getName())
                    .should().dependOnClassesThat().haveFullyQualifiedName(S3kDataSelectManager.class.getName());

    @ArchTest
    static final ArchRule shared_data_select_layer_does_not_depend_on_sonic3k_delegates =
            noClasses().that().haveFullyQualifiedName(CrossGameDataSelectPresentations.class.getName())
                    .should().dependOnClassesThat().resideInAPackage("com.openggf.game.sonic3k..");

    @ArchTest
    static final ArchRule production_code_does_not_call_runtime_manager_singletons =
            noClasses().that()
                    .doNotHaveFullyQualifiedName(GAME_SERVICES)
                    .should().callMethodWhere(targetMethodNamedOnOwner("getInstance", RUNTIME_MANAGER_SINGLETONS))
                    .as("production code should not call runtime-owned manager getInstance() methods directly")
                    .because("runtime-owned managers should be reached through GameServices or injected ObjectServices");

    @ArchTest
    static final ArchRule package_slices_are_free_of_cycles =
            FreezingArchRule.freeze(slices().matching("com.openggf.(*)..")
                            .should().beFreeOfCycles()
                            .ignoreDependency(inTopLevelSlice("audio"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("audio"), inTopLevelSlice("data"))
                            .ignoreDependency(inTopLevelSlice("audio"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("audio"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("camera"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("camera"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("camera"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("capture"), inTopLevelSlice("audio"))
                            .ignoreDependency(inTopLevelSlice("data"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("data"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("physics"))
                            .ignoreDependency(inTopLevelSlice("debug"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("editor"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("editor"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("editor"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("editor"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("editor"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("editor"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("architecture"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("audio"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("data"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("level"))
                            // Policy/API values form an intentional callback contract. Concrete
                            // mod hosts remain dependencies and are also rejected below.
                            .ignoreDependency(inTopLevelSlice("game"), gameplayModContractTargets("game"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("physics"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("testmode"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("timer"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("tools"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("trace"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("util"))
                            .ignoreDependency(inTopLevelSlice("game"), inTopLevelSlice("version"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("graphics"), inTopLevelSlice("util"))
                            .ignoreDependency(inTopLevelSlice("integration"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("integration"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("audio"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("data"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("editor"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("level"), gameplayModContractTargets("level"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("physics"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("testmode"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("tools"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("trace"))
                            .ignoreDependency(inTopLevelSlice("level"), inTopLevelSlice("util"))
                            .ignoreDependency(inTopLevelSlice("physics"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("physics"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("physics"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("physics"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("render"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("render"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("audio"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("data"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("physics"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("timer"))
                            .ignoreDependency(inTopLevelSlice("sprites"), inTopLevelSlice("trace"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("testmode"), inTopLevelSlice("trace"))
                            .ignoreDependency(inTopLevelSlice("timer"), inTopLevelSlice("audio"))
                            .ignoreDependency(inTopLevelSlice("timer"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("timer"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("timer"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("audio"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("capture"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("control"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("data"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("graphics"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("tools"), inTopLevelSlice("trace"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("camera"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("configuration"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("debug"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("level"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("physics"))
                            .ignoreDependency(inTopLevelSlice("trace"), inTopLevelSlice("sprites"))
                            .ignoreDependency(inTopLevelSlice("util"), inTopLevelSlice("data"))
                            .ignoreDependency(inTopLevelSlice("util"), inTopLevelSlice("game"))
                            .ignoreDependency(inTopLevelSlice("util"), inTopLevelSlice("level"))
                            // Public player registration is an intentional callback composition:
                            // only the authored scene adapter can enter Playback/Control. The
                            // Stageplay owner guard rejects its runtime implementation dependencies.
                            .ignoreDependency(authoredStageplayServiceOwner(), authoredStageplayPublicTargets())
                            // Mod scenes play an owned cutscene through the public handle; only the
                            // scene contract, its fault-boundary wrapper and the scene host name it.
                            .ignoreDependency(sceneCutsceneHost(), sceneCutsceneTargets())
                            // @ModApi and @EngineOnly are compatibility metadata, not runtime collaboration.
                            .ignoreDependency(DescribedPredicate.alwaysTrue(), modApiMarkerType())
                            // Release tooling reads the inventory but is not runtime orchestration.
                            .ignoreDependency(modApiDocumentationTool(), modApiInventoryType())
                            .as("top-level com.openggf package slices should be free of cycles"))
                    .because("package cycles make ownership boundaries and migration work hard to reason about; cycle:core-runtime freezes 16 existing top-level slices so new slices cannot join cycles");

    @ArchTest
    static final ArchRule platform_depends_on_no_engine_packages =
            noClasses().that().resideInAPackage("com.openggf.platform..")
                    .should().dependOnClassesThat(
                            JavaClass.Predicates.resideInAPackage("com.openggf..")
                                    .and(JavaClass.Predicates.resideOutsideOfPackage("com.openggf.platform..")));

    @ArchTest
    static final ArchRule serialization_depends_on_no_engine_packages =
            noClasses().that().resideInAPackage("com.openggf.serialization..")
                    .should().dependOnClassesThat(
                            JavaClass.Predicates.resideInAPackage("com.openggf..")
                                    .and(JavaClass.Predicates.resideOutsideOfPackage("com.openggf.serialization..")));

    @ArchTest
    static final ArchRule desktop_composition_is_selected_through_platform_services =
            noClasses().that().resideOutsideOfPackages("com.openggf.desktop..", "com.openggf.tools..")
                    .should().dependOnClassesThat().resideInAPackage("com.openggf.desktop..");

    @ArchTest
    static final ArchRule desktop_tools_share_only_the_context_version_policy =
            noClasses().that().resideInAPackage("com.openggf.tools..")
                    .should().dependOnClassesThat(JavaClass.Predicates.resideInAPackage("com.openggf.desktop..")
                            .and(DescribedPredicate.not(JavaClass.Predicates.equivalentTo(
                                    com.openggf.desktop.DesktopGlProfile.class))));

    @ArchTest
    static final ArchRule desktop_does_not_depend_on_tools =
            noClasses().that().resideInAPackage("com.openggf.desktop..")
                    .should().dependOnClassesThat().resideInAPackage("com.openggf.tools..");

    @ArchTest
    static void core_runtime_cycle_cluster_does_not_gain_top_level_edges(JavaClasses classes) {
        Set<String> currentEdges = topLevelCoreRuntimeDependencyEdges(classes);
        Set<String> unexpectedEdges = new TreeSet<>(currentEdges);
        unexpectedEdges.removeAll(CORE_RUNTIME_TOP_LEVEL_DEPENDENCY_EDGES);

        assertTrue(unexpectedEdges.isEmpty(),
                "core-runtime top-level dependency edges grew; route new dependencies through "
                        + "provider/service boundaries or consciously update the ratchet:\n  "
                        + String.join("\n  ", unexpectedEdges));

        Set<String> staleEdges = new TreeSet<>(CORE_RUNTIME_TOP_LEVEL_DEPENDENCY_EDGES);
        staleEdges.removeAll(currentEdges);
        assertTrue(staleEdges.isEmpty(),
                "core-runtime dependency permissions no longer used; prune the measured stale edges:\n  "
                        + String.join("\n  ", staleEdges));
    }

    private static DescribedPredicate<JavaClass> authoredStageplayServiceOwner() {
        return new DescribedPredicate<>("the authored scene registration composition adapter") {
            @Override public boolean test(JavaClass input) {
                return typeOrNested(input.getName(), "com.openggf.mods.code.AuthoredStageplayServices");
            }
        };
    }

    private static boolean authoredStageplayPublicTarget(String target) {
        return target.equals("com.openggf.stageplay.StageplayPlayback")
                || typeOrNested(target, "com.openggf.stageplay.StageplayControl");
    }

    private static DescribedPredicate<JavaClass> authoredStageplayPublicTargets() {
        return new DescribedPredicate<>("the public Stageplay player registration and control contracts") {
            @Override public boolean test(JavaClass input) {
                if (input.isArray()) input = input.getBaseComponentType();
                return authoredStageplayPublicTarget(input.getName());
            }
        };
    }

    private static boolean approvedEditorHostDataDependency(String origin, String target) {
        // Nested records/callbacks belong to the same explicitly named bridge owner.
        String owner = origin.contains("$") ? origin.substring(0, origin.indexOf('$')) : origin;
        return switch (owner) {
            case "com.openggf.editor.project.EditorProjectWorkspace" -> Set.of(
                    "com.openggf.io.DirectoryAccess", "com.openggf.io.ModAssetRoot",
                    "com.openggf.io.ModInputLimits", "com.openggf.mods.TrackKey",
                    "com.openggf.mods.code.BakedLevelRef", "com.openggf.mods.code.ModLevelDefinition",
                    "com.openggf.mods.code.ModLevelDefinitionParser", "com.openggf.mods.code.ModZoneLoader",
                    "com.openggf.mods.code.ModLevelExportStagingValidator").contains(target)
                    || target.startsWith("com.openggf.mods.code.ModLevelDefinition$");
            case "com.openggf.editor.assets.EditorArtImport" -> Set.of(
                    "com.openggf.io.DirectoryAccess", "com.openggf.io.ModAssetRoot", "com.openggf.io.ModInputLimits",
                    "com.openggf.tools.modsdk.ArtConverter", "com.openggf.tools.modsdk.ArtConverter$Result").contains(target);
            case "com.openggf.editor.project.EditorCampaign" -> Set.of(
                    "com.openggf.io.ModAssetRoot", "com.openggf.mods.code.ModCampaignDefinition").contains(target);
            case "com.openggf.editor.project.EditorCampaignResources" -> Set.of(
                    "com.openggf.io.DirectoryAccess", "com.openggf.io.ModAssetRoot", "com.openggf.io.ModInputLimits").contains(target);
            case "com.openggf.editor.project.EditorProjectMedia" ->
                    target.equals("com.openggf.io.ModAssetRoot");
            case "com.openggf.editor.project.EditorCampaignExportService" -> Set.of(
                    "com.openggf.io.DirectoryAccess", "com.openggf.io.ModAssetRoot", "com.openggf.io.ModInputLimits",
                    "com.openggf.mods.ModApiVersion", "com.openggf.mods.ModAudioAssetValidation",
                    "com.openggf.mods.ModAudioManifest", "com.openggf.mods.ModAudioManifestParser",
                    "com.openggf.mods.ModAudioTrack", "com.openggf.mods.SemanticVersion", "com.openggf.mods.TrackKey",
                    "com.openggf.mods.code.ModCampaignDefinition", "com.openggf.mods.code.ModLevelExportStagingValidator",
                    "com.openggf.tools.modsdk.JarPackager").contains(target);
            case "com.openggf.editor.share.LevelShareCheck" -> Set.of(
                    "com.openggf.io.ModAssetRoot", "com.openggf.io.ModInputLimits",
                    "com.openggf.mods.ModAudioAssetValidation", "com.openggf.mods.ModAudioTrack",
                    "com.openggf.mods.TrackKey", "com.openggf.mods.code.ModLevelExportStagingValidator").contains(target);
            case "com.openggf.editor.share.LevelShareService" -> Set.of(
                    "com.openggf.io.ModAssetRoot", "com.openggf.io.ModInputLimits",
                    "com.openggf.io.PackedModAssetRoot", "com.openggf.mods.ModApiVersion",
                    "com.openggf.mods.ModManifest", "com.openggf.mods.ModManifestException",
                    "com.openggf.mods.ModManifestParser", "com.openggf.mods.ModState",
                    "com.openggf.mods.ModState$Entry", "com.openggf.mods.ModStateSaveResult",
                    "com.openggf.mods.ModStateSaveResult$Failed", "com.openggf.mods.ModStateStore",
                    "com.openggf.mods.ModStateStore$LoadResult", "com.openggf.mods.SemanticVersion",
                    "com.openggf.tools.modsdk.ModJarValidator", "com.openggf.tools.modsdk.ModJarValidator$Finding",
                    "com.openggf.tools.modsdk.ModJarValidator$Report").contains(target);
            // Music a creator brings along is decoded once, to say how long it is or that it can't be played.
            case "com.openggf.editor.share.MusicFile" -> Set.of(
                    "com.openggf.io.ModInputLimits", "com.openggf.io.ModLimitExceededException",
                    "com.openggf.mods.PcmDecoder", "com.openggf.mods.PcmData").contains(target);
            // Screenplay import/export uses only the pure compiler and decompiler.
            case "com.openggf.editor.stageplay.StageplayWorkspace" -> Set.of(
                    "com.openggf.tools.StageplayScriptCompiler",
                    "com.openggf.tools.StageplayScriptDecompiler").contains(target);
            // Route tape jobs speak the isolated worker's line protocol; the worker owns the host.
            case "com.openggf.editor.route.RouteTapeJob" -> target.equals("com.openggf.tools.RouteEditorProtocol")
                    || target.startsWith("com.openggf.tools.RouteEditorProtocol$");
            case "com.openggf.editor.project.EditorProjectRuntimeModule" -> Set.of(
                    "com.openggf.mods.code.ModLevelExportStagingValidator",
                    "com.openggf.mods.code.AuthoredStageplayServices",
                    "com.openggf.mods.code.AuthoredStageplayServices$Prepared").contains(target);
            case "com.openggf.editor.persistence.FullLevelExporter" ->
                    target.equals("com.openggf.mods.code.ModLevelDefinitionParser");
            default -> false;
        };
    }

    private static boolean typeOrNested(String name, String owner) {
        return name.equals(owner) || name.startsWith(owner + "$");
    }

    private static boolean stageplayCoreType(String name) {
        return Set.of("StageplayDocument", "StageplayTimeline", "StageplayController", "StageplayStore", "StageplayControl", "StageplayDialogue",
                        // The ROM gesture catalog validates Live presentation markers; it is a plain value table.
                        "StageplayGestures",
                        // A saved scene is the document plus its props and holds: plain values beside it.
                        "StageplayScene", "StageplayStaging", "StageplayStagingJson")
                .stream().anyMatch(owner -> typeOrNested(name, "com.openggf.stageplay." + owner));
    }

    // Each adapter owns a bounded service boundary. Values remain independent; runtime
    // consumers must name their exact service here rather than receiving a package exemption.
    private static final java.util.Map<String, Set<String>> STAGEPLAY_CONSUMERS = java.util.Map.ofEntries(
            // The editor reuses only completed-world tiling; gameplay and playback remain outside this owner.
            java.util.Map.entry("com.openggf.editor.render.EditorCanvasRenderPass",
                    Set.of("com.openggf.stageplay.runtime.StageplayWorldPresentation")),
            // Presentation maps the canonical action enum to typed form intent; no
            // runtime player, mutable document or playback service is admitted here.
            java.util.Map.entry("com.openggf.editor.stageplay.StageplayMenuPresentation",
                    Set.of("com.openggf.stageplay.StageplayDocument$PuppetCommandKind")),
            java.util.Map.entry("com.openggf.editor.stageplay.StageplayWorkspace", Set.of("com.openggf.stageplay.StageplayGround", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.StageplayController", "com.openggf.stageplay.StageplayStore", "com.openggf.stageplay.StageplayDialogue", "com.openggf.stageplay.runtime.StageplayObjectInspection", "com.openggf.stageplay.editor.StageplayRouteJob", "com.openggf.stageplay.editor.StageplayRouteOverlay", "com.openggf.stageplay.route.StageplayRouteContract", "com.openggf.stageplay.route.StageplayRouteFootprint", "com.openggf.stageplay.route.StageplayRouteProtocol", "com.openggf.stageplay.route.StageplayRouteRequest", "com.openggf.stageplay.route.StageplayRouteResult", "com.openggf.stageplay.StageplaySpeech",
                    // Frozen input rows open in the route tape editor through Stageplay's own translation.
                    "com.openggf.stageplay.route.StageplayRoutes")),
            // Copies of unsaved scenes are whole scene files, written and read by the scene store.
            java.util.Map.entry("com.openggf.editor.stageplay.SceneRecovery", Set.of("com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStore")),
            // Live/Posed/Held names and the player mode-switch edits read and rebuild document values only.
            java.util.Map.entry("com.openggf.editor.stageplay.StageplayModeNames", Set.of("com.openggf.stageplay.StageplayDocument")),
            java.util.Map.entry("com.openggf.editor.stageplay.StageplayPropAuthoring", Set.of("com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayController", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.runtime.StageplayPropArt")),
            java.util.Map.entry("com.openggf.editor.stageplay.StageplayObjectAuthoring", Set.of("com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayController", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.StageplayObjectCatalog", "com.openggf.stageplay.runtime.StageplayObjectInspection")),
            java.util.Map.entry("com.openggf.editor.hud.StageplayHud", Set.of("com.openggf.stageplay.editor.StageplayRouteOverlay", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayController", "com.openggf.stageplay.StageplayDialogue", "com.openggf.stageplay.StageplayTimeline$CameraPose")),
            java.util.Map.entry("com.openggf.tools.StageplayTool", Set.of("com.openggf.stageplay.runtime.StageplayPropArt", "com.openggf.stageplay.runtime.StageplayAssets", "com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayStagingJson", "com.openggf.stageplay.StageplayGround", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayStore", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.runtime.StageplayResources", "com.openggf.stageplay.runtime.StageplayLiveWorld", "com.openggf.stageplay.StageplaySpeech", "com.openggf.stageplay.StageplayGestures")),
            java.util.Map.entry("com.openggf.tools.StageplayScriptCompiler", Set.of("com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayStagingJson", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayStore", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.StageplayGestures")),
            java.util.Map.entry("com.openggf.tools.StageplayScriptDecompiler", Set.of("com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayStagingJson", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayGestures")),
            java.util.Map.entry("com.openggf.tools.StageplayObjectCoverageTool", Set.of("com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayObjectCatalog")),
            java.util.Map.entry("com.openggf.tools.StageplayPreviewTool", Set.of("com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayStagingJson", "com.openggf.stageplay.StageplayGround", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayStore", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.runtime.StageplayResources", "com.openggf.stageplay.runtime.StageplayLiveWorld", "com.openggf.stageplay.runtime.StageplayAssets", "com.openggf.stageplay.runtime.StageplayRomTransport", "com.openggf.stageplay.runtime.StageplayPreviewAssets", "com.openggf.stageplay.runtime.StageplayProcessInput")),
            java.util.Map.entry("com.openggf.tools.StageplayCaptureTool", Set.of("com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayStagingJson", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayStore", "com.openggf.stageplay.StageplayTimeline", "com.openggf.stageplay.runtime.StageplayAudio", "com.openggf.stageplay.runtime.StageplayResources", "com.openggf.stageplay.runtime.StageplayRenderer", "com.openggf.stageplay.runtime.StageplayLiveWorld", "com.openggf.stageplay.runtime.StageplayRomTransport")),
            java.util.Map.entry("com.openggf.tools.StageplayRouteTool", Set.of("com.openggf.stageplay.StageplayScene", "com.openggf.stageplay.StageplayStaging", "com.openggf.stageplay.StageplayStagingJson", "com.openggf.stageplay.StageplayDocument", "com.openggf.stageplay.StageplayStore", "com.openggf.stageplay.runtime.StageplayAssets", "com.openggf.stageplay.runtime.StageplayResources", "com.openggf.stageplay.runtime.StageplayProcessInput", "com.openggf.stageplay.runtime.StageplayRomTransport", "com.openggf.stageplay.route.StageplayRouteAssets", "com.openggf.stageplay.route.StageplayRouteContract", "com.openggf.stageplay.route.StageplayRouteFootprint", "com.openggf.stageplay.route.StageplayRouteInputs", "com.openggf.stageplay.route.StageplayRoutePlanner", "com.openggf.stageplay.route.StageplayRouteProtocol", "com.openggf.stageplay.route.StageplayRouteRequest", "com.openggf.stageplay.route.StageplayRouteResult")));

    private static final java.util.Map<String, Set<String>> STAGEPLAY_RUNTIME_OWNERS = java.util.Map.ofEntries(
            // Speech planning reads ROM-free object role metadata; only the synthesizer owns chip access.
            java.util.Map.entry("com.openggf.stageplay.StageplaySpeech", Set.of("level")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplaySpeechSynth", Set.of("audio")),
            java.util.Map.entry("com.openggf.stageplay.StageplayPlayback", Set.of("audio", "control", "data", "game", "graphics", "io", "level", "mods")),
            java.util.Map.entry("com.openggf.stageplay.StageplayObjectCatalog", Set.of("game", "level")),
            // A mod loads its cutscene through its registration context; the scene host's run
            // reads that scene's ROM library and the engine audio manager.
            java.util.Map.entry("com.openggf.stageplay.StageplayCutscene", Set.of("mods")),
            java.util.Map.entry("com.openggf.stageplay.StageplayCutsceneRun", Set.of("audio", "mods")),
            // Frozen input tracks: route rows through the recorded-input conversion (route, debug).
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayLiveWorld", Set.of("platform", "audio", "camera", "configuration", "control", "data", "debug", "game", "graphics", "level", "mods", "physics", "route", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayOfflinePreview", Set.of("platform", "audio", "data", "game", "mods")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayAudio", Set.of("audio", "data", "game", "io", "mods")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayGroundSurvey", Set.of("level", "physics", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.DirectedWorldPresenter", Set.of("camera", "game", "graphics", "level")),
            java.util.Map.entry("com.openggf.stageplay.runtime.TerrainRehearsal", Set.of("camera", "game", "level", "physics", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayResources", Set.of("platform", "audio", "level", "mods", "io", "game", "sprites", "physics")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayAssets", Set.of("io")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayDialogueRenderer", Set.of("mods")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayRenderer", Set.of("mods")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayNativeBinding", Set.of("game")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayDonorAudio", Set.of("audio", "game", "mods", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayDonorEffects", Set.of("audio", "game", "level", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayNativeCast", Set.of("data", "game", "graphics", "level", "mods", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayObjectCast", Set.of("game", "level")),
            // Prop pictures: PNG decode (io) into native directed-visual tiles (level).
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayPropArt", Set.of("platform", "level")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayObjectTemplateBake", Set.of("audio", "camera", "configuration", "data", "game", "graphics", "level", "mods", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayPreviewAssets", Set.of("io")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayRomTransport", Set.of("data")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayWorldModule", Set.of("game", "level")),
            java.util.Map.entry("com.openggf.stageplay.runtime.StageplayWorldPresentation", Set.of("platform", "graphics", "level", "util")),
            java.util.Map.entry("com.openggf.stageplay.editor.StageplayEditorSession", Set.of("platform", "audio", "data", "game", "i18n", "mods")),
            java.util.Map.entry("com.openggf.stageplay.editor.StageplayExportJob", Set.of("platform", "data", "i18n")),
            java.util.Map.entry("com.openggf.stageplay.editor.StageplayRouteJob", Set.of("platform", "data", "i18n")),
            // Authoring-only route review wording; it reads host catalog text and no runtime service.
            java.util.Map.entry("com.openggf.stageplay.editor.StageplayRouteOverlay", Set.of("i18n")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayVisualSupport", Set.of("physics")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayObjectRoutePlanner", Set.of("level", "physics")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayRouteAssets", Set.of("io")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayRouteInputs", Set.of("data")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayRoutePlanner", Set.of("game", "level", "mods", "route", "sprites")),
            // Stageplay's route front-end (shared route planner, 2026-11-02): probe and scene hosts,
            // track/tape translation and the shot checks on the qualification replay.
            java.util.Map.entry("com.openggf.stageplay.route.StageplayRouteHosts", Set.of("game", "level", "mods", "physics", "route", "sprites")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayRoutes", Set.of("route")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayShotChecks", Set.of("game", "level", "route", "sprites")),
            // One numeric steering owner: the live command kernel delegates to NativeRouteSteering.
            java.util.Map.entry("com.openggf.stageplay.route.StageplayRouteSteering", Set.of("sprites")),
            java.util.Map.entry("com.openggf.stageplay.route.StageplayMovementIntent", Set.of("sprites")));

    /** The mod-scene cutscene boundary: the scene API, its fault-boundary wrapper and the scene host. */
    private static boolean sceneCutsceneHostType(String origin) {
        return origin.equals("com.openggf.mods.scene.ModScene") || origin.equals("com.openggf.mods.scene.SceneContext")
                || typeOrNested(origin, "com.openggf.mods.code.OwnedSceneFactory")
                || typeOrNested(origin, "com.openggf.mods.scene.host.ModSceneHost");
    }

    /** Scene contracts see the public handle; only the scene host drives the engine-internal run. */
    private static boolean sceneCutsceneTarget(String origin, String target) {
        return typeOrNested(target, "com.openggf.stageplay.StageplayCutscene")
                || typeOrNested(origin, "com.openggf.mods.scene.host.ModSceneHost")
                && typeOrNested(target, "com.openggf.stageplay.StageplayCutsceneRun");
    }

    private static DescribedPredicate<JavaClass> sceneCutsceneHost() {
        return new DescribedPredicate<>("the mod scene contract and host that play Stageplay cutscenes") {
            @Override public boolean test(JavaClass input) { return sceneCutsceneHostType(input.getName()); }
        };
    }

    private static DescribedPredicate<JavaClass> sceneCutsceneTargets() {
        return new DescribedPredicate<>("the Stageplay cutscene handle and its scene-host run") {
            @Override public boolean test(JavaClass input) {
                if (input.isArray()) input = input.getBaseComponentType();
                return typeOrNested(input.getName(), "com.openggf.stageplay.StageplayCutscene")
                        || typeOrNested(input.getName(), "com.openggf.stageplay.StageplayCutsceneRun");
            }
        };
    }

    private static boolean approvedStageplayConsumer(String origin, String target) {
        if (typeOrNested(origin, "com.openggf.mods.code.AuthoredStageplayServices"))
            return authoredStageplayPublicTarget(target);
        if (sceneCutsceneHostType(origin)) return sceneCutsceneTarget(origin, target);
        // Capture rows read only a playing cutscene's dialogue observation.
        if (typeOrNested(origin, "com.openggf.tools.GameplayCaptureSession")
                || typeOrNested(origin, "com.openggf.ModSceneCaptureAccess"))
            return target.equals("com.openggf.stageplay.StageplayCutsceneRun$DialogueState");
        if (typeOrNested(origin, "com.openggf.editor.project.EditorCampaignResources"))
            return typeOrNested(target, "com.openggf.stageplay.StageplayDocument")
                    || typeOrNested(target, "com.openggf.stageplay.StageplayScene")
                    || typeOrNested(target, "com.openggf.stageplay.StageplayStaging")
                    || target.equals("com.openggf.stageplay.StageplayStore")
                    || target.equals("com.openggf.stageplay.runtime.StageplayAssets");
        return STAGEPLAY_CONSUMERS.entrySet().stream().anyMatch(entry ->
                typeOrNested(origin, entry.getKey()) && entry.getValue().stream()
                        .anyMatch(owner -> typeOrNested(target, owner)));
    }

    private static boolean approvedStageplayRuntimeDependency(String origin, String targetSlice) {
        return STAGEPLAY_RUNTIME_OWNERS.entrySet().stream().anyMatch(entry ->
                typeOrNested(origin, entry.getKey()) && entry.getValue().contains(targetSlice));
    }

    /** Source descriptors may reopen only through the existing scene source owner. */
    private static boolean stageplaySourceTransportHost(String origin, String target) {
        return typeOrNested(origin, "com.openggf.stageplay.runtime.StageplayRomTransport")
                && target.equals("com.openggf.mods.scene.host.SceneRomLibrary");
    }

    @ArchTest
    static void stageplay_boundaries_have_explicit_owners(JavaClasses classes) {
        assertTrue(authoredStageplayServiceOwner().test(classes.get("com.openggf.mods.code.AuthoredStageplayServices")));
        assertTrue(!authoredStageplayServiceOwner().test(classes.get("com.openggf.mods.code.ModRuntime")));
        assertTrue(!authoredStageplayPublicTarget("com.openggf.stageplay.StageplayPlayback$State"));
        assertTrue(approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayMenuPresentation$1",
                "com.openggf.stageplay.StageplayDocument$PuppetCommandKind"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayMenuPresentation",
                "com.openggf.stageplay.StageplayPlayback"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayMenuPresentation",
                "com.openggf.stageplay.StageplayController"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.LevelEditorController",
                "com.openggf.stageplay.StageplayPlayback"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayWorkspace",
                "com.openggf.stageplay.runtime.StageplayAudio"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayWorkspace",
                "com.openggf.stageplay.runtime.StageplayAssets"));
        assertTrue(approvedStageplayConsumer("com.openggf.mods.code.AuthoredStageplayServices$Router",
                "com.openggf.stageplay.StageplayControl$Status"));
        assertTrue(!approvedStageplayConsumer("com.openggf.mods.code.AuthoredStageplayServices",
                "com.openggf.stageplay.runtime.StageplayAssets"));
        assertTrue(!approvedStageplayConsumer("com.openggf.mods.code.ModRuntime",
                "com.openggf.stageplay.StageplayPlayback"));
        assertTrue(approvedStageplayConsumer("com.openggf.mods.scene.SceneContext",
                "com.openggf.stageplay.StageplayCutscene"));
        assertTrue(!approvedStageplayConsumer("com.openggf.mods.scene.SceneContext",
                "com.openggf.stageplay.StageplayCutsceneRun"));
        assertTrue(!approvedStageplayConsumer("com.openggf.mods.scene.host.ModSceneHost",
                "com.openggf.stageplay.StageplayPlayback"));
        assertTrue(!approvedStageplayConsumer("com.openggf.tools.GameplayCaptureSession",
                "com.openggf.stageplay.StageplayCutsceneRun"));
        assertTrue(approvedStageplayConsumer("com.openggf.editor.render.EditorCanvasRenderPass",
                "com.openggf.stageplay.runtime.StageplayWorldPresentation"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.render.EditorCanvasRenderPass",
                "com.openggf.stageplay.StageplayPlayback"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.LevelEditorController",
                "com.openggf.stageplay.runtime.StageplayWorldPresentation"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.project.EditorCampaignResources",
                "com.openggf.stageplay.StageplayPlayback"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.project.EditorCampaignExportService",
                "com.openggf.stageplay.runtime.StageplayAssets"));
        assertTrue(!approvedStageplayRuntimeDependency("com.openggf.stageplay.StageplayPlayback", "editor"));
        assertTrue(!approvedStageplayRuntimeDependency("com.openggf.stageplay.editor.StageplayEditorSession", "tools"));
        assertTrue(approvedStageplayConsumer("com.openggf.editor.hud.StageplayHud",
                "com.openggf.stageplay.editor.StageplayRouteOverlay$Painter"));
        assertTrue(!approvedStageplayConsumer("com.openggf.stageplay.runtime.StageplayRenderer",
                "com.openggf.stageplay.editor.StageplayRouteOverlay"));
        assertTrue(approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayWorkspace", "com.openggf.stageplay.StageplaySpeech"));
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayWorkspace", "com.openggf.stageplay.runtime.StageplaySpeechSynth"));
        assertTrue(approvedStageplayRuntimeDependency("com.openggf.stageplay.runtime.StageplaySpeechSynth", "audio"));
        assertTrue(!approvedStageplayRuntimeDependency("com.openggf.stageplay.StageplaySpeech", "audio"));
        assertTrue(!approvedStageplayRuntimeDependency("com.openggf.stageplay.runtime.StageplaySpeechSynth", "editor"));
        assertTrue(stageplaySourceTransportHost("com.openggf.stageplay.runtime.StageplayRomTransport",
                "com.openggf.mods.scene.host.SceneRomLibrary"));
        assertTrue(!stageplaySourceTransportHost("com.openggf.stageplay.runtime.StageplayRomTransport",
                "com.openggf.mods.code.ModRuntime"));
        assertTrue(!stageplaySourceTransportHost("com.openggf.stageplay.runtime.StageplayRomTransport",
                "com.openggf.mods.scene.SceneRomArt"));
        assertTrue(!stageplaySourceTransportHost("com.openggf.stageplay.StageplayDocument",
                "com.openggf.mods.scene.host.SceneRomLibrary"));
        assertTrue(!approvedStageplayRuntimeDependency("com.openggf.stageplay.runtime.StageplayRomTransport", "game"));
        assertTrue(!approvedStageplayRuntimeDependency("com.openggf.stageplay.runtime.StageplayRomTransport", "configuration"));
        Set<String> violations = new TreeSet<>();
        for (JavaClass origin : classes) {
            String originSlice = topLevelSlice(origin);
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass();
                // Enum values()/synthetic $VALUES use array descriptors; ownership belongs
                // to their element type, just as for ordinary value-type references.
                if (target.isArray()) target = target.getBaseComponentType();
                String targetSlice = topLevelSlice(target);
                String stockGameCatalog = "com.openggf.catalog.StockGameCatalog";
                if (typeOrNested(origin.getName(), stockGameCatalog)
                        && target.getName().startsWith("com.openggf.") && !typeOrNested(target.getName(), stockGameCatalog)) {
                    violations.add(dependency.getDescription());
                }
                if (targetSlice == null || isCompatibilityMarker(target)) continue;
                // Stageplay file values may validate against the shared, dependency-free stock codes.
                if (target.getName().equals(stockGameCatalog)
                        && (typeOrNested(origin.getName(), "com.openggf.stageplay.StageplayDocument")
                        || origin.getName().equals("com.openggf.stageplay.StageplayGround$Player"))) continue;
                // This transient authoring model must never enter runtime playback or export.
                if (typeOrNested(target.getName(), "com.openggf.stageplay.editor.StageplayRouteOverlay")
                        && !typeOrNested(origin.getName(), "com.openggf.stageplay.editor.StageplayRouteOverlay")
                        && !approvedStageplayConsumer(origin.getName(), target.getName())) {
                    violations.add(dependency.getDescription());
                }
                if ("stageplay".equals(originSlice)) {
                    // Host-independent mapper construction and route fingerprint formatting.
                    if (target.getName().equals("com.openggf.serialization.EngineMappers")
                            || (origin.getName().equals("com.openggf.stageplay.route.StageplayRouteInputs")
                            && target.getName().equals("com.openggf.platform.HexBytes"))) continue;
                    if (stageplayCoreType(origin.getName())) {
                        if (!stageplayCoreType(target.getName())) violations.add(dependency.getDescription());
                    } else if (!"stageplay".equals(targetSlice)
                            && !approvedStageplayRuntimeDependency(origin.getName(), targetSlice)
                            && !stageplaySourceTransportHost(origin.getName(), target.getName())) {
                        violations.add(dependency.getDescription());
                    }
                } else if (originSlice != null && "stageplay".equals(targetSlice)
                        && !approvedStageplayConsumer(origin.getName(), target.getName())) {
                    violations.add(dependency.getDescription());
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Stageplay values stay independent; only named authoring/capture hosts consume them, "
                        + "and runtime adapters cannot depend on editor or tools:\n  " + String.join("\n  ", violations));
    }

    @ArchTest
    static void native_placement_kernels_have_only_their_exact_runtime_users(JavaClasses classes) {
        var scan = "com.openggf.physics.NativePlayerTerrainScan";
        var selection = "com.openggf.physics.NativeGroundSelection";
        var facade = "com.openggf.physics.NativePlayerTerrainPlacement";
        assertTrue(!approvedStageplayConsumer("com.openggf.editor.stageplay.StageplayWorkspace", facade));
        assertTrue(!approvedStageplayConsumer("com.openggf.tools.StageplayTool", "com.openggf.stageplay.runtime.StageplayGroundSurvey"));
        var violations = new java.util.ArrayList<String>();
        for (var origin : classes) for (var dependency : origin.getDirectDependenciesFromSelf()) {
            String target = dependency.getTargetClass().getName();
            String name = origin.getName();
            Set<String> allowed = typeOrNested(target,scan) ? Set.of(scan,"com.openggf.physics.GroundSensor",facade)
                    : typeOrNested(target,selection) ? Set.of(selection,"com.openggf.physics.CollisionSystem",facade)
                    : typeOrNested(target,facade) ? Set.of(facade,"com.openggf.stageplay.runtime.StageplayResources","com.openggf.stageplay.runtime.StageplayGroundSurvey") : null;
            if (allowed != null && allowed.stream().noneMatch(owner -> typeOrNested(name,owner))) violations.add(dependency.getDescription());
        }
        assertTrue(violations.isEmpty(),"Native scan/selection ownership: " + String.join("\n",violations));
    }

    /** The downloads leave the creator kit out, except for the classes that the assembly puts back. */
    @ArchTest
    static void shipped_classes_need_no_class_that_the_downloads_leave_out(JavaClasses classes) throws Exception {
        String assembly = Files.readString(Path.of("src/assembly/openggf-jar-with-dependencies.xml"));
        var left = java.util.regex.Pattern.compile("<exclude>(com/openggf/[\\w/]+)/\\*\\*</exclude>").matcher(assembly).results()
                .map(match -> match.group(1).replace('/', '.') + ".").toList();
        var back = java.util.regex.Pattern.compile("<include>(com/openggf/[\\w/]+)\\*\\.class</include>").matcher(assembly).results()
                .map(match -> match.group(1).replace('/', '.')).toList();
        assertTrue(left.contains("com.openggf.tools.modsdk."), left::toString);
        java.util.function.Predicate<String> leftOut = name -> left.stream().anyMatch(name::startsWith)
                && back.stream().noneMatch(kept -> name.equals(kept) || name.startsWith(kept + "$"));
        Set<String> violations = new TreeSet<>();
        for (JavaClass origin : classes) {
            if (leftOut.test(origin.getName())) continue;
            for (Dependency dependency : origin.getDirectDependenciesFromSelf())
                if (leftOut.test(dependency.getTargetClass().getBaseComponentType().getName()))
                    violations.add(dependency.getDescription());
        }
        assertTrue(violations.isEmpty(), () -> "These would crash the packaged game:\n" + String.join("\n", violations));
    }

    @ArchTest
    static void engine_code_uses_only_the_sdk_classes_its_jar_carries(JavaClasses classes) {
        String sdk = "com.openggf.tools.modsdk";
        var shared = com.openggf.tools.modsdk.ModSdkArtifactVerifier.SHARED_WITH_ENGINE;
        Set<String> violations = new TreeSet<>();
        for (JavaClass origin : classes) {
            String name = origin.getName();
            boolean packaged = !origin.getPackageName().startsWith("com.openggf.tools.mod")
                    && !origin.getPackageName().startsWith("com.openggf.mods.testing")
                    || shared.stream().anyMatch(type -> typeOrNested(name, sdk + "." + type));
            if (!packaged) continue;
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass();
                String used = (target.isArray() ? target.getBaseComponentType() : target).getName();
                if (used.startsWith(sdk + ".") && shared.stream().noneMatch(type -> typeOrNested(used, sdk + "." + type))) {
                    violations.add(name + " -> " + used);
                }
            }
        }
        assertTrue(violations.isEmpty(), "Missing from the packaged engine:\n" + String.join("\n", violations));
    }

    @ArchTest
    static void editor_host_data_dependencies_use_only_explicit_owners(JavaClasses classes) {
        // Admitting these data edges grants neither general editor consumers nor
        // creator execution/registration access, including from approved owners.
        assertTrue(!approvedEditorHostDataDependency(
                "com.openggf.editor.LevelEditorController", "com.openggf.io.ModAssetRoot"));
        assertTrue(!approvedEditorHostDataDependency(
                "com.openggf.editor.project.EditorProjectWorkspace", "com.openggf.mods.code.ModRuntime"));
        assertTrue(approvedEditorHostDataDependency(
                "com.openggf.editor.assets.EditorArtImport", "com.openggf.tools.modsdk.ArtConverter$Result"));
        assertTrue(!approvedEditorHostDataDependency(
                "com.openggf.editor.assets.EditorArtImport", "com.openggf.tools.modsdk.JarPackager"));
        assertTrue(!approvedEditorHostDataDependency(
                "com.openggf.editor.project.EditorCampaignExportService$Request", "com.openggf.mods.code.ModRuntime"));
        assertTrue(!approvedEditorHostDataDependency(
                "com.openggf.editor.LevelEditorController", "com.openggf.tools.modsdk.ArtConverter"));
        assertTrue(approvedEditorHostDataDependency(
                "com.openggf.editor.stageplay.StageplayWorkspace", "com.openggf.tools.StageplayScriptCompiler"));
        assertTrue(!approvedEditorHostDataDependency(
                "com.openggf.editor.stageplay.StageplayWorkspace", "com.openggf.tools.StageplayCaptureTool"));
        Set<String> violations = new TreeSet<>();
        for (JavaClass origin : classes) {
            if (!"editor".equals(topLevelSlice(origin))) continue;
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass();
                if (target.isArray()) target = target.getBaseComponentType();
                String targetSlice = topLevelSlice(target);
                if (("io".equals(targetSlice) || "mods".equals(targetSlice) || "tools".equals(targetSlice))
                        && !approvedEditorHostDataDependency(origin.getName(), target.getName())) {
                    violations.add(dependency.getDescription());
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "editor asset/tool edges are restricted to bounded art/level import, screenplay compile/decompile, "
                        + "campaign packaging, validation and staging:\n  "
                        + String.join("\n  ", violations));
    }

    @ArchTest
    static void gameplay_consumers_depend_only_on_explicit_mod_contracts(JavaClasses classes) {
        Set<String> violations = new TreeSet<>();
        for (JavaClass origin : classes) {
            String originSlice = topLevelSlice(origin);
            if (!"game".equals(originSlice) && !"level".equals(originSlice)) {
                continue;
            }
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass();
                if ("mods".equals(topLevelSlice(target))
                        && !approvedGameplayModContractTarget(originSlice, target)) {
                    violations.add(dependency.getDescription());
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "gameplay consumers may interpret the named policy/API contracts, but mod host "
                        + "implementations require a game-owned provider boundary:\n  "
                        + String.join("\n  ", violations));
    }

    @ArchTest
    static final ArchRule low_level_layers_do_not_depend_on_runtime_layers =
            FreezingArchRule.freeze(layeredArchitecture()
                            .consideringOnlyDependenciesInLayers()
                            .layer("Audio").definedBy("com.openggf.audio..")
                            .layer("Graphics").definedBy("com.openggf.graphics..")
                            .layer("Data").definedBy("com.openggf.data..")
                            .layer("Runtime").definedBy(
                                    "com.openggf.level..",
                                    "com.openggf.sprites..",
                                    "com.openggf.game..",
                                    "com.openggf.game.sonic1..",
                                    "com.openggf.game.sonic2..",
                                    "com.openggf.game.sonic3k..")
                            .whereLayer("Audio").mayNotAccessAnyLayer()
                            .whereLayer("Graphics").mayNotAccessAnyLayer()
                            .whereLayer("Data").mayNotAccessAnyLayer()
                            // @ModApi and @EngineOnly mark the supported surface without coupling a runtime layer.
                            .ignoreDependency(DescribedPredicate.alwaysTrue(), modApiMarkerType())
                            .as("audio, graphics, and data layers should not depend on runtime gameplay layers"))
                    .because("lower-level services should stay reusable and should not know about level/sprite/game orchestration; frozen baseline: 209 violations (2026-07-02: +2 ROM-backed SEGA-boot PCM edges in AudioManager, solved edges pruned)");

    @ArchTest
    static final ArchRule object_instance_named_classes_extend_object_instance_base =
            FreezingArchRule.freeze(classes().that()
                            .resideInAnyPackage(
                                    "com.openggf.level.objects..",
                                    "com.openggf.game.sonic1.objects..",
                                    "com.openggf.game.sonic2.objects..",
                                    "com.openggf.game.sonic3k.objects..")
                            .and().haveSimpleNameEndingWith("Instance")
                            .and().areNotInterfaces()
                            .and().doNotHaveSimpleName("ObjectInstance")
                            .should().beAssignableTo(AbstractObjectInstance.class)
                            .as("object classes named *Instance should extend AbstractObjectInstance"))
                    .because("object lifecycle, services injection, collision, and rewind coverage assume object instances share the base class; frozen baseline: 1 violation");

    @ArchTest
    static final ArchRule abstract_named_classes_are_abstract =
            classes().that().haveSimpleNameStartingWith("Abstract")
                    .and().areNotInterfaces()
                    .should().haveModifier(JavaModifier.ABSTRACT)
                    .as("classes named Abstract* should be declared abstract");

    @ArchTest
    static final ArchRule sonic_named_classes_live_under_matching_game_packages =
            FreezingArchRule.freeze(classes().that()
                            .haveSimpleNameStartingWith("Sonic1")
                            .should().resideInAPackage("com.openggf.game.sonic1..")
                            .orShould().resideInAPackage("com.openggf.tools..")
                            .as("Sonic1* classes should live under the Sonic 1 package or explicit tooling"))
                    .because("game-specific names should not leak into shared packages; frozen baseline: 1 violation");

    @ArchTest
    static final ArchRule sonic2_named_classes_live_under_matching_game_packages =
            FreezingArchRule.freeze(classes().that()
                            .haveSimpleNameStartingWith("Sonic2")
                            .should().resideInAPackage("com.openggf.game.sonic2..")
                            .orShould().resideInAPackage("com.openggf.tools..")
                            .as("Sonic2* classes should live under the Sonic 2 package or explicit tooling"))
                    .because("game-specific names should not leak into shared packages; frozen baseline: 0 violations");

    @ArchTest
    static final ArchRule sonic3k_named_classes_live_under_matching_game_packages =
            FreezingArchRule.freeze(classes().that()
                            .haveSimpleNameStartingWith("Sonic3k")
                            .or().haveSimpleNameStartingWith("S3k")
                            .should().resideInAPackage("com.openggf.game.sonic3k..")
                            .orShould().resideInAPackage("com.openggf.tools..")
                            .as("Sonic3k*/S3k* classes should live under the Sonic 3&K package or explicit tooling"))
                    .because("game-specific names should not leak into shared packages; frozen baseline: 0 violations");

    @ArchTest
    static final ArchRule session_contexts_are_only_constructed_by_session_composition_roots =
            noClasses().that()
                    .resideOutsideOfPackage("com.openggf.game.session..")
                    .should().callConstructorWhere(targetOwnerNamed(
                            WORLD_SESSION,
                            GAMEPLAY_MODE_CONTEXT,
                            EDITOR_MODE_CONTEXT))
                    .as("WorldSession and mode contexts should only be created by session composition roots")
                    .because("session ownership must stay centralized in SessionManager/session factories");

    @ArchTest
    static final ArchRule world_session_does_not_depend_on_runtime_managers_or_registries =
            noClasses().that().haveFullyQualifiedName(WORLD_SESSION)
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.openggf.camera..",
                            "com.openggf.timer..",
                            "com.openggf.graphics..",
                            "com.openggf.physics..",
                            "com.openggf.sprites..",
                            "com.openggf.level.objects..",
                            "com.openggf.level.rings..",
                            "com.openggf.game.zone..",
                            "com.openggf.game.palette..",
                            "com.openggf.game.animation..",
                            "com.openggf.game.mutation..",
                            "com.openggf.game.render..",
                            "com.openggf.game.rewind..")
                    .as("WorldSession should not depend on gameplay runtime managers or runtime-owned registries")
                    .because("WorldSession owns durable world metadata, not disposable gameplay runtime state");

    @ArchTest
    static final ArchRule runtime_owned_framework_packages_do_not_access_global_service_roots =
            FreezingArchRule.freeze(noClasses().that()
                            .resideInAnyPackage(
                                    "com.openggf.game.zone..",
                                    "com.openggf.game.palette..",
                                    "com.openggf.game.animation..",
                                    "com.openggf.game.mutation..",
                                    "com.openggf.game.render..",
                                    "com.openggf.game.rewind..")
                            .should().accessClassesThat().haveFullyQualifiedName(GAME_SERVICES)
                            .orShould().accessClassesThat().haveFullyQualifiedName(SESSION_MANAGER)
                            .orShould().accessClassesThat().haveFullyQualifiedName(ENGINE_SERVICES)
                            .as("runtime-owned framework packages should not access GameServices, SessionManager, or EngineServices directly"))
                    .because("runtime-owned framework code should receive dependencies from GameplayModeContext or explicit collaborators; frozen baseline: 13 violations");

    @ArchTest
    static final ArchRule game_services_does_not_depend_on_concrete_game_packages_or_object_implementations =
            noClasses().that().haveFullyQualifiedName(GAME_SERVICES)
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "com.openggf.game.sonic1..",
                            "com.openggf.game.sonic2..",
                            "com.openggf.game.sonic3k..")
                    .as("GameServices should not depend on concrete game packages or object implementations")
                    .because("GameServices is a shared facade and should expose provider contracts only");

    @ArchTest
    static final ArchRule runtime_registry_controllers_are_only_constructed_by_runtime_composition_roots =
            FreezingArchRule.freeze(noClasses().that()
                            .resideOutsideOfPackages(
                                    "com.openggf.game.session..",
                                    "com.openggf.tests..")
                            .and().areNotAnnotatedWith(CompositionRoot.class)
                            .should().callConstructorWhere(targetOwnerNamed(
                                    ZONE_RUNTIME_REGISTRY,
                                    PALETTE_OWNERSHIP_REGISTRY,
                                    ANIMATED_TILE_CHANNEL_GRAPH,
                                    ZONE_LAYOUT_MUTATION_PIPELINE,
                                    SPECIAL_RENDER_EFFECT_REGISTRY,
                                    ADVANCED_RENDER_MODE_CONTROLLER,
                                    REWIND_REGISTRY))
                            .as("runtime-owned registries and controllers should only be constructed by runtime composition roots"))
                    .because("GameplayModeContext/session factories own these gameplay-scoped registries; frozen baseline: 4 violations");

    @ArchTest
    static final ArchRule runtime_shared_stateful_controllers_expose_rewind_snapshots =
            classes().that().haveFullyQualifiedName(ZONE_RUNTIME_REGISTRY)
                    .or().haveFullyQualifiedName(PALETTE_OWNERSHIP_REGISTRY)
                    .or().haveFullyQualifiedName(ANIMATED_TILE_CHANNEL_GRAPH)
                    .or().haveFullyQualifiedName(ZONE_LAYOUT_MUTATION_PIPELINE)
                    .or().haveFullyQualifiedName(SPECIAL_RENDER_EFFECT_REGISTRY)
                    .or().haveFullyQualifiedName(ADVANCED_RENDER_MODE_CONTROLLER)
                    .should().beAssignableTo(RewindSnapshottable.class)
                    .as("stateful runtime-shared registries and controllers should expose rewind snapshots")
                    .because("gameplay-scoped mutable runtime framework state must participate in rewind capture");

    @ArchTest
    static final ArchRule shared_code_does_not_construct_concrete_sonic_provider_classes =
            FreezingArchRule.freeze(noClasses().that()
                            .resideOutsideOfPackages(
                                    "com.openggf.game.sonic1..",
                                    "com.openggf.game.sonic2..",
                                    "com.openggf.game.sonic3k..",
                                    "com.openggf.game.session..",
                                    "com.openggf.tools..",
                                    "com.openggf.debug..")
                            .and().areNotAnnotatedWith(CompositionRoot.class)
                            .should().callConstructorWhere(targetIsConcreteSonicProvider())
                            .as("shared code should not construct concrete Sonic provider/art/object classes"))
                    .because("shared layers should obtain game-specific providers through GameModule or approved composition roots; frozen baseline: 0 violations");

    @ArchTest
    static final ArchRule runtime_code_does_not_depend_on_sound_test_app =
            noClasses().that().resideInAPackage("com.openggf..")
                    .and().resideOutsideOfPackage("com.openggf.tools..")
                    .should().dependOnClassesThat(new DescribedPredicate<>(
                            "the standalone sound-test app or one of its nested classes") {
                        @Override
                        public boolean test(JavaClass target) {
                            String app = "com.openggf.tools.audio.SoundTestApp";
                            return target.getName().equals(app) || target.getName().startsWith(app + "$");
                        }
                    })
                    .because("the standalone desktop tool must not become an audio or runtime dependency");

    @ArchTest
    static final ArchRule object_packages_do_not_access_global_game_services =
            FreezingArchRule.freeze(noClasses().that()
                            .resideInAnyPackage(
                                    "com.openggf.level.objects..",
                                    "com.openggf.game.sonic1.objects..",
                                    "com.openggf.game.sonic2.objects..",
                                    "com.openggf.game.sonic3k.objects..")
                            .and().doNotHaveFullyQualifiedName("com.openggf.level.objects.AbstractObjectInstance")
                            .and().doNotHaveFullyQualifiedName("com.openggf.level.objects.DefaultObjectServices")
                            .and().doNotHaveFullyQualifiedName("com.openggf.level.objects.BootstrapObjectServices")
                            .and().doNotHaveFullyQualifiedName("com.openggf.level.objects.AbstractObjectRegistry")
                            .and().doNotHaveFullyQualifiedName("com.openggf.game.sonic1.objects.Sonic1ObjectRegistry")
                            .and().doNotHaveFullyQualifiedName("com.openggf.game.sonic2.objects.Sonic2ObjectRegistry")
                            .and().doNotHaveFullyQualifiedName("com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry")
                            .should().accessClassesThat().haveFullyQualifiedName(GameServices.class.getName())
                            .as("object packages should not access global GameServices except approved bridges"))
                    .because("object instances should use injected ObjectServices; frozen baseline: 0 violations");

    @ArchTest
    static final ArchRule shared_layers_do_not_depend_on_game_specific_packages =
            FreezingArchRule.freeze(noClasses().that()
                            .resideInAnyPackage("com.openggf.level..", "com.openggf.game..")
                            .and().resideOutsideOfPackages(
                                    "com.openggf.game.sonic1..",
                                    "com.openggf.game.sonic2..",
                                    "com.openggf.game.sonic3k..")
                            .and().areNotAnnotatedWith(CompositionRoot.class)
                            .should().dependOnClassesThat().resideInAnyPackage(
                                    "com.openggf.game.sonic1..",
                                    "com.openggf.game.sonic2..",
                                    "com.openggf.game.sonic3k..")
                    .as("shared level and game layers should not depend on game-specific packages"))
                    .because("shared layers should depend on provider contracts or shared abstractions, not concrete game packages; frozen baseline: 9 violations");

    @ArchTest
    static final ArchRule per_game_packages_do_not_cross_depend =
            FreezingArchRule.freeze(slices().matching("com.openggf.game.(sonic*)..")
                            .should().notDependOnEachOther()
                            .as("per-game packages should not cross-depend"))
                    .because("cross-game donation and asset reuse must be explicit and must not grow accidentally; frozen baseline: 37 violations");

    @ArchTest
    static final ArchRule mgz_events_and_objects_do_not_depend_on_mgz_scroll_handler =
            noClasses().that()
                    .resideInAnyPackage(
                            "com.openggf.game.sonic3k.events..",
                            "com.openggf.game.sonic3k.objects..")
                    .should().dependOnClassesThat().haveFullyQualifiedName(
                            "com.openggf.game.sonic3k.scroll.SwScrlMgz")
                    .as("MGZ event/object code should publish through MgzZoneRuntimeState, not depend on SwScrlMgz");

    @ArchTest
    static void imported_classes_include_application_code(JavaClasses classes) {
        assertTrue(classes.contain(GameServices.class), "ArchUnit must import application classes");
        classes().that().haveFullyQualifiedName(GameServices.class.getName())
                .should().haveSimpleName("GameServices")
                .allowEmptyShould(false)
                .check(classes);
    }

    @ArchTest
    static void virtual_pattern_base_fields_are_backed_by_pattern_atlas_range(JavaClasses classes)
            throws ReflectiveOperationException {
        List<String> violations = new java.util.ArrayList<>();
        for (com.tngtech.archunit.core.domain.JavaClass javaClass : classes) {
            for (JavaField javaField : javaClass.getFields()) {
                if (!javaField.getRawType().isEquivalentTo(int.class)
                        || !javaField.getName().contains("PATTERN_BASE")) {
                    continue;
                }
                Class<?> owner = javaField.getOwner().reflect();
                Field field = owner.getDeclaredField(javaField.getName());
                int modifiers = field.getModifiers();
                if (!Modifier.isStatic(modifiers) || !Modifier.isFinal(modifiers)) {
                    continue;
                }
                field.setAccessible(true);
                int value = field.getInt(null);
                PatternAtlasRange range = patternAtlasRangeFor(value);
                if (range == null && value > 0x7FF) {
                    violations.add(javaField.getFullName() + " hard-codes ungoverned virtual pattern id 0x"
                            + Integer.toHexString(value));
                    continue;
                }
                if (range != null
                        && !owner.equals(PatternAtlasRange.class)
                        && !fieldInitializesFromPatternAtlasRange(javaField, range.name())) {
                    violations.add(javaField.getFullName() + " hard-codes virtual pattern id 0x"
                            + Integer.toHexString(value) + " inside PatternAtlasRange." + range.name()
                            + " [0x" + Integer.toHexString(range.base()) + ", 0x"
                            + Integer.toHexString(range.endExclusive()) + ")");
                }
            }
        }
        assertTrue(violations.isEmpty(),
                "Virtual pattern base fields should reference PatternAtlasRange instead of hard-coding or bypassing documented ranges:\n"
                        + String.join("\n", violations));
    }

    private static Set<String> topLevelCoreRuntimeDependencyEdges(JavaClasses classes) {
        Set<String> edges = new TreeSet<>();
        for (JavaClass origin : classes) {
            String originSlice = topLevelSlice(origin);
            if (originSlice == null) {
                continue;
            }
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                if (isCompatibilityMarker(dependency.getTargetClass())) {
                    continue;
                }
                if (Set.of(
                        "com.openggf.tools.modsdk.ModApiJavadocTool",
                        "com.openggf.tools.modsdk.ModApiSdkPackager").contains(origin.getName())
                        && dependency.getTargetClass().getName()
                        .equals("com.openggf.mods.code.ModApiSurfaceInventory")) {
                    continue;
                }
                String targetSlice = topLevelSlice(dependency.getTargetClass());
                if (targetSlice == null || originSlice.equals(targetSlice)) {
                    continue;
                }
                if (!CORE_RUNTIME_CYCLE_CLUSTER_SLICES.contains(originSlice)
                        && !CORE_RUNTIME_CYCLE_CLUSTER_SLICES.contains(targetSlice)) {
                    continue;
                }
                edges.add(originSlice + " -> " + targetSlice);
            }
        }
        return edges;
    }

    private static String topLevelCoreRuntimeSlice(JavaClass javaClass) {
        String topLevel = topLevelSlice(javaClass);
        return topLevel != null && CORE_RUNTIME_CYCLE_CLUSTER_SLICES.contains(topLevel) ? topLevel : null;
    }

    private static String topLevelSlice(JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        String prefix = "com.openggf.";
        if (!packageName.startsWith(prefix)) {
            return null;
        }
        String remainder = packageName.substring(prefix.length());
        int dot = remainder.indexOf('.');
        return dot >= 0 ? remainder.substring(0, dot) : remainder;
    }

    private static boolean fieldInitializesFromPatternAtlasRange(JavaField javaField, String rangeName) {
        Path source = Path.of("src/main/java")
                .resolve(javaField.getOwner().getPackageName().replace('.', '/'))
                .resolve(javaField.getOwner().getSimpleName() + ".java");
        if (!Files.exists(source)) {
            return false;
        }
        try {
            String text = Files.readString(source);
              String initializer = javaField.getName() + " = PatternAtlasRange." + rangeName + ".base()";
              return text.contains(initializer)
                      || text.contains(initializer + " +");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Unable to inspect pattern range field source: " + source, e);
        }
    }

    private static PatternAtlasRange patternAtlasRangeFor(int value) {
        return Arrays.stream(PatternAtlasRange.values())
                .filter(range -> value >= range.base() && value < range.endExclusive())
                .findFirst()
                .orElse(null);
    }
}
