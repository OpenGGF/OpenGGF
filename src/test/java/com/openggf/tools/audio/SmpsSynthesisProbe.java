package com.openggf.tools.audio;

import com.openggf.audio.GameAudioProfile;
import com.openggf.audio.session.OwnedSmpsAudioStream;
import com.openggf.audio.session.SmpsDriverSessionConfiguration;
import com.openggf.audio.session.SmpsHardwareFrameBudget;
import com.openggf.audio.smps.AbstractSmpsData;
import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.SmpsConfigBinding;
import com.openggf.audio.smps.SmpsCoordFlagHandlerOwner;
import com.openggf.audio.smps.SmpsCoordFlagRuntimeState;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsSequencer;
import com.openggf.audio.synth.ChipWriteObserver;
import com.openggf.audio.synth.FmCoreSelection;
import com.openggf.data.RetailRomRevision;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.game.sonic1.audio.Sonic1AudioProfile;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Compares paced Fast FM and PSG renders across builds. Supply S1 and S2 REV01
 * and locked-on S3K. Origin: 2026-12-15 FM operator and PSG filter benchmarks.
 * Run in a fresh JVM. Only the frame loop is timed. Compare PCM digests first.
 */
public final class SmpsSynthesisProbe {
    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final int SFX_TAIL_FRAMES = 60;

    private SmpsSynthesisProbe() {
    }

    private enum Kind { MUSIC, SFX, PLAIN, MIX }

    private record Output(int rate, short[][] pcm) {
        Output(int rate, int frames) {
            this(rate, new short[frames][2 * (rate / 60)]);
        }
    }

    private record Game(String key, GameAudioProfile profile, SmpsLoader loader, DacData dac,
                        int stage, List<AbstractSmpsData> effects, Set<Integer> musicIds, Set<Integer> sfxIds) {
        static Game load(String key, GameAudioProfile profile, Rom rom, int stage,
                         Set<Integer> musicIds, Set<Integer> sfxIds, int... effects) {
            SmpsLoader loader = profile.createSmpsLoader(rom);
            return new Game(key, profile, loader, loader.loadDacData(), stage,
                    Arrays.stream(effects).mapToObj(loader::loadSfx).map(Objects::requireNonNull).toList(),
                    musicIds, sfxIds);
        }
    }

    private static Rom verified(String path, RomIdentityTable.KnownImage expected) throws IOException {
        byte[] bytes = Files.readAllBytes(Path.of(path));
        if (bytes.length != expected.size()
                || !RomFingerprint.of(bytes).matches(expected.crc32Hex(), expected.sha1Hex())) {
            throw new IllegalArgumentException("Expected " + expected.label() + " at " + path);
        }
        return Rom.fromReader(RomByteReader.fromBytes(bytes), path);
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            throw new IllegalArgumentException("SmpsSynthesisProbe <check|round-number> S1.gen S2.gen S3K.gen");
        }
        Logger.getLogger("").setLevel(Level.WARNING);
        if (!CPU.isCurrentThreadCpuTimeSupported() || !CPU.isThreadCpuTimeEnabled()) {
            throw new IllegalStateException("Enable thread CPU timing");
        }
        try (Rom s1 = verified(args[1], RetailRomRevision.S1_REV01.knownImage());
             Rom s2 = verified(args[2], RetailRomRevision.S2_REV01.knownImage());
             Rom s3k = verified(args[3], RomIdentityTable.knownImages(RomIdentity.S3K).getFirst())) {
            // Alternate rings, jump, skid, spring, shield.
            List<Game> games = List.of(
                    Game.load("s1", new Sonic1AudioProfile(), s1, Sonic1Music.GHZ.id,
                            Sonic1Music.titleMap().keySet(), Sonic1Sfx.nameMap().keySet(),
                            0xb5, 0xce, 0xa0, 0xa4, 0xcc, 0xaf),
                    Game.load("s2", new Sonic2AudioProfile(), s2, Sonic2Music.EMERALD_HILL.id,
                            Sonic2Music.titleMap().keySet(), Sonic2Sfx.nameMap().keySet(),
                            0xb5, 0xce, 0xa0, 0xa4, 0xcc, 0xaf),
                    Game.load("s3k", new Sonic3kAudioProfile(), s3k, Sonic3kMusic.AIZ1.id,
                            Sonic3kMusic.titleMap().keySet(), Sonic3kSfx.nameMap().keySet(),
                            0x33, 0x34, 0x62, 0x36, 0xb1, 0x3a));
            System.out.println("game,kind,id,hz,pass,frames,effects,complete,thread_ns,pcm_sha256");
            if (args[0].equals("check")) {
                var music = new Output(44100, 1800);
                var sfx = new Output(44100, 480 + SFX_TAIL_FRAMES);
                var stages = List.of(new Output(48000, 3600), new Output(44100, 3600));
                for (Game game : games) {
                    for (int id : game.musicIds) render(game, music, id, Kind.MUSIC, 0);
                    for (int id : game.sfxIds) render(game, sfx, id, Kind.SFX, 0);
                    for (Output stage : stages) {
                        String plain = render(game, stage, game.stage, Kind.PLAIN, 0);
                        String mix = render(game, stage, game.stage, Kind.MIX, 0);
                        if (plain.equals(mix)) throw new AssertionError("Missing sound effects for " + game.key);
                    }
                }
            } else {
                benchmark(games, Integer.parseInt(args[0]));
            }
        }
    }

    private static void benchmark(List<Game> games, int round) throws Exception {
        var digests = new HashMap<Integer, String>();
        var outputs = List.of(new Output(48000, 1200), new Output(44100, 1200));
        int scenes = outputs.size() * games.size();
        for (int pass = -2; pass < 3; pass++) {
            for (int i = 0; i < scenes; i++) {
                int scene = Math.floorMod(i + pass + round, scenes);
                Game game = games.get(scene % games.size());
                Output output = outputs.get(scene / games.size());
                String hash = render(game, output, game.stage, Kind.MIX, pass);
                String expected = digests.putIfAbsent(scene, hash);
                if (expected != null && !expected.equals(hash)) {
                    throw new AssertionError("Unstable PCM in " + game.key);
                }
            }
        }
    }

    private static String render(Game game, Output output, int id, Kind kind, int pass) throws Exception {
        boolean music = kind != Kind.SFX;
        boolean stage = kind == Kind.MIX || kind == Kind.PLAIN;
        var data = Objects.requireNonNull(music ? game.loader.loadMusic(id) : game.loader.loadSfx(id));
        var handlers = new SmpsCoordFlagHandlerOwner(new SmpsCoordFlagRuntimeState());
        game.profile.configurePresentationCoordFlagHandlers(handlers);
        var base = game.profile.getSequencerConfig();
        var config = SmpsConfigBinding.bind(base,
                () -> base.getCoordFlagHandler() == null ? null : handlers.handlerFor(game.key));
        var settings = SmpsHardwareFrameBudget.presentationSettings(
                output.rate, 60, false, false, FmCoreSelection.FAST, null);
        try (var stream = new OwnedSmpsAudioStream(game.key, 0, settings, game.profile.smpsPhysicalPolicy(),
                ChipWriteObserver.NONE, new SmpsDriverSessionConfiguration(game.profile.smpsStatefulCommandPolicy()))) {
            var driver = stream.logicalDriver();
            driver.setRegion(SmpsSequencer.Region.NTSC);
            var seq = new SmpsSequencer(data, game.dac, driver, () -> {}, config);
            seq.setSampleRate(settings.outputSampleRate());
            seq.setSfxMode(!music);
            if (music) seq.setFallbackVoiceData(data);
            driver.addSequencer(seq, !music);

            int samples = output.rate / 60;
            int frames = 0;
            int effects = 0;
            int tail = kind == Kind.SFX ? SFX_TAIL_FRAMES : 0;
            int limit = output.pcm.length - tail;
            long start = CPU.getCurrentThreadCpuTime();
            while (frames < limit && (stage || !driver.isComplete())) {
                if (kind == Kind.MIX && frames % 45 == 17) {
                    var cue = game.effects.get(effects++ % game.effects.size());
                    var effect = new SmpsSequencer(cue, game.dac, driver, () -> {}, config);
                    effect.setSampleRate(settings.outputSampleRate());
                    effect.setSfxMode(true);
                    effect.setFallbackVoiceData(data);
                    driver.addSequencer(effect, true);
                }
                stream.serviceAndRenderFrame(output.pcm[frames++], samples);
            }
            boolean complete = driver.isComplete();
            // The last sequencer can stop before FM release and PSG filter decay finish.
            for (int i = 0; i < tail; i++) {
                stream.serviceAndRenderFrame(output.pcm[frames++], samples);
            }
            long elapsed = CPU.getCurrentThreadCpuTime() - start;
            if ((!music && !complete) || (stage && complete)) {
                throw new AssertionError("Unexpected duration for " + game.key + " " + kind + " " + id);
            }
            String hash = digest(output.pcm, frames);
            System.out.printf(Locale.ROOT, "%s,%s,%02x,%d,%d,%d,%d,%b,%d,%s%n", game.key, kind,
                    id, output.rate, pass, frames, effects, complete, elapsed, hash);
            return hash;
        }
    }

    private static String digest(short[][] pcm, int frames) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        var bytes = ByteBuffer.allocate(pcm[0].length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        var words = bytes.asShortBuffer();
        boolean audible = false;
        for (int i = 0; i < frames; i++) {
            words.clear().put(pcm[i]);
            digest.update(bytes.array());
            if (!audible) {
                for (short sample : pcm[i]) audible |= sample != 0;
            }
        }
        if (!audible) throw new AssertionError("Silent render");
        return HexFormat.of().formatHex(digest.digest());
    }
}
