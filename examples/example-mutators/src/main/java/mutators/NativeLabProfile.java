package mutators;

import com.openggf.game.mutators.MonitorContent;
import com.openggf.mods.ModMessages;
import com.openggf.mods.mutators.*;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** The example owns native-game metadata; shared engine policy consumers use semantic values. */
public final class NativeLabProfile implements MutatorSupportProfile {
    private final String game;
    private final Set<MutatorCapability> nativeCapabilities;
    private final java.util.function.BooleanSupplier donorActive;
    private final ModMessages messages;
    public NativeLabProfile(String game) { this(game, () -> false, null); }
    public NativeLabProfile(String game, java.util.function.BooleanSupplier donorActive) {
        this(game, donorActive, null);
    }
    public NativeLabProfile(String game, java.util.function.BooleanSupplier donorActive, ModMessages messages) {
        if (!Set.of("s1", "s2", "s3k", "scd").contains(game)) throw new IllegalArgumentException("Native Lab requires a stock game");
        this.game = game;
        this.donorActive = java.util.Objects.requireNonNull(donorActive);
        this.messages = messages;
        this.nativeCapabilities = capabilitiesFor(game);
    }
    public String game() { return game; }
    public String patchId() { return "example-mutators:lab" + (game.equals("s2") ? "" : "-" + game); }
    public String gameTitle() { return switch (game) { case "s1" -> "Sonic 1"; case "s2" -> "Sonic 2"; case "scd" -> "Sonic CD"; default -> "Sonic 3 & Knuckles"; }; }
    private String openingZone() {
        return switch (game) {
            case "s1" -> "Green Hill";
            case "s2" -> "Emerald Hill";
            case "scd" -> "Palmtree Panic";
            default -> "Angel Island";
        };
    }
    @Override public String startLabel() {
        if (messages == null) return "Start " + openingZone();
        return messages.text("lab.start_zone", Map.of("zone", openingZone()));
    }
    @Override public String locationLabel(int zone, int act) {
        // Progression remains native; this label must never pretend later acts are the opening zone.
        int actNumber = game.equals("scd") ? act / 4 + 1 : act + 1;
        if (zone == 0) {
            if (messages == null) return gameTitle() + " / " + openingZone() + " " + actNumber;
            return messages.text("lab.location.named", Map.of("game", gameTitle(), "zone", openingZone(), "act", actNumber));
        }
        if (messages == null) return gameTitle() + " / Zone " + (zone + 1) + " " + actNumber;
        return messages.text("lab.location.zone", Map.of("game", gameTitle(), "zone", zone + 1, "act", actNumber));
    }
    @Override public Set<MutatorCapability> capabilities(int zone, int act) {
        return donorActive.getAsBoolean() ? Set.of() : nativeCapabilities;
    }
    private static Set<MutatorCapability> capabilitiesFor(String game) {
        if (game.equals("scd")) return Set.of(
                MutatorCapability.DRY_SONIC_GRAVITY, MutatorCapability.PLAYER_STEALTH,
                MutatorCapability.BIG_HEAD, MutatorCapability.GAMEPLAY_SPEED,
                MutatorCapability.MONITOR_FILTER, MutatorCapability.NO_RINGS,
                MutatorCapability.STARTING_RINGS, MutatorCapability.STARTING_TIME,
                MutatorCapability.STARTING_SCORE, MutatorCapability.STARTING_LIVES, MutatorCapability.RING_HUNGER);
        var available = EnumSet.allOf(MutatorCapability.class);
        if (!game.equals("s3k")) {
            available.remove(MutatorCapability.NO_BONUS_STAGES);
            available.remove(MutatorCapability.BETA_FLIGHT);
        }
        return Set.copyOf(available);
    }
    /** The native games expose six ROM-backed character/game combinations. */
    public boolean supportsNativeCharacter(String key) {
        return switch (game) {
            case "s1", "scd" -> key.equals("sonic");
            case "s2" -> key.equals("sonic") || key.equals("tails");
            default -> Set.of("sonic", "tails", "knuckles").contains(key);
        };
    }
    @Override public boolean supportsPlayer(String key, boolean leader) {
        return game.equals("scd") ? supportsNativeCharacter(key) : Set.of("sonic", "tails", "knuckles").contains(key);
    }
    @Override public boolean supportsPlayer(MutatorCapability capability, String key, boolean leader) {
        return switch (capability) {
            case DRY_SONIC_GRAVITY -> key.equals("sonic");
            case BIG_HEAD -> supportsNativeCharacter(key);
            case PLAYER_STEALTH -> supportsPlayer(key, leader);
            // The attack belongs to the controlled leader; CPU sidekicks keep native moves.
            case HOMING_ATTACK -> leader && supportsNativeCharacter(key);
            // The CES flight is a Sonic 3 object; only native S3K Knuckles has its glide pose.
            case BETA_FLIGHT -> leader && game.equals("s3k") && key.equals("knuckles");
            default -> false;
        };
    }
    @Override public String optionUnavailableReason(String localId, String optionId) {
        if (localId.equals("no-bonus-stages") && !game.equals("s3k"))
            return messages == null
                    ? gameTitle()+" has no bonus stages. This switch applies to Sonic 3 & Knuckles."
                    : messages.text("lab.unavailable.no_bonus_stages", Map.of("game", gameTitle()));
        if (localId.equals("beta-flight") && !game.equals("s3k"))
            return messages == null
                    ? "Beta Flight is for Knuckles in Sonic 3 & Knuckles."
                    : messages.text("lab.unavailable.beta_flight");
        if (!localId.equals("no-powerups") || optionId.isEmpty()) return "";
        MonitorContent content;
        try { content = MonitorContent.valueOf(optionId.toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException invalid) {
            return messages == null ? "Unknown native monitor type." : messages.text("lab.unavailable.unknown_monitor");
        }
        return monitorContents().contains(content) ? "" : messages == null
                ? "This monitor type is not present in " + gameTitle() + "."
                : messages.text("lab.unavailable.monitor_not_present", Map.of("game", gameTitle()));
    }
    public Set<MonitorContent> monitorContents() {
        return switch (game) {
            case "s1" -> Set.of(MonitorContent.STATIC, MonitorContent.EGGMAN, MonitorContent.LIFE,
                    MonitorContent.SPEED_SHOES, MonitorContent.BASIC_SHIELD, MonitorContent.INVINCIBILITY,
                    MonitorContent.RINGS, MonitorContent.S_MONITOR, MonitorContent.GOGGLES, MonitorContent.BROKEN_SHELL);
            case "s2" -> Set.of(MonitorContent.STATIC, MonitorContent.LIFE, MonitorContent.EGGMAN,
                    MonitorContent.RINGS, MonitorContent.SPEED_SHOES, MonitorContent.BASIC_SHIELD,
                    MonitorContent.INVINCIBILITY, MonitorContent.TELEPORT, MonitorContent.RANDOM, MonitorContent.BROKEN_SHELL);
            case "scd" -> Set.of(MonitorContent.LIFE, MonitorContent.RINGS, MonitorContent.BASIC_SHIELD,
                    MonitorContent.INVINCIBILITY, MonitorContent.SPEED_SHOES, MonitorContent.S_MONITOR);
            default -> Set.of(MonitorContent.EGGMAN, MonitorContent.LIFE, MonitorContent.RINGS,
                    MonitorContent.SPEED_SHOES, MonitorContent.FIRE_SHIELD, MonitorContent.LIGHTNING_SHIELD,
                    MonitorContent.BUBBLE_SHIELD, MonitorContent.INVINCIBILITY, MonitorContent.SUPER);
        };
    }
    /** Native ROM sound IDs work with the title's cached sources before gameplay profile binding. */
    public int cueId(MutatorConfigurationScreen.Cue cue) {
        // Owning enums: Sonic1Sfx SWITCH/RING/SPRING/BREAK_ITEM;
        // Sonic2Sfx BLIP/RING_RIGHT/SPINDASH_RELEASE/ERROR;
        // Sonic3kSfx SWITCH/RING_RIGHT/DASH/ERROR. No synthetic/fallback WAV assets.
        return switch (game) {
            case "s1" -> switch (cue) { case NAVIGATE -> 0xCD; case CONFIRM -> 0xB5; case START -> 0xCC; case ERROR -> 0xC1; };
            case "s2" -> switch (cue) { case NAVIGATE -> 0xCD; case CONFIRM -> 0xB5; case START -> 0xBC; case ERROR -> 0xED; };
            case "scd" -> switch (cue) { case NAVIGATE -> 0x90; case CONFIRM -> 0x95; case START -> 0x98; case ERROR -> 0x93; };
            default -> switch (cue) { case NAVIGATE -> 0x5B; case CONFIRM -> 0x33; case START -> 0xB6; case ERROR -> 0xB2; };
        };
    }
}
