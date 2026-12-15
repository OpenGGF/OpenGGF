package com.openggf.game.internal;

/** The spawner follows the stored layout order and stops at the first record beyond the window. */
public interface StoredOrderObjectLayout {
    /** Retail cartridge layouts retain ROM order. Edited and creator-authored inventories keep spatial ordering. */
    StoredOrderObjectLayout ROM = () -> false;

    boolean includesEditedLayouts();
}
