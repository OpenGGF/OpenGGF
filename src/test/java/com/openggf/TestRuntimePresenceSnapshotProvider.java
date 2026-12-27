package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.data.Rom;
import com.openggf.game.BonusStageType;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameMode;
import com.openggf.game.GameModule;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.mode.GameplayFrameController;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.patch.GamePatch;
import com.openggf.level.Level;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.ModType;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.code.ModZoneRegistry;
import com.openggf.mods.code.PreparedModZone;
import com.openggf.mods.runtime.OwnerBoundGamePatch;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.host.SceneServices;
import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.SpecialStageStartupPolicy;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.competition.Sonic2CompetitionHost;
import com.openggf.game.sonic2.competition.Sonic2CompetitionScreen;
import com.openggf.game.sonic2.competition.Sonic2CompetitionSession;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.integration.presence.PresenceFormatter;
import com.openggf.integration.presence.PresencePayload;
import com.openggf.integration.presence.RuntimePresenceSnapshotProvider;
import com.openggf.tests.SingletonResetExtension;
import com.openggf.tests.TestEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import static com.openggf.mods.ModApiFixtures.CURRENT_API_RANGE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(SingletonResetExtension.class)
class TestRuntimePresenceSnapshotProvider {
    private final PresenceFormatter formatter = new PresenceFormatter();
    private GameLoop loop;
    private RuntimePresenceSnapshotProvider presence;
    private NativeMenuScreen screen;

    private void start(GameModule module) {
        SessionManager.openGameplaySession(module);
        var context = TestEnvironment.activeGameplayMode();
        context.getWorldSession().setApparentAct(1);
        var level = new LevelGamestate();
        level.setTimerFrames(4980);
        context.getLevelManager().resetLevelGamestate(level);
        var config = mock(SonicConfigurationService.class);
        when(config.getString(SonicConfiguration.MAIN_CHARACTER_CODE)).thenReturn("sonic");
        when(config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE)).thenReturn("tails");
        loop = new GameLoop() {
            @Override NativeMenuScreen getNativeMenuScreen() { return screen; }
        };
        presence = new RuntimePresenceSnapshotProvider(loop, config);
    }

    @AfterEach
    void tearDown() {
        if (loop != null) loop.closePresence();
        SessionManager.clear();
        ModSubsystem.clearProcess();
    }

    private PresencePayload activity() {
        return formatter.format(presence.capture(), true, true);
    }

    private static ModFaultBoundary installMod(String name) {
        var manifest = new ModManifest(1, "foreground", name, SemanticVersion.parse("1.0.0"),
                List.of("Author"), "Test", VersionRange.parse(CURRENT_API_RANGE), ModType.PATCH,
                "s2", null, List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
        var descriptor = new ModDescriptor(Path.of("mod.jar"), manifest, "a".repeat(64), true, List.of());
        var catalog = new ModCatalog(List.of(descriptor), new EffectiveModCatalog(List.of(descriptor)));
        var findings = new ModRuntimeFindingStore();
        ModSubsystem.installProcess(new ModSubsystem(catalog, findings, (rate, game) -> SessionExternalContentView.EMPTY));
        return new ModFaultBoundary(Map.of(), findings, owners -> new ModStateSaveResult.Saved(), owners -> { });
    }

    @Test
    void sceneFollowsItsVisitAndRestoresTheBaseGame(@org.junit.jupiter.api.io.TempDir Path temp) {
        start(new Sonic2GameModule());
        var boundary = installMod("Slay the Robotnik");
        var base = activity();
        assertEquals("OpenGGF - Sonic 2", base.details());
        loop.modSceneHost.open(ModContextTestAccess.ownedScene("foreground", () -> mock(ModScene.class), boundary),
                new SceneServices(null, null, temp, null, () -> { }, () -> { }), 320, 224);
        try {
            loop.setGameMode(GameMode.MOD_SCENE);
            assertEquals("OpenGGF - Slay the Robotnik", activity().details());
        } finally {
            loop.retireModScene();
        }
        loop.setGameMode(GameMode.LEVEL);
        assertEquals(base, activity());
    }

    @Test
    void standaloneUsesTheEngineAssetOwnerInsteadOfTheModuleCode() throws Exception {
        start(new Sonic2GameModule());
        installMod("Standalone Game");
        var assets = mock(com.openggf.io.SnapshotModAssetRoot.class);
        when(assets.immutableSha256()).thenReturn("a".repeat(64));
        var module = new Sonic2GameModule();
        var world = new com.openggf.game.session.WorldSession(module, module,
                new ModAssetDataSource("foreground", assets), null);
        assertEquals("Standalone Game", ModPresence.name(loop, GameMode.LEVEL, world, module.getZoneRegistry()));
    }

    @Test
    void registeredZoneUsesManifestNameAndRespectsZonePrivacy() {
        var stock = new Sonic2GameModule().getZoneRegistry();
        var zone = new PreparedModZone("foreground", "valley", null, null, null, "Hidden Valley", 1, 1, 0, 0);
        var registry = ModZoneRegistry.decorate(stock, List.of(zone));
        start(new Sonic2GameModule() {
            @Override public ZoneRegistry getZoneRegistry() { return registry; }
        });
        installMod("Valley Game");
        var world = SessionManager.getCurrentWorldSession();
        world.setCurrentZone(stock.getZoneCount());
        assertEquals("OpenGGF - Valley Game", activity().details());
        assertTrue(activity().state().startsWith("Hidden Valley Act 2"));
        assertEquals("Sonic & Tails - 1:23", formatter.format(presence.capture(), true, false).state());
        world.setCurrentZone(0);
        assertEquals("OpenGGF - Sonic 2", activity().details());
    }

    @Test
    void replacementOnlyClaimsTheLevelItReturned() throws Exception {
        var base = new Sonic2GameModule();
        var replacement = mock(Level.class);
        var patch = mock(GamePatch.class);
        when(patch.apply(base, null)).thenReturn(new DelegatingGameModule(base, "untrusted") {
            @Override public Level loadLevelOverride(int index) { return index == 3 ? replacement : null; }
        });
        var module = OwnerBoundGamePatch.wrap("foreground", patch, installMod("Remix")).apply(base, null);
        start(module);
        var world = SessionManager.getCurrentWorldSession();
        assertEquals("OpenGGF - Sonic 2", activity().details());
        world.setCurrentLevel(module.loadLevelOverride(3));
        assertEquals("OpenGGF - Remix", activity().details());
        world.setCurrentLevel(mock(Level.class));
        assertEquals("OpenGGF - Sonic 2", activity().details());
    }

    @Test
    void controlledModeUsesBoundOwnerAndLimitsTheFormattedUtf8Field() {
        var base = new Sonic2GameModule();
        var controller = mock(GameplayFrameController.class);
        var patch = mock(GamePatch.class);
        when(patch.apply(base, null)).thenReturn(new DelegatingGameModule(base, "untrusted") {
            @Override public GameplayFrameController gameplayFrameController() { return controller; }
        });
        var boundary = installMod("Game\n\u0001" + "🌍".repeat(50));
        start(OwnerBoundGamePatch.wrap("foreground", patch, boundary).apply(base, null));
        var details = activity().details();
        assertEquals("OpenGGF - Game" + "🌍".repeat(28), details);
        assertTrue(details.getBytes(StandardCharsets.UTF_8).length <= 128);
    }

    @Test
    void retryAndResultsShowThePlayedLayoutEvenWhenTheEntryCursorAndResetProviderDiffer() {
        var provider = mock(SpecialStageProvider.class);
        when(provider.hasSpecialStages()).thenReturn(true);
        when(provider.consumeStageIndexForEntry(any())).thenReturn(4);
        when(provider.isInitialized()).thenReturn(true);
        when(provider.getCurrentStage()).thenReturn(4);
        start(new Sonic3kGameModule() {
            @Override public SpecialStageProvider getSpecialStageProvider() { return provider; }
        });
        var level = activity();
        assertEquals("ANGEL ISLAND Act 2 as Sonic & Tails - 1:23", level.state());

        loop.enterSpecialStage();
        assertEquals(0, loop.recordedSpecialStageIdentity(GameMode.SPECIAL_STAGE));
        var playing = presence.capture();
        assertEquals(new PresencePayload("OpenGGF - Sonic 3 & Knuckles", "Special Stage 5 as Sonic & Tails"),
                formatter.format(playing, true, true));
        assertEquals("Sonic & Tails", formatter.format(playing, true, false).state());
        assertEquals(0, playing.timerFrames());

        GameServices.fade().holdWhite();
        SpecialStageLifecycleTestAccess.owner(loop).enterResultsScreen(false);
        when(provider.getCurrentStage()).thenReturn(0);
        var results = presence.capture();
        assertFalse(playing.sameExceptTimer(results));
        assertEquals("Special Stage 5 Results as Sonic & Tails", activity().state());
        assertEquals("Sonic & Tails", formatter.format(results, true, false).state());
        loop.setGameMode(GameMode.TITLE_CARD);
        assertEquals(level, activity());
    }

    @Test
    void superEmeraldStagesAreDistinctFromTheSameNumberInTheFirstSet() {
        start(new Sonic3kGameModule());
        var provider = mock(SpecialStageProvider.class);
        when(provider.isInitialized()).thenReturn(true);
        SpecialStageLifecycleTestAccess.owner(loop).doEnterSpecialStage(provider, 0, false,
                SpecialStageStartupPolicy.FAST, EmeraldRewardKind.SUPER_EMERALD);
        assertEquals("Special Stage 1 (Super Emerald) as Sonic & Tails", activity().state());
    }

    @ParameterizedTest
    @CsvSource({"GUMBALL, Gumball Machine", "GLOWING_SPHERE, Glowing Spheres", "SLOT_MACHINE, Slot Machine"})
    void bonusTitleAndPlayUseTheActiveCoordinatorAndReturnToLevelDetails(BonusStageType type, String label)
            throws Exception {
        start(new Sonic3kGameModule());
        var level = activity();
        var bonus = GameServices.module().getBonusStageProvider();
        bonus.onEnter(type, null);
        SessionManager.getCurrentGameplayMode().setActiveBonusStageProvider(bonus);
        loop.enterBonusTitleCardAfterLevelLoadBoundary();
        var title = presence.capture();
        assertEquals("Bonus Stage (" + label + ") as Sonic & Tails", activity().state());
        assertEquals("Sonic & Tails", formatter.format(title, true, false).state());
        TitleCardLifecycleTestAccess.release(loop);
        assertEquals(GameMode.BONUS_STAGE, loop.getCurrentGameMode());
        assertEquals(title, presence.capture());
        bonus.onExit();
        loop.setGameMode(GameMode.TITLE_CARD);
        assertEquals(level, activity());
    }

    @Test
    void missingStageIdentityNeverFallsBackToTheCurrentLevelOrInventsStageOne() {
        start(new Sonic3kGameModule());
        loop.setGameMode(GameMode.SPECIAL_STAGE);
        assertEquals("Special Stage as Sonic & Tails", activity().state());
        loop.setGameMode(GameMode.BONUS_STAGE);
        assertEquals("Bonus Stage as Sonic & Tails", activity().state());
    }

    @Test
    void cdSpecialStageUsesTheGameTitleAndOneBasedStageNumber() {
        start(new SonicCdGameModule());
        var provider = mock(SpecialStageProvider.class);
        when(provider.isInitialized()).thenReturn(true);
        when(provider.getCurrentStage()).thenReturn(7);
        loop.doEnterSpecialStage(provider, 7, false);
        assertEquals("OpenGGF - Sonic CD", activity().details());
        assertTrue(activity().state().startsWith("Special Stage 8 as "));
    }

    @Test
    void competitiveHalfpipeAndResultsBelongToTheTwoPlayers() {
        start(new Sonic2GameModule());
        var session = new Sonic2CompetitionSession();
        screen = new Sonic2CompetitionScreen(session, mock(Sonic2CompetitionHost.class), null, mock(Rom.class));
        var selectSpecial = PlayerInputState.of(10, 10, 0, 0, true, true);
        session.updateMenu(LogicalInputSnapshot.ofPlayers(selectSpecial, PlayerInputState.neutral()), true);
        loop.setGameMode(screen.mode());
        assertEquals(new PresencePayload("OpenGGF - Sonic 2", "2P Special Stage 5"), activity());
        session.completeSpecialStage();
        loop.setGameMode(screen.mode());
        assertEquals("2P Special Stage 5 Results", activity().state());
        assertTrue(formatter.format(presence.capture(), true, false).state().isBlank());
    }
}
