package com.openggf.game.sonic3k;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.LevelEntryInitialization;

/**
 * Resolves S3K bootstrap behavior for a zone/act using runtime configuration.
 *
 * <p>Intro start positions are data-driven: add a new zone entry in
 * {@link #getIntroStartPosition(int, int)} to support its intro sequence.
 */
public final class Sonic3kBootstrapResolver {
    // ROM source of truth: sonic3k.asm:38214-38217 (Level_FromSavedGame override)
    // move.w #$40,(Player_1+x_pos).w / move.w #$420,(Player_1+y_pos).w
    private static final int[] AIZ1_INTRO_START_POS = new int[]{0x40, 0x420};
    private static final int[] LBZ1_INTRO_START_POS = new int[]{0x00B0, 0x0650};

    private Sonic3kBootstrapResolver() {
    }

    /** The activation bit alone does not identify a saved start. */
    static boolean hasSavedOrigin(int zone) {
        var level = GameServices.levelOrNull();
        if (level == null) return false;
        if (level.hasBigRingReturn()) return true;
        if (zone != Sonic3kZoneIds.ZONE_AIZ) return false;
        var checkpoint = level.getCheckpointState();
        return LevelEntryInitialization.isDeclaredReturnEntry(level)
                || (checkpoint != null && checkpoint.getLastCheckpointIndex() > 0);
    }

    /** Only the first visit plays the opening. A retry still starts beside the palm. */
    static boolean stageKnucklesIntro(int zone, int act) {
        return useKnucklesPalmStart(zone, act) && LevelEntryInitialization.isNewGame(GameServices.level());
    }

    /** Keep the mainland resources. INTRO would select the ocean and Tornado in AIZ1. */
    static boolean useKnucklesPalmStart(int zone, int act) {
        if (zone != Sonic3kZoneIds.ZONE_AIZ || act != 0) return false;
        var level = GameServices.levelOrNull();
        if (level == null || !LevelEntryInitialization.usesCampaignEntrance(level)
                || level.isBonusStageReturn() || hasSavedOrigin(zone)) return false;
        var config = GameServices.configuration();
        if (!config.getBoolean(SonicConfiguration.S3K_KNUCKLES_INTRO)
                || config.getBoolean(SonicConfiguration.S3K_SKIP_INTROS)
                || !GameplayRunRouting.currentPolicy().zoneIntros()) return false;

        var world = level.getWorldSession();
        if (!"knuckles".equalsIgnoreCase(ActiveGameplayTeamResolver.resolveMainCharacterCode(world, config))
                || !ActiveGameplayTeamResolver.resolveSidekicks(config).isEmpty()) return false;
        var rom = world.getDataSource().rom().orElse(null);
        return rom != null && !Sonic3kCartridgePolicy.isStandaloneSk(rom)
                && !Sonic3kCartridgePolicy.isStandaloneS3(rom)
                && !(GameServices.module().getZoneRegistry().zoneKey(zone) instanceof com.openggf.game.ZoneKey.Mod);
    }

    public static Sonic3kLoadBootstrap resolve(int zone, int act) {
        int[] introPos = getIntroStartPosition(zone, act);
        if (introPos == null) {
            return Sonic3kLoadBootstrap.NORMAL; // Zone has no intro
        }

        // LoadLevelLoadBlock (sonic3k.asm:9737-9746) selects AIZ1's post-intro
        // resources when Last_star_post_hit is set.
        // SpawnLevelMainSprites (sonic3k.asm:8143-8158) skips installing the plane intro.
        // A positioned return carries the same entry kind as a live reload.
        if (hasSavedOrigin(zone)) {
            return new Sonic3kLoadBootstrap(Sonic3kLoadBootstrap.Mode.SKIP_INTRO, null);
        }

        // Zone has an intro — check if we should skip it
        SonicConfigurationService config = GameServices.configuration();
        // A run whose policy starts acts without their intro takes the same skip-intros start.
        boolean skipIntros = config.getBoolean(SonicConfiguration.S3K_SKIP_INTROS)
                || !com.openggf.game.session.GameplayRunRouting.currentPolicy().zoneIntros();
        boolean nonSonicMain = !isSonicMain(config);

        if (skipIntros || (nonSonicMain && zone != Sonic3kZoneIds.ZONE_SOZ)) {
            return new Sonic3kLoadBootstrap(Sonic3kLoadBootstrap.Mode.SKIP_INTRO, null);
        }

        return new Sonic3kLoadBootstrap(Sonic3kLoadBootstrap.Mode.INTRO, introPos);
    }

    /** Per-zone intro start positions. Returns null if zone has no intro. */
    private static int[] getIntroStartPosition(int zone, int act) {
        if (zone == Sonic3kZoneIds.ZONE_AIZ && act == 0) return AIZ1_INTRO_START_POS.clone();
        if (zone == Sonic3kZoneIds.ZONE_LBZ && act == 0) return LBZ1_INTRO_START_POS.clone();
        // loc_695A: all player modes fall from the ordinary SOZ1 start.
        if (zone == Sonic3kZoneIds.ZONE_SOZ && act == 0) return new int[]{0xC0, 0x400};
        // Future zones: add entries here
        return null;
    }

    /** Native intro eligibility follows the registered movement archetype. */
    static boolean isSonicMain(SonicConfigurationService config) {
        String code = resolveActiveMainCharacter(config);
        if (code == null || code.isBlank() || "sonic".equalsIgnoreCase(code.trim())) return true;
        var world = SessionManager.getCurrentWorldSession();
        if (world == null) return false;
        try {
            return world.getPlayableCharacterRegistry().find(com.openggf.game.CharacterKey.parsePersisted(code))
                    .map(definition -> definition.behavesLike() == com.openggf.game.PlayerCharacter.SONIC_ALONE
                            || definition.behavesLike() == com.openggf.game.PlayerCharacter.SONIC_AND_TAILS)
                    .orElse(false);
        } catch (IllegalArgumentException invalidKey) {
            return false;
        }
    }

    private static String resolveActiveMainCharacter(SonicConfigurationService config) {
        var worldSession = SessionManager.getCurrentWorldSession();
        if (worldSession != null
                && worldSession.getSaveSessionContext() != null
                && worldSession.getSaveSessionContext().selectedTeam() != null) {
            return worldSession.getSaveSessionContext().selectedTeam().mainCharacter();
        }
        return config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
    }
}
