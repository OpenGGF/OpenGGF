package com.openggf;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.BundledModManifest;
import com.openggf.mods.BundledModSource;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModEligibility;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.code.ModClassLoaderFactory;
import com.openggf.mods.code.ModRuntime;
import com.openggf.mods.ui.ModManagerScreen;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Boot-level behaviour of mods bundled with the engine build: defaults, persistence, policy. */
class TestBundledModBoot {
    @TempDir Path temp;
    private final List<AutoCloseable> opened = new ArrayList<>();

    @AfterEach void cleanup() throws Exception {
        for (AutoCloseable closeable : opened.reversed()) closeable.close();
        ModSubsystem.clearProcess();
    }

    private void setProperty(String name, String value) {
        String before = System.setProperty(name, value);
        opened.add(() -> { if (before == null) System.clearProperty(name); else System.setProperty(name, before); });
    }

    @Test void freshInstallEnablesAndTrustsTheBundledCodeModWithoutWritingModState() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Bundle bundle = bundle("1.0.0");

        ModSubsystem subsystem = boot(mods, bundle);

        ModDescriptor effective = subsystem.processCatalog().effective().orderedEnabled().getFirst();
        assertEquals("time-attack", effective.manifest().id());
        assertEquals(bundle.sha256(), effective.sha256());
        assertEquals(java.util.Set.of("time-attack"), subsystem.trustedCodeOwners());
        assertEquals(new ModState.Entry("time-attack", true, 0, true, bundle.sha256()),
                subsystem.startupModState().entries().getFirst());
        assertFalse(Files.exists(mods.resolve("modstate.json")), "defaults are derived, not written");
        assertEquals(java.util.Set.of(bundle.jar()), subsystem.bundledSourcePaths());

        ModManagerScreen screen = subsystem.createManager(null).screen();
        ModManagerScreen.RowView row = screen.rows().getFirst();
        assertTrue(row.enabled());
        assertEquals(List.of("BUNDLED"), row.badges(), "bundled code needs no trust prompt");
        assertTrue(screen.detailLines().contains("BUNDLED"));
        assertFalse(screen.detailLines().stream().anyMatch(line -> line.contains("enabled by default")),
                "bundled status alone must not claim an enable default");
    }

    /** The defaults are used then, and the player hears why, once. */
    @Test void modChoicesThatCannotBeReadAreReportedOncePerStart() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        assertEquals(Optional.empty(), boot(mods, bundle("1.0.0")).takeUnreadChoices());

        Files.writeString(mods.resolve("modstate.json"), "damaged");
        ModSubsystem damaged = boot(mods, bundle("1.0.0"));
        assertEquals(Optional.of(com.openggf.i18n.UiMessages.text("settings.mods.recovered_all_notice")),
                damaged.takeUnreadChoices());
        assertEquals(Optional.empty(), damaged.takeUnreadChoices());

        Path unreadable = Files.createDirectories(temp.resolve("not-a-mods-folder")).resolve("mods");
        Files.writeString(unreadable, "a file where the folder should be");
        assertEquals(Optional.of(com.openggf.i18n.UiMessages.text("menu.mods.settings_unreadable")),
                boot(unreadable, bundle("1.0.0")).takeUnreadChoices());
    }

    @Test void explicitDisablePersistsWithoutTrustAcrossAnUpgradeAndCanBeReversed() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        ModSubsystem first = boot(mods, bundle("1.0.0"));
        ModManagerScreen screen = first.createManager(null).screen();
        screen.select(0);
        press(screen, Key.ACCEPT);
        assertFalse(screen.rows().getFirst().enabled());
        apply(screen);

        ModState persisted = new ModStateStore(mods).load().state();
        assertEquals(List.of(new ModState.Entry("time-attack", false, 0)), persisted.entries(),
                "modstate.json records the player's choice but never the manifest-derived trust");
        first.close();

        Bundle upgraded = bundle("1.1.0");
        ModSubsystem second = boot(mods, upgraded);
        assertTrue(second.processCatalog().effective().orderedEnabled().isEmpty(), "the disable survives the upgrade");
        assertEquals(ModEligibility.Status.DISABLED,
                second.processCatalog().eligibility().get("time-attack").status());
        assertEquals(new ModState.Entry("time-attack", false, 0, true, upgraded.sha256()),
                second.startupModState().entries().getFirst(), "only the new manifest's hash is trusted");

        ModManagerScreen again = second.createManager(null).screen();
        again.select(0);
        press(again, Key.ACCEPT);
        assertTrue(again.rows().getFirst().enabled(), "re-enabling needs no trust prompt");
        assertFalse(again.trustArmed());
        apply(again);
        assertEquals(List.of(new ModState.Entry("time-attack", true, 0)),
                new ModStateStore(mods).load().state().entries());
        second.close();

        ModSubsystem third = boot(mods, upgraded);
        assertEquals("time-attack", third.processCatalog().effective().orderedEnabled().getFirst().manifest().id());
    }

    @Test void userInstalledCopyOfABundledIdIsReportedAndIgnored() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Files.write(mods.resolve("old-time-attack.jar"), modJar("time-attack", "0.9.0"));
        Bundle bundle = bundle("1.0.0");

        ModSubsystem subsystem = boot(mods, bundle);

        assertEquals(bundle.sha256(),
                subsystem.processCatalog().effective().orderedEnabled().getFirst().sha256());
        InvalidModEntry shadowed = subsystem.processCatalog().scanned().stream()
                .filter(InvalidModEntry.class::isInstance).map(InvalidModEntry.class::cast)
                .findFirst().orElseThrow();
        assertEquals(mods.resolve("old-time-attack.jar"), shadowed.jarPath());
        assertEquals("BUNDLED_MOD_ID_RESERVED", shadowed.findings().getLast().code());
        ModManagerScreen screen = subsystem.createManager(null).screen();
        assertEquals(List.of("ERROR"), screen.rows().getLast().badges(), "the user copy is not badged bundled");
    }

    @Test void discoverReadsOnlyTheBuildVerifiedListingEvenWhenLocalCodeHasTheSameTitle() throws Exception {
        // A feed of its own with nothing in it, so that neither the network nor a build's settings change Discover.
        var key = java.security.KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        setProperty(CatalogueClient.URL_PROPERTY, "");
        setProperty(CatalogueClient.DIRECTORY_PROPERTY, Files.createDirectories(temp.resolve("feed")).toString());
        setProperty(CatalogueClient.KEY_PROPERTY, java.util.Base64.getEncoder().encodeToString(key.getEncoded()));
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Files.write(mods.resolve("local.jar"), modJar("local-time-attack", "2.0.0"));
        ModSubsystem subsystem = boot(mods, bundle("1.0.0"));
        ModManagerScreen screen = subsystem.createManager(null).screen();
        assertEquals(2, screen.rows().size());
        screen.select(1);
        assertEquals("local-time-attack", screen.rows().get(1).identity());
        ModState before = screen.pendingState();
        press(screen, Key.RIGHT);
        press(screen, Key.LEFT);
        press(screen, Key.LEFT);
        press(screen, Key.ACCEPT); // Discover
        press(screen, Key.ACCEPT); // Bundled with OpenGGF
        press(screen, Key.ACCEPT); // Listing
        assertEquals("local-time-attack", screen.rows().get(screen.selectedIndex()).identity(),
                "opening a listing must leave the selected mod alone");
        press(screen, Key.ACCEPT); // Show in Mods
        assertEquals("time-attack", screen.rows().get(screen.selectedIndex()).identity());
        assertEquals(before, screen.pendingState());
        assertFalse(screen.trustArmed());
        assertFalse(screen.consumeActivationRequested());
        assertFalse(Files.exists(mods.resolve("modstate.json")));
    }

    @Test void tamperedBundledJarIsReportedAndNeverTrusted() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Bundle bundle = bundle("1.0.0");
        byte[] bytes = Files.readAllBytes(bundle.jar());
        bytes[bytes.length - 30] ^= 0x01;
        Files.write(bundle.jar(), bytes);

        ModSubsystem subsystem = boot(mods, bundle);

        assertTrue(subsystem.processCatalog().effective().orderedEnabled().isEmpty());
        assertTrue(subsystem.trustedCodeOwners().isEmpty());
        assertTrue(subsystem.startupModState().entries().isEmpty());
        ModManagerScreen screen = subsystem.createManager(null).screen();
        assertEquals(List.of("BUNDLED", "ERROR"), screen.rows().getFirst().badges());
        screen.select(0);
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("BUNDLED_MOD_HASH_MISMATCH")));
    }

    @Test void deterministicBootNeverOpensOrExtractsBundledContent() {
        AtomicBoolean opened = new AtomicBoolean();
        Path mods = temp.resolve("mods");
        ModSubsystem.installAtBoot(new ExternalContentPolicy(Engine.externalContentBootMode(true)),
                ModSubsystem.normalBootLoader(
                () -> mods.toAbsolutePath().normalize(), ModInputLimits.production(), (game, id) -> true,
                new Boundary(), limits -> {
                    opened.set(true);
                    throw new AssertionError("bundled source opened on a deterministic boot");
                }));
        assertFalse(opened.get());
        assertTrue(ModSubsystem.current().processCatalog().scanned().isEmpty());
        assertFalse(Files.exists(mods));
    }

    @Test void nativeBuildsLoadBundledCodeWithTheSameTrust() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Bundle bundle = bundle("1.0.0");
        ModSubsystem.installAtBoot(new ExternalContentPolicy(ExternalContentMode.NORMAL),
                loader(mods, bundle));
        ModSubsystem subsystem = ModSubsystem.current();

        try (ModRuntime runtime = new ModClassLoaderFactory(getClass().getClassLoader()).create(
                subsystem.processCatalog().effective(), subsystem.trustedCodeOwners())) {
            assertTrue(runtime.rejectedOwners().isEmpty());
            assertTrue(runtime.owners().contains("time-attack"));
            runtime.newRegistrationPlan();
            assertTrue(runtime.registrationFailures().isEmpty());
        }
        ModManagerScreen screen = subsystem.createManager(null).screen();
        assertEquals(List.of("BUNDLED"), screen.rows().getFirst().badges());
    }

    @Test void switchedOffBundledModDefersExtractionAndValidationUntilManagerOpens() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Path cache = temp.resolve("saves/bundled-mod-cache");
        byte[] bytes = modJarWithCatalog("time-attack", "1.0.0", "Ring Race", "Rennen");
        String sha = sha256(bytes);
        Path classpath = Files.createDirectories(temp.resolve("engine-deferred"));
        Path manifest = classpath.resolve(BundledModManifest.RESOURCE);
        Files.createDirectories(manifest.getParent());
        Files.write(manifest, new BundledModManifest(List.of(new BundledModManifest.Entry("time-attack",
                SemanticVersion.parse("1.0.0"), "time-attack-1.0.0.jar", sha, bytes.length, false))).toJson());
        Path embedded = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + "time-attack-1.0.0.jar");
        Files.createDirectories(embedded.getParent());
        Files.write(embedded, bytes);
        URLClassLoader resources = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null);
        opened.add(resources);

        BundledModSource.Locator deferredLocator = new BundledModSource.Locator() {
            @Override public BundledModSource open(ModInputLimits limits) {
                return BundledModSource.open(resources, Optional.empty(), cache, limits);
            }
            @Override public BundledModSource openForBoot(ModInputLimits limits,
                                                         java.util.Set<String> enabledInState,
                                                         java.util.Set<String> disabledInState) {
                return BundledModSource.openDeferred(resources, Optional.empty(), cache, limits,
                        enabledInState, disabledInState);
            }
        };

        var loader = ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(),
                ModInputLimits.production(), (game, id) -> true, new Boundary(), deferredLocator);
        ModSubsystem subsystem = loader.get();
        opened.add(subsystem);

        assertTrue(subsystem.processCatalog().effective().orderedEnabled().isEmpty());
        assertTrue(subsystem.installedModIds().contains("time-attack"), "ID stays reserved even when deferred");
        assertFalse(Files.exists(cache.resolve(sha + ".jar")),
                "switched-off bundled mod must not be extracted at boot");

        // Opening the Mods page materializes & validates it, including localized text in the chosen language.
        com.openggf.i18n.UiMessages.selectLanguage("de");
        try {
            ModManagerScreen screen = subsystem.createManager(null).screen();
            assertTrue(Files.exists(cache.resolve(sha + ".jar")), "opening Mods page extracts and verifies");
            assertEquals(1, screen.rows().size());
            assertEquals("time-attack", screen.rows().getFirst().identity());
            assertEquals("Rennen", screen.rows().getFirst().label(),
                    "localized name appears in the chosen language on the Mods page");
            assertFalse(screen.rows().getFirst().enabled());
            assertEquals(List.of("BUNDLED"), screen.rows().getFirst().badges());

            // Switching it on and reloading validates eagerly at boot and activates it.
            com.openggf.i18n.UiMessages.selectLanguage("en");
            screen.select(0);
            press(screen, Key.ACCEPT);
            apply(screen);
        } finally {
            com.openggf.i18n.UiMessages.selectLanguage("en");
        }

        ModSubsystem reloaded = loader.get();
        opened.add(reloaded);
        assertEquals("time-attack", reloaded.processCatalog().effective().orderedEnabled().getFirst().manifest().id());
    }

    @Test void switchedOffUserModSkipsCatalogParsingAtBootAndShowsLocalizedNameAndProblemsInManager() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("META-INF/openggf-mod.yaml", """
                formatVersion: 1
                id: user-off-mod
                name: User Mod
                version: 1.0.0
                authors: [Creator]
                description: Installed user mod.
                engineApiRange: "*"
                type: patch
                baseGame: s2
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                """.getBytes(StandardCharsets.UTF_8));
        String sourceHash = sha256("User Mod\n\n".getBytes(StandardCharsets.UTF_8));
        entries.put("i18n/source/mod.arb", "{\"@@locale\":\"en\",\"mod.name\":\"User Mod\"}".getBytes(StandardCharsets.UTF_8));
        entries.put("i18n/locales/de.arb", ("{\"@@locale\":\"de\",\"@@name\":\"Deutsch\",\"mod.name\":\"Benutzermod\","
                + "\"@mod.name\":{\"x-openggf\":{\"sourceHash\":\"" + sourceHash + "\"}}}").getBytes(StandardCharsets.UTF_8));
        entries.put("i18n/locales/fr.arb", "{ broken json".getBytes(StandardCharsets.UTF_8));
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(mods.resolve("user-off-mod.jar")))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                JarEntry jarEntry = new JarEntry(entry.getKey());
                jarEntry.setTime(315_532_800_000L);
                out.putNextEntry(jarEntry);
                out.write(entry.getValue());
                out.closeEntry();
            }
        }

        var loader = ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(),
                ModInputLimits.production(), (game, id) -> true, new Boundary());
        ModSubsystem subsystem = loader.get();
        opened.add(subsystem);

        ModDescriptor bootDesc = assertInstanceOf(ModDescriptor.class, subsystem.processCatalog().scanned().getFirst());
        assertFalse(bootDesc.messages().present(), "switched-off user mod must not parse i18n catalogs at boot");

        com.openggf.i18n.UiMessages.selectLanguage("de");
        try {
            ModManagerScreen screen = subsystem.createManager(null).screen();
            assertEquals("Benutzermod", screen.rows().getFirst().label(),
                    "Mods page must show localized name in the chosen language");
            screen.select(0);
            assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("MOD_CATALOG_LOCALE_INVALID")),
                    "Mods page must still report broken locale catalogs on switched-off mods");
        } finally {
            com.openggf.i18n.UiMessages.selectLanguage("en");
        }
    }

    @Test void failureSinkDisableAfterOpeningModsPersistsAcrossReopenAndNextSave() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Path cache = temp.resolve("saves/bundled-mod-cache");
        byte[] enabledJar = modJarWithCatalog("enabled-mod", "1.0.0", "Enabled Mod", "Aktiv");
        byte[] deferredJar = modJarWithCatalog("deferred-mod", "1.0.0", "Deferred Mod", "Verzögert");
        ModSubsystem subsystem = bootDeferredPair(mods, cache, enabledJar, true, deferredJar, false);

        // 1. Open Mods (materializes deferred-mod) and back out.
        ModManagerScreen firstOpen = subsystem.createManager(null).screen();
        assertEquals(2, firstOpen.rows().size());
        assertTrue(rowById(firstOpen, "enabled-mod").enabled());

        // 2. Runtime failure switches enabled-mod off and saves modstate.json via the subsystem's editor.
        subsystem.recordOwnerFailures(java.util.Set.of("enabled-mod"),
                new RuntimeException("boom"), "MOD_RUNTIME_FAILED");

        // 3. Reopen Mods: enabled-mod must show OFF and restartRequired must stay true.
        ModManagerScreen secondOpen = subsystem.createManager(null).screen();
        assertFalse(rowById(secondOpen, "enabled-mod").enabled(),
                "failure sink disable must be visible on reopen");
        assertTrue(secondOpen.restartRequired());

        // 4. Toggle deferred-mod and save: enabled-mod must STAY off in modstate.json.
        int deferredIdx = indexById(secondOpen, "deferred-mod");
        secondOpen.select(deferredIdx);
        press(secondOpen, Key.ACCEPT);
        apply(secondOpen);

        ModState saved = new ModStateStore(mods).load().state();
        ModState.Entry enabledSaved = saved.entries().stream()
                .filter(e -> e.id().equals("enabled-mod")).findFirst().orElseThrow();
        ModState.Entry deferredSaved = saved.entries().stream()
                .filter(e -> e.id().equals("deferred-mod")).findFirst().orElseThrow();
        assertFalse(enabledSaved.enabled(), "saving another mod must not re-enable the failed mod");
        assertTrue(deferredSaved.enabled());
    }

    @Test void savedAndUnsavedChangesBeforeMaterializingSurviveDeferredAbsorption() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods"));
        Path cache = temp.resolve("saves/bundled-mod-cache");
        byte[] enabledJar = modJarWithCatalog("enabled-mod", "1.0.0", "Enabled Mod", "Aktiv");
        byte[] deferredJar = modJarWithCatalog("deferred-mod", "1.0.0", "Deferred Mod", "Verzögert");

        // Case A: unsaved edit before materialization survives absorption (dirty & restartRequired preserved).
        ModSubsystem unsavedSub = bootDeferredPair(mods, cache, enabledJar, true, deferredJar, false);
        var editorA = unsavedSub.pendingEditorForTest();
        editorA.disable("enabled-mod");
        assertTrue(editorA.dirty());
        assertTrue(editorA.restartRequired());
        ModManagerScreen screenA = unsavedSub.createManager(null).screen();
        assertFalse(rowById(screenA, "enabled-mod").enabled());
        assertFalse(rowById(screenA, "deferred-mod").enabled());
        assertTrue(editorA.dirty(), "unsaved draft must remain dirty after absorbing deferred mods");
        assertTrue(editorA.restartRequired(), "restartRequired must survive absorbing deferred mods");

        // Case B: saved failure-sink disable before materialization survives absorption and preserves
        // persisted entries for deferred mods in modstate.json.
        Path modsB = Files.createDirectories(temp.resolve("mods-b"));
        new ModStateStore(modsB).save(new ModState(ModState.CURRENT_FORMAT_VERSION, List.of(
                new ModState.Entry("enabled-mod", true, 0),
                new ModState.Entry("deferred-mod", false, 1))));
        ModSubsystem savedSub = bootDeferredPair(modsB, temp.resolve("cache-b"), enabledJar, true, deferredJar, false);
        savedSub.recordOwnerFailures(java.util.Set.of("enabled-mod"),
                new RuntimeException("fail"), "MOD_RUNTIME_FAILED");
        ModState persistedBeforeMat = new ModStateStore(modsB).load().state();
        assertTrue(persistedBeforeMat.entries().stream().anyMatch(e -> e.id().equals("deferred-mod")),
                "saving before materialization must preserve persisted preferences for deferred mods");

        var editorB = savedSub.pendingEditorForTest();
        assertFalse(editorB.dirty());
        assertTrue(editorB.restartRequired());
        ModManagerScreen screenB = savedSub.createManager(null).screen();
        assertFalse(rowById(screenB, "enabled-mod").enabled());
        assertFalse(editorB.dirty(), "saved change must remain clean after absorption");
        assertTrue(editorB.restartRequired(), "restartRequired must survive absorption of saved changes");
    }

    @Test void openingModsShowsLoadingFrameSupportsEarlyExitCachesResultAndProtectsSnapshotsOnClose() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods-async"));
        Path cache = temp.resolve("cache-async");
        byte[] enabledJar = modJarWithCatalog("enabled-mod", "1.0.0", "Enabled Mod", "Aktiv");
        byte[] deferredJar = modJarWithCatalog("deferred-mod", "1.0.0", "Deferred Mod", "Verzögert");
        ModSubsystem subsystem = bootDeferredPair(mods, cache, enabledJar, true, deferredJar, false);

        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        subsystem.setBeforeManagerWorkerHookForTest(() -> {
            entered.countDown();
            try { release.await(10, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });

        List<String> drawn = new ArrayList<>();
        com.openggf.graphics.PixelFont font = new com.openggf.graphics.PixelFont() {
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public void drawText(String text, int x, int y, float scale,
                                           float r, float g, float b, float a) { drawn.add(text); }
        };

        ModManagerScreenHost host = subsystem.createManager(font);
        assertTrue(host.isLoading(), "opening Mods with deferred entries must not block UI thread");
        assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS), "worker started on Mods open");

        var input = new com.openggf.control.InputHandler();
        host.update(input);
        host.render();
        assertTrue(drawn.contains("MOD MANAGER"), "normal manager frame title must draw while loading");
        assertTrue(drawn.contains(com.openggf.i18n.UiMessages.text("menu.mods.catalogue.loading")),
                "translated loading line must draw while loading");
        assertTrue(drawn.contains(com.openggf.i18n.UiMessages.text("menu.mods.ui.back")),
                "Back hint must draw while loading");

        // Backing out early closes the view without cancelling or losing the worker's work.
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        host.update(input);
        assertTrue(host.consumeCloseRequested(), "Back must leave the loading screen cleanly");
        host.close();

        release.countDown();
        // Wait for the in-flight worker by opening again and asking for screen(); subsequent open must be instant.
        ModManagerScreen ready = subsystem.createManager(null).screen();
        assertEquals(2, ready.rows().size());
        ModManagerScreenHost cachedOpen = subsystem.createManager(font);
        try {
            assertFalse(cachedOpen.isLoading(), "cached result must open immediately on next visit");
        } finally {
            var reading = cachedOpen.screen().pendingInstalledReadForTest();
            cachedOpen.close();
            // The view releases the result immediately. Its reader can still create catalogue directories.
            if (reading != null) reading.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }

        // Closing the subsystem while a worker is still in flight must not close snapshots under it.
        Path modsClose = Files.createDirectories(temp.resolve("mods-close"));
        ModSubsystem closingSub = bootDeferredPair(modsClose, temp.resolve("cache-close"),
                enabledJar, false, deferredJar, false);
        var enteredClose = new java.util.concurrent.CountDownLatch(1);
        var releaseClose = new java.util.concurrent.CountDownLatch(1);
        closingSub.setBeforeManagerWorkerHookForTest(() -> {
            enteredClose.countDown();
            try { releaseClose.await(10, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        ModManagerScreenHost closingHost = closingSub.createManager(null);
        assertTrue(enteredClose.await(5, java.util.concurrent.TimeUnit.SECONDS));
        closingSub.close(); // must defer bootResource close until worker exits
        releaseClose.countDown();
        assertDoesNotThrow(() -> closingHost.screen(), "worker must finish cleanly without snapshot errors on close");
    }

    @Test void enabledModDependingOnSwitchedOffBundledModReportsDependencyDisabledNotMissing() throws Exception {
        Path mods = Files.createDirectories(temp.resolve("mods-dep"));
        Path cache = temp.resolve("cache-dep");
        byte[] baseJar = modJarWithCatalog("base-lib", "1.0.0", "Base Lib", "Basis");
        String sha = sha256(baseJar);
        Path classpath = Files.createDirectories(temp.resolve("engine-dep"));
        Path manifest = classpath.resolve(BundledModManifest.RESOURCE);
        Files.createDirectories(manifest.getParent());
        Files.write(manifest, new BundledModManifest(List.of(new BundledModManifest.Entry("base-lib",
                SemanticVersion.parse("1.0.0"), "base-lib-1.0.0.jar", sha, baseJar.length, false))).toJson());
        Path embedded = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + "base-lib-1.0.0.jar");
        Files.createDirectories(embedded.getParent());
        Files.write(embedded, baseJar);
        URLClassLoader resources = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null);
        opened.add(resources);

        // User mod enabled in modstate.json depending on switched-off bundled base-lib.
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(mods.resolve("dependent.jar")))) {
            JarEntry entry = new JarEntry("META-INF/openggf-mod.yaml");
            entry.setTime(315_532_800_000L);
            out.putNextEntry(entry);
            out.write("""
                    formatVersion: 1
                    id: dependent-mod
                    name: Dependent Mod
                    version: 1.0.0
                    authors: [Creator]
                    description: Needs base-lib.
                    engineApiRange: "*"
                    type: patch
                    baseGame: s2
                    dependencies:
                      - id: base-lib
                        versionRange: ">=1.0.0"
                    audioOverrides: {}
                    artOverrides: {}
                    """.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        new ModStateStore(mods).save(new ModState(ModState.CURRENT_FORMAT_VERSION,
                List.of(new ModState.Entry("dependent-mod", true, 0))));

        BundledModSource.Locator locator = new BundledModSource.Locator() {
            @Override public BundledModSource open(ModInputLimits limits) {
                return BundledModSource.open(resources, Optional.empty(), cache, limits);
            }
            @Override public BundledModSource openForBoot(ModInputLimits limits, java.util.Set<String> enabled,
                                                         java.util.Set<String> disabled) {
                return BundledModSource.openDeferred(resources, Optional.empty(), cache, limits, enabled, disabled);
            }
        };
        ModSubsystem subsystem = ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(),
                ModInputLimits.production(), (g, id) -> true, new Boundary(), locator).get();
        opened.add(subsystem);

        ModEligibility eligibility = subsystem.processCatalog().eligibility().get("dependent-mod");
        assertNotNull(eligibility);
        assertEquals(ModEligibility.Status.BLOCKED, eligibility.status());
        assertEquals(List.of("DEPENDENCY_DISABLED"),
                eligibility.reasons().stream().map(ModEligibility.Reason::code).toList(),
                "must keep DEPENDENCY_DISABLED rather than DEPENDENCY_MISSING for a switched-off bundled mod");
    }

    @Test void managerWorkerFailureShowsErrorWithoutCrashingAndNextOpenRetries() throws Exception {
        com.openggf.i18n.UiMessages.selectLanguage("en");
        Path mods = Files.createDirectories(temp.resolve("mods-worker-fail"));
        Path cache = temp.resolve("saves/bundled-worker-fail");
        byte[] firstJar = modJarWithCatalog("enabled-mod", "1.0.0", "Enabled English", "Enabled Deutsch");
        byte[] secondJar = modJarWithCatalog("deferred-mod", "1.0.0", "Deferred English", "Deferred Deutsch");
        ModSubsystem sub = bootDeferredPair(mods, cache, firstJar, true, secondJar, false);
        var input = new com.openggf.control.InputHandler();

        sub.setBeforeManagerWorkerHookForTest(() -> {
            throw new IllegalStateException("simulated storage failure");
        });
        ModManagerScreenHost failedHost = sub.createManager(null);

        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (failedHost.isLoading() && System.nanoTime() < deadline) {
            failedHost.update(input);
            failedHost.render();
            Thread.sleep(5);
        }
        assertFalse(failedHost.isLoading());
        assertEquals(com.openggf.i18n.UiMessages.text("menu.mods.catalogue.unavailable"), failedHost.loadingError());
        assertNull(failedHost.screen());

        // Player can press Escape to leave the error screen cleanly.
        input.handleKeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, org.lwjgl.glfw.GLFW.GLFW_PRESS);
        failedHost.update(input);
        assertTrue(failedHost.consumeCloseRequested());

        // Next open retries on a fresh worker and loads normally.
        sub.setBeforeManagerWorkerHookForTest(() -> { });
        ModManagerScreenHost retryHost = sub.createManager(null);
        ModManagerScreen screen = retryHost.screen();
        assertNotNull(screen);
        assertNull(retryHost.loadingError());
        assertEquals("Enabled English", rowById(screen, "enabled-mod").label());
        assertEquals("Deferred English", rowById(screen, "deferred-mod").label());
    }

    @Test void materializeDeferredRemovesEachEntryIncrementallySoPartialFailureRetryDoesNotDuplicate() throws Exception {
        byte[] firstJar = modJarWithCatalog("alpha-mod", "1.0.0", "Alpha", "Alpha DE");
        byte[] secondJar = modJarWithCatalog("beta-mod", "1.0.0", "Beta", "Beta DE");
        Path classpath = Files.createTempDirectory(temp, "engine-partial-");
        Path manifestPath = classpath.resolve(BundledModManifest.RESOURCE);
        Files.createDirectories(manifestPath.getParent());
        Files.write(manifestPath, new BundledModManifest(List.of(
                new BundledModManifest.Entry("alpha-mod", SemanticVersion.parse("1.0.0"),
                        "alpha-mod-1.0.0.jar", sha256(firstJar), firstJar.length, false),
                new BundledModManifest.Entry("beta-mod", SemanticVersion.parse("1.0.0"),
                        "beta-mod-1.0.0.jar", sha256(secondJar), secondJar.length, false))).toJson());
        Path emb1 = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + "alpha-mod-1.0.0.jar");
        Path emb2 = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + "beta-mod-1.0.0.jar");
        Files.createDirectories(emb1.getParent());
        Files.write(emb1, firstJar);
        Files.write(emb2, secondJar);

        var failOnce = new AtomicBoolean(true);
        URL realBeta = emb2.toUri().toURL();
        URL flakyBeta = URL.of(java.net.URI.create("flaky:///beta-mod-1.0.0.jar"), new java.net.URLStreamHandler() {
            @Override protected java.net.URLConnection openConnection(URL u) throws IOException {
                if (failOnce.compareAndSet(true, false)) {
                    throw new IllegalStateException("transient stream failure");
                }
                return realBeta.openConnection();
            }
        });
        URLClassLoader baseLoader = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null);
        opened.add(baseLoader);
        ClassLoader flakyLoader = new ClassLoader(baseLoader) {
            @Override public URL getResource(String name) {
                if ((BundledModManifest.EMBEDDED_PREFIX + "beta-mod-1.0.0.jar").equals(name)) {
                    return flakyBeta;
                }
                return super.getResource(name);
            }
        };

        // First test materializeDeferred(): alpha succeeds, beta throws once, retry finishes beta without duplicating alpha.
        try (BundledModSource source = BundledModSource.openDeferred(
                flakyLoader, Optional.empty(), temp.resolve("cache-partial-all"),
                ModInputLimits.production(), java.util.Set.of(), java.util.Set.of())) {
            assertEquals(java.util.Set.of("alpha-mod", "beta-mod"), source.deferredIds());
            assertThrows(IllegalStateException.class, () -> source.materializeDeferred(ModInputLimits.production()));
            assertEquals(java.util.Set.of("beta-mod"), source.deferredIds(),
                    "alpha-mod must be removed from deferred immediately after it materialized");
            assertEquals(1, source.entries().size());

            source.materializeDeferred(ModInputLimits.production());
            assertFalse(source.hasDeferred());
            assertEquals(List.of("alpha-mod", "beta-mod"), source.entries().stream()
                    .map(e -> ((ModDescriptor) e).manifest().id()).toList(),
                    "retry must not duplicate already-materialized entries");
        }

        // Same incremental guarantee for materializeDeferredIds().
        failOnce.set(true);
        try (BundledModSource source = BundledModSource.openDeferred(
                flakyLoader, Optional.empty(), temp.resolve("cache-partial-ids"),
                ModInputLimits.production(), java.util.Set.of(), java.util.Set.of())) {
            assertThrows(IllegalStateException.class, () -> source.materializeDeferredIds(
                    java.util.Set.of("alpha-mod", "beta-mod"), ModInputLimits.production()));
            assertEquals(java.util.Set.of("beta-mod"), source.deferredIds());
            assertEquals(1, source.entries().size());

            source.materializeDeferredIds(java.util.Set.of("alpha-mod", "beta-mod"), ModInputLimits.production());
            assertFalse(source.hasDeferred());
            assertEquals(List.of("alpha-mod", "beta-mod"), source.entries().stream()
                    .map(e -> ((ModDescriptor) e).manifest().id()).toList());
        }
    }

    private ModSubsystem bootDeferredPair(Path mods, Path cache, byte[] firstJar, boolean firstEnabled,
                                          byte[] secondJar, boolean secondEnabled) throws IOException {
        Path classpath = Files.createTempDirectory(temp, "engine-pair-");
        Path manifest = classpath.resolve(BundledModManifest.RESOURCE);
        Files.createDirectories(manifest.getParent());
        String sha1 = sha256(firstJar);
        String sha2 = sha256(secondJar);
        Files.write(manifest, new BundledModManifest(List.of(
                new BundledModManifest.Entry("enabled-mod", SemanticVersion.parse("1.0.0"),
                        "enabled-mod-1.0.0.jar", sha1, firstJar.length, firstEnabled),
                new BundledModManifest.Entry("deferred-mod", SemanticVersion.parse("1.0.0"),
                        "deferred-mod-1.0.0.jar", sha2, secondJar.length, secondEnabled))).toJson());
        Path emb1 = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + "enabled-mod-1.0.0.jar");
        Path emb2 = classpath.resolve(BundledModManifest.EMBEDDED_PREFIX + "deferred-mod-1.0.0.jar");
        Files.createDirectories(emb1.getParent());
        Files.write(emb1, firstJar);
        Files.write(emb2, secondJar);
        URLClassLoader resources = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null);
        opened.add(resources);
        BundledModSource.Locator locator = new BundledModSource.Locator() {
            @Override public BundledModSource open(ModInputLimits limits) {
                return BundledModSource.open(resources, Optional.empty(), cache, limits);
            }
            @Override public BundledModSource openForBoot(ModInputLimits limits, java.util.Set<String> enabled,
                                                         java.util.Set<String> disabled) {
                return BundledModSource.openDeferred(resources, Optional.empty(), cache, limits, enabled, disabled);
            }
        };
        ModSubsystem sub = ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(),
                ModInputLimits.production(), (g, id) -> true, new Boundary(), locator).get();
        opened.add(sub);
        return sub;
    }

    static ModManagerScreen.RowView rowById(ModManagerScreen screen, String id) {
        return screen.rows().stream().filter(r -> r.identity().equals(id)).findFirst().orElseThrow();
    }

    static int indexById(ModManagerScreen screen, String id) {
        for (int i = 0; i < screen.rows().size(); i++) {
            if (screen.rows().get(i).identity().equals(id)) return i;
        }
        throw new AssertionError("Missing mod row: " + id);
    }

    static byte[] modJarWithCatalog(String id, String version, String enName, String deName) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("META-INF/openggf-mod.yaml", ("""
                formatVersion: 1
                id: %s
                name: %s
                version: %s
                authors: [OpenGGF]
                description: Bundled test mod.
                engineApiRange: "*"
                type: patch
                baseGame: s2
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                """).formatted(id, enName, version).getBytes(StandardCharsets.UTF_8));
        String sourceHash = sha256((enName + "\n\n").getBytes(StandardCharsets.UTF_8));
        entries.put("i18n/source/mod.arb", ("{\"@@locale\":\"en\",\"mod.name\":\"" + enName + "\"}")
                .getBytes(StandardCharsets.UTF_8));
        entries.put("i18n/locales/de.arb", ("{\"@@locale\":\"de\",\"@@name\":\"Deutsch\",\"mod.name\":\""
                + deName + "\",\"@mod.name\":{\"x-openggf\":{\"sourceHash\":\"" + sourceHash + "\"}}}")
                .getBytes(StandardCharsets.UTF_8));
        var bytes = new java.io.ByteArrayOutputStream();
        try (JarOutputStream output = new JarOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                JarEntry jarEntry = new JarEntry(entry.getKey());
                jarEntry.setTime(315_532_800_000L);
                output.putNextEntry(jarEntry);
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    enum Key { ACCEPT, LEFT, RIGHT }

    static void press(ModManagerScreen screen, Key key) {
        screen.update(new ModManagerScreen.MenuInput() {
            @Override public boolean menuAccept() { return key == Key.ACCEPT; }
            @Override public boolean menuLeft() { return key == Key.LEFT; }
            @Override public boolean menuRight() { return key == Key.RIGHT; }
        });
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
    }

    /** Actions row: Right enters it on Details; Left wraps to Apply. */
    static void apply(ModManagerScreen screen) {
        press(screen, Key.RIGHT);
        press(screen, Key.LEFT);
        press(screen, Key.ACCEPT);
        assertEquals("Saved. Reloading mods", screen.statusMessage());
    }

    private ModSubsystem boot(Path mods, Bundle bundle) {
        ModSubsystem subsystem = loader(mods, bundle).get();
        opened.add(subsystem);
        return subsystem;
    }

    private java.util.function.Supplier<ModSubsystem> loader(Path mods, Bundle bundle) {
        return ModSubsystem.normalBootLoader(() -> mods.toAbsolutePath().normalize(),
                ModInputLimits.production(), (game, id) -> true, new Boundary(),
                limits -> BundledModSource.open(bundle.resources(), Optional.of(bundle.install()),
                        temp.resolve("saves/bundled-mod-cache"), limits));
    }

    private record Bundle(Path install, Path jar, String sha256, ClassLoader resources) { }

    /** One JVM distribution: an engine classpath manifest plus {@code bundled/} beside it. */
    private Bundle bundle(String version) throws IOException {
        Path install = temp.resolve("install-" + version);
        Path jar = Files.createDirectories(install.resolve("bundled")).resolve("time-attack-" + version + ".jar");
        byte[] bytes = modJar("time-attack", version);
        Files.write(jar, bytes);
        String sha = sha256(bytes);
        Path classpath = Files.createDirectories(temp.resolve("engine-" + version));
        Path manifest = classpath.resolve(BundledModManifest.RESOURCE);
        Files.createDirectories(manifest.getParent());
        Files.write(manifest, new BundledModManifest(List.of(new BundledModManifest.Entry("time-attack",
                SemanticVersion.parse(version), jar.getFileName().toString(), sha, bytes.length))).toJson());
        URLClassLoader resources = new URLClassLoader(new URL[]{classpath.toUri().toURL()}, null);
        opened.add(resources);
        return new Bundle(install, jar, sha, resources);
    }

    static byte[] modJar(String id, String version) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("META-INF/openggf-mod.yaml", ("""
                formatVersion: 1
                id: %s
                name: Time Attack
                version: %s
                authors: [OpenGGF]
                description: Bundled test mod.
                engineApiRange: "*"
                type: patch
                baseGame: s2
                entrypoint: bundled.Mod
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                """).formatted(id, version).getBytes(StandardCharsets.UTF_8));
        var writer = new org.objectweb.asm.ClassWriter(0);
        int access = org.objectweb.asm.Opcodes.ACC_PUBLIC;
        writer.visit(org.objectweb.asm.Opcodes.V25, access, "bundled/Mod", null,
                "java/lang/Object", new String[]{"com/openggf/mods/code/GgfMod"});
        writer.visitField(access | org.objectweb.asm.Opcodes.ACC_STATIC | org.objectweb.asm.Opcodes.ACC_FINAL,
                "VERSION", "Ljava/lang/String;", null, version).visitEnd();
        var constructor = writer.visitMethod(access, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESPECIAL,
                "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(org.objectweb.asm.Opcodes.RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();
        var register = writer.visitMethod(access, "register", "(Lcom/openggf/mods/code/ModContext;)V", null, null);
        register.visitCode();
        register.visitInsn(org.objectweb.asm.Opcodes.RETURN);
        register.visitMaxs(0, 2);
        register.visitEnd();
        writer.visitEnd();
        entries.put("bundled/Mod.class", writer.toByteArray());
        var bytes = new java.io.ByteArrayOutputStream();
        try (JarOutputStream output = new JarOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                JarEntry jarEntry = new JarEntry(entry.getKey());
                jarEntry.setTime(315_532_800_000L);
                output.putNextEntry(jarEntry);
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static final class Boundary implements ModSubsystem.SessionAudioBoundary {
        @Override public void install(com.openggf.audio.StreamedMusicPort port) { }
        @Override public void clear() { }
    }
}
