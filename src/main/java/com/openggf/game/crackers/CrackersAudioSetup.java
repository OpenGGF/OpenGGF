package com.openggf.game.crackers;

import com.openggf.architecture.CompositionRoot;
import com.openggf.audio.session.OwnedSmpsAudioStream;
import com.openggf.audio.session.SmpsPhysicalDevice;
import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.smps.SmpsSequencerConfig;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsPhysicalPolicy;
import com.openggf.game.sonic3k.audio.Sonic3kSmpsSequencerConfig;
import com.openggf.game.sonic3k.audio.smps.Sonic3kCoordFlagHandler;
import com.openggf.game.sonic3k.audio.smps.Sonic3kSmpsData;

/**
 * Bind the isolated cartridge stream at session entry. The six programs
 * use S3-family absolute branches, F9 returns and tempo carry delays.
 * The instruments, envelopes, samples and program data all come from the
 * prototype. There is no stock game, speed-up table or saved-music path.
 */
@CompositionRoot
final class CrackersAudioSetup {
    private CrackersAudioSetup() {}

    static CrackersAudio open(CrackersSoundBank bank, int rate) {
        var songs = new AbstractSmpsData[CrackersSoundBank.LAST - CrackersSoundBank.FIRST + 1];
        for (int i = 0; i < songs.length; i++) {
            int id = CrackersSoundBank.FIRST + i;
            var program = bank.song(id);
            var music = new Sonic3kSmpsData(program.data(), program.address());
            music.setPsgEnvelopes(bank.psg);
            music.setModEnvelopes(bank.modulation);
            music.setId(id);
            songs[i] = music;
        }
        SmpsSequencerConfig config = Sonic3kSmpsSequencerConfig.create(new Sonic3kCoordFlagHandler());
        var player = new OwnedSmpsAudioStream("crackers", 0,
                new SmpsPhysicalDevice.Settings(rate, false),
                Sonic3kSmpsPhysicalPolicy.INSTANCE, ChipWriteObserver.NONE);
        player.logicalDriver().setRegion(SmpsSequencer.Region.NTSC);
        return new CrackersAudio(player, config, songs, bank.samples, rate);
    }
}
