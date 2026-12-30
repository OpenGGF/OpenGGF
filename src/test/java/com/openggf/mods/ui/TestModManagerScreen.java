package com.openggf.mods.ui;

import com.openggf.InputBindingFactory;
import com.openggf.ModManagerScreenHost;
import com.openggf.control.InputActionMasks;
import com.openggf.control.GamepadStateSource;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.graphics.MenuPixelFont;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;
import com.openggf.game.session.PatternWindowState;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.EffectiveCatalogBuilder;
import com.openggf.mods.InvalidModEntry;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.ModCompatibilityDiagnostic;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModEligibility;
import com.openggf.mods.ModFinding;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModState;
import com.openggf.mods.ModStateStore;
import com.openggf.mods.ModType;
import com.openggf.mods.PendingModStateEditor;
import com.openggf.mods.RepositoryScanFailure;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.code.ModPatternWindowAllocator;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_B;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_LAST;
import static org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_X;

class TestModManagerScreen {

    @Test void freedPendingPatternBudgetAllowsPreviouslyBlockedMod() {
        List<ModDescriptor> mods=new ArrayList<>(); List<ModState.Entry> entries=new ArrayList<>();
        for(int i=0;i<9;i++) {String id="pack-"+i;mods.add(descriptorWithWindows(id,id,16));
            entries.add(new ModState.Entry(id,true,i,false,null));}
        var state=new ModState(1,entries);var catalog=new EffectiveCatalogBuilder().build(mods,state);
        var editor=new PendingModStateEditor(state,catalog.scanned(),new ModStateStore(temp.resolve("budget-recovery")));
        var screen=new ModManagerScreen(catalog,editor,new ModRuntimeFindingStore(),textSink(new RecordingFont()));
        screen.select(0);press(screen,Action.ACCEPT);
        screen.select(8);press(screen,Action.ACCEPT);press(screen,Action.ACCEPT);
        assertTrue(editor.pendingState().entries().stream().filter(e->e.id().equals("pack-8")).findFirst().orElseThrow().enabled());
    }

    @Test
    void orderDetailsPagesToIdentityTailWithoutReorderingOrAccepting() {
        String tail = "END_MARKER_99";
        Path source = Path.of("LongFileName".repeat(120) + " " + tail + ".jar");
        var invalid = new InvalidModEntry(source, List.of(finding(ModFindingSeverity.ERROR, "INVALID", "Cannot load")));
        var catalog = new ModCatalog(List.of(invalid), EffectiveModCatalog.EMPTY, Map.of());
        var font = new RecordingFont();
        var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(temp.resolve("order-reader")));
        var screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), textSink(font));
        press(screen, Action.RIGHT); // Actions, Details
        press(screen, Action.RIGHT); // Order
        press(screen, Action.ACCEPT);
        screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("F1") && line.contains("Details")));
        assertFalse(font.drawn.stream().anyMatch(line -> line.contains(tail)));
        screen.update(new ModManagerScreen.MenuInput() { @Override public boolean menuDetails() { return true; } });
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        for (int i = 0; i < 30; i++) {
            font.drawn.clear(); screen.render();
            if (font.drawn.stream().anyMatch(line -> line.contains(tail))) break;
            press(screen, Action.RIGHT);
        }
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains(tail)));
        press(screen, Action.ACCEPT);
        assertEquals(ModState.EMPTY, editor.pendingState());
        assertFalse(screen.closeRequested());
        assertFalse(screen.consumeActivationRequested());
        press(screen, Action.BACK); // read-only page -> reorder page
        font.drawn.clear(); screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("F1") && line.contains("Details")));
        press(screen, Action.BACK); // reorder -> list
        assertFalse(editor.dirty());
    }

    @Test
    void orderReadingRequiresSeparateDetailsEdgeAndPreservesOrdinaryReorderControls() {
        var screen = screen(catalog(List.of(descriptor("pack-a", "A", List.of(), List.of()),
                        descriptor("pack-b", "B", List.of(), List.of()))),
                state(false, false, "pack-a", "pack-b"), new ModRuntimeFindingStore(), null, temp.resolve("order-controls"));
        press(screen, Action.RIGHT); press(screen, Action.RIGHT); press(screen, Action.ACCEPT);
        screen.update(new ModManagerScreen.MenuInput() {
            @Override public boolean menuDetails() { return true; }
            @Override public boolean menuAccept() { return true; }
            @Override public boolean menuDown() { return true; }
        });
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        assertEquals(List.of("pack-a", "pack-b"), pendingIds(screen), "Details owns simultaneous confirm and movement");
        press(screen, Action.DOWN); press(screen, Action.RIGHT); press(screen, Action.ACCEPT);
        assertEquals(List.of("pack-a", "pack-b"), pendingIds(screen), "Reading never reorders or saves");
        press(screen, Action.BACK);
        press(screen, Action.DOWN);
        assertEquals(List.of("pack-b", "pack-a"), pendingIds(screen), "Ordinary Down still reorders after leaving reading");
    }

    @Test
    void actionLabelsStayInsideTheirOwnButtonWidths() {
        var font = new RecordingFont();
        var screen = screen(catalog(List.of(descriptor("pack-one", "One", List.of(), List.of()))),
                state(false, "pack-one"), new ModRuntimeFindingStore(), font, temp.resolve("button-bounds"));
        screen.render();
        int[] left = {8, 86, 146, 226}, widths = {74, 56, 76, 86};
        var buttons = font.lines.stream().filter(line -> line.y() >= 178 && line.y() < 194).toList();
        assertEquals(4, buttons.size());
        for (int i = 0; i < buttons.size(); i++) {
            var line = buttons.get(i);
            int width = com.openggf.graphics.text.HostText.shared().width(line.value(), com.openggf.graphics.text.TextFace.COMPACT,
                    com.openggf.graphics.text.HostTextContext.current());
            assertTrue(line.x() >= left[i] && line.x() + width <= left[i] + widths[i]);
        }
    }

    @TempDir Path temp;

    @Test
    void fixedLaunchShowsActiveModDetailsAndNoticesWithoutEditingOrSaving() {
        ModDescriptor mod = codeDescriptor("dev-code", "Development Mod", "a".repeat(64));
        ModState startup = new ModState(1, List.of(
                new ModState.Entry("dev-code", true, 0, true, mod.sha256())));
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(mod), startup);
        PendingModStateEditor editor = PendingModStateEditor.readOnly(startup, catalog.scanned());
        ModRuntimeFindingStore findings = new ModRuntimeFindingStore();
        findings.replaceOwner("dev-code", List.of(finding(ModFindingSeverity.WARNING,
                "DEV_WARNING", "Runtime notice")));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = new ModManagerScreen(catalog, editor, findings, textSink(font));

        screen.suppressInputUntilNeutral();
        press(screen, Action.ACCEPT);
        screen.render();
        assertTrue(screen.rows().getFirst().enabled());
        assertTrue(font.drawn.contains("Development Mod"));
        assertTrue(font.drawn.contains("S2"), "The row carries a game badge");
        assertTrue(font.drawn.contains("ON"), "The row's switch shows the enabled state");
        assertTrue(font.drawn.contains("Back"));
        assertFalse(font.drawn.contains("Order"));
        assertFalse(font.drawn.contains("Apply"));

        font.drawn.clear();
        press(screen, Action.LEFT);
        press(screen, Action.ACCEPT);
        screen.render();
        assertTrue(font.drawn.contains("MOD DETAILS"));
        press(screen, Action.BACK);
        press(screen, Action.RIGHT);
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        font.drawn.clear();
        screen.render();
        assertTrue(font.drawn.contains("MOD NOTICES"));
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("Runtime notice")));
        press(screen, Action.BACK);
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);

        assertTrue(screen.consumeCloseRequested());
        assertEquals(startup, editor.pendingState());
        assertFalse(editor.dirty());
        assertFalse(editor.restartRequired());
        assertFalse(Files.exists(temp.resolve("modstate.json")));
    }

    @Test
    void rowsAndDetailsExposeValidInvalidRepositoryEligibilityAndRuntimeFindings() {
        ModDescriptor core = descriptor("pack-core", "Core Pack", List.of(), List.of(
                finding(ModFindingSeverity.WARNING, "OVERRIDE_CONFLICT", "Later pack wins")));
        ModDescriptor addon = descriptor("pack-addon", "Addon Pack",
                List.of(new ModDependency("pack-core", VersionRange.parse(">=1.0.0 <2.0.0"))), List.of());
        InvalidModEntry invalid = new InvalidModEntry(temp.resolve("broken.jar"), List.of(
                finding(ModFindingSeverity.ERROR, "MANIFEST_PARSE", "Malformed manifest")));
        RepositoryScanFailure repository = new RepositoryScanFailure(temp, List.of(
                finding(ModFindingSeverity.ERROR, "REPOSITORY_READ", "Repository unavailable")));
        Map<String, ModEligibility> eligibility = Map.of(
                "pack-core", new ModEligibility("pack-core", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("ENGINE_API_INCOMPATIBLE", "Needs API 2", List.of()))),
                "pack-addon", new ModEligibility("pack-addon", ModEligibility.Status.DISABLED, List.of(
                        new ModEligibility.Reason("DISABLED", "Disabled in pending state", List.of()))));
        ModCatalog catalog = new ModCatalog(List.of(core, addon, invalid, repository),
                new EffectiveModCatalog(List.of(core)), eligibility);
        ModRuntimeFindingStore runtime = new ModRuntimeFindingStore();
        runtime.replaceOwner("pack-addon", List.of(
                finding(ModFindingSeverity.ERROR, "AUDIO_DECODE_FAILED", "OGG decode failed")));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog, state(true, false), runtime, font, temp.resolve("mods"));

        assertEquals(List.of("pack-core", "pack-addon", "broken.jar"),
                screen.rows().stream().map(ModManagerScreen.RowView::identity).toList());
        assertTrue(screen.rows().get(0).badges().contains("WARN"));
        assertTrue(screen.rows().get(0).badges().contains("BLOCKED"));
        assertTrue(screen.rows().get(1).badges().contains("RUNTIME ERROR"));
        assertTrue(screen.rows().get(2).badges().contains("ERROR"));
        assertTrue(screen.bannerLines().stream().anyMatch(line -> line.contains("Repository unavailable")));

        List<String> coreDetails = screen.detailLines();
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("pack-core")));
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("Core Pack")));
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("1.2.3")));
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("Alice, Bob")));
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("A detailed music pack")));
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("Needs API 2")));
        assertTrue(coreDetails.stream().anyMatch(line -> line.contains("Later pack wins")));

        press(screen, Action.DOWN);
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("pack-core >=1.0.0 <2.0.0")));
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("OGG decode failed")));
        screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("MOD MANAGER")));
        press(screen, Action.RIGHT); // visible actions for the selected addon
        press(screen, Action.ACCEPT); // Details
        screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("OGG decode failed")));
    }

    @Test
    void modListIdentifiesEachPatchGameAndStandaloneMods() {
        List<ModDescriptor> mods = new ArrayList<>();
        String[] games = {"s1", "s2", "s3k", "any", null};
        String[] labels = {"[S1] ", "[S2] ", "[S3K] ", "[S1/S2/S3K/CD] ", "[Standalone] "};
        for (int index = 0; index < games.length; index++) {
            String id = "pack-game" + index;
            ModManifest manifest = new ModManifest(1, id, "Game " + index,
                    SemanticVersion.parse("1.2.3"), List.of("Alice"), "Game coverage",
                    VersionRange.parse(CURRENT_API_RANGE),
                    games[index] == null ? ModType.STANDALONE : ModType.PATCH,
                    games[index], "any".equals(games[index]) ? "example.Scene" : null,
                    List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
            mods.add(new ModDescriptor(Path.of(id + ".jar"), manifest, "a".repeat(64),
                    "any".equals(games[index]), List.of()));
        }
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(mods),
                state(new boolean[games.length], mods.stream().map(mod -> mod.manifest().id()).toArray(String[]::new)),
                new ModRuntimeFindingStore(), font, temp.resolve("game-labels"));

        screen.render();
        for (int index = 0; index < games.length; index++) {
            int row = index;
            assertEquals(labels[index], screen.rows().get(index).gameLabel());
            assertTrue(font.drawn.contains("Game " + row));
            String badge = labels[row].replaceAll("[\\[\\]\\s]", "");
            assertTrue(font.drawn.contains(badge.contains("/") ? "ALL" : badge.toUpperCase(java.util.Locale.ROOT)),
                    "Each row names its game in a badge: " + badge);
            screen.select(index);
            assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("Applies to: "
                    + labels[row].substring(1, labels[row].length() - 2))));
        }
    }

    @Test
    void displaysRetainedPerOwnerAndTotalPatternWindowBudget() {
        ModDescriptor small = descriptorWithWindows("pack-small", "Small", 1);
        ModDescriptor large = descriptorWithWindows("pack-large", "Large", 16);
        ModCatalog catalog = new ModCatalog(List.of(small, large),
                new EffectiveModCatalog(List.of(small, large)), Map.of());
        RecordingFont font = new RecordingFont();
        ModPatternWindowAllocator allocator = new ModPatternWindowAllocator(
                catalog.effective(), 0x108000);
        PendingModStateEditor editor = new PendingModStateEditor(
                state(true, true, "pack-small", "pack-large"), catalog.scanned(),
                new ModStateStore(temp.resolve("budget").toAbsolutePath().normalize()));
        ModManagerScreen screen = new ModManagerScreen(catalog, editor,
                new ModRuntimeFindingStore(), font == null ? null : textSink(font), allocator);

        assertEquals("Art slots: 17 of 128", screen.patternBudgetLine());
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("Pattern windows: 1")));
        screen.select(1);
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("Pattern windows: 16")));
        screen.render();
        assertTrue(font.drawn.contains("Art slots: 17 of 128"));
    }

    @Test
    void trustOnlyRowsKeepTheActionableTagAndRetainIndependentBlockers() {
        ModDescriptor code = codeDescriptor("code-mod", "Code Mod", "c".repeat(64));
        var trust = new ModEligibility.Reason("CODE_TRUST_REQUIRED", "Trust this jar", List.of());
        var missing = new ModEligibility.Reason("DEPENDENCY_MISSING", "Missing library", List.of());
        for (List<ModEligibility.Reason> reasons : List.of(List.of(trust), List.of(trust, missing),
                List.of(new ModEligibility.Reason("UNKNOWN_BLOCKER", "Unknown restriction", List.of())))) {
            var catalog = new ModCatalog(List.of(code), EffectiveModCatalog.EMPTY, Map.of("code-mod",
                    new ModEligibility("code-mod", ModEligibility.Status.BLOCKED, reasons)));
            var screen = screen(catalog, state(false, "code-mod"), new ModRuntimeFindingStore(), null,
                    temp.resolve("row-tags"));
            assertTrue(screen.rows().getFirst().badges().contains("TRUST REQUIRED"));
            assertEquals(!reasons.equals(List.of(trust)), screen.rows().getFirst().badges().contains("BLOCKED"),
                    "Only an explicit trust-only eligibility may hide BLOCKED");
        }
    }

    @Test
    void confirmationSeparatesAffectedNamesAndConsequencesAndCancelDoesNotTrustOrSave() {
        var root = temp.resolve("structured-trust");
        var font = new RecordingFont();
        ModDescriptor code = codeDescriptor("code-mod", "Code Mod", "c".repeat(64));
        var screen = screen(new EffectiveCatalogBuilder().build(List.of(code), state(false, "code-mod")),
                state(false, "code-mod"), new ModRuntimeFindingStore(), font, root);
        ModState before = screen.pendingState();
        press(screen, Action.ACCEPT);
        screen.render();
        assertTrue(font.drawn.contains("Full permissions required"));
        assertTrue(font.drawn.contains("Affected mod"));
        assertTrue(font.drawn.contains("Code Mod"));
        assertTrue(font.drawn.contains("Id: code-mod"));
        assertTrue(font.drawn.contains("What changes"));
        assertTrue(String.join(" ", font.drawn).contains("full permissions"));
        assertTrue(font.drawn.contains("Trust and enable"));
        assertTrue(font.drawn.contains("Cancel"));
        assertEquals(before, screen.pendingState());
        // The visible Cancel affordance also works with the pointer; every other
        // confirmation remains a fresh accept, never the input that armed it.
        screen.update(new ModManagerScreen.MenuInput() {
            @Override public int pointerX() { return 200; }
            @Override public int pointerY() { return 180; }
            @Override public boolean pointerClick() { return true; }
        });
        assertFalse(screen.trustArmed());
        assertEquals(before, screen.pendingState());
        assertFalse(Files.exists(root.resolve("modstate.json")));
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        press(screen, Action.ACCEPT);
        press(screen, Action.BACK);
        assertFalse(screen.trustArmed());
        assertEquals(before, screen.pendingState());
    }

    @Test
    void confirmationLeftRightMovesFocusBetweenTrustAndCancel() {
        var root = temp.resolve("trust-choice");
        ModDescriptor code = codeDescriptor("code-mod", "Code Mod", "c".repeat(64));
        var screen = screen(new EffectiveCatalogBuilder().build(List.of(code), state(false, "code-mod")),
                state(false, "code-mod"), new ModRuntimeFindingStore(), new RecordingFont(), root);
        ModState before = screen.pendingState();
        press(screen, Action.ACCEPT);
        assertTrue(screen.trustArmed());
        // Right focuses Cancel; Enter on it cancels without trusting.
        press(screen, Action.RIGHT);
        assertTrue(screen.trustArmed(), "moving focus must not cancel");
        press(screen, Action.ACCEPT);
        assertFalse(screen.trustArmed());
        assertEquals(before, screen.pendingState());
        // Re-arming starts on Trust and enable; right then left returns to it and Enter trusts.
        press(screen, Action.ACCEPT);
        assertTrue(screen.trustArmed());
        press(screen, Action.RIGHT);
        press(screen, Action.LEFT);
        press(screen, Action.ACCEPT);
        assertFalse(screen.trustArmed());
        assertNotEquals(before, screen.pendingState());
    }

    @Test
    void longCascadeConfirmationPagesEveryAffectedModWithoutChangingTheDraft() {
        List<ModDescriptor> mods = new ArrayList<>();
        mods.add(descriptor("pack-core", "Core library", List.of(), List.of()));
        List<ModDependency> dependencies = new ArrayList<>();
        dependencies.add(new ModDependency("pack-core", VersionRange.parse(">=1.0.0 <2.0.0")));
        for (int i = 0; i < 14; i++) mods.add(descriptor("pack-child" + i, "Dependent mod " + i,
                dependencies, List.of()));
        String[] ids = mods.stream().map(mod -> mod.manifest().id()).toArray(String[]::new);
        boolean[] enabled = new boolean[ids.length];
        java.util.Arrays.fill(enabled, true);
        ModState state = state(enabled, ids);
        var font = new RecordingFont();
        var root = temp.resolve("long-confirm");
        var screen = screen(new EffectiveCatalogBuilder().build(mods, state), state,
                new ModRuntimeFindingStore(), font, root);
        press(screen, Action.ACCEPT);
        for (int i = 0; i < 12; i++) {
            screen.render();
            screen.update(new ModManagerScreen.MenuInput() {
                @Override public boolean menuDetails() { return true; }
            });
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        }
        for (ModDescriptor mod : mods) assertTrue(font.drawn.contains(mod.manifest().name()));
        assertTrue(font.drawn.contains("The listed mods will be disabled together."));
        assertTrue(font.drawn.contains("Apply saves and reloads. Cancel keeps your draft."));
        assertTrue(font.lines.stream().allMatch(line -> line.x() + line.value().length() * 6 <= 320));
        assertEquals(state, screen.pendingState());
        press(screen, Action.BACK);
        assertFalse(screen.cascadeArmed());
        assertEquals(state, screen.pendingState());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test
    void readingPagesKeepFieldHierarchyAndFindingTonesWithoutLosingText() {
        var font = new RecordingFont();
        var root = temp.resolve("reading-style");
        var mod = descriptor("pack-one", "One", List.of(), List.of(
                finding(ModFindingSeverity.ERROR, "BROKEN_ART", "Art could not load"),
                finding(ModFindingSeverity.WARNING, "ART_OVERLAP", "Another mod uses this art")));
        var screen = screen(catalog(List.of(mod)), state(false, "pack-one"), new ModRuntimeFindingStore(), font, root);
        press(screen, Action.RIGHT); press(screen, Action.ACCEPT);
        screen.render();
        assertTrue(font.reading.stream().anyMatch(line -> line.value().equals("One")
                && line.style() == ModManagerScreen.ReadingStyle.TITLE));
        assertTrue(font.reading.stream().anyMatch(line -> line.value().equals("Version: 1.2.3")
                && line.style() == ModManagerScreen.ReadingStyle.FIELD));
        for (int i = 0; i < 8; i++) { press(screen, Action.DOWN); screen.render(); }
        assertTrue(font.reading.stream().anyMatch(line -> line.value().contains("BROKEN_ART")
                && line.style() == ModManagerScreen.ReadingStyle.FINDING && line.tone() == ModManagerScreen.Tone.ERROR));
        assertTrue(font.reading.stream().anyMatch(line -> line.value().contains("ART_OVERLAP")
                && line.style() == ModManagerScreen.ReadingStyle.FINDING && line.tone() == ModManagerScreen.Tone.WARNING));
        for (ReadingPresentation line : font.reading) {
            int x = line.style() == ModManagerScreen.ReadingStyle.FINDING
                    || line.style() == ModManagerScreen.ReadingStyle.CONTINUATION ? 23 : 12;
            assertTrue(x + line.value().length() * 6 <= 306, "Reading text must leave the scrollbar gutter clear");
        }
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test
    void moreThanEighteenRowsScrollAndEveryLogicalActionIsEdgeTriggered() {
        List<ModDescriptor> descriptors = new ArrayList<>();
        List<ModState.Entry> entries = new ArrayList<>();
        for (int index = 0; index < 24; index++) {
            String id = "pack-mod" + index;
            descriptors.add(descriptor(id, "Mod " + index, List.of(), List.of()));
            entries.add(new ModState.Entry(id, false, index));
        }
        ModManagerScreen screen = screen(catalog(descriptors),
                new ModState(ModState.CURRENT_FORMAT_VERSION, entries),
                new ModRuntimeFindingStore(), null, temp.resolve("mods"));

        LogicalInputSnapshot down = logical(Action.DOWN);
        for (int index = 0; index < 20; index++) {
            screen.update(menu(down));
            screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        }
        assertEquals(20, screen.selectedIndex());
        assertTrue(screen.scrollOffset() > 0);
        assertEquals(ModManagerScreen.MAX_VISIBLE_ROWS, screen.visibleRows().size());

        screen.update(menu(down));
        screen.update(menu(down));
        assertEquals(21, screen.selectedIndex(), "a held logical action must not double-trigger");
    }

    @Test
    void keyboardAndGamepadLogicalActionsHaveIdenticalToggleAndNavigationResults() {
        ModDescriptor one = descriptor("pack-one", "One", List.of(), List.of());
        ModDescriptor two = descriptor("pack-two", "Two", List.of(), List.of());
        ModCatalog catalog = catalog(List.of(one, two));
        ModState startup = state(false, false, "pack-one", "pack-two");
        ModManagerScreen keyboard = screen(catalog, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("keyboard"));
        ModManagerScreen gamepad = screen(catalog, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("gamepad"));

        // The keyboard mapper and gamepad mapper both feed these same logical edges.
        press(keyboard, Action.DOWN); press(keyboard, Action.ACCEPT);
        press(gamepad, Action.DOWN); press(gamepad, Action.ACCEPT);

        assertEquals(keyboard.selectedIndex(), gamepad.selectedIndex());
        assertEquals(keyboard.pendingState(), gamepad.pendingState());
        assertTrue(keyboard.restartRequired());
        assertTrue(gamepad.restartRequired());
    }

    @Test
    void liveKeyboardAndGamepadMappingsMatchForNavigationToggleReorderAndBack() {
        ModDescriptor one = descriptor("pack-one", "One", List.of(), List.of());
        ModDescriptor two = descriptor("pack-two", "Two", List.of(), List.of());
        ModCatalog catalog = catalog(List.of(one, two));
        ModState startup = state(false, false, "pack-one", "pack-two");
        ModManagerScreen keyboardScreen = screen(catalog, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("keyboard-live"));
        ModManagerScreen gamepadScreen = screen(catalog, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("gamepad-live"));

        SonicConfigurationService keyboardConfig = SonicConfigurationService.createStandalone(
                temp.resolve("keyboard-config"));
        InputHandler keyboard = new InputHandler(InputBindingFactory.supplier(keyboardConfig));
        liveKeyboardPress(keyboardScreen, keyboard, keyboardConfig.getInt(SonicConfiguration.DOWN));
        liveKeyboardPress(keyboardScreen, keyboard, keyboardConfig.getInt(SonicConfiguration.JUMP));
        liveKeyboardPress(keyboardScreen, keyboard, keyboardConfig.getInt(SonicConfiguration.LEFT));
        liveKeyboardPress(keyboardScreen, keyboard, GLFW_KEY_ESCAPE);

        SonicConfigurationService gamepadConfig = SonicConfigurationService.createStandalone(
                temp.resolve("gamepad-config"));
        gamepadConfig.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED, true);
        gamepadConfig.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1, "auto");
        gamepadConfig.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2, "none");
        FakeGamepadStateSource source = new FakeGamepadStateSource();
        InputHandler gamepad = new InputHandler(InputBindingFactory.supplier(gamepadConfig), source);
        liveGamepadPress(gamepadScreen, gamepad, source, GLFW_GAMEPAD_BUTTON_DPAD_DOWN);
        liveGamepadPress(gamepadScreen, gamepad, source, GLFW_GAMEPAD_BUTTON_X);
        liveGamepadPress(gamepadScreen, gamepad, source, GLFW_GAMEPAD_BUTTON_DPAD_LEFT);
        liveGamepadPress(gamepadScreen, gamepad, source, GLFW_GAMEPAD_BUTTON_B);

        assertEquals(keyboardScreen.selectedIndex(), gamepadScreen.selectedIndex());
        assertEquals(keyboardScreen.pendingState(), gamepadScreen.pendingState());
        assertEquals(keyboardScreen.closeRequested(), gamepadScreen.closeRequested());
    }

    @Test
    void dependencyCascadeArmsCancelsAndCommitsWithoutChangingEffectiveSnapshot() {
        ModDescriptor core = descriptor("pack-core", "Core", List.of(), List.of());
        ModDescriptor addon = descriptor("pack-addon", "Addon",
                List.of(new ModDependency("pack-core", VersionRange.parse("*"))), List.of());
        EffectiveModCatalog effective = new EffectiveModCatalog(List.of(core));
        ModCatalog catalog = new ModCatalog(List.of(core, addon), effective, Map.of(
                "pack-core", new ModEligibility("pack-core", ModEligibility.Status.EFFECTIVE, List.of()),
                "pack-addon", new ModEligibility("pack-addon", ModEligibility.Status.DISABLED, List.of(
                        new ModEligibility.Reason("DISABLED", "Disabled", List.of())))));
        ModManagerScreen screen = screen(catalog, state(false, false, "pack-core", "pack-addon"),
                new ModRuntimeFindingStore(), null, temp.resolve("mods"));

        press(screen, Action.DOWN);
        press(screen, Action.ACCEPT);
        assertTrue(screen.cascadeArmed());
        assertFalse(enabled(screen, "pack-addon"));
        press(screen, Action.BACK);
        assertFalse(screen.cascadeArmed());
        assertFalse(screen.closeRequested());

        press(screen, Action.ACCEPT);
        press(screen, Action.ACCEPT);
        assertTrue(enabled(screen, "pack-core"));
        assertTrue(enabled(screen, "pack-addon"));
        assertSame(effective, catalog.effective());
        assertEquals(List.of(core), effective.orderedEnabled());

        screen.select(0);
        press(screen, Action.ACCEPT);
        assertTrue(screen.cascadeArmed());
        press(screen, Action.ACCEPT);
        assertFalse(enabled(screen, "pack-core"));
        assertFalse(enabled(screen, "pack-addon"));
    }

    @Test
    void errorsAndBlockedEligibilityRefuseEnableAndNewModsStartDisabled() {
        ModDescriptor error = descriptor("pack-error", "Error", List.of(), List.of(
                finding(ModFindingSeverity.ERROR, "BAD_AUDIO", "Invalid audio")));
        ModDescriptor blocked = descriptor("pack-blocked", "Blocked", List.of(), List.of());
        ModCatalog catalog = new ModCatalog(List.of(error, blocked), EffectiveModCatalog.EMPTY, Map.of(
                "pack-error", new ModEligibility("pack-error", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("CATALOG_ERROR", "Has errors", List.of()))),
                "pack-blocked", new ModEligibility("pack-blocked", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("MISSING_DEPENDENCY", "Missing pack-core", List.of("pack-core"))))));
        ModManagerScreen screen = screen(catalog, ModState.EMPTY, new ModRuntimeFindingStore(), null,
                temp.resolve("mods"));

        assertFalse(enabled(screen, "pack-error"));
        assertFalse(enabled(screen, "pack-blocked"));
        press(screen, Action.ACCEPT);
        assertFalse(enabled(screen, "pack-error"));
        assertTrue(screen.statusMessage().contains("cannot be enabled"));
        press(screen, Action.DOWN); press(screen, Action.ACCEPT);
        assertFalse(enabled(screen, "pack-blocked"));
        assertTrue(screen.statusMessage().contains("Missing pack-core"));
    }

    @Test
    void replacingAnEnabledCodeJarCanRenewTrustWithoutDisablingIt() {
        ModDescriptor code = codeDescriptor("code-update", "Updated Mod", "b".repeat(64));
        ModState startup = new ModState(1, List.of(new ModState.Entry(
                "code-update", true, 0, true, "a".repeat(64))));
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(code), startup);
        ModManagerScreen screen = screen(catalog, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("update"));
        press(screen, Action.ACCEPT);
        assertTrue(enabled(screen, "code-update"));
        assertTrue(screen.trustArmed());
        assertFalse(screen.pendingState().entries().getFirst().trusted());
        press(screen, Action.ACCEPT);
        assertTrue(enabled(screen, "code-update"));
        assertTrue(screen.pendingState().entries().getFirst().trustsSha256(code.sha256()));
        applyFromList(screen);
        assertTrue(new ModStateStore(temp.resolve("update").toAbsolutePath().normalize())
                .load().state().entries().getFirst().trustsSha256(code.sha256()));
    }

    @Test
    void updatedUntrustedCodeCanBeDisabledWithoutGrantingTrust() {
        ModDescriptor code = codeDescriptor("code-update", "Updated Mod", "b".repeat(64));
        ModState startup = new ModState(1, List.of(new ModState.Entry("code-update", true, 0, true, "a".repeat(64))));
        ModManagerScreen screen = screen(new EffectiveCatalogBuilder().build(List.of(code), startup),
                startup, new ModRuntimeFindingStore(), null, temp.resolve("decline-update"));
        press(screen, Action.RIGHT); press(screen, Action.ACCEPT); // Details
        press(screen, Action.ACCEPT); // explicit disable without trust
        assertFalse(enabled(screen, "code-update"));
        assertFalse(screen.pendingState().entries().getFirst().trusted());
        assertFalse(screen.trustArmed());


    }

    @Test
    void codeTrustRequiresTwoAcceptsAndOnlyChangesPendingState() {
        ModDescriptor code = codeDescriptor("code-mod", "Code Mod", "c".repeat(64));
        ModCatalog catalog = new ModCatalog(List.of(code), EffectiveModCatalog.EMPTY, Map.of(
                "code-mod", new ModEligibility("code-mod", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("CODE_TRUST_REQUIRED",
                                "Contains code: switch it on, then confirm Trust and enable", List.of())))));
        ModManagerScreen screen = screen(catalog, state(false, "code-mod"),
                new ModRuntimeFindingStore(), null, temp.resolve("trust"));

        assertTrue(screen.rows().getFirst().badges().contains("TRUST REQUIRED"));
        press(screen, Action.ACCEPT);
        assertFalse(enabled(screen, "code-mod"));
        assertFalse(screen.pendingState().entries().getFirst().trusted());
        assertTrue(screen.statusMessage().contains(
                "This mod contains code and runs with full permissions"));

        press(screen, Action.ACCEPT);
        ModState.Entry pending = screen.pendingState().entries().getFirst();
        assertTrue(pending.enabled());
        assertTrue(pending.trusted());
        assertEquals(code.sha256(), pending.trustedJarSha256());
        assertTrue(screen.restartRequired());
        assertTrue(catalog.effective().orderedEnabled().isEmpty());

        applyFromList(screen);
        assertFalse(screen.closeRequested());
        assertTrue(screen.consumeActivationRequested());
        assertFalse(screen.consumeActivationRequested());
        ModState persisted = new ModStateStore(temp.resolve("trust").toAbsolutePath().normalize())
                .load().state();
        assertTrue(persisted.entries().getFirst().trustsSha256(code.sha256()));
    }

    @Test
    void trustArmCancelsOnNavigationAndCascadeNeverTrustsACodeDependency() {
        ModDescriptor code = codeDescriptor("code-core", "Code Core", "d".repeat(64));
        ModDescriptor addon = descriptor("data-addon", "Data Addon",
                List.of(new ModDependency("code-core", VersionRange.parse("*"))), List.of());
        ModCatalog catalog = new ModCatalog(List.of(code, addon), EffectiveModCatalog.EMPTY, Map.of(
                "code-core", new ModEligibility("code-core", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("CODE_TRUST_REQUIRED",
                                "Contains code: switch it on, then confirm Trust and enable", List.of()))),
                "data-addon", new ModEligibility("data-addon", ModEligibility.Status.DISABLED, List.of(
                        new ModEligibility.Reason("DISABLED", "Disabled", List.of())))));
        ModManagerScreen screen = screen(catalog,
                state(false, false, "code-core", "data-addon"),
                new ModRuntimeFindingStore(), null, temp.resolve("cascade-trust"));

        press(screen, Action.ACCEPT);
        assertTrue(screen.trustArmed());
        press(screen, Action.BACK);
        assertFalse(screen.trustArmed());
        assertFalse(screen.closeRequested());
        assertFalse(screen.pendingState().entries().getFirst().trusted());

        press(screen, Action.ACCEPT);
        assertTrue(screen.trustArmed());
        press(screen, Action.DOWN);
        assertFalse(screen.trustArmed());
        assertFalse(screen.pendingState().entries().getFirst().trusted());

        press(screen, Action.ACCEPT);
        assertFalse(enabled(screen, "data-addon"));
        assertFalse(screen.pendingState().entries().getFirst().trusted());
        assertTrue(screen.statusMessage().contains("confirm Trust and enable"), screen.statusMessage());
    }

    @Test
    void codeModWithDataDependencyTrustsAndEnablesTheWholeCascadeOnSecondAccept() {
        ModDescriptor data = descriptor("data-core", "Data Core", List.of(), List.of());
        ModDescriptor code = codeDescriptor("code-addon", "Code Addon", "e".repeat(64),
                List.of(new ModDependency("data-core", VersionRange.parse("*"))));
        ModCatalog catalog = new ModCatalog(List.of(data, code), EffectiveModCatalog.EMPTY, Map.of(
                "data-core", new ModEligibility("data-core", ModEligibility.Status.DISABLED, List.of(
                        new ModEligibility.Reason("DISABLED", "Disabled", List.of()))),
                "code-addon", new ModEligibility("code-addon", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("CODE_TRUST_REQUIRED",
                                "Contains code: switch it on, then confirm Trust and enable", List.of())))));
        ModManagerScreen screen = screen(catalog,
                state(false, false, "data-core", "code-addon"),
                new ModRuntimeFindingStore(), null, temp.resolve("combined-trust"));
        screen.select(1);

        press(screen, Action.ACCEPT);
        assertTrue(screen.trustArmed());
        assertFalse(enabled(screen, "data-core"));
        assertFalse(enabled(screen, "code-addon"));

        press(screen, Action.ACCEPT);
        assertFalse(screen.trustArmed());
        assertTrue(enabled(screen, "data-core"));
        assertTrue(enabled(screen, "code-addon"));
        assertTrue(screen.pendingState().entries().stream()
                .filter(entry -> entry.id().equals("code-addon"))
                .findFirst().orElseThrow().trustsSha256(code.sha256()));
        var badges = screen.rows().stream().filter(row -> row.identity().equals("code-addon"))
                .findFirst().orElseThrow().badges();
        assertFalse(badges.contains("BLOCKED"), "a mod waiting only for trust is not blocked once trusted: " + badges);
        assertFalse(badges.contains("NEEDS TRUST") || badges.contains("TRUST REQUIRED"), badges.toString());
        assertEquals("Trusted and on: Code Addon, Data Core", screen.statusMessage(),
                "the cascade result names the mods it affected");
        assertTrue(com.openggf.game.MenuChrome.compactWidth(screen.statusMessage()) <= 320 - 9 - 20, "fits the status line");
        assertTrue(screen.detailLines().contains("Status: Trusted and on in this draft; choose Apply to save"));
        assertTrue(screen.detailLines().contains("Pattern windows: 1, none assigned until it loads"), screen.detailLines().toString());
        assertFalse(screen.detailLines().stream().anyMatch(line -> line.contains("then confirm Trust and enable")),
                "details must reflect trust in the draft rather than repeat the stale scan reason");
    }

    @Test
    void dataOnlyModTogglesOnceWithoutAcquiringTrust() {
        ModDescriptor data = descriptor("data-only", "Data Only", List.of(), List.of());
        ModManagerScreen screen = screen(catalog(List.of(data)), state(false, "data-only"),
                new ModRuntimeFindingStore(), null, temp.resolve("data-only"));

        press(screen, Action.ACCEPT);

        ModState.Entry pending = screen.pendingState().entries().getFirst();
        assertTrue(pending.enabled());
        assertFalse(pending.trusted());
        assertFalse(screen.trustArmed());
    }

    @Test
    void pendingTrustReevaluatesDependencyBlockersWithoutASecondRestart() {
        ModDescriptor code = codeDescriptor("code-core", "Code Core", "f".repeat(64));
        ModDescriptor addon = descriptor("data-addon", "Data Addon",
                List.of(new ModDependency("code-core", VersionRange.parse("*"))), List.of());
        ModState startup = state(false, false, "code-core", "data-addon");
        ModCatalog frozen = new com.openggf.mods.EffectiveCatalogBuilder()
                .build(List.of(code, addon), startup);
        assertTrue(frozen.eligibility().get("data-addon").reasons().stream()
                .anyMatch(reason -> reason.code().equals("DEPENDENCY_BLOCKED")));
        ModManagerScreen screen = screen(frozen, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("pending-eligibility"));

        press(screen, Action.ACCEPT);
        press(screen, Action.ACCEPT);
        assertTrue(enabled(screen, "code-core"));
        press(screen, Action.DOWN);
        press(screen, Action.ACCEPT);

        assertTrue(enabled(screen, "data-addon"));
        assertTrue(screen.restartRequired());
        assertTrue(frozen.effective().orderedEnabled().isEmpty());
    }

    @Test
    void trustedDisabledCodeDependencyParticipatesInProposedEnableCascade() {
        ModDescriptor code = codeDescriptor("code-core", "Code Core", "1".repeat(64));
        ModDescriptor addon = descriptor("data-addon", "Data Addon",
                List.of(new ModDependency("code-core", VersionRange.parse("*"))), List.of());
        ModState startup = new ModState(1, List.of(
                new ModState.Entry("code-core", false, 0, true, code.sha256()),
                new ModState.Entry("data-addon", false, 1)));
        ModCatalog frozen = new com.openggf.mods.EffectiveCatalogBuilder()
                .build(List.of(code, addon), startup);
        ModManagerScreen screen = screen(frozen, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("trusted-cascade"));
        screen.select(1);

        press(screen, Action.ACCEPT);
        assertTrue(screen.cascadeArmed());
        press(screen, Action.ACCEPT);
        assertEquals("Switched on: Data Addon, Code Core", screen.statusMessage());

        assertTrue(enabled(screen, "code-core"));
        assertTrue(enabled(screen, "data-addon"));
        assertTrue(screen.pendingState().entries().getFirst().trustsSha256(code.sha256()));
    }

    @Test
    void trustPromptDoesNotMaskStructuralBlockerBehindTrustGate() {
        ModManifest manifest = new ModManifest(1, "invalid-code", "Invalid Code",
                SemanticVersion.parse("1.2.3"), List.of("Alice"), "Compiled mod",
                VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH, "s2", "example.Code",
                List.of(), Map.of(), Map.of(), "not-a-stock-anchor", OptionalInt.empty());
        ModDescriptor code = new ModDescriptor(Path.of("invalid-code.jar"), manifest,
                "2".repeat(64), true, List.of());
        ModState startup = state(false, "invalid-code");
        ModCatalog frozen = new com.openggf.mods.EffectiveCatalogBuilder()
                .build(List.of(code), startup);
        assertTrue(frozen.eligibility().get("invalid-code").reasons().stream()
                .anyMatch(reason -> reason.code().equals("CODE_TRUST_REQUIRED")));
        ModManagerScreen screen = screen(frozen, startup, new ModRuntimeFindingStore(), null,
                temp.resolve("masked-blocker"));

        press(screen, Action.ACCEPT);

        assertFalse(screen.trustArmed());
        assertFalse(enabled(screen, "invalid-code"));
        assertFalse(screen.pendingState().entries().getFirst().trusted());
        assertTrue(screen.statusMessage().contains("cannot be enabled"));
        assertTrue(screen.statusMessage().contains("insertAfter"));
    }

    @Test
    void reorderHonorsDependencyTopologyButAllowsIndependentMoves() {
        ModDescriptor core = descriptor("pack-core", "Core", List.of(), List.of());
        ModDescriptor addon = descriptor("pack-addon", "Addon",
                List.of(new ModDependency("pack-core", VersionRange.parse("*"))), List.of());
        ModDescriptor other = descriptor("pack-other", "Other", List.of(), List.of());
        ModManagerScreen screen = screen(catalog(List.of(core, addon, other)),
                state(false, false, false, "pack-core", "pack-addon", "pack-other"),
                new ModRuntimeFindingStore(), null, temp.resolve("mods"));

        press(screen, Action.DOWN);
        press(screen, Action.LEFT);
        assertEquals(List.of("pack-core", "pack-addon", "pack-other"), pendingIds(screen));
        assertTrue(screen.statusMessage().contains("dependency order"));

        press(screen, Action.DOWN);
        press(screen, Action.LEFT);
        assertEquals(List.of("pack-core", "pack-other", "pack-addon"), pendingIds(screen));
        assertTrue(screen.restartRequired());
    }

    @Test
    void explicitApplySavesWithoutClosingAndFailureKeepsDraftOpen() throws Exception {
        ModDescriptor mod = descriptor("pack-one", "One", List.of(), List.of());
        ModCatalog catalog = catalog(List.of(mod));
        ModManagerScreen success = screen(catalog, state(false, "pack-one"),
                new ModRuntimeFindingStore(), null, temp.resolve("success"));
        press(success, Action.ACCEPT);
        applyFromList(success);
        assertFalse(success.closeRequested());
        press(success, Action.BACK); // Actions to list.
        press(success, Action.BACK); // Clean close.
        assertTrue(success.closeRequested());
        assertTrue(Files.exists(temp.resolve("success/modstate.json")));

        Path invalidRoot = temp.resolve("not-a-directory");
        Files.writeString(invalidRoot, "occupied");
        ModManagerScreen failure = screen(catalog, state(false, "pack-one"),
                new ModRuntimeFindingStore(), null, invalidRoot);
        press(failure, Action.ACCEPT);
        applyFromList(failure);
        assertTrue(enabled(failure, "pack-one"));
        assertFalse(failure.closeRequested());
        assertTrue(failure.bannerLines().stream().anyMatch(line -> line.startsWith("Save failed:")));
    }

    @Test
    void orphanRuntimeFindingsAppearGloballyWithoutDuplicatingCatalogOwnerRows() {
        ModDescriptor catalogMod = descriptor("pack-one", "One", List.of(), List.of());
        ModRuntimeFindingStore runtime = new ModRuntimeFindingStore();
        runtime.upsertOwnerFinding("pack-one", finding(
                ModFindingSeverity.WARNING, "ROW_WARNING", "shown on row"));
        runtime.upsertOwnerFinding("disabled-owner", finding(
                ModFindingSeverity.WARNING, "S2_MOD_ZONE_MISSING", "saved zone missing"));
        runtime.upsertOwnerFinding("s2-save", finding(
                ModFindingSeverity.WARNING, "S2_LEGACY_ZONE_OUT_OF_RANGE", "legacy fallback"));
        ModManagerScreen screen = screen(catalog(List.of(catalogMod)), state(false, "pack-one"),
                runtime, null, temp.resolve("orphan-findings"));

        assertTrue(screen.bannerLines().stream().anyMatch(line -> line.contains("[disabled-owner]")
                && line.contains("S2_MOD_ZONE_MISSING")));
        assertTrue(screen.bannerLines().stream().anyMatch(line -> line.contains("[s2-save]")
                && line.contains("S2_LEGACY_ZONE_OUT_OF_RANGE")));
        assertFalse(screen.bannerLines().stream().anyMatch(line -> line.contains("ROW_WARNING")),
                "catalog owners retain their row badge/detail path and must not duplicate globally");
    }

    @Test
    void compatibilityLevelsAppearForEveryParticipantWithoutChangingOrSavingPendingState() {
        ModDescriptor one = descriptor("pack-one", "One", List.of(), List.of(
                finding(ModFindingSeverity.WARNING, "STATIC_WARNING", "Static notice")));
        ModDescriptor two = descriptor("pack-two", "Two", List.of(), List.of());
        ModState startup = state(true, true, "pack-one", "pack-two");
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(one, two), startup);
        Path root = temp.resolve("compatibility-display");
        PendingModStateEditor editor = new PendingModStateEditor(startup, catalog.scanned(),
                new ModStateStore(root.toAbsolutePath().normalize()));
        ModRuntimeFindingStore runtime = new ModRuntimeFindingStore();
        runtime.beginCompatibilityContext("active-configuration");
        runtime.replaceOwner("pack-two", List.of(
                finding(ModFindingSeverity.WARNING, "RUNTIME_WARNING", "Runtime notice"),
                finding(ModFindingSeverity.ERROR, "RUNTIME_FAILURE", "Runtime failure")));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = new ModManagerScreen(catalog, editor, runtime, textSink(font));
        record Presentation(ModCompatibilityDiagnostic.Level level, String badge, String label) { }
        List<Presentation> presentations = List.of(
                new Presentation(ModCompatibilityDiagnostic.Level.OBSERVED_OVERLAP,
                        "OVERLAP", "Observed overlap"),
                new Presentation(ModCompatibilityDiagnostic.Level.SUSPECTED_INCOMPATIBILITY,
                        "POSSIBLE CONFLICT", "Suspected incompatibility"),
                new Presentation(ModCompatibilityDiagnostic.Level.VERIFIED_BLOCKER,
                        "PLAY BLOCKED", "Verified blocker"));

        for (Presentation presentation : presentations) {
            runtime.replaceCompatibility("runtime", List.of(new ModCompatibilityDiagnostic(
                    presentation.level(), "SHARED_TARGET", "s2:zone:ehz:act:1",
                    List.of("pack-one", "pack-two"), "Two mods touch the same target",
                    List.of("Both registrations were observed"))));

            assertTrue(screen.rows().get(0).badges().contains("WARN"));
            assertTrue(screen.rows().get(1).badges().contains("RUNTIME WARN"));
            assertTrue(screen.rows().get(1).badges().contains("RUNTIME ERROR"));
            for (int owner = 0; owner < 2; owner++) {
                assertTrue(screen.rows().get(owner).badges().contains(presentation.badge()));
                assertTrue(screen.rows().get(owner).enabled());
                List<String> details = screen.detailLines();
                assertTrue(details.stream().anyMatch(line -> line.contains(presentation.label())
                        && line.contains("SHARED_TARGET")));
                assertTrue(details.contains("Target: s2:zone:ehz:act:1"));
                assertTrue(details.contains("Participants: pack-one, pack-two"));
                assertTrue(details.stream().anyMatch(line -> line.contains("Two mods touch the same target")));
                assertTrue(details.contains("Evidence: Both registrations were observed"));
                assertTrue(details.contains("Active mod configuration: active-configuration"));
                if (owner == 0) press(screen, Action.DOWN);
            }
            press(screen, Action.UP);
            screen.render();
            assertEquals(startup, editor.pendingState());
            assertFalse(editor.dirty());
            assertFalse(editor.restartRequired());
            assertFalse(Files.exists(root.resolve("modstate.json")));
        }
    }

    @Test
    void verifiedFailureBlocksOnlyAffectedContentOwnersWhileRelatedParticipantsStayEnabled() {
        ModDescriptor dependent = descriptor("pack-dependent", "Dependent", List.of(), List.of());
        ModDescriptor provider = descriptor("pack-provider", "Provider", List.of(), List.of());
        ModState startup = state(true, true, "pack-dependent", "pack-provider");
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(dependent, provider), startup);
        Path root = temp.resolve("affected-content-owners");
        PendingModStateEditor editor = new PendingModStateEditor(startup, catalog.scanned(),
                new ModStateStore(root.toAbsolutePath().normalize()));
        ModRuntimeFindingStore runtime = new ModRuntimeFindingStore();
        runtime.beginCompatibilityContext("active-dependent-and-provider");
        runtime.replaceCompatibility("dependency", List.of(new ModCompatibilityDiagnostic(
                ModCompatibilityDiagnostic.Level.VERIFIED_BLOCKER, "DEPENDENCY_VERSION",
                "dependency:pack-provider", List.of("pack-dependent", "pack-provider"),
                "Dependent requires an unavailable provider version",
                List.of("Required >=2.0.0; active provider is 1.2.3"), List.of("pack-dependent"))));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = new ModManagerScreen(catalog, editor, runtime, textSink(font));

        assertTrue(screen.rows().get(0).badges().contains("PLAY BLOCKED"));
        assertFalse(screen.rows().get(0).badges().contains("RELATED BLOCKER"));
        assertTrue(screen.rows().get(1).badges().contains("RELATED BLOCKER"));
        assertFalse(screen.rows().get(1).badges().contains("PLAY BLOCKED"));
        assertTrue(screen.detailLines().contains("Participants: pack-dependent, pack-provider"));
        assertTrue(screen.detailLines().contains("Affected content owners: pack-dependent"));
        press(screen, Action.DOWN);
        assertTrue(screen.detailLines().contains("Participants: pack-dependent, pack-provider"));
        assertTrue(screen.detailLines().contains("Affected content owners: pack-dependent"));
        screen.render();

        assertTrue(font.drawn.contains("Dependent") && font.drawn.contains("PLAY BLOCKED"));
        assertTrue(font.drawn.contains("Provider") && font.drawn.contains("RELATED BLOCKER"));
        assertTrue(enabled(screen, "pack-dependent"));
        assertTrue(enabled(screen, "pack-provider"));
        assertEquals(startup, editor.pendingState());
        assertFalse(editor.dirty());
        assertFalse(editor.restartRequired());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test
    void compatibilityNoticesIncludeAllLevelsAndOrphanEvidenceOnceWithReadableWrapping() {
        ModDescriptor one = descriptor("pack-one", "One", List.of(), List.of());
        ModDescriptor two = descriptor("pack-two", "Two", List.of(), List.of());
        ModRuntimeFindingStore runtime = new ModRuntimeFindingStore();
        String context = "a".repeat(48) + "0123456789abcdef";
        runtime.beginCompatibilityContext(context);
        ModCompatibilityDiagnostic overlap = new ModCompatibilityDiagnostic(
                ModCompatibilityDiagnostic.Level.OBSERVED_OVERLAP, "KNOWN_OVERLAP", "s2:zone:ehz",
                List.of("pack-one", "pack-two"), "Registrations overlap", List.of("Overlap evidence"));
        ModCompatibilityDiagnostic suspected = new ModCompatibilityDiagnostic(
                ModCompatibilityDiagnostic.Level.SUSPECTED_INCOMPATIBILITY, "POSSIBLE_INTERACTION",
                "s2:object:monitor", List.of("pack-one", "pack-two"), "Callbacks may interact",
                List.of("Callback registration evidence"));
        ModCompatibilityDiagnostic orphan = new ModCompatibilityDiagnostic(
                ModCompatibilityDiagnostic.Level.VERIFIED_BLOCKER, "ORPHAN_FAILURE", "s2:zone:ehz:act:1",
                List.of("pack-one", "missing-pack"), "Failure\nobserved",
                List.of("Full evidence with useful details ".repeat(5) + "EVIDENCE_END"));
        runtime.replaceCompatibility("primary", List.of(overlap, suspected, orphan));
        runtime.replaceCompatibility("duplicate", List.of(overlap, suspected, orphan));
        RecordingFont font = new RecordingFont();
        Path root = temp.resolve("compatibility-notices");
        ModManagerScreen screen = screen(catalog(List.of(one, two)),
                state(true, true, "pack-one", "pack-two"), runtime, font, root);

        assertEquals(1, screen.bannerLines().stream().filter(line -> line.contains("ORPHAN_FAILURE")).count());
        assertFalse(screen.bannerLines().stream().anyMatch(line -> line.contains("KNOWN_OVERLAP")));
        assertTrue(screen.bannerLines().contains("Participants: missing-pack, pack-one"));
        assertTrue(screen.bannerLines().contains("Active mod configuration: " + context));
        assertEquals(1, screen.detailLines().stream().filter(line -> line.contains("KNOWN_OVERLAP")).count());

        press(screen, Action.RIGHT); // Actions, Details.
        press(screen, Action.RIGHT); // Order.
        press(screen, Action.RIGHT); // Notices.
        press(screen, Action.ACCEPT);
        for (int page = 0; page < 8; page++) {
            screen.render();
            press(screen, Action.RIGHT);
        }

        assertTrue(font.drawn.contains("MOD NOTICES"));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("Observed overlap")));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("Suspected incompatibility")));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("Verified blocker")));
        assertTrue(String.join(" ", font.reading.stream().map(ReadingPresentation::value).toList())
                .contains("Failure observed"), "The complete summary survives icon-aware wrapping");
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("missing-pack")));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("s2:object:monitor")));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("EVIDENCE_END")));
        assertTrue(String.join("", font.reading.stream().map(ReadingPresentation::value).toList())
                .contains(context), "The complete configuration identity survives wrapping");
        assertTrue(font.lines.stream().allMatch(line -> !line.value().contains("\n")
                && line.x() + line.value().length() * (line.scale() < 1 ? 6 : 9) <= 320));
        assertFalse(screen.restartRequired());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test
    void pendingModChangesRemainDistinctFromActiveCompatibilityEvidence() {
        ModDescriptor one = descriptor("pack-one", "One", List.of(), List.of());
        ModDescriptor two = descriptor("pack-two", "Two", List.of(), List.of());
        ModRuntimeFindingStore runtime = new ModRuntimeFindingStore();
        runtime.beginCompatibilityContext("enabled-one-and-two");
        runtime.replaceCompatibility("runtime", List.of(new ModCompatibilityDiagnostic(
                ModCompatibilityDiagnostic.Level.OBSERVED_OVERLAP, "ACTIVE_OVERLAP", "s2:zone:ehz",
                List.of("pack-one", "pack-two"), "Active registrations overlap", List.of("Active evidence"))));
        RecordingFont font = new RecordingFont();
        Path root = temp.resolve("pending-compatibility");
        ModManagerScreen screen = screen(catalog(List.of(one, two)),
                state(true, true, "pack-one", "pack-two"), runtime, font, root);

        press(screen, Action.ACCEPT); // Disable only the pending selection.
        screen.render();

        assertFalse(enabled(screen, "pack-one"));
        assertTrue(enabled(screen, "pack-two"));
        assertTrue(screen.rows().getFirst().badges().contains("OVERLAP"));
        assertTrue(screen.detailLines().contains("Active mod configuration: enabled-one-and-two"));
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("pending changes")));
        assertTrue(screen.bannerLines().contains("Changes await Apply"));
        assertTrue(font.drawn.contains("DRAFT: choose Apply to save"));
        assertEquals("enabled-one-and-two", runtime.compatibilityContext());
        assertFalse(Files.exists(root.resolve("modstate.json")));
    }

    @Test
    void renderedDetailsAreBoundedAndStartDirectionScrollsAllFindings() {
        List<ModFinding> findings = new ArrayList<>();
        for (int index = 0; index < 30; index++) {
            findings.add(finding(ModFindingSeverity.WARNING, "WARNING_" + index,
                    "Finding number " + index));
        }
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(List.of(
                        descriptor("pack-many", "Many", List.of(), findings))),
                state(false, "pack-many"), new ModRuntimeFindingStore(), font, temp.resolve("mods"));

        assertEquals(ModManagerScreen.MAX_VISIBLE_DETAILS, screen.visibleDetailLines().size());
        screen.render();
        assertTrue(font.drawn.size() <= ModManagerScreen.MAX_VISIBLE_DETAILS
                + ModManagerScreen.MAX_VISIBLE_ROWS + 8);
        screen.update(menu(logicalStartDirection(Action.DOWN)));
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        assertTrue(screen.detailScrollOffset() > 0);
        assertTrue(screen.visibleDetailLines().stream().anyMatch(line -> line.contains("Finding number")));
    }

    @Test
    void cleanEscapeBackClosesWithoutWritingThroughLiveInputHandler() {
        ModDescriptor mod = descriptor("pack-one", "One", List.of(), List.of());
        ModManagerScreen screen = screen(catalog(List.of(mod)), state(false, "pack-one"),
                new ModRuntimeFindingStore(), null, temp.resolve("escape"));
        com.openggf.control.InputHandler input = new com.openggf.control.InputHandler();
        ModManagerScreenHost host = new ModManagerScreenHost(screen);
        input.handleKeyEvent(GLFW_KEY_ESCAPE, GLFW_PRESS);
        input.refreshLogicalSnapshot();

        host.update(input);
        host.update(input);

        assertTrue(screen.closeRequested());
        assertFalse(Files.exists(temp.resolve("escape/modstate.json")));
    }

    @Test
    void duplicateDescriptorIdsRemainDistinctFilenameQualifiedRows() {
        ModDescriptor first = descriptorAt("pack-duplicate", "Duplicate", temp.resolve("first.jar"), List.of(),
                List.of(finding(ModFindingSeverity.ERROR, "DUPLICATE_MOD_ID", "Duplicate id")));
        ModDescriptor second = descriptorAt("pack-duplicate", "Duplicate", temp.resolve("second.jar"), List.of(),
                List.of(finding(ModFindingSeverity.ERROR, "DUPLICATE_MOD_ID", "Duplicate id")));
        ModCatalog catalog = new ModCatalog(List.of(first, second), EffectiveModCatalog.EMPTY, Map.of(
                "pack-duplicate", new ModEligibility("pack-duplicate", ModEligibility.Status.BLOCKED, List.of(
                        new ModEligibility.Reason("DUPLICATE_MOD_ID", "Duplicate id", List.of())))));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog, state(false, "pack-duplicate"),
                new ModRuntimeFindingStore(), font, temp.resolve("mods"));

        assertEquals(2, screen.rows().size());
        assertEquals(List.of("pack-duplicate (first.jar)", "pack-duplicate (second.jar)"),
                screen.rows().stream().map(ModManagerScreen.RowView::identity).toList());
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("first.jar")));
        screen.select(1);
        assertTrue(screen.detailLines().stream().anyMatch(line -> line.contains("second.jar")));
        screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("first.jar")));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("second.jar")));

        screen.select(0);
        press(screen, Action.RIGHT); // actions
        press(screen, Action.RIGHT); // Order
        press(screen, Action.ACCEPT);
        press(screen, Action.DOWN);
        assertEquals(2, screen.rows().size());
        assertTrue(screen.statusMessage().contains("Duplicate"));
        screen.select(1);
        press(screen, Action.LEFT);
        assertEquals(2, screen.rows().size());
        assertTrue(screen.statusMessage().contains("Duplicate"));
    }

    @Test
    void openingInputIsSuppressedUntilNeutral() {
        ModDescriptor mod = descriptor("pack-one", "One", List.of(), List.of());
        ModManagerScreen screen = screen(catalog(List.of(mod)), state(false, "pack-one"),
                new ModRuntimeFindingStore(), null, temp.resolve("mods"));
        screen.suppressInputUntilNeutral();
        LogicalInputSnapshot heldAccept = logical(Action.ACCEPT);

        screen.update(menu(heldAccept));
        screen.update(menu(heldAccept));
        assertFalse(enabled(screen, "pack-one"));
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
        press(screen, Action.ACCEPT);
        assertTrue(enabled(screen, "pack-one"));
    }

    @Test
    void openingManagerRepairsPersistedDependencyOrderBeforeCascadeSave() {
        ModDescriptor core = descriptor("pack-core", "Core", List.of(), List.of());
        ModDescriptor addon = descriptor("pack-addon", "Addon",
                List.of(new ModDependency("pack-core", VersionRange.parse("*"))), List.of());
        ModManagerScreen screen = screen(catalog(List.of(addon, core)),
                state(false, false, "pack-addon", "pack-core"),
                new ModRuntimeFindingStore(), null, temp.resolve("mods"));

        assertEquals(List.of("pack-core", "pack-addon"), pendingIds(screen));
        screen.select(1);
        press(screen, Action.ACCEPT);
        press(screen, Action.ACCEPT);
        assertTrue(enabled(screen, "pack-core"));
        assertTrue(enabled(screen, "pack-addon"));
        assertEquals(List.of("pack-core", "pack-addon"), pendingIds(screen));
    }

    @Test
    void topologyRepairRetainsUnknownPersistedIdsWithoutTryingToEditThem() {
        ModDescriptor core = descriptor("pack-core", "Core", List.of(), List.of());
        ModDescriptor addon = codeDescriptor("pack-addon", "Addon", "b".repeat(64),
                List.of(new ModDependency("pack-core", VersionRange.parse("*"))));
        ModState startup = new ModState(ModState.CURRENT_FORMAT_VERSION, List.of(
                new ModState.Entry("pack-addon", true, 0, true, addon.sha256()),
                new ModState.Entry("temporarily-missing", true, 1),
                new ModState.Entry("pack-core", false, 2)));
        var catalog = catalog(List.of(addon, core));
        var editor = new PendingModStateEditor(startup, catalog.scanned(), new ModStateStore(temp));
        editor.enable("pack-core");

        new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), null);

        // The sort puts the missing id first. Only core and addon can move, in that order.
        assertEquals(List.of(new ModState.Entry("pack-core", true, 0),
                new ModState.Entry("temporarily-missing", true, 1),
                new ModState.Entry("pack-addon", true, 2, true, addon.sha256())), editor.pendingState().entries());
        assertEquals(startup, editor.startupState());
        assertTrue(editor.dirty());
        assertTrue(editor.restartRequired());
        editor.discardDraft();
        assertEquals(startup, editor.pendingState());
        assertFalse(editor.dirty());
        assertFalse(editor.restartRequired());
    }

    @Test
    void openingOrdersDuplicateIdsOnceAndKeepsBlockedCyclesStable() {
        var needsA = List.of(new ModDependency("cycle-a", VersionRange.parse("*")));
        var catalog = catalog(List.of(
                descriptor("cycle-a", "A", List.of(new ModDependency("cycle-b", VersionRange.parse("*"))), List.of()),
                descriptor("addon", "Addon", List.of(new ModDependency("core", VersionRange.parse("*"))), List.of()),
                descriptor("duplicate", "First", needsA, List.of()),
                descriptorAt("duplicate", "Second", temp.resolve("copy.jar"), List.of(), List.of()),
                descriptor("cycle-b", "B", needsA, List.of()),
                descriptor("core", "Core", List.of(), List.of())));
        var editor = new PendingModStateEditor(ModState.EMPTY, catalog.scanned(), new ModStateStore(temp));
        var findings = new ModRuntimeFindingStore();
        var fixed = PendingModStateEditor.readOnly(editor.startupState(), catalog.scanned());
        new ModManagerScreen(catalog, fixed, findings, null);
        assertSame(fixed.startupState(), fixed.pendingState());

        var screen = new ModManagerScreen(catalog, editor, findings, null);
        assertEquals(List.of("duplicate", "core", "addon", "cycle-a", "cycle-b"), pendingIds(screen));
        ModState repaired = editor.pendingState();
        new ModManagerScreen(catalog, editor, findings, null);
        assertSame(repaired, editor.pendingState(), "an ordered draft stays untouched on reopen");
    }

    @Test
    void mouseHoverClickWheelAndRightClickDriveTheManager() {
        ModDescriptor one = descriptor("pack-one", "One", List.of(), List.of());
        ModDescriptor two = descriptor("pack-two", "Two", List.of(), List.of());
        ModState startup = state(false, false, "pack-one", "pack-two");
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(one, two), startup);
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog, startup, new ModRuntimeFindingStore(), font,
                temp.resolve("mouse"));

        mouse(screen, 100, 66, false, false, 0);
        assertEquals(1, screen.selectedIndex(), "hovering the second row selects it");
        mouse(screen, 100, 66, true, false, 0);
        assertTrue(enabled(screen, "pack-two"), "clicking a row toggles that mod");
        assertFalse(enabled(screen, "pack-one"));

        mouse(screen, 100, 66, false, false, 1);
        assertEquals(0, screen.selectedIndex(), "the wheel moves through the list");

        mouse(screen, 20, 185, true, false, 0);
        font.drawn.clear();
        screen.render();
        assertTrue(font.drawn.contains("MOD DETAILS"), "clicking Details opens the details page");
        mouse(screen, 20, 185, false, true, 0);
        font.drawn.clear();
        screen.render();
        assertTrue(font.drawn.contains("MOD MANAGER"), "right-click leaves the details page");

        mouse(screen, 200, 100, false, true, 0);
        assertFalse(screen.closeRequested(), "unsaved changes ask before leaving");
        mouse(screen, 100, 120, true, false, 0);
        assertTrue(screen.closeRequested(), "clicking Discard leaves");
        assertFalse(enabled(screen, "pack-two"), "Discard drops the pending toggle");
    }

    @Test
    void everyButtonShowsItsWholeLabelWhereTheMouseFindsItInEveryLanguage() {
        record Button(int x, int y, int width, int height, String label) { }
        List<Button> buttons = new ArrayList<>();
        ModManagerScreen.TextSink sink = new ModManagerScreen.TextSink() {
            @Override public void begin() { }
            @Override public void draw(String text, int x, int y, float scale, float r, float g, float b, float a) { }
            @Override public void end() { }
            @Override public int width(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
            @Override public void button(int x, int y, int width, int height, String label, boolean focused, boolean primary) {
                buttons.add(new Button(x, y, width, height, label));
            }
        };
        ModDescriptor code = codeDescriptor("code-mod", "Code Mod", "c".repeat(64));
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(code), state(false, "code-mod"));
        String previous = UiMessages.locale().toLanguageTag();
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                var editor = new PendingModStateEditor(state(false, "code-mod"), catalog.scanned(),
                        new ModStateStore(temp.resolve(language.tag())));
                var screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), sink);
                // Draws the page, checks its buttons and clicks the one asked for.
                java.util.function.BiConsumer<Integer, List<String>> clickOneOf = (index, ids) -> {
                    buttons.clear();
                    screen.render();
                    assertEquals(ids.stream().map(UiMessages::text).toList(), buttons.stream().map(Button::label).toList(), language.tag());
                    int right = 8;
                    for (Button button : buttons) {
                        assertTrue(button.x() >= right, language.tag() + " " + button);
                        right = button.x() + button.width();
                        assertTrue(right <= 312, language.tag() + " " + button);
                    }
                    Button chosen = buttons.get(index);
                    mouse(screen, chosen.x() + chosen.width() - 2, chosen.y() + chosen.height() / 2, true, false, 0);
                };
                List<String> list = List.of("menu.mods.ui.details", "menu.mods.ui.order", "menu.mods.ui.notices", "menu.mods.ui.apply");
                List<String> trust = List.of("menu.mods.merge.trust_and_enable", "menu.mods.merge.cancel_button");
                press(screen, Action.ACCEPT);
                clickOneOf.accept(1, trust);
                assertFalse(enabled(screen, "code-mod"), language.tag() + " Cancel");
                press(screen, Action.ACCEPT);
                clickOneOf.accept(0, trust);
                assertTrue(enabled(screen, "code-mod"), language.tag() + " Trust");
                press(screen, Action.BACK);
                clickOneOf.accept(2, List.of("menu.mods.ui.save", "menu.mods.ui.discard", "menu.mods.ui.keep_editing"));
                assertFalse(screen.closeRequested(), language.tag() + " Keep editing");
                clickOneOf.accept(3, list);
                assertTrue(screen.consumeActivationRequested(), language.tag() + " Apply");

                ModDescriptor level = levels("my-level", "s2");
                var levelCatalog = catalog(List.of(level));
                var levelScreen = new ModManagerScreen(levelCatalog, new PendingModStateEditor(state(true, "my-level"), levelCatalog.scanned(),
                        new ModStateStore(temp.resolve(language.tag()))), new ModRuntimeFindingStore(), sink);
                buttons.clear();
                levelScreen.render();
                assertEquals(java.util.stream.Stream.of("menu.isolated.play", "menu.mods.ui.details", "menu.mods.ui.notices", "menu.mods.ui.apply")
                        .map(UiMessages::text).toList(), buttons.stream().map(Button::label).toList(), language.tag());
                Button play = buttons.getFirst();
                mouse(levelScreen, play.x() + 2, play.y() + play.height() / 2, true, false, 0);
                assertEquals("my-level", levelScreen.consumePlayRequest(), language.tag() + " Play");
            }
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    @Test
    void aModThatCannotLoadSaysWhyInThePlayersLanguage() {
        ModDescriptor library = descriptor("pack-core", "Core", List.of(), List.of());
        ModDescriptor addon = descriptor("pack-addon", "Addon",
                List.of(new ModDependency("pack-core", VersionRange.parse("*"))), List.of());
        ModDescriptor orphan = descriptor("pack-orphan", "Orphan",
                List.of(new ModDependency("not-there", VersionRange.parse("*"))), List.of());
        ModDescriptor code = codeDescriptor("code-mod", "Code Mod", "c".repeat(64));
        ModState startup = state(new boolean[] {false, true, true, true}, "pack-core", "pack-addon", "pack-orphan", "code-mod");
        ModCatalog catalog = new EffectiveCatalogBuilder().build(List.of(library, addon, orphan, code), startup);
        String previous = UiMessages.locale().toLanguageTag();
        try {
            UiMessages.selectLanguage("de");
            ModManagerScreen screen = screen(catalog, startup, new ModRuntimeFindingStore(), null, temp.resolve("reasons"));
            for (var expected : Map.of(
                    "pack-core", "Ausgeschaltet",
                    "pack-addon", "Benötigt pack-core",
                    "pack-orphan", "Benötigt not-there",
                    "code-mod", UiMessages.text("menu.mods.merge.trust_and_enable")).entrySet()) {
                select(screen, expected.getKey());
                String details = String.join("\n", screen.detailLines());
                assertTrue(details.contains(expected.getValue()), expected.getKey() + ": " + details);
                for (var reason : catalog.eligibility().get(expected.getKey()).reasons())
                    assertFalse(details.contains(reason.message()), "no English reason in " + details);
            }
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    /** With the marketplace: what the page said last must be readable at once, in place, whatever the frame. */
    @Test
    void aStatusIsWholeOnTheCardAndUnderMoreInEveryLanguage() {
        record Drawn(String text, int x, int y) { }
        var drawn = new ArrayList<Drawn>();
        var font = new PixelFont() {
            @Override public int measureWidth(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
            @Override public void beginMegaBatch() { }
            @Override public void endMegaBatch() { }
            @Override public void drawText(String text, int x, int y, float scale, float r, float g, float b, float a) {
                drawn.add(new Drawn(text, x, y));
            }
        };
        String longest = "Typing of the Hedgehog"; // The longest name of an official mod.
        var catalog = catalog(List.of(descriptor("pack-core", longest, List.of(), List.of()),
                descriptor("pack-addon", "Addon", List.of(new ModDependency("pack-core", VersionRange.parse("*"))), List.of())));
        String previous = UiMessages.locale().toLanguageTag();
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                var screen = screen(catalog, state(false, false), new ModRuntimeFindingStore(), font, temp.resolve("status-" + language.tag()));
                screen.connectShelf(org.mockito.Mockito.mock(com.openggf.mods.marketplace.ModShelf.class),
                        new com.openggf.mods.marketplace.ModShelf.Snapshot(List.of(), false, false), font, () -> null);
                screen.setCartridgeAvailability(Map.of("s2", true));
                int pitch = DiscoverShelfView.pitch();
                // Every line of the message, one below the other between these edges, now and after the old text would have turned.
                java.util.function.BiConsumer<Integer, int[]> whole = (width, edges) -> {
                    var lines = com.openggf.game.MenuStyle.wrap(screen.statusMessage(), width, com.openggf.game.MenuStyle.COMPACT);
                    for (int frame = 0; frame < 3; frame++) {
                        drawn.clear();
                        screen.render();
                        var shown = drawn.stream().filter(line -> line.x() == edges[0] && line.y() >= edges[1]
                                && line.y() + pitch <= edges[2] && lines.contains(line.text())).map(Drawn::text).toList();
                        assertEquals(lines, shown, language.tag() + " " + drawn);
                        for (int tick = 0; tick < 90; tick++) screen.update(ModManagerScreen.MenuInput.NEUTRAL);
                    }
                };
                press(screen, Action.ACCEPT);
                assertTrue(screen.statusMessage().contains(longest));
                whole.accept(170, new int[] {135, 41, 105});
                assertTrue(drawn.stream().anyMatch(line -> line.y() == 10 && line.text().contains("S2")), language.tag() + " keeps the games");
                press(screen, Action.LEFT);
                assertEquals(UiMessages.text("menu.mods.catalogue.dirty"), screen.statusMessage());
                whole.accept(170, new int[] {135, 41, 105});
                press(screen, Action.RIGHT);
                screen.update(new ModManagerScreen.MenuInput() {
                    @Override public boolean menuDetails() { return true; }
                });
                screen.update(ModManagerScreen.MenuInput.NEUTRAL);
                whole.accept(281, new int[] {25, 35, 72});
                for (String key : List.of("trusted", "enabled", "disabled")) for (String text : List.of(
                        UiMessages.text("menu.mods.merge." + key + "_single", Map.of("mod", longest)),
                        UiMessages.text("menu.mods.merge." + key + "_count", Map.of("mod", longest, "count", 12))))
                    assertTrue(DiscoverShelfView.Notice.of(text).whole(), language.tag() + " " + text);
                for (String key : List.of("draft_choose_apply_to_save", "saved_reloading_mods", "pending_changes_were_not_saved",
                        "cascade_cancelled", "trust_confirmation_cancelled", "invalid_jars_cannot_be_enabled",
                        "move_refused_dependency_order_must_be_preserved"))
                    assertTrue(DiscoverShelfView.Notice.of(UiMessages.text("menu.mods.ui." + key)).whole(), language.tag() + " " + key);
            }
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    @Test
    void aRefusedMoveIsWholeBelowTheOrderInEveryLanguage() {
        var statuses = new ArrayList<String>();
        ModManagerScreen.TextSink sink = new ModManagerScreen.TextSink() {
            @Override public void begin() { }
            @Override public void draw(String text, int x, int y, float scale, float r, float g, float b, float a) {
                if (!statuses.isEmpty() && x == 20 && y < 200) statuses.add(text);
            }
            @Override public void end() { }
            @Override public int width(String text, float scale) { return MenuPixelFont.textWidth(text, scale); }
            @Override public void status(String text, int x, int y, ModManagerScreen.Tone tone) { statuses.add(text); }
            @Override public void footer(List<ModManagerScreen.Hint> hints, boolean controller, int ticks) { }
        };
        var catalog = catalog(List.of(descriptor("pack-core", "Core", List.of(), List.of()),
                descriptor("pack-addon", "Addon", List.of(new ModDependency("pack-core", VersionRange.parse("*"))), List.of())));
        String previous = UiMessages.locale().toLanguageTag();
        try {
            for (var language : UiMessages.languages()) {
                UiMessages.selectLanguage(language.tag());
                var editor = new PendingModStateEditor(state(false, false), catalog.scanned(), new ModStateStore(temp.resolve("order-" + language.tag())));
                var screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), sink);
                press(screen, Action.RIGHT);
                press(screen, Action.RIGHT);
                press(screen, Action.ACCEPT);
                press(screen, Action.DOWN);
                assertEquals(UiMessages.text("menu.mods.ui.move_refused_dependency_order_must_be_preserved"), screen.statusMessage());
                statuses.clear();
                screen.render();
                assertEquals(com.openggf.game.MenuStyle.wrap(screen.statusMessage(), 291, com.openggf.game.MenuStyle.COMPACT), statuses, language.tag());
                for (String line : statuses) assertTrue(MenuPixelFont.textWidth(line, .5f) <= 291, language.tag() + " " + line);
            }
        } finally {
            UiMessages.selectLanguage(previous);
        }
    }

    /** One frame of mouse input followed by a neutral frame, in the manager's 320x224 page. */
    /** Levels without code cannot wait for New Game, which stays the stock game. */
    @Test
    void levelsArePlayedFromTheirRowAndSwitchedOnFirst() throws Exception {
        ModDescriptor level = levels("my-level", "s2");
        ModCatalog catalog = catalog(List.of(level, descriptor("music-pack", "Music", List.of(), List.of())));
        ModState off = state(false, false, "my-level", "music-pack");
        Path saved = temp.resolve("play");
        ModManagerScreen screen = screen(catalog, off, new ModRuntimeFindingStore(), null, saved);

        select(screen, "music-pack");
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT); // Details: other mods have no Play.
        assertNull(screen.consumePlayRequest());
        press(screen, Action.BACK);

        select(screen, "my-level");
        playFromList(screen);
        assertEquals("my-level", screen.consumePlayRequest());
        assertNull(screen.consumePlayRequest(), "asked for once");
        assertFalse(screen.consumeActivationRequested(), "starting the level reloads the mods by itself");
        assertTrue(Files.readString(saved.resolve("modstate.json")).contains("\"my-level\""));
        assertTrue(enabled(screen, "my-level"));
        assertFalse(enabled(screen, "music-pack"));

        Path invalid = temp.resolve("occupied");
        Files.writeString(invalid, "");
        ModManagerScreen unsaved = screen(catalog, off, new ModRuntimeFindingStore(), null, invalid);
        select(unsaved, "my-level");
        playFromList(unsaved);
        assertNull(unsaved.consumePlayRequest(), "a choice that could not be saved would not be played");
        assertTrue(unsaved.bannerLines().stream().anyMatch(line -> line.startsWith("Save failed:")));
    }

    @Test
    void aLevelForAnAbsentGameAsksForTheGame() {
        ModCatalog catalog = catalog(List.of(levels("my-level", "s1")));
        PendingModStateEditor editor = new PendingModStateEditor(state(true, "my-level"), catalog.scanned(),
                new ModStateStore(temp.toAbsolutePath().normalize()));
        ModManagerScreen screen = new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), null);
        screen.setCartridgeAvailability(Map.of("s1", false));
        playFromList(screen);
        assertNull(screen.consumePlayRequest());
        assertEquals("s1", screen.consumeLocateRomRequest());
    }

    private static void playFromList(ModManagerScreen screen) {
        press(screen, Action.RIGHT); // Actions, Play.
        press(screen, Action.ACCEPT);
    }

    private static ModDescriptor levels(String id, String game) {
        ModManifest manifest = new ModManifest(1, id, id, SemanticVersion.parse("1.0.0"),
                List.of("Alice"), "A level", VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH, game, null,
                List.of(), Map.of(), Map.of(), null, OptionalInt.empty(), com.openggf.mods.ModCompositionMetadata.EMPTY, "campaign.json");
        return new ModDescriptor(Path.of(id + ".jar"), manifest, "a".repeat(64), false, List.of());
    }

    private static void mouse(ModManagerScreen screen, int x, int y, boolean click, boolean back, int wheel) {
        screen.update(new ModManagerScreen.MenuInput() {
            @Override public int pointerX() { return x; }
            @Override public int pointerY() { return y; }
            @Override public boolean pointerMoved() { return true; }
            @Override public boolean pointerClick() { return click; }
            @Override public boolean pointerBack() { return back; }
            @Override public int wheel() { return wheel; }
        });
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
    }

    private ModManagerScreen screen(ModCatalog catalog, ModState startup,
                                    ModRuntimeFindingStore runtime, PixelFont font, Path root) {
        PendingModStateEditor editor = new PendingModStateEditor(startup, catalog.scanned(),
                new ModStateStore(root.toAbsolutePath().normalize()));
        return new ModManagerScreen(catalog, editor, runtime, font == null ? null : textSink(font));
    }

    private static ModCatalog catalog(List<ModDescriptor> descriptors) {
        Map<String, ModEligibility> eligibility = new HashMap<>();
        for (ModDescriptor descriptor : descriptors) {
            eligibility.put(descriptor.manifest().id(), new ModEligibility(descriptor.manifest().id(),
                    ModEligibility.Status.DISABLED,
                    List.of(new ModEligibility.Reason("DISABLED", "Disabled", List.of()))));
        }
        return new ModCatalog(List.copyOf(descriptors), EffectiveModCatalog.EMPTY, eligibility);
    }

    static ModDescriptor descriptor(String id, String name, List<ModDependency> dependencies,
                                    List<ModFinding> findings) {
        return descriptorAt(id, name, Path.of(id + ".jar"), dependencies, findings);
    }

    private static ModDescriptor descriptorWithWindows(String id, String name, int windows) {
        ModManifest manifest = new ModManifest(1, id, name, SemanticVersion.parse("1.2.3"),
                List.of("Alice"), "Pattern owner", VersionRange.parse(CURRENT_API_RANGE),
                ModType.PATCH, "s2", null, List.of(), Map.of(), Map.of(), null,
                OptionalInt.of(windows));
        return new ModDescriptor(Path.of(id + ".jar"), manifest, "a".repeat(64), false, List.of());
    }

    private static ModDescriptor descriptorAt(String id, String name, Path path,
                                              List<ModDependency> dependencies,
                                              List<ModFinding> findings) {
        ModManifest manifest = new ModManifest(1, id, name, SemanticVersion.parse("1.2.3"),
                List.of("Alice", "Bob"), "A detailed music pack", VersionRange.parse(CURRENT_API_RANGE),
                ModType.PATCH, "s2", null, dependencies, Map.of(), Map.of(), null, OptionalInt.empty());
        return new ModDescriptor(path, manifest, "a".repeat(64), false, findings);
    }

    static ModDescriptor codeDescriptor(String id, String name, String hash) {
        return codeDescriptor(id, name, hash, List.of());
    }

    static ModDescriptor codeDescriptor(String id, String name, String hash,
                                        List<ModDependency> dependencies) {
        ModManifest manifest = new ModManifest(1, id, name, SemanticVersion.parse("1.2.3"),
                List.of("Alice"), "Compiled mod", VersionRange.parse(CURRENT_API_RANGE),
                ModType.PATCH, "s2", "example.Code", dependencies, Map.of(), Map.of(), null,
                OptionalInt.empty());
        return new ModDescriptor(Path.of(id + ".jar"), manifest, hash, true, List.of());
    }

    private static ModFinding finding(ModFindingSeverity severity, String code, String message) {
        return new ModFinding(severity, code, message, null);
    }

    private static ModState state(boolean... enabled) {
        String[] ids = new String[enabled.length];
        for (int index = 0; index < ids.length; index++) ids[index] = "pack-mod" + index;
        return state(enabled, ids);
    }

    private static ModState state(boolean enabled, String id) {
        return state(new boolean[]{enabled}, id);
    }

    private static ModState state(boolean first, boolean second, String firstId, String secondId) {
        return state(new boolean[]{first, second}, firstId, secondId);
    }

    private static ModState state(boolean first, boolean second) {
        return state(new boolean[]{first, second}, "pack-core", "pack-addon");
    }

    private static ModState state(boolean first, boolean second, boolean third,
                                  String firstId, String secondId, String thirdId) {
        return state(new boolean[]{first, second, third}, firstId, secondId, thirdId);
    }

    static ModState state(boolean[] enabled, String... ids) {
        List<ModState.Entry> entries = new ArrayList<>();
        for (int index = 0; index < ids.length; index++) {
            entries.add(new ModState.Entry(ids[index], enabled[index], index));
        }
        return new ModState(ModState.CURRENT_FORMAT_VERSION, entries);
    }

    static boolean enabled(ModManagerScreen screen, String id) {
        return screen.pendingState().entries().stream()
                .filter(entry -> entry.id().equals(id)).findFirst().orElseThrow().enabled();
    }

    private static List<String> pendingIds(ModManagerScreen screen) {
        return screen.pendingState().entries().stream().map(ModState.Entry::id).toList();
    }

    private static void press(ModManagerScreen screen, Action action) {
        screen.update(menu(logical(action)));
        screen.update(ModManagerScreen.MenuInput.NEUTRAL);
    }

    static void accept(ModManagerScreen screen) {
        press(screen, Action.ACCEPT);
    }

    static void select(ModManagerScreen screen, String id) {
        List<ModManagerScreen.RowView> rows = screen.rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).identity().equals(id)) {
                screen.select(index);
                return;
            }
        }
        throw new AssertionError("Missing mod manager row: " + id);
    }

    static ModManagerScreen codeModScreen(Path root, List<ModDescriptor> descriptors,
                                               ModState startup) {
        ModCatalog catalog = new EffectiveCatalogBuilder().build(descriptors, startup);
        PendingModStateEditor editor = new PendingModStateEditor(startup, catalog.scanned(),
                new ModStateStore(root.toAbsolutePath().normalize()));
        return new ModManagerScreen(catalog, editor, new ModRuntimeFindingStore(), null,
                PatternWindowState.EMPTY);
    }

    private static LogicalInputSnapshot logical(Action action) {
        int direction = switch (action) {
            case UP -> AbstractPlayableSprite.INPUT_UP;
            case DOWN -> AbstractPlayableSprite.INPUT_DOWN;
            case LEFT -> AbstractPlayableSprite.INPUT_LEFT;
            case RIGHT -> AbstractPlayableSprite.INPUT_RIGHT;
            default -> 0;
        };
        int actionMask = action == Action.ACCEPT ? InputActionMasks.ACTION_A
                : action == Action.BACK ? InputActionMasks.ACTION_C : 0;
        PlayerInputState player = PlayerInputState.of(direction, direction, actionMask, actionMask,
                false, false);
        return LogicalInputSnapshot.ofPlayers(player, PlayerInputState.neutral());
    }

    private static LogicalInputSnapshot logicalStartDirection(Action action) {
        int direction = action == Action.DOWN ? AbstractPlayableSprite.INPUT_DOWN
                : AbstractPlayableSprite.INPUT_UP;
        PlayerInputState player = PlayerInputState.of(direction, direction, 0, 0, true, false);
        return LogicalInputSnapshot.ofPlayers(player, PlayerInputState.neutral());
    }

    private static void liveKeyboardPress(ModManagerScreen screen, InputHandler input, int key) {
        ModManagerScreenHost host = new ModManagerScreenHost(screen);
        input.handleKeyEvent(key, GLFW_PRESS);
        input.refreshLogicalSnapshot();
        host.update(input);
        input.handleKeyEvent(key, GLFW_RELEASE);
        input.update();
        input.refreshLogicalSnapshot();
        host.update(input);
    }

    private static void liveGamepadPress(ModManagerScreen screen, InputHandler input,
                                         FakeGamepadStateSource source, int button) {
        ModManagerScreenHost host = new ModManagerScreenHost(screen);
        source.setButtons(button);
        input.refreshLogicalSnapshot();
        host.update(input);
        source.setButtons();
        input.update();
        input.refreshLogicalSnapshot();
        host.update(input);
    }

    @Test
    void visibleDetailsAndOrderActionsPreserveTheSelectedModAndSaveFlow() {
        List<ModDescriptor> mods = List.of(descriptor("pack-a", "A", List.of(), List.of()),
                descriptor("pack-b", "B", List.of(), List.of()),
                descriptor("pack-c", "C", List.of(), List.of()));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(mods), state(false, false, false, "pack-a", "pack-b", "pack-c"),
                new ModRuntimeFindingStore(), font, temp.resolve("visible-actions"));
        press(screen, Action.DOWN);
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        screen.render();
        assertTrue(font.drawn.contains("MOD DETAILS"));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("Id: pack-b")));
        assertEquals(1, screen.selectedIndex());
        press(screen, Action.BACK);
        assertFalse(screen.closeRequested());
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        press(screen, Action.DOWN);
        assertEquals(List.of("pack-a", "pack-c", "pack-b"), pendingIds(screen));
        press(screen, Action.BACK);
        press(screen, Action.RIGHT);
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        assertFalse(screen.closeRequested());
        assertTrue(Files.exists(temp.resolve("visible-actions/modstate.json")));
    }

    @Test
    void longDetailsAndManyNoticesStayOnNativeGridAndRemainReadableByPaging() {
        List<ModFinding> findings = new ArrayList<>();
        for (int i = 0; i < 35; i++) findings.add(finding(ModFindingSeverity.WARNING, "LONG_" + i,
                "A long explanation with exact useful information ".repeat(3) + "END_MARKER_" + i));
        ModDescriptor mod = descriptor("pack-verbose", "A very long mod name ".repeat(8), List.of(), findings);
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(List.of(mod)), state(false, "pack-verbose"),
                new ModRuntimeFindingStore(), font, temp.resolve("verbose"));
        screen.render();
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        for (int i = 0; i < 300; i++) press(screen, Action.DOWN);
        screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("END_MARKER_34")),
                "Wrapping must retain the final text, not permanently truncate it");
        for (RenderedLine line : font.lines) {
            int advance = line.scale() < 1 ? 6 : 9;
            int height = line.scale() < 1 ? 8 : 10;
            assertTrue(line.x() >= 0 && line.x() + line.value().length() * advance <= 320,
                    () -> "Horizontal overflow: " + line);
            assertTrue(line.y() >= 0 && line.y() + height <= 224,
                    () -> "Vertical overflow: " + line);
            assertTrue(line.scale() == 1f || line.scale() == 2f / 3f,
                    "Only native menu font sizes are used");
        }
    }

    @Test
    void adaptiveLabelsAndDetailsBackDoNotSaveOrToggle() {
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(List.of(descriptor("pack-one", "One", List.of(), List.of()))),
                state(false, "pack-one"), new ModRuntimeFindingStore(), font, temp.resolve("labels"));
        screen.update(new ModManagerScreen.MenuInput() {
            @Override public String confirmLabel() { return "A"; }
            @Override public String backLabel() { return "B"; }
            @Override public String directionLabel() { return "D-Pad"; }
        });
        screen.render();
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("A TOGGLE")));
        assertTrue(font.drawn.stream().anyMatch(line -> line.contains("B BACK")));
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        press(screen, Action.BACK);
        assertFalse(screen.closeRequested());
        assertFalse(enabled(screen, "pack-one"));
        assertFalse(Files.exists(temp.resolve("labels/modstate.json")));
    }

    @Test
    void dirtyBackOffersSaveDiscardOrKeepEditingAndDiscardRestoresLastSavedDraft() {
        var root = temp.resolve("discard");
        var screen = screen(catalog(List.of(descriptor("pack-one", "One", List.of(), List.of()))),
                state(false, "pack-one"), new ModRuntimeFindingStore(), null, root);
        press(screen, Action.ACCEPT); // Enable draft.
        press(screen, Action.BACK);
        press(screen, Action.BACK); // Back from the prompt keeps editing.
        assertFalse(screen.closeRequested());
        assertTrue(enabled(screen, "pack-one"));
        assertFalse(Files.exists(root.resolve("modstate.json")));
        applyFromList(screen);
        press(screen, Action.BACK); // Actions to list.
        press(screen, Action.ACCEPT); // Disable a new unsaved draft.
        assertFalse(enabled(screen, "pack-one"));
        press(screen, Action.BACK);
        press(screen, Action.RIGHT); // Save -> Discard
        press(screen, Action.ACCEPT); // Explicit Discard.
        assertTrue(screen.closeRequested());
        assertTrue(enabled(screen, "pack-one"), "Discard restores saved enabled state, not startup");
        assertTrue(new ModStateStore(root.toAbsolutePath().normalize()).load().state().entries().getFirst().enabled());
    }

    @Test
    void saveFromTheLeavePromptAppliesThenClosesAfterTheReload() {
        var root = temp.resolve("prompt-save");
        var screen = screen(catalog(List.of(descriptor("pack-one", "One", List.of(), List.of()))),
                state(false, "pack-one"), new ModRuntimeFindingStore(), null, root);
        press(screen, Action.ACCEPT); // Enable draft.
        press(screen, Action.BACK);
        press(screen, Action.ACCEPT); // Save is the default choice.
        assertTrue(screen.consumeActivationRequested(), "Save applies like the Apply action");
        assertFalse(screen.closeRequested(), "the reload reports failure before the screen closes");
        assertTrue(new ModStateStore(root.toAbsolutePath().normalize()).load().state().entries().getFirst().enabled());
        press(screen, Action.DOWN);
        assertTrue(screen.closeRequested());
    }

    @Test
    void saveFromTheLeavePromptStaysOpenWhenTheReloadFails() {
        var root = temp.resolve("prompt-save-fail");
        var screen = screen(catalog(List.of(descriptor("pack-one", "One", List.of(), List.of()))),
                state(false, "pack-one"), new ModRuntimeFindingStore(), null, root);
        press(screen, Action.ACCEPT);
        press(screen, Action.BACK);
        press(screen, Action.ACCEPT);
        assertTrue(screen.consumeActivationRequested());
        screen.activationFailed("broken jar");
        press(screen, Action.DOWN);
        assertFalse(screen.closeRequested(), "a failed reload keeps the manager open with its message");
        assertTrue(screen.statusMessage().contains("broken jar"));
    }

    private static void applyFromList(ModManagerScreen screen) {
        press(screen, Action.RIGHT); // Actions, Details.
        press(screen, Action.LEFT); // Wrap to Apply.
        press(screen, Action.ACCEPT);
    }

    private static ModManagerScreen.MenuInput menu(LogicalInputSnapshot input) {
        return menu(input, false);
    }

    private static ModManagerScreen.MenuInput menu(LogicalInputSnapshot input, boolean escape) {
        return new ModManagerScreen.MenuInput() {
            @Override public boolean menuUp() { return input.menuUp(); }
            @Override public boolean menuDown() { return input.menuDown(); }
            @Override public boolean menuLeft() { return input.menuLeft(); }
            @Override public boolean menuRight() { return input.menuRight(); }
            @Override public boolean menuAccept() { return input.menuAccept(); }
            @Override public boolean menuBack() { return input.menuBack(); }
            @Override public boolean startHeld() { return input.player1().startHeld(); }
            @Override public boolean escape() { return escape; }
        };
    }

    @Test
    void gameFilterIncludesMatchingAndSharedModsAndKeepsHiddenState() {
        List<ModDescriptor> mods = new ArrayList<>();
        for (String game : List.of("s1", "s2", "s3k", "any")) {
            ModManifest manifest = new ModManifest(1, "pack-" + game, game,
                    SemanticVersion.parse("1.2.3"), List.of("Alice"), "Game filter",
                    VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH, game,
                    "any".equals(game) ? "example.Shared" : null, List.of(), Map.of(),
                    Map.of(), null, OptionalInt.empty());
            mods.add(new ModDescriptor(Path.of(game + ".jar"), manifest, "a".repeat(64),
                    "any".equals(game), List.of()));
        }
        ModManagerScreen screen = screen(catalog(mods),
                state(new boolean[]{true, false, true, false}, "pack-s1", "pack-s2", "pack-s3k", "pack-any"),
                new ModRuntimeFindingStore(), null, temp.resolve("filter"));
        ModState before = screen.pendingState();
        screen.setGameFilter("s2");
        assertEquals(List.of("pack-s2", "pack-any"), screen.rows().stream()
                .map(ModManagerScreen.RowView::identity).toList());
        accept(screen);
        assertTrue(enabled(screen, "pack-s2"));
        assertEquals(before.entries().getFirst(), screen.pendingState().entries().getFirst());
        screen.setGameFilter("s1");
        assertEquals(List.of("pack-s1", "pack-any"), screen.rows().stream()
                .map(ModManagerScreen.RowView::identity).toList());
        screen.setGameFilter(null);
        assertEquals(4, screen.rows().size());
    }

    @Test
    void shortAndLongModEntriesUseTheSameCompactSize() {
        List<ModDescriptor> mods = List.of(descriptor("short", "Short", List.of(), List.of()),
                descriptor("long", "A much longer mod name that exceeds the primary text width", List.of(), List.of()));
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(mods), state(new boolean[2], "short", "long"),
                new ModRuntimeFindingStore(), font, temp.resolve("font-size"));
        screen.render();
        List<RenderedLine> rows = font.lines.stream()
                .filter(line -> line.value().equals("Short") || line.value().startsWith("A much longer")).toList();
        assertEquals(2, rows.size());
        assertTrue(rows.stream().allMatch(line -> line.scale() == 2f / 3f));
    }

    @Test
    void sixCompactRowsKeepBalancedFocusPaddingInsideTheListPanel() {
        String[] ids = {"pack-a", "pack-b", "pack-c", "pack-d", "pack-e", "pack-f"};
        List<ModDescriptor> mods = java.util.Arrays.stream(ids)
                .map(id -> descriptor(id, id, List.of(), List.of())).toList();
        RecordingFont font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(mods), state(new boolean[6], ids),
                new ModRuntimeFindingStore(), font, temp.resolve("alignment"));
        for (int selected = 0; selected < 6; selected++) {
            font.lines.clear();
            font.focus.clear();
            screen.render();
            List<RenderedLine> rows = font.lines.stream()
                    .filter(line -> line.scale() == 2f / 3f && java.util.Arrays.asList(ids).contains(line.value())).toList();
            assertEquals(6, rows.size());
            FocusRect focus = font.focus.getFirst();
            RenderedLine selectedLine = rows.get(selected);
            assertEquals(3, selectedLine.y() - focus.y());
            assertEquals(3, focus.y() + focus.height() - selectedLine.y() - 8);
            assertTrue(focus.y() >= 48 && focus.y() + focus.height() <= 136);
            if (selected < 5) press(screen, Action.DOWN);
        }
    }

    private static ModManagerScreen.TextSink textSink(PixelFont font) {
        return new ModManagerScreen.TextSink() {
            @Override public void begin() { font.beginMegaBatch(); }
            @Override public void draw(String text, int x, int y, float scale,
                                       float r, float g, float b, float a) {
                font.drawText(text, x, y, scale, r, g, b, a);
            }
            @Override public void end() { font.endMegaBatch(); }
            @Override public void focus(int x, int y, int width, int height) {
                if (font instanceof RecordingFont recording) recording.focus.add(new FocusRect(y, height));
            }
            @Override public void readingLine(String value, int x, int y, ModManagerScreen.ReadingStyle style,
                                               ModManagerScreen.Tone tone) {
                if (font instanceof RecordingFont recording) recording.reading.add(new ReadingPresentation(value, style, tone));
                ModManagerScreen.TextSink.super.readingLine(value, x, y, style, tone);
            }
        };
    }

    @Test
    void detailsPageShowsCoverTitleAuthorAndSummaryOffMainThreadWhilePlainModsStayUnchanged() throws Exception {
        // 1. Create a shared-level-style mod JAR containing cover.png (320x224).
        Path coverJar = temp.resolve("shared-level.jar");
        int[] pixels = new int[320 * 224];
        java.util.Arrays.fill(pixels, 0xFF246CDB);
        byte[] coverPng = com.openggf.platform.image.PngCodec.encode(
                new com.openggf.platform.image.PixelImage(320, 224, pixels));
        try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(coverJar))) {
            out.putNextEntry(new java.util.zip.ZipEntry("cover.png"));
            out.write(coverPng);
            out.closeEntry();
        }
        // 2. Create a plain mod JAR with no cover.png.
        Path plainJar = temp.resolve("plain-mod.jar");
        try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(plainJar))) {
            out.putNextEntry(new java.util.zip.ZipEntry("README.txt"));
            out.write("plain".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.closeEntry();
        }
        // 3. Create a JAR with an oversized 700x500 cover.png (> 640x480 bound).
        Path oversizedJar = temp.resolve("oversized-cover.jar");
        byte[] bigPng = com.openggf.platform.image.PngCodec.encode(
                new com.openggf.platform.image.PixelImage(700, 500, new int[700 * 500]));
        try (var out = new java.util.zip.ZipOutputStream(Files.newOutputStream(oversizedJar))) {
            out.putNextEntry(new java.util.zip.ZipEntry("cover.png"));
            out.write(bigPng);
            out.closeEntry();
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ModLocalCoverLoader.readCoverFromJar(oversizedJar));

        ModManifest coverManifest = new ModManifest(1, "level-emerald-12345678", "Emerald Coast",
                SemanticVersion.parse("1.0.0"), List.of("Tails"), "Seaside speed stage",
                VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH, "s2", null,
                List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        ModDescriptor coverDesc = new ModDescriptor(coverJar, coverManifest, "1".repeat(64), false, List.of());

        ModManifest plainManifest = new ModManifest(1, "plain-mod", "Plain Mod",
                SemanticVersion.parse("1.0.0"), List.of("Knuckles"), "No cover here",
                VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH, "s2", null,
                List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        ModDescriptor plainDesc = new ModDescriptor(plainJar, plainManifest, "2".repeat(64), false, List.of());

        ModState startup = state(false, false, "level-emerald-12345678", "plain-mod");
        var font = new RecordingFont();
        ModManagerScreen screen = screen(catalog(List.of(coverDesc, plainDesc)), startup,
                new ModRuntimeFindingStore(), font, temp.resolve("cover-details"));

        // Open Details on the shared-level mod -> cover loads off the main thread.
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        long deadline = System.currentTimeMillis() + 5_000L;
        while (screen.detailCover() == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        var cover = screen.detailCover();
        org.junit.jupiter.api.Assertions.assertNotNull(cover, "Shared-level JAR cover.png must load off-thread");
        assertEquals(320, cover.width());
        assertEquals(224, cover.height());

        // Top detail lines put Title, Authors, and Description first beside the cover card.
        List<String> lines = screen.detailLines();
        assertEquals("Emerald Coast", lines.get(0));
        assertTrue(lines.get(1).contains("Tails"), lines.toString());
        assertTrue(lines.get(2).contains("Seaside speed stage"), lines.toString());
        screen.render();

        // Plain mod without cover.png keeps exact existing layout and returns null detailCover.
        press(screen, Action.BACK);
        screen.select(1);
        press(screen, Action.RIGHT);
        press(screen, Action.ACCEPT);
        screen.detailCover();
        Thread.sleep(50);
        org.junit.jupiter.api.Assertions.assertNull(screen.detailCover());
        assertTrue(screen.detailLines().get(1).startsWith("Version:"), screen.detailLines().toString());
        screen.close();
    }

    private enum Action { UP, DOWN, LEFT, RIGHT, ACCEPT, BACK }

    private record ReadingPresentation(String value, ModManagerScreen.ReadingStyle style, ModManagerScreen.Tone tone) { }

    private record RenderedLine(String value, int x, int y, float scale) { }
    private record FocusRect(int y, int height) { }

    private static final class RecordingFont extends PixelFont {
        private final List<String> drawn = new ArrayList<>();
        private final List<RenderedLine> lines = new ArrayList<>();
        private final List<FocusRect> focus = new ArrayList<>();
        private final List<ReadingPresentation> reading = new ArrayList<>();

        @Override
        public void beginMegaBatch() { }

        @Override
        public void endMegaBatch() { }

        @Override
        public void drawText(String text, int x, int y, float scale,
                             float r, float g, float b, float a) {
            drawn.add(text);
            lines.add(new RenderedLine(text, x, y, scale));
        }
    }

    private static final class FakeGamepadStateSource implements GamepadStateSource {
        private final List<DeviceState> devices = new ArrayList<>();

        void setButtons(int... pressedButtons) {
            boolean[] buttons = new boolean[GLFW_GAMEPAD_BUTTON_LAST + 1];
            for (int button : pressedButtons) buttons[button] = true;
            devices.clear();
            devices.add(DeviceState.connected(0, "pad", buttons, 0f, 0f));
        }

        @Override
        public List<DeviceState> pollDevices() {
            return List.copyOf(devices);
        }
    }
}
