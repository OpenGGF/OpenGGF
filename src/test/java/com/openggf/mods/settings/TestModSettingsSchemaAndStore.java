package com.openggf.mods.settings;

import com.openggf.io.ModInputLimits;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStorage;
import com.openggf.mods.mutators.MutatorOption;
import com.openggf.mods.mutators.MutatorScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Behavioural tests for declarative mod settings validation, owner isolation, persistence and recovery. */
class TestModSettingsSchemaAndStore {
    @TempDir Path tempDir;

    private static final String SAMPLE_SCHEMA = """
            formatVersion: 1
            settings:
              - id: high-jump
                type: switch
                label: High jump
                help: Boosts vertical jump impulse.
                applies: live
                default: false
                group: Movement
              - id: sky-theme
                type: choice
                label: Scene palette
                help: Selects the sky and ground colours.
                applies: load
                default: azure
                choices:
                  - id: azure
                    label: Azure meadow
                  - id: sunset
                    label: Sunset gold
                  - id: twilight
                    label: Twilight indigo
              - id: ring-count
                type: slider
                label: Rings per wave
                help: Rings placed across each wave.
                applies: launch
                default: 6
                min: 2
                max: 12
                step: 2
                unit: " rings"
            """;

    @Test
    void parserValidatesSwitchesChoicesSlidersGroupsAndLocalization() throws Exception {
        ModSettingsSchema schema = new ModSettingsSchemaParser()
                .parse(SAMPLE_SCHEMA.getBytes(StandardCharsets.UTF_8));
        assertEquals(3, schema.entries().size());

        ModSettingsSchema.Entry toggle = schema.entry("high-jump");
        assertInstanceOf(MutatorOption.Checkbox.class, toggle.option());
        assertEquals(MutatorScope.LIVE, toggle.option().editScope());
        assertEquals("Movement", toggle.group());
        assertEquals(Boolean.FALSE, toggle.option().defaultValue());

        ModSettingsSchema.Entry choice = schema.entry("sky-theme");
        assertInstanceOf(MutatorOption.Choice.class, choice.option());
        assertEquals(MutatorScope.LOAD, choice.option().editScope());
        assertEquals("Sunset gold", choice.choiceLabel("sunset"));

        ModSettingsSchema.Entry slider = schema.entry("ring-count");
        assertInstanceOf(MutatorOption.IntegerSlider.class, slider.option());
        assertEquals(MutatorScope.LAUNCH, slider.option().editScope());
        assertEquals(" rings", ((MutatorOption.IntegerSlider) slider.option()).unit());

        ModMessageCatalog messages = ModMessageCatalog.fromDocuments("demo-mod", Map.of(
                "source/demo.arb", """
                        {
                          "@@locale": "en",
                          "settings.high-jump.label": "Super jump",
                          "settings.sky-theme.choice.sunset": "Golden dusk"
                        }
                        """), ModInputLimits.production());
        assertEquals("Super jump", schema.optionLabel(toggle, messages));
        assertEquals("Golden dusk", schema.choiceLabel(choice, "sunset", messages));
        assertEquals("Rings per wave", schema.optionLabel(slider, messages));
    }

    @Test
    void parserRejectsInvalidSchemasBeforeUse() {
        ModSettingsSchemaParser parser = new ModSettingsSchemaParser();
        List<String> invalidSchemas = List.of(
                // Wrong format version
                "formatVersion: 2\nsettings:\n  - id: flag\n    type: switch\n    label: Flag\n    applies: live\n    default: false\n",
                // Empty settings list
                "formatVersion: 1\nsettings: []\n",
                // Unknown top-level field
                "formatVersion: 1\nextra: true\nsettings:\n  - id: flag\n    type: switch\n    label: Flag\n    applies: live\n    default: false\n",
                // Duplicate setting ID
                """
                formatVersion: 1
                settings:
                  - id: dup
                    type: switch
                    label: One
                    applies: live
                    default: false
                  - id: dup
                    type: switch
                    label: Two
                    applies: live
                    default: true
                """,
                // Slider unaligned lattice (max - min not divisible by step)
                """
                formatVersion: 1
                settings:
                  - id: speed
                    type: slider
                    label: Speed
                    applies: live
                    default: 10
                    min: 10
                    max: 25
                    step: 4
                """,
                // Slider default off lattice
                """
                formatVersion: 1
                settings:
                  - id: speed
                    type: slider
                    label: Speed
                    applies: live
                    default: 13
                    min: 10
                    max: 30
                    step: 5
                """,
                // Choice default not in choices
                """
                formatVersion: 1
                settings:
                  - id: mode
                    type: choice
                    label: Mode
                    applies: load
                    default: missing
                    choices:
                      - id: easy
                        label: Easy
                """,
                // Invalid applies scope
                """
                formatVersion: 1
                settings:
                  - id: flag
                    type: switch
                    label: Flag
                    applies: never
                    default: false
                """,
                // Switch default not boolean
                """
                formatVersion: 1
                settings:
                  - id: flag
                    type: switch
                    label: Flag
                    applies: live
                    default: "yes"
                """,
                // YAML anchor/alias rejected
                """
                formatVersion: 1
                settings:
                  - &item
                    id: flag
                    type: switch
                    label: Flag
                    applies: live
                    default: false
                  - *item
                """
        );
        for (String bad : invalidSchemas) {
            assertThrows(ModSettingsSchemaException.class,
                    () -> parser.parse(bad.getBytes(StandardCharsets.UTF_8)),
                    () -> "Expected schema rejection for:\n" + bad);
        }
    }

    @Test
    void settingsPersistAcrossFreshSessionsAndIsolateTwoOwnersWithSameKeys() throws Exception {
        ModSettingsSchema schema = new ModSettingsSchemaParser()
                .parse(SAMPLE_SCHEMA.getBytes(StandardCharsets.UTF_8));
        Path saveRoot = tempDir.resolve("saves");

        ModSettingsStore ownerA = ModSettingsStore.forOwner(saveRoot, "owner-alpha");
        ModSettingsStore ownerB = ModSettingsStore.forOwner(saveRoot, "owner-beta");

        ModSettingsDraft draftA = new ModSettingsDraft(schema, ownerA.load(schema));
        draftA.set("high-jump", true);
        draftA.set("sky-theme", "sunset");
        draftA.set("ring-count", 10);
        assertTrue(draftA.apply(ownerA).successful());

        ModSettingsDraft draftB = new ModSettingsDraft(schema, ownerB.load(schema));
        draftB.set("high-jump", false);
        draftB.set("sky-theme", "twilight");
        draftB.set("ring-count", 4);
        assertTrue(draftB.apply(ownerB).successful());

        assertTrue(Files.isRegularFile(saveRoot.resolve("mods/owner-alpha/settings.txt")));
        assertTrue(Files.isRegularFile(saveRoot.resolve("mods/owner-beta/settings.txt")));

        // Fresh session stores read independent values for identical option keys.
        ModSettingsStore.LoadResult reloadedA = ModSettingsStore.forOwner(saveRoot, "owner-alpha").load(schema);
        ModSettingsStore.LoadResult reloadedB = ModSettingsStore.forOwner(saveRoot, "owner-beta").load(schema);
        assertEquals(ModSettingsStore.LoadStatus.LOADED, reloadedA.status());
        assertEquals(ModSettingsStore.LoadStatus.LOADED, reloadedB.status());

        assertTrue(reloadedA.values().checkbox("high-jump"));
        assertEquals("sunset", reloadedA.values().choice("sky-theme"));
        assertEquals(10, reloadedA.values().integer("ring-count"));

        assertFalse(reloadedB.values().checkbox("high-jump"));
        assertEquals("twilight", reloadedB.values().choice("sky-theme"));
        assertEquals(4, reloadedB.values().integer("ring-count"));

        // Resetting owner A leaves owner B completely untouched.
        ModSettingsDraft resetA = new ModSettingsDraft(schema, reloadedA);
        resetA.resetToDefaults();
        assertTrue(resetA.apply(ModSettingsStore.forOwner(saveRoot, "owner-alpha")).successful());

        ModSettingsStore.LoadResult afterResetA = ModSettingsStore.forOwner(saveRoot, "owner-alpha").load(schema);
        ModSettingsStore.LoadResult afterResetB = ModSettingsStore.forOwner(saveRoot, "owner-beta").load(schema);
        assertFalse(afterResetA.values().checkbox("high-jump"));
        assertEquals("azure", afterResetA.values().choice("sky-theme"));
        assertEquals(6, afterResetA.values().integer("ring-count"));
        assertEquals("twilight", afterResetB.values().choice("sky-theme"));
        assertEquals(4, afterResetB.values().integer("ring-count"));
    }

    @Test
    void malformedSavedSettingsRecoverGracefullyWithoutOverwritingOnLoad() throws Exception {
        ModSettingsSchema schema = new ModSettingsSchemaParser()
                .parse(SAMPLE_SCHEMA.getBytes(StandardCharsets.UTF_8));
        MemoryStorage storage = new MemoryStorage();
        ModSettingsStore store = new ModSettingsStore(storage);

        // Partial recovery: valid high-jump preserved; out-of-range slider and unknown choice reset to defaults.
        String partiallyBad = "formatVersion=1\nhigh-jump=true\nsky-theme=neon\nring-count=99\n";
        storage.files.put(ModSettingsStore.SETTINGS_FILE, partiallyBad);
        ModSettingsStore.LoadResult partial = store.load(schema);
        assertEquals(ModSettingsStore.LoadStatus.PARTIAL_RECOVERY, partial.status());
        assertTrue(partial.recovered());
        assertTrue(partial.values().checkbox("high-jump"));
        assertEquals("azure", partial.values().choice("sky-theme"));
        assertEquals(6, partial.values().integer("ring-count"));
        assertEquals(List.of("sky-theme", "ring-count"), partial.recoveredOptionIds());
        assertEquals(partiallyBad, storage.files.get(ModSettingsStore.SETTINGS_FILE),
                "loading must not overwrite the file");

        // Off-lattice slider value also recovers to default.
        storage.files.put(ModSettingsStore.SETTINGS_FILE, "formatVersion=1\nring-count=7\n");
        ModSettingsStore.LoadResult offLattice = store.load(schema);
        assertEquals(ModSettingsStore.LoadStatus.PARTIAL_RECOVERY, offLattice.status());
        assertEquals(6, offLattice.values().integer("ring-count"));

        // Unsupported formatVersion or garbage recovers all defaults and keeps file intact until save.
        for (String corrupt : List.of("", "not a settings file", "formatVersion=99\nhigh-jump=true\n",
                "formatVersion=abc\nhigh-jump=true\n")) {
            storage.files.put(ModSettingsStore.SETTINGS_FILE, corrupt);
            ModSettingsStore.LoadResult recovered = store.load(schema);
            assertEquals(ModSettingsStore.LoadStatus.RECOVERED_DEFAULTS, recovered.status());
            assertEquals(schema.defaults(), recovered.values());
            assertEquals(corrupt, storage.files.get(ModSettingsStore.SETTINGS_FILE));
        }

        // Explicit save repairs the file; write failure keeps draft dirty for retry.
        ModSettingsDraft draft = new ModSettingsDraft(schema, store.load(schema));
        assertTrue(draft.needsRepair());
        assertTrue(draft.canSave());
        storage.failWrites = true;
        assertFalse(draft.apply(store).successful());
        assertTrue(draft.needsRepair());

        storage.failWrites = false;
        assertTrue(draft.apply(store).successful());
        assertFalse(draft.needsRepair());
        assertEquals(ModSettingsStore.LoadStatus.LOADED, store.load(schema).status());
    }

    @Test
    void catalogSkipsUnconfiguredModsAndRejectsMalformedSchemasWithoutAffectingValidOwners() throws Exception {
        Path modsDir = tempDir.resolve("mods");
        Path savesDir = tempDir.resolve("saves");
        Files.createDirectories(modsDir);
        Files.createDirectories(savesDir);

        writeModJar(modsDir.resolve("valid.jar"), "valid-mod", "Valid Mod", SAMPLE_SCHEMA);
        writeModJar(modsDir.resolve("plain.jar"), "plain-mod", "Plain Mod", null);
        writeModJar(modsDir.resolve("broken.jar"), "broken-mod", "Broken Mod", "formatVersion: 999\nsettings: []\n");
        writeModJar(modsDir.resolve("oversized.jar"), "oversized-mod", "Oversized Mod",
                " ".repeat(Math.toIntExact(ModInputLimits.production().maxMetadataBytes() + 1)));

        List<ModCatalogEntry> scanned = new DefaultModRepositoryScanner().scan(modsDir);
        var validated = new ModCatalogValidator(modsDir.toAbsolutePath().normalize(),
                ModInputLimits.production(), com.openggf.StockMusicDomains::containsSupported).validate(scanned);
        List<ModState.Entry> enabled = new java.util.ArrayList<>();
        for (var entry : validated.entries()) {
            var descriptor = assertInstanceOf(ModDescriptor.class, entry);
            enabled.add(new ModState.Entry(descriptor.manifest().id(), true, enabled.size(), false, null));
        }
        ModCatalog catalog = new EffectiveCatalogBuilder()
                .build(validated.entries(), new ModState(ModState.CURRENT_FORMAT_VERSION, enabled));
        var loaders = new com.openggf.mods.code.ModClassLoaderFactory(getClass().getClassLoader());
        try (var runtime = loaders.create(catalog.effective())) {
            runtime.installStorageRoot(savesDir);
            runtime.newRegistrationPlan();
            // Opening the menu must not rescan paths that have changed since the snapshot was validated.
            Files.delete(modsDir.resolve("valid.jar"));
            var settingsCatalog = ModSettingsCatalog.fromRegistered(runtime.settingsPages());
            assertEquals(1, settingsCatalog.owners().size());
            assertEquals("valid-mod", settingsCatalog.owners().getFirst().ownerId());
        }
        for (String id : List.of("broken-mod", "oversized-mod")) {
            var enabledMod = catalog.effective().orderedEnabled().stream()
                    .filter(d -> d.manifest().id().equals(id)).findFirst().orElseThrow();
            assertTrue(enabledMod.findings().stream().anyMatch(f -> "MOD_SETTINGS_SCHEMA_INVALID".equals(f.code())
                    && f.severity() == ModFindingSeverity.WARNING), id);
        }
        var report = new com.openggf.tools.modsdk.ModJarValidator().validate(modsDir.resolve("broken.jar"));
        assertTrue(report.findings().stream().anyMatch(f -> "MOD_SETTINGS_SCHEMA_INVALID".equals(f.code())
                && f.location().equals(ModSettingsSchemaParser.SETTINGS_PATH)));
    }

    private static void writeModJar(Path jarPath, String id, String name, String settingsYaml) throws IOException {
        String manifest = """
                formatVersion: 1
                id: %s
                name: %s
                version: 0.1.0
                authors:
                  - Test Author
                description: Test mod %s
                engineApiRange: ">=0.7.0 <0.8.0"
                type: patch
                baseGame: s3k
                dependencies: []
                audioOverrides: {}
                artOverrides: {}
                """.formatted(id, name, id);
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(jarPath))) {
            jar.putNextEntry(new JarEntry("META-INF/openggf-mod.yaml"));
            jar.write(manifest.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
            if (settingsYaml != null) {
                jar.putNextEntry(new JarEntry(ModSettingsSchemaParser.SETTINGS_PATH));
                jar.write(settingsYaml.getBytes(StandardCharsets.UTF_8));
                jar.closeEntry();
            }
        }
    }

    private static final class MemoryStorage implements ModStorage {
        final Map<String, String> files = new HashMap<>();
        boolean failWrites;

        @Override public Optional<String> read(String name) { return Optional.ofNullable(files.get(name)); }
        @Override public boolean write(String name, String text) {
            if (failWrites) return false;
            files.put(name, text);
            return true;
        }
        @Override public Optional<byte[]> readBytes(String name) { return Optional.empty(); }
        @Override public boolean writeBytes(String name, byte[] bytes) { return false; }
        @Override public boolean delete(String name) { return files.remove(name) != null; }
        @Override public List<String> list() { return files.keySet().stream().sorted().toList(); }
    }
}
