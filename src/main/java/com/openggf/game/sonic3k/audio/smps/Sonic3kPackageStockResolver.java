package com.openggf.game.sonic3k.audio.smps;

import com.openggf.audio.smps.DacData;
import com.openggf.audio.smps.PackageStockResolver;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomIdentityTable;
import com.openggf.game.audio.CartridgePackageStockResolver;
import com.openggf.game.sonic3k.audio.Sonic3kAudioResourceProfile;

import java.io.IOException;
import java.util.Arrays;

import static com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants.S3_ROM_OFFSET_IN_COMBINED;
import static com.openggf.game.sonic3k.audio.Sonic3kSmpsConstants.Z80_BANK_MASK;

/** Launch-scoped lookup against the base game's pinned cartridge view. */
public final class Sonic3kPackageStockResolver implements CartridgePackageStockResolver {
    private final Rom rom;
    private Sonic3kAudioResourceProfile profile;
    private Sonic3kSmpsLoader loader;
    private DacData dac;
    private boolean unknownImage;
    private Sonic3kPackageStockResolver sonic3Title;

    public Sonic3kPackageStockResolver(Rom rom) {
        this.rom = rom;
    }

    @Override
    public RomIdentity cartridge() throws IOException {
        if (rom == null || !rom.isOpen()) throw new IOException("No loaded base-game ROM");
        if (profile == null) {
            try {
                profile = Sonic3kAudioResourceProfile.fromRom(rom);
            } catch (IllegalArgumentException unsupported) {
                throw new IOException(unsupported.getMessage(), unsupported);
            }
        }
        return switch (profile) {
            case LOCKED_ON -> RomIdentity.S3K;
            case SONIC_3 -> RomIdentity.S3;
            case SONIC_KNUCKLES -> RomIdentity.SK;
        };
    }

    @Override
    public CartridgePackageStockResolver alternateTitle(RomIdentity requested) throws IOException {
        if (requested != RomIdentity.S3 || cartridge() != RomIdentity.S3K) return null;
        if (sonic3Title == null) {
            // The S3 score names S3-local voices, envelopes and DAC samples. Use a
            // bounded view of the attached cartridge, just as a standalone S3 launch does.
            var image = RomByteReader.fromRom(rom);
            var view = image.window(S3_ROM_OFFSET_IN_COMBINED, image.size() - S3_ROM_OFFSET_IN_COMBINED);
            sonic3Title = new Sonic3kPackageStockResolver(Rom.fromReader(view, "Sonic 3 title soundtrack"));
        }
        return sonic3Title;
    }

    @Override
    public byte[] resolve(Locator locator) throws IOException {
        RomIdentity identity = cartridge();
        if (loader == null) {
            byte[] image = rom.readBytes(0, Math.toIntExact(rom.getSize()));
            unknownImage = RomIdentityTable.verify(identity, RomFingerprint.of(image)).isEmpty();
            if (unknownImage && profile == Sonic3kAudioResourceProfile.LOCKED_ON) {
                unknownImage = RomIdentityTable.verify(RomIdentity.SK, RomFingerprint.of(image, 0, 0x200000)).isEmpty()
                        || RomIdentityTable.verify(RomIdentity.S3, RomFingerprint.of(image, 0x200000, 0x200000)).isEmpty();
            }
            try {
                loader = new Sonic3kSmpsLoader(rom, profile);
            } catch (IllegalStateException unreadable) {
                throw new IOException(unreadable.getMessage(), unreadable);
            }
        }
        int index = locator.index();
        return switch (locator.table()) {
            case "bank" -> retailBank(locator.songId());
            case "global-fm" -> sliceVoice(loader.getGlobalVoiceData(), index * 25);
            case "local-fm" -> localVoice(locator.songId(), index);
            case "psg" -> loader.getPsgEnvelopes().get(index);
            case "mod" -> loader.getPlaybackModEnvelopes().get(index);
            case "dac" -> dacSample(index);
            default -> throw new IOException("Unsupported S3K stock table " + locator.table());
        };
    }

    @Override public boolean unknownImage() { return unknownImage; }

    private byte[] retailBank(int songId) throws IOException {
        final int musicId;
        try {
            musicId = profile.musicId(songId);
        } catch (IllegalArgumentException absent) {
            return null;
        }
        int address = loader.findMusicOffset(musicId);
        return address < 0 ? null : rom.readBytes(address & ~Z80_BANK_MASK, Z80_BANK_MASK + 1);
    }

    private byte[] localVoice(int songId, int slot) {
        if (profile == Sonic3kAudioResourceProfile.SONIC_3) {
            songId = profile.musicId(songId & 255);
        } else if (profile == Sonic3kAudioResourceProfile.SONIC_KNUCKLES && songId >= 0x100) {
            return null;
        }
        if (!(loader.loadMusic(songId) instanceof Sonic3kSmpsData data)) return null;
        int pointer = data.getVoicePtr();
        if (pointer == 0) return null;
        return sliceVoice(data.getBankData(), pointer - data.getBankZ80Base() + slot * 25);
    }

    private static byte[] sliceVoice(byte[] bytes, int start) {
        if (bytes == null || start < 0 || start + 25 > bytes.length) return null;
        return Arrays.copyOfRange(bytes, start, start + 25);
    }

    private byte[] dacSample(int note) throws IOException {
        if (dac == null) {
            try {
                dac = loader.loadDacData();
            } catch (IllegalStateException unreadable) {
                throw new IOException(unreadable.getMessage(), unreadable);
            }
        }
        return PackageStockResolver.decodedDacSample(dac, note);
    }
}
