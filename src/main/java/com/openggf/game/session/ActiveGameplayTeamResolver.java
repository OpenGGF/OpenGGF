package com.openggf.game.session;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterKey;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameModule;
import com.openggf.game.PlayerCharacter;

import java.util.List;

/**
 * Resolves the active gameplay team independently from persistent config.
 * <p>
 * Donated Data Select launches keep the chosen team in the current
 * {@link com.openggf.game.save.SaveSessionContext}; gameplay systems should
 * prefer that session-owned team over {@link SonicConfiguration#MAIN_CHARACTER_CODE},
 * which remains the user's default preference for non-session startup.
 */
public final class ActiveGameplayTeamResolver {

    private ActiveGameplayTeamResolver() {
    }

    /**
     * Returns the active main character for the current gameplay/editor world session.
     * Falls back to the configured default when no session-owned team is active.
     */
    public static String resolveMainCharacterCode(SonicConfigurationService configService) {
        return resolveMainCharacterCode(SessionManager.getCurrentWorldSession(), configService);
    }

    /** Explicit-world counterpart for work owned by a bound load/context rather than the current session. */
    public static String resolveMainCharacterCode(WorldSession worldSession, SonicConfigurationService configService) {
        if (worldSession != null
                && worldSession.getSaveSessionContext() != null
                && worldSession.getSaveSessionContext().selectedTeam() != null) {
            return worldSession.getSaveSessionContext().selectedTeam().mainCharacter();
        }

        if (configService == null) {
            return "sonic";
        }
        String configured = configService.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
        if (configured == null || configured.isBlank()) {
            return "sonic";
        }
        return configured;
    }

    /**
     * Returns the {@link PlayerCharacter} for the current gameplay session.
     * Checks session-owned team first (Data Select), falls back to config.
     */
    public static PlayerCharacter resolvePlayerCharacter(SonicConfigurationService configService) {
        String mainCode = resolveMainCharacterCode(configService);
        if ("knuckles".equalsIgnoreCase(mainCode)) {
            return PlayerCharacter.KNUCKLES;
        }
        if ("tails".equalsIgnoreCase(mainCode)) {
            return PlayerCharacter.TAILS_ALONE;
        }
        if (!"sonic".equalsIgnoreCase(mainCode)) {
            PlayerCharacter modArchetype = resolveModArchetype(mainCode);
            if (modArchetype != null) {
                if (modArchetype == PlayerCharacter.SONIC_ALONE && !requestedSidekicks(configService).isEmpty()) {
                    throw new IllegalArgumentException(
                            "SONIC_ALONE mod main cannot be configured with sidekicks: " + mainCode);
                }
                return modArchetype == PlayerCharacter.SONIC_AND_TAILS && resolveSidekicks(configService).isEmpty()
                        ? PlayerCharacter.SONIC_ALONE : modArchetype;
            }
        }
        // Sonic — check sidekick to distinguish SONIC_ALONE vs SONIC_AND_TAILS
        List<String> sidekicks = resolveSidekicks(configService);
        if (sidekicks.isEmpty()) {
            return PlayerCharacter.SONIC_ALONE;
        }
        return PlayerCharacter.SONIC_AND_TAILS;
    }

    private static PlayerCharacter resolveModArchetype(String mainCode) {
        CharacterKey key;
        try {
            key = CharacterKey.parsePersisted(mainCode);
        } catch (IllegalArgumentException invalidKey) {
            return null;
        }
        if (key.isBuiltin()) {
            return null;
        }
        WorldSession worldSession = SessionManager.getCurrentWorldSession();
        if (worldSession == null) {
            return null;
        }
        return worldSession.getPlayableCharacterRegistry().find(key)
                .map(definition -> definition.behavesLike())
                .orElse(null);
    }

    /**
     * Returns the sidekick list for the current gameplay session.
     * Checks session-owned team first (Data Select), falls back to config.
     */
    public static List<String> resolveSidekicks(SonicConfigurationService configService) {
        var world = SessionManager.getCurrentWorldSession();
        return resolveSidekicks(world, world == null ? null : world.resolvedGameModule(), configService);
    }

    /** The original team is needed for donor admission and the solo-only creator contract. */
    public static List<String> requestedSidekicks(SonicConfigurationService configService) {
        return resolveSidekicks(SessionManager.getCurrentWorldSession(), null, configService);
    }

    /** Use the resolved module passed to bootstrap, including its launch-specific patches. */
    static List<String> resolveSidekicks(GameModule module, SonicConfigurationService configService) {
        return resolveSidekicks(SessionManager.getCurrentWorldSession(), module, configService);
    }

    private static List<String> resolveSidekicks(WorldSession worldSession, GameModule module,
                                                 SonicConfigurationService configService) {
        // Data Select and exact launches already resolved their team.
        if (worldSession != null
                && worldSession.getSaveSessionContext() != null
                && worldSession.getSaveSessionContext().selectedTeam() != null) {
            return List.copyOf(worldSession.getSaveSessionContext().selectedTeam().sidekicks());
        }
        if (configService == null) {
            return List.of();
        }
        String sidekickCode = configService.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
        var requested = parseConfiguredSidekicks(sidekickCode);
        if (module == null || requested.isEmpty()) return requested;
        // The common sprite registry has factories even for built-ins whose
        // art is absent from this game. Check the resolved host and live donor.
        var host = module.getDonorCapabilities();
        if (host == null) return requested;
        var available = requested.stream()
                .filter(code -> CrossGameFeatureInternalAccess.supportsConfiguredSidekick(host, code))
                .toList();
        // LaunchProfile.sanitizedFor retains valid companions in order and
        // falls back to the stock follower for a lone unavailable selection.
        if (requested.size() == 1 && available.isEmpty() && host.hasSidekick()
                && host.getPlayableCharacters().contains(PlayerCharacter.TAILS_ALONE)) {
            return List.of(CharacterKey.TAILS.persisted());
        }
        return available;
    }

    /**
     * Parses the comma-separated sidekick configuration used by gameplay startup.
     */
    public static List<String> parseConfiguredSidekicks(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
