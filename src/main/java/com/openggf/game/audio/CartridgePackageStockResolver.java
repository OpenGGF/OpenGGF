package com.openggf.game.audio;

import com.openggf.audio.smps.PackageStockResolver;
import com.openggf.data.RomIdentity;

import java.io.IOException;

/** Identifies the launch cartridge before a mod asks for any of its instruments. */
public interface CartridgePackageStockResolver extends PackageStockResolver {
    RomIdentity cartridge() throws IOException;

    /** A second title soundtrack available inside this image, never a general cartridge alias. */
    default CartridgePackageStockResolver alternateTitle(RomIdentity requested) throws IOException {
        return null;
    }
}
