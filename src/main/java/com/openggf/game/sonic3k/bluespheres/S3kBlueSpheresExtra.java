package com.openggf.game.sonic3k.bluespheres;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomIdentity;
import com.openggf.data.RomManager;
import com.openggf.game.nativemenu.NativeExtra;
import com.openggf.game.nativemenu.NativeMenuHostContext;
import com.openggf.game.nativemenu.NativeMenuScreen;
import com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageProvider;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Blue Spheres, the game S&amp;K starts when Sonic 1 is locked on, offered as
 * a native extra. The S&amp;K cartridge supplies every asset. Sonic 1 supplies
 * the header used by the lock-on dispatch.
 */
public final class S3kBlueSpheresExtra implements NativeExtra {
    private static final Logger LOGGER = Logger.getLogger(S3kBlueSpheresExtra.class.getName());

    @Override
    public String id() {
        return "blue-spheres";
    }

    @Override
    public String label() {
        return com.openggf.i18n.UiMessages.text("hub.extras.blue_spheres");
    }

    @Override
    public RomIdentity hostCartridge() {
        return RomIdentity.SK;
    }

    @Override
    public boolean available(RomManager roms) {
        if (!roms.isLogicalRomAvailable(hostCartridge()) || !roms.isLogicalRomAvailable(RomIdentity.S1)) {
            return false;
        }
        try {
            return S3kBlueSpheresLockOn.unlocksFullGame(
                    roms.openLogicalRom(hostCartridge()), roms.openLogicalRom(RomIdentity.S1));
        } catch (IOException failure) {
            LOGGER.log(Level.WARNING, "Cannot read the Blue Spheres lock-on cartridges", failure);
            return false;
        }
    }

    @Override
    public NativeMenuScreen open(NativeMenuHostContext context) throws IOException {
        var engine = context.engine();
        if (!(context.rootModule().getSpecialStageProvider() instanceof Sonic3kSpecialStageProvider stages)) {
            throw new IllegalStateException("Blue Spheres needs the S3K special stage");
        }
        var rom = engine.roms().getRom();
        RomByteReader sk = RomByteReader.fromRom(rom);
        if (!S3kBlueSpheresLockOn.unlocksFullGame(sk, engine.roms().openLogicalRom(RomIdentity.S1))) {
            throw new IOException("The attached cartridge does not unlock the full Blue Spheres game");
        }
        return new S3kBlueSpheresScreen(rom, new S3kBlueSpheresAssets(sk), stages,
                engine.audio(), engine.graphics(),
                engine.configuration().getBoolean(SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS));
    }
}
