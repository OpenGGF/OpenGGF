package com.openggf.audio;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioRules;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.audio.smps.Sonic3kSmpsLoader;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;

import static com.openggf.game.sonic3k.audio.Sonic3kMusic.*;
import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kSoundtrack {
    @Test
    void lockedOnRequestsReadTheSonic3TableWithoutChangingPlaybackIdsOrEffects() throws IOException {
        var rom = GameServices.rom().getRom();
        var module = GameServices.currentOrBootstrapGameModule();
        var stock = new Sonic3kSmpsLoader(rom);
        var config = GameServices.configuration();
        var setting = SonicConfiguration.S3K_USE_SONIC_3_MUSIC;
        var original = module.getAudioProfile();
        assertEquals(stock.findMusicOffset(TITLE.id), original.createSmpsLoader(rom).findMusicOffset(TITLE.id));
        config.setSessionOverride(setting, true);
        try {
            var profile = assertInstanceOf(Sonic3kAudioProfile.class, module.getAudioProfile());
            assertSame(profile, module.getAudioProfile());
            var selected = profile.createSmpsLoader(rom);
            assertNotEquals(stock.findMusicOffset(TITLE.id), selected.findMusicOffset(TITLE.id));
            assertEquals(stock.findMusicOffset(TITLE.id),
                    new Sonic3kGameModule().getAudioProfile().createSmpsLoader(rom).findMusicOffset(TITLE.id),
                    "A detached donor must keep its own music");
            for (Sonic3kMusic song : Sonic3kMusic.values()) {
                if (song.id >= S3_MUSIC_ID_BASE) continue;
                int track = switch (song) {
                    case MINIBOSS -> MINIBOSS_S3.id;
                    case CREDITS_SK -> CREDITS_S3.id;
                    default -> song.id;
                };
                var music = selected.loadMusic(song.id);
                assertNotNull(music, song.name());
                assertEquals(song.id, music.getId(), song.name());
                assertEquals(stock.findS3MusicOffset(track), selected.findMusicOffset(song.id), song.name());
                assertArrayEquals(stock.loadS3Music(track).getData(), music.getData(), song.name());
            }
            assertEquals(MINIBOSS.id, profile.resolveAirResetMusic(HCZ1.id, false, false, true));
            assertEquals(CREDITS_SK.id, profile.musicForNativeRequest(0xDC));
            assertEquals(-1, profile.musicForNativeRequest(Sonic3kSfx.RING_RIGHT.id));
            assertArrayEquals(stock.loadSfx(Sonic3kSfx.RING_RIGHT.id).getData(),
                    selected.loadSfx(Sonic3kSfx.RING_RIGHT.id).getData());
            int explicit = S3_MUSIC_ID_BASE | MINIBOSS.id;
            assertArrayEquals(stock.loadMusic(explicit).getData(), selected.loadMusic(explicit).getData(),
                    "An explicit table lookup must remain independent of the air-reset alias");
        } finally {
            config.clearSessionOverride(setting);
        }
        assertSame(original, module.getAudioProfile());
    }

    @Test
    void titlePlaybackMatchesTheExplicitSonic3VariantAndDiffersFromStock() throws IOException {
        var stock = new Sonic3kAudioProfile();
        var rom = GameServices.rom().getRom();
        short[] alternate = capture(rom, Sonic3kAudioProfile.withSonic3Music(), TITLE.id);
        assertArrayEquals(capture(rom, stock, TITLE_S3.id), alternate);
        assertFalse(Arrays.equals(capture(rom, stock, TITLE.id), alternate));
    }

    @Test
    void knucklesClapsMatchStandaloneSonic3ForBothRoutes() throws IOException {
        var rom = GameServices.rom().getRom();
        try (var sonic3 = Rom.fromReader(RomByteReader.fromRom(rom).window(0x200000, 0x200000), "Sonic 3")) {
            var standalone = new Sonic3kAudioProfile(Sonic3kAudioResourceProfile.SONIC_3);
            var expected = capture(sonic3, standalone, KNUCKLES_S3.id);
            assertAll(
                    () -> assertArrayEquals(expected, capture(rom, Sonic3kAudioProfile.withSonic3Music(), KNUCKLES.id)),
                    () -> assertArrayEquals(expected, capture(rom, new Sonic3kAudioProfile(), KNUCKLES_S3.id)));
        }
    }

    private static short[] capture(Rom rom, Sonic3kAudioProfile profile, int id) throws IOException {
        var audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        try {
            AudioManagerInternalAccess.installMatchedSource(audio, rom,
                    profile, Sonic3kAudioRules.RULES);
            audio.playMusic(id);
            try (var capture = audio.attachShadowCaptureForTesting(60)) {
                short[] packet = new short[capture.maxStereoFramesPerPacket() * 2];
                short[] samples = new short[packet.length * 60];
                int count = 0;
                for (int frame = 0; frame < 60; frame++) {
                    audio.presentFrame(PresentationMode.FORWARD);
                    int length = capture.drainPresentationFrame(packet) * 2;
                    System.arraycopy(packet, 0, samples, count, length);
                    count += length;
                }
                assertFalse(Arrays.equals(new short[samples.length], samples), "Silent song " + id);
                return Arrays.copyOf(samples, count);
            }
        } finally {
            audio.destroy();
        }
    }
}
