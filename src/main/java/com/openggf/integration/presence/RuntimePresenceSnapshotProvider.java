package com.openggf.integration.presence;

import com.openggf.GameLoop;
import com.openggf.ModPresence;
import com.openggf.NativeMenuPresentationAccess;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.BonusStageType;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRouting;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelState;
import com.openggf.game.StageVisit;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.level.LevelManager;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class RuntimePresenceSnapshotProvider implements PresenceSnapshotProvider {
    private final GameLoop gameLoop;
    private final SonicConfigurationService configService;

    public RuntimePresenceSnapshotProvider(GameLoop gameLoop,
                                           SonicConfigurationService configService) {
        this.gameLoop = Objects.requireNonNull(gameLoop, "gameLoop");
        this.configService = Objects.requireNonNull(configService, "configService");
    }

    @Override
    public PresenceSnapshot capture() {
        GameMode mode = gameLoop.getCurrentGameMode();
        NativeMenuScreen.StageDisplay nativeStage = nativeStage(mode);
        if (nativeStage == null && !isGameplayMode(mode)) {
            return PresenceSnapshot.menu(menuName(mode), menuGameName(mode));
        }

        WorldSession world = SessionManager.getCurrentWorldSession();
        if (world == null || world.getGameModule() == null) {
            return PresenceSnapshot.menu();
        }

        if (nativeStage != null) {
            return PresenceSnapshot.stage(gameName(mode, world, null), nativeStage.stage(), nativeStage.teamName());
        }
        String teamName = displayTeamName();
        if (mode == GameMode.SPECIAL_STAGE || mode == GameMode.SPECIAL_STAGE_RESULTS) {
            return PresenceSnapshot.stage(gameName(mode, world, null), specialStageName(mode), teamName);
        }
        if (mode == GameMode.BONUS_STAGE
                || (mode == GameMode.TITLE_CARD && gameLoop.isEnteringRecordedBonusStage())) {
            return PresenceSnapshot.stage(gameName(mode, world, null), bonusStageName(), teamName);
        }

        var zones = world.getGameModule().getZoneRegistry();
        String gameName = gameName(mode, world, zones);
        String zoneName = zones.getZoneName(world.getCurrentZone());
        int actNumber = world.getApparentAct() + 1;
        LevelState levelState = resolveLevelState();
        String displayTime = levelState != null ? levelState.getDisplayTime() : null;
        long timerFrames = levelState != null ? levelState.getTimerFrames() : 0L;

        return PresenceSnapshot.gameplay(gameName, zoneName, actNumber, teamName,
                displayTime, timerFrames);
    }

    private NativeMenuScreen.StageDisplay nativeStage(GameMode mode) {
        // A native screen can own a stage across several loop modes, including its results.
        return switch (mode) {
            case SPECIAL_STAGE, BLUE_SPHERES, COMPETITION, COMPETITION_RESULTS -> {
                var screen = NativeMenuPresentationAccess.screen(gameLoop);
                yield screen == null ? null : screen.stageDisplay();
            }
            default -> null;
        };
    }

    private StageVisit specialStageName(GameMode mode) {
        // A retry can skip collected emeralds. The recording cursor may differ from
        // the stage played, and the provider resets before the results screen opens.
        boolean results = mode == GameMode.SPECIAL_STAGE_RESULTS;
        int index;
        if (results) {
            index = gameLoop.getSpecialStageResultsIndex();
        } else {
            var provider = gameLoop.getActiveSpecialStageProvider();
            index = provider != null && provider.isInitialized() ? provider.getCurrentStage() : -1;
        }
        return StageVisit.special(index < 0 ? null : index + 1,
                gameLoop.getSpecialStageRewardKind() == EmeraldRewardKind.SUPER_EMERALD, results);
    }

    private static StageVisit bonusStageName() {
        var provider = GameServices.bonusStageOrNull();
        return StageVisit.bonus(provider == null ? BonusStageType.NONE : provider.getActiveType());
    }

    private static boolean isGameplayMode(GameMode mode) {
        return mode == GameMode.LEVEL
                || mode == GameMode.TITLE_CARD
                || mode == GameMode.SPECIAL_STAGE
                || mode == GameMode.SPECIAL_STAGE_RESULTS
                || mode == GameMode.BONUS_STAGE
                || mode == GameMode.CREDITS_DEMO;
    }

    private static PresenceMenu menuName(GameMode mode) {
        return switch (mode) {
            case MASTER_TITLE_SCREEN -> PresenceMenu.MASTER_TITLE;
            case TITLE_SCREEN -> PresenceMenu.TITLE_SCREEN;
            case LEVEL_SELECT -> PresenceMenu.LEVEL_SELECT;
            case DATA_SELECT -> PresenceMenu.DATA_SELECT;
            case BLUE_SPHERES -> PresenceMenu.BLUE_SPHERES;
            case MOD_SCENE -> PresenceMenu.MOD_SCENE;
            case LEGAL_DISCLAIMER -> PresenceMenu.LEGAL_DISCLAIMER;
            case EDITOR -> PresenceMenu.EDITOR;
            case CREDITS_TEXT -> PresenceMenu.CREDITS;
            case TRY_AGAIN_END -> PresenceMenu.TRY_AGAIN;
            case ENDING_CUTSCENE -> PresenceMenu.ENDING;
            default -> null;
        };
    }

    private String gameName(GameMode mode, WorldSession world, com.openggf.game.ZoneRegistry zones) {
        String mod = ModPresence.name(gameLoop, mode, world, zones);
        return mod != null ? mod : displayGameName(world.getGameModule());
    }

    private String menuGameName(GameMode mode) {
        if (mode == GameMode.MASTER_TITLE_SCREEN || mode == GameMode.LEGAL_DISCLAIMER) {
            return null;
        }
        String mod = ModPresence.name(gameLoop, mode, SessionManager.getCurrentWorldSession(), null);
        if (mod != null) return mod;
        GameModule module = GameServices.currentOrBootstrapGameModule();
        return module != null ? displayGameName(module) : null;
    }

    private static String displayGameName(GameModule module) {
        return GameModuleRouting.presenceDisplayName(module);
    }

    private String displayTeamName() {
        String main = ActiveGameplayTeamResolver.resolveMainCharacterCode(configService);
        List<String> sidekicks = ActiveGameplayTeamResolver.resolveSidekicks(configService);
        if (sidekicks.isEmpty()) {
            return displayCharacterName(main);
        }
        StringBuilder builder = new StringBuilder(displayCharacterName(main));
        for (String sidekick : sidekicks) {
            builder.append(" & ").append(displayCharacterName(sidekick));
        }
        return builder.toString();
    }

    private static String displayCharacterName(String code) {
        if (code == null || code.isBlank()) {
            return "Sonic";
        }
        String lower = code.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "tails" -> "Tails";
            case "knuckles" -> "Knuckles";
            default -> "Sonic";
        };
    }

    private static LevelState resolveLevelState() {
        LevelManager level = GameServices.levelOrNull();
        return level != null ? level.getLevelGamestate() : null;
    }
}
