package com.openggf.game.soniccd.audio;

import com.openggf.audio.AbstractAudioProfile;
import com.openggf.audio.AudioManager;
import com.openggf.audio.GameMusic;
import com.openggf.audio.GameSound;
import com.openggf.audio.RingExtraLifeRequestOwner;
import com.openggf.audio.RomlessSmpsSource;
import com.openggf.audio.StreamedMusicPort;
import com.openggf.audio.presentation.AudioRequestService;
import com.openggf.audio.smps.SmpsCoordFlagHandlerOwner;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.audio.smps.SmpsSequencerConfig;
import com.openggf.game.GameId;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Sonic CD's audio on the shared owners.
 *
 * <ul>
 *   <li>FM effects play through the shared SMPS sequencer and YM2612 synthesis from the driver
 *       bank on the disc ({@link CdFmSmpsLoader}), configured by {@link CdFmSequencerConfig}
 *       and {@link CdFmCoordFlagHandler}, admitted by {@link CdFmSoundRequestService}.</li>
 *   <li>Music and voice requests are sub-CPU commands ({@link CdSubCpuAudio}): disc audio
 *       tracks through {@link CdCddaPlayer}, mixed into the shared producer.</li>
 * </ul>
 */
public final class SonicCdAudioProfile extends AbstractAudioProfile implements RomlessSmpsSource, com.openggf.audio.ExternalMusicCommands, RingExtraLifeRequestOwner,
        com.openggf.audio.NativeAudioEffectCues.HeldRoll {
    public static final String PRESENTATION_GAME_ID = "soniccd";
    /** {@code SCMD_INVINCMUS} (_Include/System.inc:253); command values come from subcpu-audio-commands.tsv. */
    public static final int INVINCIBILITY_COMMAND = 0x6D;

    private static final Map<GameSound, Integer> SOUND_MAP;
    private static final Map<GameMusic, Integer> MUSIC_MAP;
    private static final int[][] STAGE_MUSIC = loadStageMusic();

    static {
        // IDs from FM/_Sound IDs.inc:9-89 at the stage call sites cited.
        Map<GameSound, Integer> map = new EnumMap<>(GameSound.class);
        map.put(GameSound.JUMP, 0x92);              // FM_JUMP, Level/_Objects/Sonic/Main.asm:1835
        map.put(GameSound.RING, 0x95);              // FM_RING, Level/_Objects/Ring/Main.asm:293
        map.put(GameSound.RING_RIGHT, 0x95);        // the driver's own swap picks the side
        map.put(GameSound.RING_LEFT, 0xA8);         // FM_RINGL
        map.put(GameSound.RING_SPILL, 0x94);        // FM_RINGLOSS, Level/_Objects/Ring/Main.asm:404
        map.put(GameSound.SKID, 0x90);              // FM_SKID, Level/_Objects/Sonic/Main.asm:1281
        map.put(GameSound.HURT, 0x93);              // FM_HURT, Palmtree Panic/Player Object Collision.asm:293
        map.put(GameSound.HURT_SPIKE, 0x93);        // spikes hurt through the same routine
        map.put(GameSound.BADNIK_HIT, 0x96);        // FM_DESTROY, Palmtree Panic/Player Object Collision.asm:174
        map.put(GameSound.SPRING, 0x98);            // FM_SPRING, Level/_Objects/Spring/Main.asm:275
        map.put(GameSound.CHECKPOINT, 0xAE);        // FM_CHECKPOINT, Level/_Objects/Checkpoint/Main.asm:139
        map.put(GameSound.ROLLING, 0x9C);           // FM_9C "roll", Level/_Objects/Sonic/Main.asm:2598
        map.put(GameSound.SPINDASH_CHARGE, 0x9C);   // FM_9C "charge", Level/_Objects/Sonic/Main.asm:1023
        map.put(GameSound.SPINDASH_RELEASE, 0x91);  // FM_91 "charge release", Level/_Objects/Sonic/Main.asm:1041
        map.put(GameSound.CHARGE_STOP, 0xAB);       // FM_CHARGESTOP, Level/_Objects/Sonic/Main.asm:908, :1033, :1413
        SOUND_MAP = Collections.unmodifiableMap(map);
        Map<GameMusic, Integer> music = new EnumMap<>(GameMusic.class);
        music.put(GameMusic.INVINCIBILITY, INVINCIBILITY_COMMAND);
        MUSIC_MAP = Collections.unmodifiableMap(music);
    }

    private final Supplier<CdDiscDataSource> disc;
    private final String presentationGameId;
    private final CdSubCpuAudio subCpu;
    private final CdFmDriverState fmDriver = new CdFmDriverState();
    private CdDiscDataSource assetsDisc;
    private CdFmSoundAssets assets;

    public SonicCdAudioProfile(Supplier<CdDiscDataSource> disc) {
        this(disc, PRESENTATION_GAME_ID);
    }

    /** The gameplay donor supplies a detached FM bank under its stock game code. */
    public static SonicCdAudioProfile forDonation() {
        return new SonicCdAudioProfile(() -> null, GameId.SCD.code());
    }

    private SonicCdAudioProfile(Supplier<CdDiscDataSource> disc, String presentationGameId) {
        super(SOUND_MAP, MUSIC_MAP);
        this.disc = Objects.requireNonNull(disc, "disc");
        this.presentationGameId = presentationGameId;
        this.subCpu = new CdSubCpuAudio(this::trackSource, this::readDiscFile);
    }


    private static final class SoundInventory {
        static final com.openggf.game.audio.RomSoundCatalog.Catalog CATALOG = buildNativeSounds();
    }
    public static com.openggf.game.audio.RomSoundCatalog.Catalog nativeSounds() { return SoundInventory.CATALOG; }
    private static com.openggf.game.audio.RomSoundCatalog.Catalog buildNativeSounds() {
        var music = new java.util.ArrayList<com.openggf.game.audio.RomSoundCatalog.Entry>();
        for (int id = 0; id < 256; id++) {
            var command = CdSubCpuAudio.command(id);
            if (command != null && (command.action() == CdSubCpuAudio.Action.CDDA_REPEAT
                    || command.action() == CdSubCpuAudio.Action.CDDA_ONCE
                    || command.name().contains("MUS"))) {
                music.add(new com.openggf.game.audio.RomSoundCatalog.Entry(command.name(), command.name(), id, id));
            }
        }
        var sfx = new java.util.ArrayList<com.openggf.game.audio.RomSoundCatalog.Entry>();
        for (int id = CdFmSmpsLoader.FIRST_SFX; id <= CdFmSmpsLoader.LAST_SFX; id++)
            sfx.add(new com.openggf.game.audio.RomSoundCatalog.Entry("FM_%02X".formatted(id), "FM %02X".formatted(id), id, id));
        return new com.openggf.game.audio.RomSoundCatalog.Catalog(music, sfx);
    }

    @Override public boolean routeMusicRequest(int id, StreamedMusicPort streamed) {
        var command = CdSubCpuAudio.command(id);
        if (command == null) return false;
        if (nativeSounds().music().stream().anyMatch(e -> e.soundId() == id)) {
            boolean replacement = streamed.hasStockOverride(id);
            subCpu.suppressMusic(replacement);
            if (!replacement) streamed.stop();
            return replacement;
        }
        if (subCpu.musicSuppressed()) {
            switch (command.action()) {
                case CDDA_STOP -> { streamed.stop(); subCpu.suppressMusic(false); }
                case CDDA_FADE -> streamed.fadeOut(96, 1);
                case PCM_QUEUE -> {
                    // PauseMusic and UnpauseMusic (Level/Main.asm:620-672) use
                    // PCM commands in the Past. Keep forwarding them to the driver.
                    if (id == CdSoundRequests.PAUSE_PCM) streamed.pause(StreamedMusicPort.PAUSE_APP);
                    if (id == CdSoundRequests.UNPAUSE_PCM) streamed.resume(StreamedMusicPort.PAUSE_APP);
                }
                case CDDA_PAUSE -> streamed.pause(StreamedMusicPort.PAUSE_APP);
                case CDDA_UNPAUSE -> streamed.resume(StreamedMusicPort.PAUSE_APP);
                default -> { }
            }
        }
        return false;
    }

    public static Map<GameSound, Integer> soundMap() {
        return SOUND_MAP;
    }

    void releaseHeldFmEffects() {
        // Level and object code write the FM driver's jump flag directly.
        subCpu.awaitPresentation();
        fmDriver.setJumpCondition(true);
    }

    /** Acquire the video program's audio owner, also retiring any replacement for the outgoing disc track. */
    public static CdSubCpuAudio takeVideoAudio(AudioManager manager) {
        if (manager == null || !(manager.getAudioProfile() instanceof SonicCdAudioProfile cd)) return null;
        if (cd.subCpu.musicSuppressed()) {
            // Retire the replacement through its presentation voice. Stopping the streamed port
            // directly leaves a live cursor with no source on the next frame.
            manager.stopMusic();
            cd.subCpu.suppressMusic(false);
        }
        return cd.subCpu;
    }

    public CdSubCpuAudio subCpuAudio() {
        return subCpu;
    }

    /**
     * {@code PlayLevelMusic}: {@code MusicPlayCmds[zone * 4 + timeZone + goodFuture]}
     * (Level/Main.asm:555-583), with the payload's period standing for the time zone
     * (past 0, present 1, future 2, plus 1 for a good future).
     */
    public static int stageMusicCommand(CdStagePayload payload) {
        int timeZone = switch (payload.stage().period()) {
            case PAST -> 0;
            case PRESENT -> 1;
            case BAD_FUTURE -> 2;
            case GOOD_FUTURE -> 3;
        };
        return STAGE_MUSIC[payload.stage().zone().ordinal()][timeZone];
    }

    @Override
    public SmpsLoader createRomlessSmpsLoader() {
        CdFmSoundAssets bank = assets();
        return bank == null ? null : new CdFmSmpsLoader(bank);
    }

    @Override
    public AudioRequestService createAudioRequestService() {
        return new CdFmSoundRequestService(id -> {
            CdFmSoundAssets bank = assets();
            if (bank == null) throw new IllegalStateException("FM priorities need the loaded disc");
            return bank.nativePriorityByte(id);
        }, subCpu, fmDriver, id -> assets().usesFirstFmChannel(id));
    }

    @Override
    public String presentationGameId() {
        return presentationGameId;
    }

    @Override
    public void configurePresentationCoordFlagHandlers(SmpsCoordFlagHandlerOwner owner) {
        owner.register(presentationGameId, ignored -> new CdFmCoordFlagHandler(fmDriver));
    }

    @Override
    public SmpsSequencerConfig getSequencerConfig() {
        return CdFmSequencerConfig.standalone();
    }

    /**
     * Every admitted effect replaces the tracks on its channels: {@code PlaySFX} copies the new
     * header over the slot without a priority test (FM/_Driver.asm:803-856). Bit 7 makes the
     * shared per-channel lock treat each effect as replaceable; the native whole-request
     * priority runs in {@link CdFmSoundRequestService}.
     */
    @Override
    public int getSfxPriority(int soundId) {
        return 0x80;
    }

    /**
     * The engine's music fade is Sonic CD's {@code SCMD_FADECDA} ({@code FadeOutMusic},
     * Level/Sub CPU.asm:11-12): the CD track fades; FM effects have no music to fade.
     */
    @Override
    public boolean fadeExternalMusic() {
        subCpu.submit(CdSubCpuAudio.commandId("SCMD_FADECDA"));
        return true;
    }

    @Override public int getSpeedShoesOnCommandId() { return -1; }
    @Override public int getSpeedShoesOffCommandId() { return -1; }
    @Override public int getInvincibilityMusicId() { return INVINCIBILITY_COMMAND; }
    @Override public int getExtraLifeMusicId() { return -1; }

    /** CollectRing .GainLife requests SCMD_YESSFX at 100 and 200 rings (Level/_Objects/Ring/Main.asm:290-307). */
    @Override
    public void playRingExtraLife(AudioManager audio) {
        audio.playMusic(CdSoundRequests.YES_VOICE);
    }

    @Override public int getDrowningMusicId() { return -1; }

    private synchronized CdFmSoundAssets assets() {
        CdDiscDataSource current = disc.get();
        if (current == null) return null;
        if (current != assetsDisc) {
            try {
                assets = CdFmSoundAssets.fromPrograms(current.assets());
            } catch (IOException e) {
                throw new UncheckedIOException("Sonic CD FM bank could not be read", e);
            }
            assetsDisc = current;
        }
        return assets;
    }

    private byte[] readDiscFile(com.openggf.game.soniccd.CdNativeFile file) {
        CdDiscDataSource current = disc.get();
        if (current == null) throw new IllegalStateException("PCM bank " + file + " needs the loaded disc");
        try {
            return current.readFile(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Sonic CD PCM bank could not be read", e);
        }
    }

    private CdCddaPlayer.TrackSource trackSource() {
        CdDiscDataSource current = disc.get();
        if (current == null) return null;
        var programs = current.assets();
        return new CdCddaPlayer.TrackSource() {
            @Override public long programFrames(int track) { return programs.audioTrackFrames(track); }
            @Override public byte[] readFrames(int track, long firstFrame, int count) throws IOException {
                return programs.readAudioFrames(track, firstFrame, count);
            }
        };
    }

    private static int[][] loadStageMusic() {
        int[][] table = new int[7][4];
        try (InputStream in = SonicCdAudioProfile.class.getResourceAsStream("/soniccd/stage-music.tsv")) {
            if (in == null) throw new IllegalStateException("stage-music.tsv is missing");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t");
                table[Integer.parseInt(f[0])][Integer.parseInt(f[1])] = Integer.parseInt(f[2], 16);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return table;
    }
}
