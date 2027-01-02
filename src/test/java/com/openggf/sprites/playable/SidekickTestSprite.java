package com.openggf.sprites.playable;

/** Lightweight stock roles for CPU fixtures that do not load character definitions. */
abstract class SidekickTestSprite extends AbstractPlayableSprite {
    SidekickTestSprite(String code) {
        super(code, (short) 0, (short) 0);
    }

    @Override
    public SecondaryAbility getSecondaryAbility() {
        return getCode().startsWith("tails") ? SecondaryAbility.FLY : SecondaryAbility.NONE;
    }

    @Override public void draw() {}
    @Override public void defineSpeeds() {}
    @Override protected void createSensorLines() {}
}
