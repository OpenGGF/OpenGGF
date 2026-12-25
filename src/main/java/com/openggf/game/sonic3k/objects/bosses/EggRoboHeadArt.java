package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.level.objects.ObjectServices;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Native EggRobo head requests target the shared ship tile bank. */
final class EggRoboHeadArt {
    private EggRoboHeadArt() {}

    static void submit(ObjectServices services) {
        // sub_67B14 (sonic3k.asm:136125-136131) issues a fresh request on
        // each call, even when a previous copy is still in the module FIFO.
        try {
            if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services,
                    Sonic3kConstants.ART_KOSM_EGG_ROBO_HEAD_ADDR,
                    Sonic3kConstants.ART_TILE_ROBOTNIK_SHIP * 32)) {
                throw new IllegalStateException("EggRobo head module FIFO is full");
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Unable to submit EggRobo head art", failure);
        }
    }
}
