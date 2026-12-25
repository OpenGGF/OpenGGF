package com.openggf.tools.modsdk;

import com.openggf.tests.TestSessionOutputPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestModApiSdkPackager {
    @TempDir Path temp;

    @Test
    void musicPreparationExposesJobsWithoutExportingWorkerOwners() {
        Set<Class<?>> recursive = com.openggf.mods.code.ModApiSignatureSurface.recursiveTypes();
        assertTrue(recursive.containsAll(List.of(
                com.openggf.mods.scene.SceneMusicPreparation.class,
                com.openggf.mods.scene.SceneMusicPreparation.State.class)));
        assertFalse(recursive.stream().anyMatch(type -> type.getName().startsWith(
                "com.openggf.mods.scene.host.music.")));
    }

    @Test
    void sceneNetworkingIsReachableWithoutExportingSocketOwners() {
        Set<Class<?>> recursive = com.openggf.mods.code.ModApiSignatureSurface.recursiveTypes();
        assertTrue(recursive.containsAll(List.of(
                com.openggf.mods.scene.SceneNetwork.class,
                com.openggf.mods.scene.ScenePeer.class,
                com.openggf.mods.scene.ScenePeer.State.class,
                com.openggf.mods.scene.ScenePeer.Message.class)));
        assertFalse(recursive.stream().anyMatch(type -> type.getName().startsWith(
                "com.openggf.mods.scene.host.network.")));
        assertFalse(recursive.contains(java.net.Socket.class));
        assertFalse(recursive.contains(java.nio.channels.SocketChannel.class));
    }

    @Test
    void mergedCreatorContractTypesStayInCreatorApiClosure() {
        Set<Class<?>> recursive = com.openggf.mods.code.ModApiSignatureSurface
                .recursiveTypes();
        List<Class<?>> creatorContractTypes = List.of(
                com.openggf.audio.GameAudioProfile.OrdinaryMusicSfxPolicy.class,
                com.openggf.audio.GameAudioProfile.SegaPcmPlaybackPolicy.class,
                com.openggf.audio.GameAudioProfile.MusicDuringOverridePolicy.class,
                com.openggf.audio.GameAudioProfile.MusicOverrideRetriggerPolicy.class,
                com.openggf.audio.GameAudioProfile.SystemCommandDuringOverridePolicy.class,
                com.openggf.audio.driver.SmpsRequestAdmissionPolicy.class,
                com.openggf.audio.smps.DacData.Sample.class,
                com.openggf.audio.smps.SmpsProgramView.class,
                com.openggf.audio.smps.SmpsSequencerConfig.FmSfxTakeoverMode.class,
                com.openggf.audio.smps.SmpsSequencerConfig.FmSfxReleaseMode.class,
                com.openggf.audio.smps.SmpsSequencerConfig.PsgSfxReleaseMode.class,
                com.openggf.audio.smps.SmpsSequencerConfig.FmVoiceWriteProfile.class,
                com.openggf.game.dataselect.DataSelectExitTransition.class);

        assertTrue(creatorContractTypes.stream().allMatch(type ->
                        type.isAnnotationPresent(com.openggf.game.ModApi.class)
                                && recursive.contains(type)),
                creatorContractTypes::toString);
    }

    @Test
    void traceEventsAndWireCodecsStayOutsideCreatorApiClosure() {
        Set<Class<?>> recursive = com.openggf.mods.code.ModApiSignatureSurface.recursiveTypes();

        assertFalse(recursive.stream().anyMatch(type -> type.getPackageName()
                .startsWith("com.openggf.trace")));
        assertFalse(recursive.contains(com.openggf.net.protocol.ControlJsonCodec.class));
        assertFalse(recursive.contains(com.openggf.net.protocol.ProtocolViolationException.class));
        assertFalse(recursive.contains(com.openggf.net.protocol.GhostPackets.RelayGuestBinary.class));
        assertFalse(recursive.contains(com.openggf.net.protocol.ControlMessage.AuthProof.class));
        assertFalse(recursive.contains(com.openggf.net.protocol.ControlMessage.RelayGuestOpen.class));
        assertTrue(recursive.contains(com.openggf.net.protocol.ControlMessage.class));
        assertTrue(recursive.contains(com.openggf.net.protocol.ControlMessage.RoundStart.class));
        assertTrue(recursive.contains(com.openggf.net.protocol.GhostPackets.Viewport.class));
    }

    @Test
    void copiesOnlySdkToolClassesTemplatesAndServiceResourcesAndGeneratesApiJavadocs() throws Exception {
        Class<?> packagePrivate = Class.forName("com.openggf.io.AbstractModAssetRoot");
        Class<?> delegatingGameModule = com.openggf.game.patch.DelegatingGameModule.class;
        Class<?> abstractLevelInitProfile = com.openggf.game.AbstractLevelInitProfile.class;
        Class<?> initCallback = Class.forName(
                "com.openggf.game.AbstractLevelInitProfile$IORunnable");
        Class<?> groundSensor = com.openggf.physics.GroundSensor.class;
        Path compiled = temp.resolve("build/classes");
        copyCompiledPackage(compiled, Path.of("com/openggf/tools/modsdk"));
        copyCompiledPackage(compiled, Path.of("META-INF/openggf-mod-sdk"));
        Path generatedStarter = compiled.resolve("META-INF/openggf-mod-sdk/starters/mods/sample-character-src/project/target/generated.class");
        Files.createDirectories(generatedStarter.getParent());
        Files.write(generatedStarter, new byte[]{1, 2, 3});
        copyCompiledFixture(compiled, com.openggf.mods.code.GgfMod.class);
        copyCompiledFixture(compiled, packagePrivate);
        Files.writeString(compiled.resolve("version.properties"), "app.baseVersion=0.7.prerelease\napp.commit=abcdef123\napp.dirty=false\n");
        Path classes = temp.resolve("build/sdk-classes");
        Path docs = temp.resolve("build/sdk-javadocs");

        ModApiSdkPackager.prepare(compiled, Path.of("src/main/java"),
                classes, docs, List.of(com.openggf.mods.code.GgfMod.class,
                        packagePrivate, delegatingGameModule, abstractLevelInitProfile,
                        initCallback, groundSensor));

        Set<String> copied;
        try (var paths = Files.walk(classes)) {
            copied = paths.filter(Files::isRegularFile)
                    .map(classes::relativize).map(Path::toString)
                    .map(value -> value.replace('\\', '/')).collect(Collectors.toSet());
        }
        assertTrue(copied.contains("com/openggf/tools/modsdk/GgfModCli.class"), copied::toString);
        assertTrue(copied.stream().anyMatch(value -> value.startsWith(
                "com/openggf/tools/modsdk/") && value.contains("$")), copied::toString);
        assertTrue(copied.contains("META-INF/openggf-mod-sdk/templates/pom.xml.template"), copied::toString);
        assertTrue(copied.stream().allMatch(value -> value.startsWith("com/openggf/tools/modsdk/")
                || value.startsWith("META-INF/openggf-mod-sdk/")
                || value.equals("META-INF/openggf-build.properties")
                || value.startsWith("META-INF/services/")), copied::toString);
        assertEquals(Files.readString(compiled.resolve("version.properties")), Files.readString(classes.resolve("META-INF/openggf-build.properties")));
        assertEquals(Files.readString(compiled.resolve("version.properties")), Files.readString(docs.resolve("META-INF/openggf-build.properties")));
        assertFalse(copied.contains("META-INF/openggf-mod-sdk/starters/mods/sample-character-src/project/target/generated.class"));
        assertFalse(copied.contains("com/openggf/mods/code/GgfMod.class"));
        assertFalse(copied.contains("com/openggf/io/AbstractModAssetRoot.class"));
        assertFalse(Files.exists(classes.resolve(
                "com/openggf/level/objects/BootstrapObjectServices.class")));
        assertTrue(Files.isRegularFile(docs.resolve("index.html")));
        assertTrue(Files.isRegularFile(
                docs.resolve("com/openggf/io/AbstractModAssetRoot.html")));
        assertTrue(Files.isRegularFile(docs.resolve(
                "com/openggf/game/patch/DelegatingGameModule.html")));
        assertTrue(Files.isRegularFile(docs.resolve(
                "com/openggf/game/AbstractLevelInitProfile.html")));
        assertTrue(Files.isRegularFile(docs.resolve(
                "com/openggf/game/AbstractLevelInitProfile.IORunnable.html")));
        assertTrue(Files.isRegularFile(docs.resolve(
                "com/openggf/physics/GroundSensor.html")));
        Set<String> typePages;
        try (var paths = Files.walk(docs.resolve("com/openggf"))) {
            typePages = paths.filter(Files::isRegularFile)
                    .map(docs::relativize).map(Path::toString)
                    .map(value -> value.replace('\\', '/'))
                    .filter(value -> value.endsWith(".html"))
                    .filter(value -> !value.endsWith("/package-summary.html"))
                    .filter(value -> !value.endsWith("/package-tree.html"))
                    .collect(Collectors.toSet());
        }
        assertEquals(Set.of(
                "com/openggf/mods/code/GgfMod.html",
                "com/openggf/io/AbstractModAssetRoot.html",
                "com/openggf/game/patch/DelegatingGameModule.html",
                "com/openggf/game/AbstractLevelInitProfile.html",
                "com/openggf/game/AbstractLevelInitProfile.IORunnable.html",
                "com/openggf/physics/GroundSensor.html"), typePages);
    }

    @Test
    void audioBackendDiagnosticSeamStaysOutsideCreatorApiClosure() {
        assertFalse(com.openggf.audio.AudioBackend.class.isAnnotationPresent(
                com.openggf.game.ModApi.class));
        assertTrue(com.openggf.mods.code.ModApiSignatureSurface.engineInternalTypeNames()
                .contains(com.openggf.audio.AudioBackend.class.getName()));
        assertFalse(com.openggf.mods.code.ModApiSignatureSurface.recursiveTypes()
                .contains(com.openggf.audio.AudioBackend.class));
    }

    @Test
    void audioDiagnosticObserversStayOutsideCreatorApiClosure() {
        List<Class<?>> diagnosticObservers = List.of(
                com.openggf.audio.AudioRequestObserver.class,
                com.openggf.audio.AudioAdmissionObserver.class,
                com.openggf.audio.driver.SmpsDriverServiceObserver.class,
                com.openggf.audio.synth.ChipWriteObserver.class,
                com.openggf.audio.driver.SfxContentionObserver.class);
        Set<String> internal = com.openggf.mods.code.ModApiSignatureSurface
                .engineInternalTypeNames();
        Set<Class<?>> recursive = com.openggf.mods.code.ModApiSignatureSurface
                .recursiveTypes();

        for (Class<?> observer : diagnosticObservers) {
            assertFalse(observer.isAnnotationPresent(com.openggf.game.ModApi.class),
                    observer.getName());
            assertTrue(internal.contains(observer.getName()), observer.getName());
            assertFalse(recursive.contains(observer), observer.getName());
        }
    }
    void retiredYmServiceTimingMetadataStaysOutsideCreatorApiClosure() {
        assertFalse(com.openggf.mods.code.ModApiSignatureSurface.recursiveTypes().stream()
                .anyMatch(type -> type.getName().startsWith(
                        "com.openggf.audio.smps.YmServiceTimingProfile")));
    }

    @Test
    void rejectsAnyRecursiveDeleteTargetOutsideTheCompiledClassesBuildRoot() throws Exception {
        Path compiled = temp.resolve("build/classes");
        copyCompiledFixture(compiled, com.openggf.mods.code.GgfMod.class);

        assertThrows(IllegalArgumentException.class, () -> ModApiSdkPackager.prepare(
                compiled, Path.of("src/main/java"), temp.resolve("outside-sdk"),
                temp.resolve("build/docs"), List.of(com.openggf.mods.code.GgfMod.class)));
        assertFalse(Files.exists(temp.resolve("outside-sdk")));
    }

    @Test
    void rejectsCompilerOrSourceDescendantsBeforeDeletingAnything() throws Exception {
        Path compiled = temp.resolve("build/classes");
        copyCompiledFixture(compiled, com.openggf.mods.code.GgfMod.class);
        Path sourceRoot = temp.resolve("build/sources");
        Files.createDirectories(sourceRoot);
        Path compiledMarker = compiled.resolve("sdk/keep.txt");
        Path sourceMarker = sourceRoot.resolve("generated/keep.txt");
        Files.createDirectories(compiledMarker.getParent());
        Files.createDirectories(sourceMarker.getParent());
        Files.writeString(compiledMarker, "keep");
        Files.writeString(sourceMarker, "keep");

        assertThrows(IllegalArgumentException.class, () -> ModApiSdkPackager.prepare(
                compiled, sourceRoot, compiled.resolve("sdk"), temp.resolve("build/docs"),
                List.of(com.openggf.mods.code.GgfMod.class)));
        assertTrue(Files.isRegularFile(compiledMarker));

        assertThrows(IllegalArgumentException.class, () -> ModApiSdkPackager.prepare(
                compiled, sourceRoot, temp.resolve("build/sdk"), sourceRoot.resolve("generated"),
                List.of(com.openggf.mods.code.GgfMod.class)));
        assertTrue(Files.isRegularFile(sourceMarker));
    }

    @Test
    void pomAttachesSdkBinaryAndJavadocClassifiersFromPreparedExactDirectories()
            throws Exception {
        String pom = Files.readString(Path.of("pom.xml"));
        assertTrue(pom.contains("com.openggf.tools.modsdk.ModApiSdkPackager"));
        assertTrue(pom.contains("<classifier>openggf-mod-sdk</classifier>"));
        assertTrue(pom.contains("<classifier>openggf-mod-sdk-javadoc</classifier>"));
        assertTrue(pom.contains("${project.build.directory}/mod-sdk/classes"));
        assertTrue(pom.contains("${project.build.directory}/mod-sdk/javadocs"));
        assertTrue(pom.contains("<exclude>%regex[com[\\\\/]openggf[\\\\/]tools[\\\\/]modsdk"));
        assertTrue(pom.contains("src/assembly/openggf-jar-with-dependencies.xml"));
    }

    private static void copyCompiledFixture(Path compiledRoot, Class<?> type) throws Exception {
        Path relative = Path.of(type.getName().replace('.', '/') + ".class");
        Path destination = compiledRoot.resolve(relative);
        Files.createDirectories(destination.getParent());
        Files.copy(TestSessionOutputPaths.compiledClasses().resolve(relative), destination);
    }

    private static void copyCompiledPackage(Path compiledRoot, Path relativeRoot) throws Exception {
        Path sessionClasses = TestSessionOutputPaths.compiledClasses();
        Path sourceRoot = sessionClasses.resolve(relativeRoot);
        try (var paths = Files.walk(sourceRoot)) {
            for (Path source : paths.filter(Files::isRegularFile).toList()) {
                Path destination = compiledRoot.resolve(sessionClasses.relativize(source));
                Files.createDirectories(destination.getParent());
                Files.copy(source, destination);
            }
        }
    }
}
