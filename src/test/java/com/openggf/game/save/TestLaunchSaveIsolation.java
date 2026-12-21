package com.openggf.game.save;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.patch.GamePatch;
import com.openggf.game.patch.LaunchScope;
import com.openggf.game.patch.LogicalRomResolver;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.patch.PatchEnablement;
import com.openggf.game.patch.PatchOwner;
import com.openggf.game.patch.RegisteredPatch;
import com.openggf.game.GameDataSource;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.dataselect.DataSelectAction;
import com.openggf.game.dataselect.DataSelectActionType;
import com.openggf.game.dataselect.NativeDataSelectLaunchFlow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class TestLaunchSaveIsolation {
    @TempDir
    Path root;

    private static final SelectedTeam TEAM = new SelectedTeam("sonic", List.of());
    private static final DataSelectAction LOAD = new DataSelectAction(
            DataSelectActionType.LOAD_SLOT, 1, 0, 0, TEAM);

    @Test
    void plainAndModdedLaunchesWriteSeparateFilesAndModsOffOnRoundTrips() throws IOException {
        Path modded = launchRoot(true, List.of("alpha"), Map.of());
        Path plain = launchRoot(false, List.of("alpha"), Map.of());

        write(modded, 7);
        assertNull(read(plain));
        write(plain, 3);
        assertEquals(root, plain);
        assertTrue(Files.isRegularFile(root.resolve("s1/slot1.json")));
        assertTrue(Files.isRegularFile(modded.resolve("s1/slot1.json")));
        assertNotEquals(plain, modded);
        assertEquals(3, read(plain));
        assertEquals(7, read(launchRoot(true, List.of("alpha"), Map.of())));
    }

    @Test
    void distinctModSetsHaveSeparateSlotsEvenWhenTheIdsShareAPrefix() throws IOException {
        Path first = launchRoot(true, List.of("a", "bc"), Map.of());
        Path second = launchRoot(true, List.of("ab", "c"), Map.of());
        write(first, 5);
        write(second, 9);
        assertEquals(5, read(first));
        assertEquals(9, read(second));
    }

    @Test
    void modOrderDoesNotChangeTheSlot() throws IOException {
        var forwardOrder = new LinkedHashSet<>(List.of("alpha", "beta"));
        write(SavePaths.forMods(root, forwardOrder), 8);
        var reverseOrder = new LinkedHashSet<>(List.of("beta", "alpha"));
        assertEquals(8, read(SavePaths.forMods(root, reverseOrder)));
    }

    @Test
    void aGameCardIncludesItsDependencyEvenWithoutADirectPatchFromThatDependency() {
        Map<PatchOwner, Set<PatchOwner>> dependencies = Map.of(new PatchOwner.Mod("game"), Set.of(new PatchOwner.Mod("library")));
        Path card = launchRoot(true, List.of("stock-patch", "game"), dependencies, Set.of("game", "library"));
        Path stock = launchRoot(true, List.of("stock-patch", "game"), dependencies, Set.of("stock-patch"));
        assertEquals(SavePaths.forMods(root, Set.of("game", "library")), card);
        assertNotEquals(stock, card);
        assertNotEquals(launchRoot(true, List.of("game"), Map.of()), card);
    }

    @Test
    void standardLaunchWithoutActiveModsUsesTheLegacyPath() {
        assertEquals(root, launchRoot(true, List.of(), Map.of()));
    }

    private Path launchRoot(boolean modsOn, List<String> ids,
                            Map<PatchOwner, Set<PatchOwner>> dependencies) {
        return launchRoot(modsOn, ids, dependencies, Set.copyOf(ids));
    }

    private Path launchRoot(boolean modsOn, List<String> ids, Map<PatchOwner, Set<PatchOwner>> dependencies,
                            Set<String> selectedOwners) {
        var resolver = new ModuleResolutionService(List.of(), PatchEnablement.ALL_ENABLED,
                new LogicalRomResolver(() -> null), SonicConfigurationService.createStandalone(),
                ignored -> new ModuleResolutionService.PatchPlan(ids.stream().map(id -> {
                    GamePatch patch = mock(GamePatch.class);
                    when(patch.baseGameId()).thenReturn("s1");
                    return new RegisteredPatch(new PatchOwner.Mod(id), id + ":content", patch, 0);
                }).toList(), dependencies));
        var launch = LaunchScope.prepare(resolver, modsOn, selectedOwners::contains);
        return SavePaths.forMods(root, LaunchScope.activeModIds(launch, "s1", ignored -> false));
    }

    private static void write(Path saveRoot, int lives) throws IOException {
        var context = SaveSessionContext.forSlot("s1", 1, TEAM, 0, 0);
        var module = new com.openggf.game.patch.DelegatingGameModule(new Sonic1GameModule(), "test") {
            @Override public SaveSnapshotProvider getSaveSnapshotProvider() {
                return (reason, runtime) -> Map.of("lives", lives);
            }
        };
        var world = SessionManager.openScopedGameplaySession(module, module,
                mock(GameDataSource.class), context, saveRoot).getWorldSession();
        try (var sessions = mockStatic(SessionManager.class)) {
            // The real world owns the save root. No runtime managers are needed for a new slot.
            sessions.when(SessionManager::getCurrentWorldSession).thenReturn(world);
            SessionSaveRequests.requestCurrentSessionSave(SaveReason.NEW_SLOT_START);
        } finally {
            SessionManager.clear();
        }
    }

    private static Object read(Path saveRoot) {
        var payload = NativeDataSelectLaunchFlow.loadPayload(new Sonic1GameModule(), LOAD, new SaveManager(saveRoot));
        return payload == null ? null : payload.get("lives");
    }
}
