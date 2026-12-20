package com.openggf.game.sonic2;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic2.constants.Sonic2Constants;

/**
 * Graphics_Flags bit 7 selects the same character's artwork in both player modes.
 * Level (s2.asm:4793-4804) and PlrList_MilesLife2P (s2.asm:89467-89490) pair
 * each life bank with its two destinations. SSHUDLayout (s2.asm:9560-9611)
 * and loc_14102 (s2.asm:27836-27847) use the same name frame numbers.
 */
public enum Sonic2TailsName {
    MILES(Sonic2Constants.ART_NEM_MILES_LIFE_ADDR, 6, 1, 0x0E),
    TAILS(Sonic2Constants.ART_NEM_TAILS_LIFE_ADDR, 8, 2, 0x14);

    public final int lifeArt;
    public final int twoPlayerLifePlc;
    public final int nameFrame;
    /** Second-player win message in Obj5A_CheckpointRainbow (s2.asm:71921-71939). */
    public final int winPhrase;

    Sonic2TailsName(int lifeArt, int twoPlayerLifePlc, int nameFrame, int winPhrase) {
        this.lifeArt = lifeArt;
        this.twoPlayerLifePlc = twoPlayerLifePlc;
        this.nameFrame = nameFrame;
        this.winPhrase = winPhrase;
    }

    public int soloLifePlc() {
        return twoPlayerLifePlc + 1;
    }

    public static Sonic2TailsName forOverseas(boolean overseas) {
        return overseas ? TAILS : MILES;
    }

    public static Sonic2TailsName from(SonicConfigurationService config) {
        return forOverseas(!config.getBoolean(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS));
    }
}
