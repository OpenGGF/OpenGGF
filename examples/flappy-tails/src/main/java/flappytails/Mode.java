package flappytails;

/**
 * The two rule sets. An enum is allowed in a mod only when its fields are primitives or
 * strings, as here; the validator rejects enums that carry mutable state.
 */
enum Mode {
    /** One touch ends the flight, and Tails never tires: the native Flappy sample's rules. */
    CLASSIC("mode.classic.label", "mode.classic.blurb", false),
    /**
     * Sonic's rules: rings protect you, as in the games, and Tails tires after the ROM's eight
     * seconds of flight unless rings top him up.
     */
    SONIC("mode.sonic.label", "mode.sonic.blurb", true);

    final String labelId;
    final String blurbId;
    final boolean sonicRules;

    Mode(String labelId, String blurbId, boolean sonicRules) {
        this.labelId = labelId;
        this.blurbId = blurbId;
        this.sonicRules = sonicRules;
    }
}
