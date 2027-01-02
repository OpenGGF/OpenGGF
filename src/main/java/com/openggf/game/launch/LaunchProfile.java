package com.openggf.game.launch;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.GameId;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public record LaunchProfile(
        LaunchToggle rewind,
        String crossGameSource,
        LaunchToggle debugTools,
        String aspect,
        String mainCharacter,
        String sidekick,
        boolean sonic3Music,
        boolean knucklesIntro,
        DonationPlan donations) {

    private static final String OFF = "off";
    private static final String GLOBAL = "global";
    private static final String SONIC = "sonic";
    private static final String TAILS = "tails";
    private static final String KNUCKLES = "knuckles";
    private static final String NONE = "none";

    private static final String[] ASPECT_VALUES = {
            GLOBAL,
            "NATIVE_4_3",
            "WIDE_16_10",
            "WIDE_16_9",
            "ULTRA_21_9",
            "SUPER_32_9",
            "FILL_SCREEN"
    };

    public LaunchProfile {
        rewind = rewind == null ? LaunchToggle.DEFAULT : rewind;
        debugTools = debugTools == null ? LaunchToggle.DEFAULT : debugTools;
        crossGameSource = normalizeLower(crossGameSource, OFF);
        aspect = normalizeAspect(aspect);
        mainCharacter = normalizeLower(mainCharacter, SONIC);
        sidekick = joinedSidekicks(parseSidekicks(normalizeLower(sidekick, NONE)));
        if (donations != null) {
            crossGameSource = DonationPlan.CUSTOM;
            List<String> codes = donations.teamCodes();
            mainCharacter = codes.getFirst();
            sidekick = joinedSidekicks(codes.subList(1, codes.size()));
        } else if (DonationPlan.CUSTOM.equals(crossGameSource)) {
            crossGameSource = OFF;
        }
    }

    public LaunchProfile(LaunchToggle rewind, String crossGameSource, LaunchToggle debugTools,
                         String aspect, String mainCharacter, String sidekick, boolean sonic3Music,
                         boolean knucklesIntro) {
        this(rewind, crossGameSource, debugTools, aspect, mainCharacter, sidekick, sonic3Music, knucklesIntro, null);
    }

    public LaunchProfile(LaunchToggle rewind, String crossGameSource, LaunchToggle debugTools,
                         String aspect, String mainCharacter, String sidekick) {
        this(rewind, crossGameSource, debugTools, aspect, mainCharacter, sidekick, false, false);
    }

    /** Legacy shape: {@code true} overrides the switch on; {@code false} follows the all-games value. */
    public LaunchProfile(boolean rewind, String crossGameSource, boolean debugTools,
                         String aspect, String mainCharacter, String sidekick) {
        this(LaunchToggle.fromLegacy(rewind), crossGameSource, LaunchToggle.fromLegacy(debugTools),
                aspect, mainCharacter, sidekick);
    }

    public enum Row {
        REWIND,
        CROSS_GAME,
        DEBUG_TOOLS,
        WIDESCREEN,
        MAIN_CHARACTER,
        SIDEKICK,
        SOUNDTRACK,
        KNUCKLES_INTRO
    }

    public static LaunchProfile stockFor(MasterTitleScreen.GameEntry entry) {
        Objects.requireNonNull(entry, "entry");
        String stockSidekick = entry == MasterTitleScreen.GameEntry.SONIC_2 || entry == MasterTitleScreen.GameEntry.SONIC_3K ? TAILS : NONE;
        return new LaunchProfile(LaunchToggle.DEFAULT, OFF, LaunchToggle.DEFAULT, GLOBAL, SONIC, stockSidekick);
    }

    public int enabledCount(MasterTitleScreen.GameEntry entry) {
        int count = 0;
        for (Row row : Row.values()) {
            if (isVisibleInLaunchPanel(row, entry) && !isStock(row, entry)) {
                count++;
            }
        }
        return count;
    }

    public boolean isVisibleInLaunchPanel(Row row, MasterTitleScreen.GameEntry entry) {
        Objects.requireNonNull(row, "row");
        if (row == Row.SOUNDTRACK || row == Row.KNUCKLES_INTRO) return entry == MasterTitleScreen.GameEntry.SONIC_3K;
        return !usesS3kDataSelectCharacters() || (row != Row.MAIN_CHARACTER && row != Row.SIDEKICK);
    }

    public boolean usesS3kDataSelectCharacters() {
        return "s3k".equals(crossGameSource);
    }

    /** The donated save screen chooses the team for cartridge launches. */
    public boolean teamChosenOnSaveScreen(MasterTitleScreen.GameEntry entry) {
        return entry.cartridge() && usesS3kDataSelectCharacters();
    }

    public LaunchProfile withNext(Row row, MasterTitleScreen.GameEntry entry) {
        return withNext(row, entry, List.of());
    }

    LaunchProfile withNext(Row row, MasterTitleScreen.GameEntry entry,
            List<String> patchBackedMainCharacters) {
        return withValue(row, entry, true, patchBackedMainCharacters);
    }

    public LaunchProfile withPrevious(Row row, MasterTitleScreen.GameEntry entry) {
        return withPrevious(row, entry, List.of());
    }

    LaunchProfile withPrevious(Row row, MasterTitleScreen.GameEntry entry,
            List<String> patchBackedMainCharacters) {
        return withValue(row, entry, false, patchBackedMainCharacters);
    }

    private static List<String> parseSidekicks(String value) {
        return java.util.Arrays.stream(value.split(","))
                .map(String::strip)
                .filter(code -> !code.isEmpty() && !NONE.equals(code))
                .toList();
    }

    private static String joinedSidekicks(List<String> sidekicks) {
        return sidekicks.isEmpty() ? NONE : String.join(",", sidekicks);
    }

    /** Companion codes in follow order, with an empty list for solo play. */
    public List<String> sidekickCodes() {
        return parseSidekicks(sidekick);
    }

    public List<String> teamCodes() {
        var team = new ArrayList<String>();
        team.add(mainCharacter);
        team.addAll(sidekickCodes());
        return List.copyOf(team);
    }

    public LaunchProfile withDonations(DonationPlan plan) {
        return new LaunchProfile(rewind, OFF, debugTools, aspect, mainCharacter, sidekick, sonic3Music, knucklesIntro, plan);
    }

    public LaunchProfile withSidekicks(String codes) {
        if (donations != null) {
            var team = new ArrayList<DonationPlan.Member>();
            team.add(donations.members().getFirst());
            var available = new ArrayList<>(donations.members().subList(1, donations.members().size()));
            for (String code : parseSidekicks(normalizeLower(codes, NONE))) {
                var match = available.stream().filter(m -> m.character().persisted().equals(code)).findFirst();
                if (match.isEmpty()) throw new IllegalArgumentException("Missing source for " + code);
                team.add(match.get());
                available.remove(match.get());
            }
            return withDonations(donations.withMembers(team));
        }
        return new LaunchProfile(rewind, crossGameSource, debugTools, aspect, mainCharacter, codes, sonic3Music, knucklesIntro);
    }

    public LaunchProfile withSonic3Music(boolean enabled) {
        return new LaunchProfile(rewind, crossGameSource, debugTools, aspect, mainCharacter, sidekick, enabled,
                knucklesIntro, donations);
    }

    public LaunchProfile withKnucklesIntro(boolean enabled) {
        return new LaunchProfile(rewind, crossGameSource, debugTools, aspect, mainCharacter, sidekick, sonic3Music,
                enabled, donations);
    }

    public LaunchProfile withStock(MasterTitleScreen.GameEntry entry) {
        return stockFor(entry);
    }

    public LaunchProfile sanitizedFor(MasterTitleScreen.GameEntry entry) {
        return sanitizedFor(entry, List.of());
    }

    LaunchProfile sanitizedFor(MasterTitleScreen.GameEntry entry,
            List<String> patchBackedMainCharacters) {
        Objects.requireNonNull(entry, "entry");
        if (donations != null) {
            if (donations.host() != GameId.fromCode(entry.gameId)
                    || donations.needsHostPatch() && !patchBackedMainCharacters.contains(KNUCKLES)) {
                return withDonations(null).sanitizedFor(entry, patchBackedMainCharacters);
            }
            var members = new ArrayList<DonationPlan.Member>();
            for (var member : donations.members()) {
                if (member.character().isBuiltin() || patchBackedMainCharacters.contains(member.character().persisted())) {
                    members.add(member);
                } else if (members.isEmpty()) {
                    members.add(new DonationPlan.Member(com.openggf.game.CharacterKey.SONIC, donations.host()));
                }
            }
            boolean music = sonic3Music && isVisibleInLaunchPanel(Row.SOUNDTRACK, entry);
            boolean intro = knucklesIntro && isVisibleInLaunchPanel(Row.KNUCKLES_INTRO, entry);
            return members.equals(donations.members()) && music == sonic3Music && intro == knucklesIntro ? this
                    : withDonations(donations.withMembers(members)).withSonic3Music(music).withKnucklesIntro(intro);
        }
        String sanitizedMainCharacter = sanitize(mainCharacter,
                mainCharacterValues(entry, patchBackedMainCharacters), SONIC);
        List<String> allowed = sidekickValues(entry, patchBackedMainCharacters);
        List<String> sidekicks = sidekickCodes();
        List<String> available = sidekicks.stream().filter(allowed::contains).toList();
        String sanitizedSidekick = sidekicks.size() == 1 && available.isEmpty()
                ? sanitize(sidekick, allowed, stockFor(entry).sidekick()) : joinedSidekicks(available);
        boolean useSonic3Music = sonic3Music && isVisibleInLaunchPanel(Row.SOUNDTRACK, entry);
        boolean useKnucklesIntro = knucklesIntro && isVisibleInLaunchPanel(Row.KNUCKLES_INTRO, entry);
        if (mainCharacter.equals(sanitizedMainCharacter) && sidekick.equals(sanitizedSidekick)
                && sonic3Music == useSonic3Music && knucklesIntro == useKnucklesIntro) {
            return this;
        }
        return new LaunchProfile(rewind, crossGameSource, debugTools, aspect,
                sanitizedMainCharacter, sanitizedSidekick, useSonic3Music, useKnucklesIntro);
    }

    public boolean isStock(Row row, MasterTitleScreen.GameEntry entry) {
        LaunchProfile stock = stockFor(entry);
        return switch (row) {
            case REWIND -> rewind == stock.rewind;
            case CROSS_GAME -> crossGameSource.equals(stock.crossGameSource);
            case DEBUG_TOOLS -> debugTools == stock.debugTools;
            case WIDESCREEN -> aspect.equals(stock.aspect);
            case MAIN_CHARACTER -> mainCharacter.equals(stock.mainCharacter);
            case SIDEKICK -> sidekick.equals(stock.sidekick);
            case SOUNDTRACK -> sonic3Music == stock.sonic3Music;
            case KNUCKLES_INTRO -> knucklesIntro == stock.knucklesIntro;
        };
    }

    public boolean isNonStandard(Row row, MasterTitleScreen.GameEntry entry) {
        return isNonStandard(row, entry, List.of());
    }

    boolean isNonStandard(Row row, MasterTitleScreen.GameEntry entry,
            List<String> patchBackedMainCharacters) {
        return switch (row) {
            case REWIND -> rewind == LaunchToggle.ON;
            case CROSS_GAME -> !OFF.equals(crossGameSource);
            case DEBUG_TOOLS -> debugTools == LaunchToggle.ON;
            case SOUNDTRACK -> sonic3Music;
            case KNUCKLES_INTRO -> knucklesIntro;
            case WIDESCREEN -> !GLOBAL.equals(aspect) && !WidescreenAspect.NATIVE_4_3.name().equals(aspect);
            case MAIN_CHARACTER, SIDEKICK ->
                    !isCharacterPairStandard(entry, patchBackedMainCharacters);
        };
    }

    public boolean isExperimental(Row row) {
        return row == Row.WIDESCREEN && ("ULTRA_21_9".equals(aspect) || "SUPER_32_9".equals(aspect)
                || "FILL_SCREEN".equals(aspect));
    }

    public boolean isCharacterPairStandard(MasterTitleScreen.GameEntry entry) {
        return isCharacterPairStandard(entry, List.of());
    }

    boolean isCharacterPairStandard(MasterTitleScreen.GameEntry entry,
            List<String> patchBackedMainCharacters) {
        Objects.requireNonNull(entry, "entry");
        List<String> patchCharacters = List.copyOf(
                Objects.requireNonNull(patchBackedMainCharacters, "patchBackedMainCharacters"));
        return switch (entry) {
            case SONIC_1, SONIC_CD -> pair(SONIC, NONE);
            case SONIC_2 -> pair(SONIC, NONE) || pair(SONIC, TAILS) || pair(TAILS, NONE)
                    || (patchCharacters.contains(KNUCKLES) && pair(KNUCKLES, NONE));
            case SONIC_3K -> pair(SONIC, NONE) || pair(SONIC, TAILS)
                    || pair(TAILS, NONE) || pair(KNUCKLES, NONE);
        };
    }

    public String displayValue(Row row, MasterTitleScreen.GameEntry entry) {
        return displayValue(row, entry, com.openggf.game.PlayableCharacterRegistry.empty());
    }

    String displayValue(Row row, MasterTitleScreen.GameEntry entry,
                        com.openggf.game.PlayableCharacterRegistry registry) {
        Objects.requireNonNull(registry, "registry");
        return switch (row) {
            case REWIND -> toggleLabel(rewind);
            case CROSS_GAME -> gameLabel(crossGameSource);
            case DEBUG_TOOLS -> toggleLabel(debugTools);
            case SOUNDTRACK -> sonic3Music ? UiMessages.text("settings.value.s3") : UiMessages.text("launch.value.sonic_3_k");
            case KNUCKLES_INTRO -> knucklesIntro ? UiMessages.text("launch.ui.on") : UiMessages.text("launch.ui.off");
            case WIDESCREEN -> aspectLabel(aspect);
            case MAIN_CHARACTER -> characterLabel(mainCharacter, registry);
            case SIDEKICK -> sidekickCodes().isEmpty() ? "None" : sidekickCodes().stream()
                    .map(code -> characterLabel(code, registry))
                    .collect(java.util.stream.Collectors.joining(", "));
        };
    }

    public static String rowLabel(Row row) {
        return switch (row) {
            case REWIND -> "Rewind";
            case CROSS_GAME -> "Cross-game";
            case DEBUG_TOOLS -> "Debug tools";
            case WIDESCREEN -> "Widescreen";
            case MAIN_CHARACTER -> "Main character";
            case SIDEKICK -> "Sidekick";
            case SOUNDTRACK -> UiMessages.text("settings.key.launch_s3k_soundtrack.label");
            case KNUCKLES_INTRO -> UiMessages.text("settings.key.launch_s3k_knuckles_intro.label");
        };
    }

    public static String gameId(MasterTitleScreen.GameEntry entry) {
        return Objects.requireNonNull(entry, "entry").gameId;
    }

    private LaunchProfile withValue(Row row, MasterTitleScreen.GameEntry entry, boolean forward,
            List<String> patchBackedMainCharacters) {
        List<String> patchCharacters = List.copyOf(
                Objects.requireNonNull(patchBackedMainCharacters, "patchBackedMainCharacters"));
        if (donations != null && (row == Row.MAIN_CHARACTER || row == Row.SIDEKICK)) return this;
        return switch (row) {
            case REWIND -> new LaunchProfile(rewind.step(forward), crossGameSource, debugTools, aspect,
                    mainCharacter, sidekick, sonic3Music, knucklesIntro, donations);
            case CROSS_GAME -> new LaunchProfile(rewind, cycle(crossGameValues(entry), crossGameSource, forward),
                    debugTools, aspect, mainCharacter, sidekick, sonic3Music, knucklesIntro).sanitizedFor(entry, patchCharacters);
            case DEBUG_TOOLS -> new LaunchProfile(rewind, crossGameSource, debugTools.step(forward), aspect,
                    mainCharacter, sidekick, sonic3Music, knucklesIntro, donations);
            case WIDESCREEN -> new LaunchProfile(rewind, crossGameSource, debugTools,
                    cycle(List.of(ASPECT_VALUES), aspect, forward), mainCharacter, sidekick, sonic3Music,
                    knucklesIntro, donations);
            case MAIN_CHARACTER -> {
                String nextMain = cycle(mainCharacterValues(entry, patchCharacters), mainCharacter, forward);
                // A patch-backed main (Knuckles in Sonic 2) ships alone: entering it
                // selects the faithful roster; the sidekick row stays editable.
                String nextSidekick = patchCharacters.contains(nextMain)
                        && !patchCharacters.contains(mainCharacter) ? NONE : sidekick;
                yield new LaunchProfile(rewind, crossGameSource, debugTools, aspect, nextMain, nextSidekick, sonic3Music,
                        knucklesIntro);
            }
            case SIDEKICK -> withSidekicks(cycle(sidekickValues(entry, patchCharacters), sidekick, forward));
            case SOUNDTRACK -> isVisibleInLaunchPanel(row, entry) ? withSonic3Music(!sonic3Music) : this;
            case KNUCKLES_INTRO -> isVisibleInLaunchPanel(row, entry) ? withKnucklesIntro(!knucklesIntro) : this;
        };
    }

    private static List<String> crossGameValues(MasterTitleScreen.GameEntry entry) {
        Objects.requireNonNull(entry, "entry");
        List<String> values = new ArrayList<>();
        values.add(OFF);
        for (MasterTitleScreen.GameEntry candidate : MasterTitleScreen.GameEntry.values()) {
            if (candidate != entry) {
                values.add(candidate.gameId);
            }
        }
        return values;
    }

    private List<String> mainCharacterValues(MasterTitleScreen.GameEntry entry,
            List<String> patchBackedMainCharacters) {
        List<String> values = new ArrayList<>(switch (effectiveCharacterDonor(entry)) {
            case "s2" -> List.of(SONIC, TAILS);
            case "s3k" -> List.of(SONIC, TAILS, KNUCKLES);
            default -> List.of(SONIC);
        });
        for (String patchBacked : List.copyOf(
                Objects.requireNonNull(patchBackedMainCharacters, "patchBackedMainCharacters"))) {
            if (!values.contains(patchBacked)) {
                values.add(patchBacked);
            }
        }
        return List.copyOf(values);
    }

    List<String> sidekickValues(MasterTitleScreen.GameEntry entry, List<String> patchCharacters) {
        String donor = effectiveCharacterDonor(entry);
        String stock = stockFor(entry).sidekick();
        List<String> values = new ArrayList<>();
        if (isSidekickAllowedForDonor(stock, donor)) {
            values.add(stock);
        }
        if (!values.contains(NONE)) {
            values.add(NONE);
        }
        for (String candidate : sidekickCandidatesForDonor(donor)) {
            if (!values.contains(candidate)) {
                values.add(candidate);
            }
        }
        for (String candidate : patchCharacters) {
            if (candidate.contains(":") && !values.contains(candidate)) values.add(candidate);
        }
        return values;
    }

    private String effectiveCharacterDonor(MasterTitleScreen.GameEntry entry) {
        return StockGameCatalog.isStockCode(crossGameSource) ? crossGameSource : gameId(entry);
    }

    private static List<String> sidekickCandidatesForDonor(String donor) {
        return switch (donor) {
            case "s2" -> List.of(TAILS, SONIC);
            case "s3k" -> List.of(TAILS, SONIC, KNUCKLES);
            default -> List.of(SONIC);
        };
    }

    private static boolean isSidekickAllowedForDonor(String sidekick, String donor) {
        return sidekickCandidatesForDonor(donor).contains(sidekick) || NONE.equals(sidekick);
    }

    private static String sanitize(String value, List<String> values, String fallback) {
        if (values.contains(value)) {
            return value;
        }
        if (values.contains(fallback)) {
            return fallback;
        }
        return values.get(0);
    }

    private static String cycle(List<String> values, String current, boolean forward) {
        int index = values.indexOf(current);
        if (index < 0) {
            return forward ? values.get(0) : values.get(values.size() - 1);
        }
        int next = forward ? index + 1 : index - 1;
        if (next < 0) {
            next = values.size() - 1;
        } else if (next >= values.size()) {
            next = 0;
        }
        return values.get(next);
    }

    private boolean pair(String main, String companion) {
        return mainCharacter.equals(main) && sidekick.equals(companion);
    }

    private static String normalizeLower(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeAspect(String value) {
        if (value == null || value.isBlank()) {
            return GLOBAL;
        }
        String trimmed = value.trim();
        if (GLOBAL.equalsIgnoreCase(trimmed)) {
            return GLOBAL;
        }
        for (WidescreenAspect aspect : WidescreenAspect.values()) {
            if (aspect.name().equals(trimmed)) {
                return aspect.name();
            }
        }
        return GLOBAL;
    }

    private static String toggleLabel(LaunchToggle toggle) {
        return switch (toggle) {
            case DEFAULT -> "Default";
            case ON -> "On";
            case OFF -> "Off";
        };
    }

    private static String gameLabel(String gameId) {
        return switch (gameId) {
            case "s1" -> "Sonic 1";
            case "s2" -> "Sonic 2";
            case "s3k" -> "Sonic 3K";
            case "scd" -> UiMessages.text("menu.onboarding.sonic_cd");
            case DonationPlan.CUSTOM -> UiMessages.text("settings.value.custom");
            default -> "Off";
        };
    }

    private static String aspectLabel(String value) {
        return switch (value) {
            case GLOBAL -> "Global";
            case "NATIVE_4_3" -> "4:3";
            case "WIDE_16_10" -> "16:10";
            case "WIDE_16_9" -> "16:9";
            case "ULTRA_21_9" -> "21:9";
            case "FILL_SCREEN" -> UiMessages.text("settings.value.FILL_SCREEN");
            case "SUPER_32_9" -> "32:9";
            default -> value;
        };
    }

    static String characterLabel(String value,
            com.openggf.game.PlayableCharacterRegistry registry) {
        return switch (value) {
            case SONIC -> "Sonic";
            case TAILS -> "Tails";
            case KNUCKLES -> "Knuckles";
            case NONE -> "None";
            default -> {
                try {
                    com.openggf.game.CharacterKey key =
                            com.openggf.game.CharacterKey.parsePersisted(value);
                    yield registry.find(key)
                            .map(com.openggf.game.CharacterDefinition::displayName)
                            .orElse(value);
                } catch (IllegalArgumentException invalidKey) {
                    yield value;
                }
            }
        };
    }
}
