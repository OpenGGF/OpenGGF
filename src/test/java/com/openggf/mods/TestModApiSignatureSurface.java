package com.openggf.mods;

import com.openggf.game.AbstractLevelInitProfile;
import com.openggf.game.ModApi;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.mods.code.ModApiSignatureSurface;
import com.openggf.mods.code.ModApiSurfaceInventory;
import com.openggf.physics.GroundSensor;
import com.openggf.stageplay.StageplayDocument.DialogueSkin;
import com.openggf.tests.SharedArchUnitClasses;
import com.openggf.tests.TestSessionOutputPaths;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestModApiSignatureSurface {
    private static final String PLATFORM_ALLOWLIST = "mods/mod-api-platform-allowlist.txt";
    private static final String ENGINE_INTERNAL_BASELINE = "mods/mod-api-engine-internal-types.txt";

    @Test
    void groundPoseRecordRetainsItsThreeComponentContract() {
        var value = new com.openggf.game.rules.PlayerGroundPoseRules((short) 0x100, true, false);
        assertEquals(List.of("movingCrouchThreshold", "skidThresholdPreservesLowByte",
                "balanceFacingFlipRestartsScript"), java.util.Arrays.stream(value.getClass().getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName).toList());
        // Compiles the existing record pattern and reconstructs through the original canonical constructor.
        var reconstructed = switch (value) {
            case com.openggf.game.rules.PlayerGroundPoseRules(var threshold, var skid, var balance) ->
                    new com.openggf.game.rules.PlayerGroundPoseRules(threshold, skid, balance);
        };
        assertEquals(value, reconstructed);
        assertEquals(value.hashCode(), reconstructed.hashCode());
        assertEquals("PlayerGroundPoseRules[movingCrouchThreshold=256, skidThresholdPreservesLowByte=true, "
                + "balanceFacingFlipRestartsScript=false]", value.toString());
    }

    @Test
    void dialogueSkinRetainsTheShortConstructorAndTenComponentPattern() {
        var plain = new DialogueSkin("intro", -1, -2, -3, -4, 6, "", 0, true);
        var menu = new DialogueSkin("intro", -1, -2, -3, -4, 6, "", 0, true, "s3k-menu");
        assertEquals("", plain.font());
        assertEquals("s3k-menu", menu.font());
        // Another component would break these callers even if the constructors stayed available.
        for (var skin : List.of(plain, menu)) {
            var copy = switch (skin) {
                case DialogueSkin(var id, var text, var name, var panel, var border,
                        var padding, var asset, var inset, var pointer, var font) ->
                        new DialogueSkin(id, text, name, panel, border, padding, asset, inset, pointer, font);
            };
            assertEquals(skin, copy);
        }
    }

    @Retention(RetentionPolicy.CLASS)
    @Target(ElementType.TYPE_USE)
    @interface ClassTypeUse {
        String value();
    }

    static final class ClassTypeUseFixture {
        public List<@ClassTypeUse("seed") String> values;
    }

    @Test
    void recursiveSurfaceIsAnnotatedAndHasNoUnauditedSignatureTypes() throws IOException {
        List<String> missing = ModApiSignatureSurface.recursiveTypes().stream()
                .filter(type -> !type.isAnnotationPresent(ModApi.class))
                .map(Class::getName)
                .toList();
        assertTrue(missing.isEmpty(), () -> "Recursive API types lack @ModApi: " + missing);
        assertTrue(ModApiSignatureSurface.externalSignatureTypes().isEmpty(),
                () -> "Unaudited signature types: " + ModApiSignatureSurface.externalSignatureTypes());
        List<String> pinned;
        try (var input = getClass().getClassLoader().getResourceAsStream(PLATFORM_ALLOWLIST)) {
            if (input == null) throw new IOException("Missing " + PLATFORM_ALLOWLIST);
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                pinned = reader.lines().toList();
            }
        }
        assertEquals(new ArrayList<>(new TreeSet<>(pinned)), pinned,
                "Platform allowlist baseline must be unique and sorted");
        assertEquals(new TreeSet<>(pinned), ModApiSignatureSurface.allowedPlatformTypeNames(),
                "Platform allowlist changes require exact explicit review");
    }

    @Test
    void engineInternalTerminalsArePinnedAndStayOutOfTheSurface() throws IOException {
        List<String> pinned;
        try (var input = getClass().getClassLoader().getResourceAsStream(ENGINE_INTERNAL_BASELINE)) {
            if (input == null) throw new IOException("Missing " + ENGINE_INTERNAL_BASELINE);
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                pinned = reader.lines().filter(line -> !line.isBlank()).toList();
            }
        }
        assertEquals(new ArrayList<>(new TreeSet<>(pinned)), pinned,
                "Engine-internal baseline must be unique and sorted");
        assertEquals(new TreeSet<>(pinned), ModApiSignatureSurface.engineInternalTypeNames(),
                "Engine-internal terminal changes require exact explicit review");

        // The point of the terminal set: these never enter the pinned creator contract.
        Set<String> surface = ModApiSignatureSurface.recursiveTypes().stream()
                .map(Class::getName)
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        for (String internal : pinned) {
            assertFalse(surface.contains(internal),
                    () -> internal + " is an engine internal and must not be a surface type");
        }
    }

    @Test
    void creatorReconstructionKeepsHostSnapshotQueuesOutsideTheContract() {
        Set<Class<?>> surface = ModApiSignatureSurface.recursiveTypes();
        assertTrue(surface.contains(com.openggf.level.objects.ObjectReconstructionContext.class),
                "Creators retain the bounded reconstruction facade");
        assertTrue(surface.contains(com.openggf.level.objects.ModRewindRecreatable.class));
        assertFalse(surface.contains(com.openggf.level.objects.RewindRecreateContext.class),
                "The host context carries restore queues and captured dynamic entries");
        assertFalse(surface.contains(com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.class),
                "Whole-manager capture and allocation state is host reconstruction machinery");
        assertFalse(surface.contains(
                com.openggf.game.rewind.snapshot.ObjectManagerSnapshot.DynamicObjectEntry.class));
        assertFalse(ModApiSignatureSurface.snapshotLines().stream().anyMatch(line ->
                        line.startsWith("METHOD com.openggf.level.objects.ObjectManager ")
                                && (line.contains(" consumePendingPlayerBoundEntry(")
                                || line.contains(" registerRewindReconstructionObject("))),
                "Creator code must not mutate the host's pending reconstruction queues");
    }

    @Test
    void annotatedClasspathInventoryExactlyMatchesRecursiveSurface() {
        Set<String> annotated = SharedArchUnitClasses.production()
                .stream()
                .filter(type -> type.isAnnotatedWith(ModApi.class))
                .map(type -> type.getName())
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        Set<String> recursive = ModApiSignatureSurface.recursiveTypes().stream()
                .map(Class::getName)
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
        assertEquals(recursive, annotated,
                "Every @ModApi type must be reachable from the curated recursive API roots");
        assertEquals(new ArrayList<>(recursive), ModApiSurfaceInventory.annotatedTypeNames());
    }

    @Test
    void delegatingGameModuleIsAnExplicitCandidateRoot() {
        assertTrue(ModApiSurfaceInventory.rootTypes().contains(DelegatingGameModule.class));
    }

    @Test
    void prescribedStandaloneSupportTypesAreExplicitCandidateRoots() {
        assertTrue(ModApiSurfaceInventory.rootTypes().contains(GroundSensor.class));
        assertTrue(ModApiSurfaceInventory.rootTypes().contains(AbstractLevelInitProfile.class));
    }

    @Test
    void boundedNativeEnemyHelpersAreCandidateRootsWithoutExportingNativeAi() {
        var roots = ModApiSurfaceInventory.rootTypes();
        assertTrue(roots.contains(com.openggf.mods.objects.CaterkillerJrFactory.class));
        assertTrue(roots.contains(com.openggf.game.sonic3k.objects.badniks.CaterkillerJrRecipe.class));
        assertTrue(roots.contains(com.openggf.level.objects.ShieldProjectileMotion.class));
        var surface = ModApiSignatureSurface.recursiveTypes();
        assertTrue(surface.contains(com.openggf.level.objects.ShieldProjectileMotion.Velocity.class));
        assertFalse(surface.contains(com.openggf.game.sonic3k.objects.badniks.CaterkillerJrHeadInstance.class));
        assertFalse(surface.contains(com.openggf.game.sonic3k.objects.badniks.S3kBadnikProjectileInstance.class));
    }

    @Test
    void engineOnlyRuntimeHelpersDoNotLeakIntoTheZeroSevenSurface() {
        Set<String> current = ModApiSignatureSurface.snapshotLines();
        assertFalse(current.stream().anyMatch(line -> line.contains("ObjectTableNameProvider")
                        || line.contains("BonusStageDebugControls")),
                "Native editor table names and bonus diagnostics remain internal capabilities");
        assertFalse(current.stream().anyMatch(line -> line.startsWith(
                        "METHOD com.openggf.sprites.playable.PlayableSpriteController ")
                        && (line.contains(" captureFrameStartState(")
                        || line.contains(" restoreFrameStartState(")
                        || line.contains("AtFrameStart(")
                        || line.contains("ObjectControlledSolidContact")
                        || line.contains("SpringHandoff(")
                        || line.contains(" publishRawAnimation(")
                        || line.contains(" publishLandingAnimationWrite("))),
                "Playable controller frame/contact handoff helpers are engine internals");
        assertFalse(current.contains(
                        "METHOD com.openggf.game.ObjectArtProvider public  void processRuntimeArtQueue()"),
                "Runtime decompression pumping is an engine capability, not creator API");
        assertFalse(current.stream().anyMatch(line -> line.contains("GameplayInputFilterAccess")
                        || line.contains("HudProfileAccess")
                        || line.contains("OwnerAwareGameplayInputFilter")
                        || line.contains("installGameplayInputFilter")
                        || line.contains("currentGameplayInputFilter")
                        || line.contains("setGameplayInputFilter")
                        || line.contains("getGameplayInputFilter")
                        || line.contains("installProfile")),
                "Engine-only policy installation bridges and runtime mutators must stay internal");
        assertFalse(current.contains(
                        "METHOD com.openggf.game.patch.GameplayLaunchRequest public,static  com.openggf.game.patch.GameplayLaunchRequest fromSelectedTeam(java.lang.String,com.openggf.game.save.SelectedTeam)"),
                "SelectedTeam-to-request conversion is an engine launch helper, not creator API");
        assertFalse(current.contains(
                        "METHOD com.openggf.game.patch.GameplayLaunchRequest public  com.openggf.game.GameplayLaunchTeam team()"),
                "Request-to-policy conversion is an engine launch helper, not creator API");
        assertFalse(current.contains(
                        "METHOD com.openggf.game.save.SaveSessionContext public  com.openggf.game.save.SaveSessionContext withLaunchTeam(com.openggf.game.GameplayLaunchTeam)"),
                "Launch-only save-context substitution must remain behind an engine access bridge");
    }

    @Test
    void classRetainedTypeUseAnnotationsAreCapturedFromClassfiles() {
        Set<String> lines = ModApiSignatureSurface.classfileAnnotationLines(
                ClassTypeUseFixture.class);
        assertTrue(lines.stream().anyMatch(line -> line.contains("CF-TYPE-ANNOTATION FIELD")
                        && line.contains("invisible @" + ClassTypeUse.class.getName())
                        && line.contains("value=\"seed\"")),
                lines::toString);
        assertTrue(ModApiSignatureSurface.classfileAnnotationReferencedTypeNames(
                        ClassTypeUseFixture.class).contains(ClassTypeUse.class.getName()),
                "Invisible annotation types must participate in recursive/leak auditing");
    }

    @Test
    void comparisonPolicyDistinguishesExactFromLaterReleaseLineCompatibility() {
        Set<String> baseline = Set.of("TYPE A");
        Set<String> additive = Set.of("TYPE A", "METHOD A added()");
        assertFalse(ModApiSignatureSurface.signatureViolations(baseline, additive,
                ModApiSignatureSurface.Comparison.EXACT).isEmpty());
        assertTrue(ModApiSignatureSurface.signatureViolations(baseline, additive,
                ModApiSignatureSurface.Comparison.FORWARD_LATER_RELEASE_LINE).isEmpty());
        assertFalse(ModApiSignatureSurface.signatureViolations(baseline, Set.of(),
                ModApiSignatureSurface.Comparison.FORWARD_LATER_RELEASE_LINE).isEmpty());
    }

    private List<String> readBaseline(String resource) throws IOException {
        try (var input = getClass().getClassLoader().getResourceAsStream(resource)) {
            if (input == null) throw new IOException("Missing " + resource);
            try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                return reader.lines().toList();
            }
        }
    }
}
