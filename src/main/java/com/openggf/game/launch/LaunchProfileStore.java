package com.openggf.game.launch;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterKey;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.MasterTitleEntry;
import com.openggf.game.patch.ModuleResolutionService;
import com.openggf.game.patch.ResolutionContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;

public class LaunchProfileStore {
    private static final Logger LOGGER = Logger.getLogger(LaunchProfileStore.class.getName());

    private final SonicConfigurationService configService;
    private final Map<MasterTitleScreen.GameEntry, List<String>> patchMainCharacters;
    private final Map<MasterTitleScreen.GameEntry, com.openggf.game.PlayableCharacterRegistry>
            patchCharacterRegistries;

    public LaunchProfileStore(SonicConfigurationService configService) {
        this.configService = Objects.requireNonNull(configService, "configService");
        this.patchMainCharacters = emptyAvailability();
        this.patchCharacterRegistries = emptyRegistries();
    }

    public LaunchProfileStore(SonicConfigurationService configService,
            ModuleResolutionService resolutionService, ResolutionContext resolutionContext) {
        this.configService = Objects.requireNonNull(configService, "configService");
        Objects.requireNonNull(resolutionService, "resolutionService");
        Objects.requireNonNull(resolutionContext, "resolutionContext");
        AvailabilitySnapshot snapshot = snapshotAvailability(resolutionService, resolutionContext);
        this.patchMainCharacters = snapshot.characters();
        this.patchCharacterRegistries = snapshot.registries();
    }

    public LaunchProfileStore(SonicConfigurationService configService,
            ModuleResolutionService resolutionService,
            ModuleResolutionService.PreparedLaunch preparedLaunch) {
        this.configService = Objects.requireNonNull(configService, "configService");
        Objects.requireNonNull(resolutionService, "resolutionService");
        Objects.requireNonNull(preparedLaunch, "preparedLaunch");
        List<String> gameIds = java.util.Arrays.stream(MasterTitleScreen.GameEntry.values())
                .map(LaunchProfile::gameId).toList();
        Map<String, ModuleResolutionService.MainCharacterAvailability> snapshot =
                resolutionService.snapshotMainCharacterAvailability(preparedLaunch, gameIds);
        EnumMap<MasterTitleScreen.GameEntry, List<String>> characters =
                new EnumMap<>(MasterTitleScreen.GameEntry.class);
        EnumMap<MasterTitleScreen.GameEntry, com.openggf.game.PlayableCharacterRegistry> registries =
                new EnumMap<>(MasterTitleScreen.GameEntry.class);
        for (MasterTitleScreen.GameEntry entry : MasterTitleScreen.GameEntry.values()) {
            ModuleResolutionService.MainCharacterAvailability available = snapshot.get(
                    LaunchProfile.gameId(entry));
            characters.put(entry, available == null ? List.of() : available.characters());
            registries.put(entry, available == null
                    ? com.openggf.game.PlayableCharacterRegistry.empty() : available.registry());
        }
        this.patchMainCharacters = Map.copyOf(characters);
        this.patchCharacterRegistries = Map.copyOf(registries);
    }

    private static AvailabilitySnapshot snapshotAvailability(
            ModuleResolutionService resolutionService, ResolutionContext resolutionContext) {
        AvailabilitySnapshot snapshot;
        int failuresBefore;
        do {
            failuresBefore = resolutionContext.failedOwners().size();
            snapshot = queryAvailability(resolutionService, resolutionContext);
        } while (resolutionContext.failedOwners().size() != failuresBefore);
        return snapshot;
    }

    private static AvailabilitySnapshot queryAvailability(
            ModuleResolutionService resolutionService, ResolutionContext resolutionContext) {
        EnumMap<MasterTitleScreen.GameEntry, List<String>> availability =
                new EnumMap<>(MasterTitleScreen.GameEntry.class);
        EnumMap<MasterTitleScreen.GameEntry, com.openggf.game.PlayableCharacterRegistry> registries =
                new EnumMap<>(MasterTitleScreen.GameEntry.class);
        for (MasterTitleScreen.GameEntry entry : MasterTitleScreen.GameEntry.values()) {
            availability.put(entry, List.copyOf(resolutionService.availableMainCharacters(
                    resolutionContext, LaunchProfile.gameId(entry))));
            registries.put(entry, resolutionService.availableMainCharacterRegistry(
                    resolutionContext, LaunchProfile.gameId(entry)));
        }
        return new AvailabilitySnapshot(Map.copyOf(availability), Map.copyOf(registries));
    }


    /** Saved choice for a fresh launch or the hub's independent title preview. */
    public static boolean usesSonic3Music(String gameId, SonicConfigurationService config) {
        return MasterTitleScreen.GameEntry.SONIC_3K.gameId.equals(gameId)
                && "s3".equals(config.getString(SonicConfiguration.LAUNCH_S3K_SOUNDTRACK));
    }

    /** Use only the host choices the card can run, without persisting the reduced team. */
    public LaunchProfile loadForCard(MasterTitleScreen.GameEntry entry, MasterTitleEntry.ModGame card) {
        if (!card.hostLeaders().isEmpty()) {
            LaunchProfile host = load(entry);
            if (card.hostLeaders().contains(host.mainCharacter()) && !host.teamChosenOnSaveScreen(entry)) {
                return host.withSidekicks("none");
            }
        }
        return LaunchProfile.stockFor(entry).withSidekicks("none");
    }

    public LaunchProfile load(MasterTitleScreen.GameEntry entry) {
        Keys keys = keysFor(entry);
        String crossGameSource = configService.getString(keys.crossGameSource());
        if (LaunchProfile.gameId(entry).equals(crossGameSource)) {
            LOGGER.warning("Invalid launch profile donor for " + entry.gameId + ": " + crossGameSource
                    + "; replacing with off.");
            crossGameSource = "off";
        }
        var profile = new LaunchProfile(
                LaunchToggle.parse(configService.getString(keys.rewind())),
                crossGameSource,
                LaunchToggle.parse(configService.getString(keys.debugTools())),
                configService.getString(keys.aspect()),
                configService.getString(keys.mainCharacter()),
                configService.getString(keys.sidekick()),
                usesSonic3Music(entry.gameId, configService),
                entry == MasterTitleScreen.GameEntry.SONIC_3K
                        && configService.getBoolean(SonicConfiguration.LAUNCH_S3K_KNUCKLES_INTRO));
        if (DonationPlan.CUSTOM.equals(crossGameSource)) {
            try {
                profile = profile.withDonations(DonationPlan.parse(com.openggf.game.GameId.fromCode(entry.gameId),
                        profile.teamCodes(), configService.getString(keys.donations())));
            } catch (IllegalArgumentException invalid) {
                LOGGER.warning("Invalid custom team for " + entry.gameId + ": " + invalid.getMessage());
            }
        }
        return sanitize(profile, entry);
    }

    /**
     * Atomically saves a sanitized profile, then publishes it to configuration readers.
     * @throws UncheckedIOException if persistence fails; live preferences remain unchanged
     */
    public void save(MasterTitleScreen.GameEntry entry, LaunchProfile profile) {
        Objects.requireNonNull(profile, "profile");
        Keys keys = keysFor(entry);
        LaunchProfile sanitized = sanitize(profile, entry);
        Map<SonicConfiguration, Object> values = new EnumMap<>(SonicConfiguration.class);
        values.put(keys.rewind(), sanitized.rewind().persisted());
        values.put(keys.crossGameSource(), sanitized.crossGameSource());
        values.put(keys.donations(), sanitized.donations() == null ? "" : sanitized.donations().encode());
        values.put(keys.debugTools(), sanitized.debugTools().persisted());
        values.put(keys.aspect(), sanitized.aspect());
        values.put(keys.mainCharacter(), sanitized.mainCharacter());
        values.put(keys.sidekick(), sanitized.sidekick());
        if (entry == MasterTitleScreen.GameEntry.SONIC_3K) {
            values.put(SonicConfiguration.LAUNCH_S3K_SOUNDTRACK, sanitized.sonic3Music() ? "s3" : "s3k");
            values.put(SonicConfiguration.LAUNCH_S3K_KNUCKLES_INTRO, sanitized.knucklesIntro());
        }
        try {
            ConfigurationPersistence.apply(configService, values);
        } catch (IOException e) {
            throw new UncheckedIOException("Unable to save launch profile for " + entry.gameId, e);
        }
    }

    public LaunchProfile sanitize(LaunchProfile profile, MasterTitleScreen.GameEntry entry) {
        var result = Objects.requireNonNull(profile, "profile")
                .sanitizedFor(entry, patchMainCharacters(entry));
        // Changing the leader can leave followers from the previous team.
        if (!result.sidekickCodes().isEmpty() && result.mainCharacter().contains(":")) {
            var leader = CharacterKey.parsePersisted(result.mainCharacter());
            var definition = patchCharacterRegistries.getOrDefault(entry,
                    com.openggf.game.PlayableCharacterRegistry.empty()).find(leader);
            if (definition.isPresent()
                    && definition.get().behavesLike() == com.openggf.game.PlayerCharacter.SONIC_ALONE) {
                return result.withSidekicks("none");
            }
        }
        return result;
    }

    public LaunchProfile withNext(LaunchProfile profile, LaunchProfile.Row row,
            MasterTitleScreen.GameEntry entry) {
        return applyDefaultTeam(profile, Objects.requireNonNull(profile, "profile")
                .withNext(row, entry, patchMainCharacters(entry)), row, entry);
    }

    public LaunchProfile withPrevious(LaunchProfile profile, LaunchProfile.Row row,
            MasterTitleScreen.GameEntry entry) {
        return applyDefaultTeam(profile, Objects.requireNonNull(profile, "profile")
                .withPrevious(row, entry, patchMainCharacters(entry)), row, entry);
    }

    private LaunchProfile applyDefaultTeam(LaunchProfile before, LaunchProfile after,
            LaunchProfile.Row row, MasterTitleScreen.GameEntry entry) {
        if (row != LaunchProfile.Row.MAIN_CHARACTER || before.mainCharacter().equals(after.mainCharacter())) return after;
        var sidekick = defaultSidekick(entry, CharacterKey.parsePersisted(after.mainCharacter()));
        return sidekick == null ? after : sanitize(after.withSidekicks(sidekick.persisted()), entry);
    }

    public CharacterKey defaultSidekick(MasterTitleScreen.GameEntry entry, CharacterKey character) {
        return patchCharacterRegistries.getOrDefault(entry, com.openggf.game.PlayableCharacterRegistry.empty())
                .find(character).map(com.openggf.game.CharacterDefinition::defaultSidekick)
                .filter(key -> patchMainCharacters(entry).contains(key.persisted())).orElse(null);
    }

    public boolean isNonStandard(LaunchProfile profile, LaunchProfile.Row row,
            MasterTitleScreen.GameEntry entry) {
        return Objects.requireNonNull(profile, "profile")
                .isNonStandard(row, entry, patchMainCharacters(entry));
    }

    public boolean isCharacterPairStandard(LaunchProfile profile,
            MasterTitleScreen.GameEntry entry) {
        return Objects.requireNonNull(profile, "profile")
                .isCharacterPairStandard(entry, patchMainCharacters(entry));
    }

    /** Donated built-ins and available creator characters. Only a leader can activate a host patch. */
    public List<String> teamChoices(MasterTitleScreen.GameEntry entry) {
        var choices = new java.util.ArrayList<>(DonationPlan.stockCharacters(com.openggf.game.GameId.S3K));
        patchMainCharacters(entry).stream().filter(code -> code.contains(":")).forEach(choices::add);
        return List.copyOf(choices);
    }

    public boolean nativeMainAvailable(MasterTitleScreen.GameEntry entry, String character) {
        return patchMainCharacters(entry).contains(character);
    }

    public List<String> sidekickChoices(LaunchProfile profile, MasterTitleScreen.GameEntry entry) {
        return profile.sidekickValues(entry, patchMainCharacters(entry)).stream()
                .filter(code -> !"none".equals(code)).toList();
    }

    public String characterName(String code, MasterTitleScreen.GameEntry entry) {
        return LaunchProfile.characterLabel(code, patchCharacterRegistries.getOrDefault(entry,
                com.openggf.game.PlayableCharacterRegistry.empty()));
    }

    public String displayValue(LaunchProfile profile, LaunchProfile.Row row,
                               MasterTitleScreen.GameEntry entry) {
        return Objects.requireNonNull(profile, "profile").displayValue(row, entry,
                patchCharacterRegistries.getOrDefault(entry,
                        com.openggf.game.PlayableCharacterRegistry.empty()));
    }

    private List<String> patchMainCharacters(MasterTitleScreen.GameEntry entry) {
        Objects.requireNonNull(entry, "entry");
        return patchMainCharacters.getOrDefault(entry, List.of());
    }

    private static Map<MasterTitleScreen.GameEntry, List<String>> emptyAvailability() {
        EnumMap<MasterTitleScreen.GameEntry, List<String>> availability =
                new EnumMap<>(MasterTitleScreen.GameEntry.class);
        for (MasterTitleScreen.GameEntry entry : MasterTitleScreen.GameEntry.values()) {
            availability.put(entry, List.of());
        }
        return Map.copyOf(availability);
    }

    private static Map<MasterTitleScreen.GameEntry, com.openggf.game.PlayableCharacterRegistry>
    emptyRegistries() {
        EnumMap<MasterTitleScreen.GameEntry, com.openggf.game.PlayableCharacterRegistry> registries =
                new EnumMap<>(MasterTitleScreen.GameEntry.class);
        for (MasterTitleScreen.GameEntry entry : MasterTitleScreen.GameEntry.values()) {
            registries.put(entry, com.openggf.game.PlayableCharacterRegistry.empty());
        }
        return Map.copyOf(registries);
    }

    private record AvailabilitySnapshot(
            Map<MasterTitleScreen.GameEntry, List<String>> characters,
            Map<MasterTitleScreen.GameEntry, com.openggf.game.PlayableCharacterRegistry> registries) {
    }

    /** The persisted per-game sidekick team that a hub launch applies as a session override. */
    public static SonicConfiguration sidekickKey(MasterTitleScreen.GameEntry entry) {
        return keysFor(entry).sidekick();
    }

    /** The persisted per-game main character that a hub launch applies as a session override. */
    public static SonicConfiguration mainCharacterKey(MasterTitleScreen.GameEntry entry) {
        return keysFor(entry).mainCharacter();
    }

    static SonicConfiguration sourceKey(MasterTitleScreen.GameEntry entry) {
        return keysFor(entry).crossGameSource();
    }

    static SonicConfiguration donationsKey(MasterTitleScreen.GameEntry entry) {
        return keysFor(entry).donations();
    }

    private static Keys keysFor(MasterTitleScreen.GameEntry entry) {
        Objects.requireNonNull(entry, "entry");
        return switch (entry) {
            case SONIC_1 -> new Keys(
                    SonicConfiguration.LAUNCH_S1_REWIND,
                    SonicConfiguration.LAUNCH_S1_CROSS_GAME_SOURCE,
                    SonicConfiguration.LAUNCH_S1_DONATIONS,
                    SonicConfiguration.LAUNCH_S1_DEBUG_TOOLS,
                    SonicConfiguration.LAUNCH_S1_ASPECT,
                    SonicConfiguration.LAUNCH_S1_MAIN_CHARACTER,
                    SonicConfiguration.LAUNCH_S1_SIDEKICK);
            case SONIC_2 -> new Keys(
                    SonicConfiguration.LAUNCH_S2_REWIND,
                    SonicConfiguration.LAUNCH_S2_CROSS_GAME_SOURCE,
                    SonicConfiguration.LAUNCH_S2_DONATIONS,
                    SonicConfiguration.LAUNCH_S2_DEBUG_TOOLS,
                    SonicConfiguration.LAUNCH_S2_ASPECT,
                    SonicConfiguration.LAUNCH_S2_MAIN_CHARACTER,
                    SonicConfiguration.LAUNCH_S2_SIDEKICK);
            case SONIC_CD -> new Keys(
                    SonicConfiguration.LAUNCH_CD_REWIND, SonicConfiguration.LAUNCH_CD_CROSS_GAME_SOURCE,
                    SonicConfiguration.LAUNCH_CD_DONATIONS,
                    SonicConfiguration.LAUNCH_CD_DEBUG_TOOLS, SonicConfiguration.LAUNCH_CD_ASPECT,
                    SonicConfiguration.LAUNCH_CD_MAIN_CHARACTER, SonicConfiguration.LAUNCH_CD_SIDEKICK);
            case SONIC_3K -> new Keys(
                    SonicConfiguration.LAUNCH_S3K_REWIND,
                    SonicConfiguration.LAUNCH_S3K_CROSS_GAME_SOURCE,
                    SonicConfiguration.LAUNCH_S3K_DONATIONS,
                    SonicConfiguration.LAUNCH_S3K_DEBUG_TOOLS,
                    SonicConfiguration.LAUNCH_S3K_ASPECT,
                    SonicConfiguration.LAUNCH_S3K_MAIN_CHARACTER,
                    SonicConfiguration.LAUNCH_S3K_SIDEKICK);
        };
    }

    private record Keys(
            SonicConfiguration rewind,
            SonicConfiguration crossGameSource,
            SonicConfiguration donations,
            SonicConfiguration debugTools,
            SonicConfiguration aspect,
            SonicConfiguration mainCharacter,
            SonicConfiguration sidekick) {
    }
}
