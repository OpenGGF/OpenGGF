package com.openggf.game.launch;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.MasterTitleScreen;

import java.util.Objects;

public class LaunchProfileApplier {
    private final SonicConfigurationService configService;

    public LaunchProfileApplier(SonicConfigurationService configService) {
        this.configService = Objects.requireNonNull(configService, "configService");
    }

    public void apply(LaunchProfile profile, MasterTitleScreen.GameEntry entry) {
        Objects.requireNonNull(profile, "profile");
        LaunchProfile sanitized = profile.sanitizedFor(Objects.requireNonNull(entry, "entry"));
        applySanitized(sanitized, entry);
    }

    public void apply(LaunchProfile profile, MasterTitleScreen.GameEntry entry,
            LaunchProfileStore profileStore) {
        Objects.requireNonNull(profileStore, "profileStore");
        LaunchProfile sanitized = profileStore.sanitize(
                Objects.requireNonNull(profile, "profile"),
                Objects.requireNonNull(entry, "entry"));
        applySanitized(sanitized, entry);
    }

    private void applySanitized(LaunchProfile sanitized, MasterTitleScreen.GameEntry entry) {
        // Default follows the all-games value: prepareExit cleared earlier session overrides.
        if (!sanitized.rewind().isDefault()) {
            configService.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED,
                    sanitized.rewind() == LaunchToggle.ON);
            if (sanitized.rewind() == LaunchToggle.ON
                    && "off".equals(configService.getString(SonicConfiguration.REWIND_BUDGET_SCOPE)))
                configService.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "act");
        }
        configService.setSessionOverride(SonicConfiguration.CROSS_GAME_DONATIONS,
                sanitized.donations() == null ? "" : sanitized.donations().encode());
        if ("off".equals(sanitized.crossGameSource())) {
            configService.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, false);
            configService.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE,
                    configService.getDefaultValue(SonicConfiguration.CROSS_GAME_SOURCE));
        } else {
            configService.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
            configService.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, sanitized.crossGameSource());
        }
        if (!sanitized.debugTools().isDefault()) {
            configService.setSessionOverride(SonicConfiguration.DEBUG_VIEW_ENABLED,
                    sanitized.debugTools() == LaunchToggle.ON);
        }
        if (!sanitized.teamChosenOnSaveScreen(entry)) {
            configService.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, sanitized.mainCharacter());
            configService.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                    "none".equals(sanitized.sidekick()) ? "" : sanitized.sidekick());
            com.openggf.configuration.ConfigurationInternalAccess.claimSessionTeam(configService,
                    new LaunchProfileTeam(entry, sanitized.mainCharacter()));
        }
        if (!"global".equals(sanitized.aspect())) {
            configService.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, sanitized.aspect());
        }
        if (entry == MasterTitleScreen.GameEntry.SONIC_3K) {
            // Keep the running selections when Game Setup is edited during a suspension.
            configService.setSessionOverride(SonicConfiguration.S3K_USE_SONIC_3_MUSIC, sanitized.sonic3Music());
            configService.setSessionOverride(SonicConfiguration.S3K_KNUCKLES_INTRO, sanitized.knucklesIntro());
        }
    }
}
