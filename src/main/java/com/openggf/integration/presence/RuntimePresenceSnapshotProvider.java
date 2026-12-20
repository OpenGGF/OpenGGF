package com.openggf.integration.presence;

import com.openggf.GameLoop;
import com.openggf.NativeMenuPresentationAccess;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.BonusStageType;
import com.openggf.game.EmeraldRewardKind;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRouting;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelState;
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

        String gameName = displayGameName(world.getGameModule());
        if (nativeStage != null) {
            return PresenceSnapshot.stage(gameName, nativeStage.name(), nativeStage.teamName());
        }
        String teamName = displayTeamName();
        if (mode == GameMode.SPECIAL_STAGE || mode == GameMode.SPECIAL_STAGE_RESULTS) {
            return PresenceSnapshot.stage(gameName, specialStageName(mode), teamName);
        }
        if (mode == GameMode.BONUS_STAGE
                || (mode == GameMode.TITLE_CARD && gameLoop.isEnteringRecordedBonusStage())) {
            return PresenceSnapshot.stage(gameName, bonusStageName(), teamName);
        }

        String zoneName = world.getGameModule().getZoneRegistry()
                .getZoneName(world.getCurrentZone());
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

    private String specialStageName(GameMode mode) {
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
        String name = index < 0 ? "Special Stage" : "Special Stage " + (index + 1);
        if (gameLoop.getSpecialStageRewardKind() == EmeraldRewardKind.SUPER_EMERALD) {
            name += " (Super Emerald)";
        }
        return results ? name + " Results" : name;
    }

    private static String bonusStageName() {
        var provider = GameServices.bonusStageOrNull();
        BonusStageType type = provider == null ? BonusStageType.NONE : provider.getActiveType();
        return switch (type) {
            case GUMBALL -> "Bonus Stage (Gumball Machine)";
            case GLOWING_SPHERE -> "Bonus Stage (Glowing Spheres)";
            case SLOT_MACHINE -> "Bonus Stage (Slot Machine)";
            case null, default -> "Bonus Stage";
        };
    }

    private static boolean isGameplayMode(GameMode mode) {
        return mode == GameMode.LEVEL
                || mode == GameMode.TITLE_CARD
                || mode == GameMode.SPECIAL_STAGE
                || mode == GameMode.SPECIAL_STAGE_RESULTS
                || mode == GameMode.BONUS_STAGE
                || mode == GameMode.CREDITS_DEMO;
    }

    private static String menuName(GameMode mode) {
        return switch (mode) {
            case MASTER_TITLE_SCREEN -> "Master Title";
            case TITLE_SCREEN -> "Title Screen";
            case LEVEL_SELECT -> "Level Select";
            case DATA_SELECT -> "Data Select";
            case BLUE_SPHERES -> "Blue Spheres";
            case MOD_SCENE -> "Playing a Mod";
            case LEGAL_DISCLAIMER -> "Legal Disclaimer";
            case EDITOR -> "Level Editor";
            case CREDITS_TEXT -> "Credits";
            case TRY_AGAIN_END -> "Try Again";
            case ENDING_CUTSCENE -> "Ending";
            default -> null;
        };
    }

    private static String menuGameName(GameMode mode) {
        if (mode == GameMode.MASTER_TITLE_SCREEN || mode == GameMode.LEGAL_DISCLAIMER) {
            return null;
        }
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
