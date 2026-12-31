package com.openggf.game.internal;

import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.DonorCapabilities;
import com.openggf.level.Palette;
import com.openggf.sprites.art.PlayerSpriteArtProvider;

import java.io.IOException;

/** Donor assets decoded from verified media before its handle is closed. */
public record HostedGameDonor(DonorCapabilities capabilities, PlayerSpriteArtProvider art,
                              Palette characterPalette, Palette underwaterPalette,
                              GameAudioProfile audio, SmpsLoader effects) {
    public interface Source {
        HostedGameDonor load(SonicConfigurationService config) throws IOException;
    }
}
