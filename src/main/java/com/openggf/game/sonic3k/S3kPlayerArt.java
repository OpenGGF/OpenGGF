package com.openggf.game.sonic3k;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;

/**
 * The life PLC and results name must agree with the regional mapping frame.
 * loc_60B4 (sonic3k.asm:7631-7647) picks the HUD, loc_2DB1C (sonic3k.asm:62572-62594)
 * and loc_2E06A (sonic3k.asm:63121-63137) pick the two results name archives.
 */
public enum S3kPlayerArt {
    SONIC(1, Sonic3kConstants.ART_NEM_SONIC_LIFE_ICON_ADDR,
            Sonic3kConstants.ART_KOSM_RESULTS_SONIC_ADDR, 0x13, 0),
    MILES(0x52, Sonic3kConstants.ART_NEM_MILES_LIFE_ICON_ADDR,
            Sonic3kConstants.ART_KOSM_RESULTS_MILES_ADDR, 0x14, 0),
    TAILS(7, Sonic3kConstants.ART_NEM_TAILS_LIFE_ICON_ADDR,
            Sonic3kConstants.ART_KOSM_RESULTS_TAILS_ADDR, 0x15, 8),
    KNUCKLES(5, Sonic3kConstants.ART_NEM_KNUCKLES_LIFE_ICON_ADDR,
            Sonic3kConstants.ART_KOSM_RESULTS_KNUCKLES_ADDR, 0x16, -0x30);

    public final int lifePlc;
    public final int lifeArt;
    public final int resultsArt;
    public final int nameFrame;
    /** Obj_LevResultsCharName (sonic3k.asm:62772-62793) also subtracts this from the width. */
    public final int nameOffset;

    S3kPlayerArt(int lifePlc, int lifeArt, int resultsArt, int nameFrame, int nameOffset) {
        this.lifePlc = lifePlc;
        this.lifeArt = lifeArt;
        this.resultsArt = resultsArt;
        this.nameFrame = nameFrame;
        this.nameOffset = nameOffset;
    }

    /** sub_2EC80 (sonic3k.asm:64158-64174) centres the special-stage lines. */
    public int specialStageOffset() {
        return nameOffset / 2;
    }

    public static S3kPlayerArt forPlayer(PlayerCharacter character, SonicConfigurationService config) {
        return switch (character) {
            case SONIC_AND_TAILS, SONIC_ALONE -> SONIC;
            case TAILS_ALONE -> config.getBoolean(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS) ? MILES : TAILS;
            case KNUCKLES -> KNUCKLES;
        };
    }

    static S3kPlayerArt forCode(String character, SonicConfigurationService config) {
        if ("knuckles".equalsIgnoreCase(character)) return KNUCKLES;
        if ("tails".equalsIgnoreCase(character)) return forPlayer(PlayerCharacter.TAILS_ALONE, config);
        return SONIC;
    }
}
