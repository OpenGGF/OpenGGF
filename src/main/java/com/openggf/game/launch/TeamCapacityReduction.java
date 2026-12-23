package com.openggf.game.launch;

import com.openggf.configuration.ConfigurationInternalAccess;
import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRouting;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.save.SaveManager;
import com.openggf.game.save.SavePayloadReader;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SaveSlotSummary;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.session.WorldSession;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Finds where a team refused for its art limits was chosen, so the refusal page can trim it
 * there to the sidekicks that fit. The team comes from the session's save context (a save
 * slot or a Data Select team) or else from configuration (the hub's per-game launch team, or
 * the configured team for direct launches). Teams that a mod, recording or other session owns
 * cannot be edited by the player, so they get no offer.
 */
public final class TeamCapacityReduction {
    private static final Logger LOGGER = Logger.getLogger(TeamCapacityReduction.class.getName());

    /** Where a reduction is written. */
    public enum Source { CONFIGURED_TEAM, LAUNCH_PROFILE, SAVE_SLOT, EXTRA_TEAM, FIXED }

    /** Persists the reduced team at its source. */
    @FunctionalInterface
    public interface Apply {
        void run() throws IOException;
    }

    /**
     * @param fittingSidekicks leading sidekicks that fit every launch limit, or -1 when none does
     * @param apply            trims the team at its source, or null when it cannot be edited here
     */
    public record Offer(int fittingSidekicks, Source source, Apply apply) {
        public boolean reducible() {
            return apply != null;
        }
    }

    private TeamCapacityReduction() { }

    public static Offer resolve(SonicConfigurationService config, WorldSession world, String gameId,
                                int fittingSidekicks, SaveManager saves) {
        Objects.requireNonNull(config, "config");
        if (fittingSidekicks < 0) return fixed(fittingSidekicks);
        if (world != null && world.getGameModule() != null && GameModuleRouting.isStandalone(world.getGameModule())) {
            return fixed(fittingSidekicks);
        }
        SaveSessionContext save = world == null ? null : world.getSaveSessionContext();
        SelectedTeam team = save == null ? null : save.selectedTeam();
        if (team != null) {
            if (team.sidekicks().size() <= fittingSidekicks) return fixed(fittingSidekicks);
            Offer slot = saveSlot(save, team, fittingSidekicks, saves);
            if (slot != null) return slot;
            if (!custom(config)) {
                Offer extra = extraTeam(config, team, fittingSidekicks);
                if (extra != null) return extra;
            }
            // A session team that is not the configured one belongs to a mod, editor or recording.
            if (!team.equals(new SelectedTeam(ActiveGameplayTeamResolver.resolveMainCharacterCode(null, config),
                    configuredSidekicks(config)))) {
                return fixed(fittingSidekicks);
            }
        }
        return configured(config, gameId, fittingSidekicks);
    }

    private static Offer saveSlot(SaveSessionContext save, SelectedTeam team, int fit, SaveManager saves) {
        if (saves == null || save.activeSlot().isEmpty()) return null;
        int slot = save.activeSlot().getAsInt();
        SaveSlotSummary summary;
        try {
            summary = saves.readSlotSummary(save.gameCode(), slot);
        } catch (IOException failure) {
            LOGGER.warning("Could not read save slot " + slot + " to reduce its team: " + failure.getMessage());
            return null;
        }
        // A fresh slot has no payload yet; its team came from Data Select's team list.
        if (!summary.isLoadable() || !SavePayloadReader.readTeam(summary.payload()).equals(team)) return null;
        Map<String, Object> payload = new LinkedHashMap<>(summary.payload());
        payload.put("sidekicks", List.copyOf(team.sidekicks().subList(0, fit)));
        return new Offer(fit, Source.SAVE_SLOT, () -> saves.writeSlot(save.gameCode(), slot, payload));
    }

    private static Offer extraTeam(SonicConfigurationService config, SelectedTeam team, int fit) {
        SonicConfiguration key = SonicConfiguration.DATA_SELECT_EXTRA_PLAYER_COMBOS;
        if (config.hasSessionOverride(key)) return null;
        String raw = config.getString(key);
        if (raw == null || raw.isBlank()) return null;
        List<String> entries = new ArrayList<>(Arrays.asList(raw.split(";", -1)));
        for (int i = 0; i < entries.size(); i++) {
            List<String> codes = ActiveGameplayTeamResolver.parseConfiguredSidekicks(entries.get(i));
            if (codes.isEmpty() || !team.equals(new SelectedTeam(codes.getFirst(), codes.subList(1, codes.size())))) {
                continue;
            }
            entries.set(i, String.join(",", codes.subList(0, fit + 1)));
            String reduced = String.join(";", entries);
            return new Offer(fit, Source.EXTRA_TEAM,
                    () -> ConfigurationPersistence.apply(config, Map.of(key, reduced)));
        }
        return null;
    }

    private static Offer configured(SonicConfigurationService config, String gameId, int fit) {
        List<String> sidekicks = configuredSidekicks(config);
        if (sidekicks.size() <= fit) return fixed(fit);
        String reduced = String.join(",", sidekicks.subList(0, fit));
        SonicConfiguration team = SonicConfiguration.SIDEKICK_CHARACTER_CODE;
        SonicConfiguration donations = SonicConfiguration.CROSS_GAME_DONATIONS;
        String selected = config.getString(donations);
        String trimmed = null;
        if (custom(config)) {
            var roster = new ArrayList<String>();
            roster.add(ActiveGameplayTeamResolver.resolveMainCharacterCode(null, config));
            roster.addAll(sidekicks);
            try {
                var plan = DonationPlan.parse(com.openggf.game.GameId.fromCode(gameId), roster, selected);
                trimmed = plan.withMembers(plan.members().subList(0, fit + 1)).encode();
            } catch (IllegalArgumentException invalid) {
                return fixed(fit);
            }
        }
        final String choices = trimmed;
        if (!config.hasSessionOverride(team)) {
            if (choices != null && config.hasSessionOverride(donations)) return fixed(fit);
            return new Offer(fit, Source.CONFIGURED_TEAM, () -> ConfigurationPersistence.apply(config,
                    choices == null ? Map.of(team, reduced) : Map.of(team, reduced, donations, choices)));
        }
        // A session override belongs to whoever wrote it. Only the hub's launch profile is the
        // player's; recordings, mod scenes and Stageplay write the same keys without its claim.
        if (!(ConfigurationInternalAccess.sessionTeamOwner(config) instanceof LaunchProfileTeam owner)
                || !owner.entry().gameId.equalsIgnoreCase(gameId)) {
            return fixed(fit);
        }
        MasterTitleScreen.GameEntry entry = owner.entry();
        SonicConfiguration key = LaunchProfileStore.sidekickKey(entry);
        SonicConfiguration mainKey = LaunchProfileStore.mainCharacterKey(entry);
        String profile = config.getString(key);
        List<String> profileSidekicks = "none".equals(profile) ? List.of()
                : ActiveGameplayTeamResolver.parseConfiguredSidekicks(profile);
        // The persisted profile must still hold the launched team, main character included.
        if (config.hasSessionOverride(key) || config.hasSessionOverride(mainKey)
                || !owner.mainCharacter().equals(normalized(config.getString(mainKey)))
                || !profileSidekicks.equals(sidekicks)) {
            return fixed(fit);
        }
        var sourceKey = LaunchProfileStore.sourceKey(entry);
        var donationsKey = LaunchProfileStore.donationsKey(entry);
        if (config.hasSessionOverride(sourceKey) || config.hasSessionOverride(donationsKey)
                || DonationPlan.CUSTOM.equals(config.getString(sourceKey)) != (choices != null)
                || choices != null && !Objects.equals(selected, config.getString(donationsKey))) {
            return fixed(fit);
        }
        String saved = reduced.isEmpty() ? "none" : reduced;
        return new Offer(fit, Source.LAUNCH_PROFILE, () -> {
            ConfigurationPersistence.apply(config, choices == null ? Map.of(key, saved)
                    : Map.of(key, saved, donationsKey, choices));
            if (choices != null) config.setSessionOverride(donations, choices);
            config.setSessionOverride(team, reduced);
            ConfigurationInternalAccess.claimSessionTeam(config, owner);
        });
    }

    private static boolean custom(SonicConfigurationService config) {
        return DonationPlan.CUSTOM.equals(config.getString(SonicConfiguration.CROSS_GAME_SOURCE));
    }

    private static String normalized(String code) {
        return code == null ? "" : code.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static List<String> configuredSidekicks(SonicConfigurationService config) {
        return ActiveGameplayTeamResolver.parseConfiguredSidekicks(
                config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
    }

    private static Offer fixed(int fit) {
        return new Offer(fit, Source.FIXED, null);
    }
}
