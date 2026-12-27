package com.openggf.game.modzone;

import com.openggf.game.GameModule;
import com.openggf.game.session.GameplayTeamBootstrap;

import java.util.Objects;

/** Internal authoring validation; portable settings cannot depend on process-wide donor configuration. */
public final class ModLevelSettingsValidation {
    private ModLevelSettingsValidation() { }

    public static void validate(GameModule module, ModLevelSettings settings) {
        validateCapabilities(module, settings);
        if (settings.team() != null) {
            GameplayTeamBootstrap.requireExactTeam(module.getPlayableCharacterRegistry(), settings.team());
        }
    }

    public static boolean supports(GameModule module, ModLevelSettings.Rule rule) {
        var rules=module.getPolicies().rules();
        return switch (rule) {
            case SPIN_DASH -> rules.playerCapability().spindashEnabled();
            case FLIGHT -> rules.playerCapability().tailsFlightEnabled();
            case GLIDE -> rules.playerCapability().glideAttacksEnabled();
            case SHIELD_MOVES -> rules.playerCapability().elementalShieldsEnabled();
            case SUPER -> rules.powerUp().superStarsFixedSlotIndex()>=0;
            default -> true;
        };
    }

    /** Registration may check exact keys later, after its own character contributions are resolved. */
    public static void validateCapabilities(GameModule module, ModLevelSettings settings) {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(settings, "settings");
        if (!settings.rules().isEmpty()) {
            if (!(module.getModLevelSettingsProvider() instanceof StockModLevelSettingsProvider))
                throw new ModLevelSettingsException(ModLevelSettingsException.Reason.RULES_UNSUPPORTED,
                        "This host does not support authored level rules");
            int weather=settings.value(ModLevelSettings.Rule.WEATHER);
            if (settings.value(ModLevelSettings.Rule.WIND)!=0 && weather!=1 && weather!=2)
                throw new ModLevelSettingsException(ModLevelSettingsException.Reason.WIND_REQUIRES_PRECIPITATION,
                        "Wind requires rain or snow");
            for (var rule : settings.rules().keySet())
                if (settings.value(rule)==2 && !supports(module,rule))
                    throw new ModLevelSettingsException(ModLevelSettingsException.Reason.RULE_UNSUPPORTED,
                            rule, "This host cannot enable " + rule);
        }
        // Unused environment settings retain the host's existing validation path.
        if (settings.background() != null || settings.waterHeight() != null)
            module.getModLevelSettingsProvider().validate(settings);
        if (settings.team() != null && !settings.team().sidekicks().isEmpty() && !module.supportsSidekick())
            throw new ModLevelSettingsException(ModLevelSettingsException.Reason.SIDEKICKS_UNSUPPORTED,
                    "This host does not support required sidekicks in authored level settings");
    }
}
