package com.openggf.game.internal;

import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectSpriteSheet;

/** A stock cartridge with plain shield mappings and no native pattern sheet can borrow the carried art. */
public interface CarriedPlainShieldArt {
    void acceptPlainShield(ObjectSpriteSheet sheet, Palette source, Palette target);
}
