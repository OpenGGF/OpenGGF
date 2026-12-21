package com.openggf.tools.audio;

import com.openggf.SessionExternalContentView;
import com.openggf.StockMusicDomains;
import com.openggf.audio.AudioManager;
import com.openggf.audio.AudioTestSupport;
import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.NullAudioBackend;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.audio.rewind.SmpsSourceDescriptor;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.Rom;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.game.GameServices;
import com.openggf.game.sonic1.audio.Sonic1AudioProfile;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.DefaultModRepositoryScanner;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModAudioPreparer;
import com.openggf.mods.ModCatalogValidator;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.PreparedModMusic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

/**
 * Audition a packed mod's character title or its cartridge reference in a fresh JVM.
 * Supply a verified cartridge, either a mod JAR and local character ID or --stock,
 * a frame count and a new output directory.
 * Origin: Run Into the Sunshine count-in and hook timing, December 2026.
 *
 * <p>events.csv reports changes in SMPS track position, including rests, ties and
 * volume changes. channels.csv also covers frames between events, so a pitch sweep
 * can be checked through a held note. Check sound effects and transitions in-game.
 */
public final class CharacterMusicProbe {
    private CharacterMusicProbe() {}

    private record Host(String driver, GameAudioProfile profile, int title) {}

    private static Host identify(Rom rom) throws IOException {
        var fingerprint = RomFingerprint.of(rom.readAllBytes());
        if (RomIdentityTable.verify(RomIdentity.S1, fingerprint).isPresent()) {
            return new Host("s1", new Sonic1AudioProfile(), Sonic1Music.TITLE.id);
        }
        if (RomIdentityTable.verify(RomIdentity.S2, fingerprint).isPresent()) {
            return new Host("s2", new Sonic2AudioProfile(), Sonic2Music.TITLE.id);
        }
        for (var id : List.of(RomIdentity.S3, RomIdentity.S3K)) {
            if (RomIdentityTable.verify(id, fingerprint).isPresent()) {
                var profile = Sonic3kAudioResourceProfile.fromLogicalRom(id);
                return new Host("s3k", new Sonic3kAudioProfile(profile), profile.musicId(Sonic3kMusic.TITLE.id));
            }
        }
        throw new IllegalArgumentException("Unrecognised cartridge " + fingerprint);
    }

    public static void main(String... args) throws IOException {
        boolean stock = args.length >= 2 && args[1].equals("--stock");
        if (args.length != (stock ? 4 : 5)) {
            throw new IllegalArgumentException(
                    "Expected <rom> (--stock | <mod.jar> <character>) <frames> <new-directory>");
        }
        int frames = Integer.parseInt(args[args.length - 2]);
        if (frames < 1 || frames > 3600) {
            throw new IllegalArgumentException("Expected 1 to 3600 title frames");
        }
        Path out = Path.of(args[args.length - 1]);
        try (Rom rom = new Rom()) {
            if (!rom.open(args[0])) throw new IOException("Cannot open " + args[0]);
            var host = identify(rom);
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.REGION, "NTSC");
            config.setSessionOverride(SonicConfiguration.AUDIO_MUSIC_VOLUME, 100);
            var audio = GameServices.audio();
            audio.resetState();
            audio.setBackend(new NullAudioBackend());
            try {
                AudioTestSupport.installAudio(audio, host.profile());
                audio.setRom(rom);
                if (stock) {
                    record(audio, null, host.title(), frames, out);
                } else {
                    Path jar = Path.of(args[1]).toAbsolutePath().normalize();
                    audition(audio, rom, host, jar, args[2], frames, out);
                }
            } finally {
                audio.resetState();
            }
        }
    }

    private static void audition(AudioManager audio, Rom rom, Host host, Path jar, String character,
                                 int frames, Path out) throws IOException {
        Path root = jar.getParent();
        var limits = ModInputLimits.production();
        var descriptor = new DefaultModRepositoryScanner(limits).scan(root).stream()
                .filter(entry -> entry.sourcePath().equals(jar)).findFirst()
                .orElseThrow(() -> new IOException("No packed mod at " + jar));
        var catalog = new ModCatalogValidator(root, limits, StockMusicDomains::containsSupported)
                .validate(List.of(descriptor));
        if (!(catalog.entries().getFirst() instanceof ModDescriptor mod) || mod.hasErrors()) {
            throw new IOException("Invalid mod " + catalog.entries().getFirst().findings());
        }
        var enabled = new EffectiveModCatalog(List.of(mod));
        var findings = new ModRuntimeFindingStore();
        var preparer = new ModAudioPreparer(root, limits, findings, failed -> {
            throw new IllegalStateException("Audio preparation failed for " + failed);
        });
        int rate = audio.outputSampleRate();
        try (var session = preparer.prepare(enabled, catalog.registry(), catalog.sfxRegistry(), rate, host.driver(), rom);
             var view = SessionExternalContentView.fromPreparedMusic(
                     PreparedModMusic.build(enabled, catalog.registry(), session, rate), host.driver())) {
            audio.installStreamedMusicPort(view.streamedMusicPort());
            try {
                String owner = mod.manifest().id();
                var song = audio.characterSong(owner + ":" + character, false);
                if (song == null) {
                    throw new IOException("No title song for " + character + " " + findings.findingsFor(owner));
                }
                record(audio, song, host.title(), frames, out);
            } finally {
                audio.resetStreamedMusicPort();
            }
        }
    }

    private static void record(AudioManager audio, StreamedMusicPort.TrackRef song, int title, int frames, Path out)
            throws IOException {
        Files.createDirectory(out);
        try (var capture = audio.beginLiveCaptureAudio(audio.presentationFrameRate());
             var csv = Files.newBufferedWriter(out.resolve("events.csv"));
             var channels = Files.newBufferedWriter(out.resolve("channels.csv"))) {
            csv.write("frame,track,channel,position,note,duration,rest,detune\n");
            channels.write("frame,track,channel,rest,block,fnum,detune,modulation,volume,voice,pan,envelope\n");
            var source = song == null ? SmpsSourceDescriptor.Kind.BASE_MUSIC : SmpsSourceDescriptor.Kind.PACKAGE_MUSIC;
            String expected = song == null ? "stock title " + title : song.owner() + ":" + song.name();
            var positions = new HashMap<String, Integer>();
            short[] packet = new short[2 * capture.maxStereoFramesPerPacket()];
            short[] pcm = new short[frames * packet.length];
            int samples = 0;
            int peak = 0;
            int lastActive = -1;
            for (int frame = 0; frame < frames; frame++) {
                audio.beginCommandTimelineFrame(frame + 1);
                if (frame == 0) audio.playMusic(title, song);
                audio.presentFrame(PresentationMode.FORWARD);
                int count = 2 * capture.drainPresentationFrame(packet);
                for (int i = 0; i < count; i++) {
                    peak = Math.max(peak, Math.abs(packet[i]));
                    pcm[samples++] = packet[i];
                }
                var smps = audio.captureLogicalSnapshot().presentation().smpsLogical();
                if (smps == null) continue;
                for (var part : smps.sequencers()) {
                    if (part.source().kind() != source) continue;
                    if (song != null && !expected.equals(part.source().name())) {
                        throw new IOException("Unexpected SMPS package " + part.source().name());
                    }
                    for (var track : part.snapshot().tracks()) {
                        if (!track.active()) continue;
                        lastActive = frame;
                        String key = track.type() + "," + track.channelId();
                        channels.write(frame + "," + key + "," + track.resting() + "," + track.baseBlock() + ","
                                + track.baseFnum() + "," + track.detune() + "," + track.modAccumulator() + ","
                                + track.volumeOffset() + "," + track.voiceId() + "," + track.pan() + ","
                                + track.envValue() + "\n");
                        if (Objects.equals(positions.put(key, track.pos()), track.pos())) continue;
                        csv.write(frame + "," + key + "," + track.pos() + "," + track.note() + ","
                                + track.rawDuration() + "," + track.resting() + "," + track.detune() + "\n");
                    }
                }
            }
            if (lastActive < 0 || peak == 0) throw new IOException("No audible SMPS title for " + expected);
            StereoPcmWavWriter.write(out.resolve("title.wav"), Arrays.copyOf(pcm, samples), capture.sampleRate());
            System.out.printf("%s at %d fps, peak %d, last active frame %d of %d (zero-based)%n",
                    expected, capture.frameRate(), peak, lastActive, frames);
        }
    }
}
