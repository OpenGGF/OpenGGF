package com.openggf.game.chaotix;

import com.openggf.control.PlayerInputState;
import com.openggf.game.chaotix.ChaotixPad.Polls;
import com.openggf.game.common.LinkedCartridge;

import java.io.IOException;
import java.io.InputStream;

/** A separate, single-controller practice session for the first Isolated Island tutorial. */
public final class ChaotixGame {
    public enum Phase { READY, PLAYING, PAUSED, CLEAR, RETRY }

    private final LinkedCartridge cartridge;
    private final ChaotixLink link;
    private final int height;
    private final int[] screen;
    private final ChaotixSprites sprites;
    private final ChaotixIslandSprites actors;
    private final ChaotixPlanes planes;
    private ChaotixIsland island;
    private Phase phase;
    private int viewX, viewY;
    private byte[] indexed;
    private Polls polls;

    public static ChaotixGame open(InputStream input) throws IOException {
        return new ChaotixGame(LinkedCartridge.read(input));
    }

    private ChaotixGame(LinkedCartridge cartridge) throws IOException {
        this.cartridge = cartridge;
        if (cartridge.revision() == LinkedCartridge.Revision.CRACKERS) {
            throw new IOException("Expected Knuckles' Chaotix for Japan/USA or Europe");
        }
        var rom = cartridge.rom();
        var pull = cartridge.pullTable();
        link = new ChaotixLink(pull.start(), pull.cap(), pull::at);
        height = cartridge.revision() == LinkedCartridge.Revision.CHAOTIX_EUROPE ? 240 : 224;
        screen = new int[ChaotixRaster.WIDTH * height];
        sprites = new ChaotixSprites(rom);
        actors = new ChaotixIslandSprites(rom);
        reset();
        planes = new ChaotixPlanes(rom, island.map);
        opening();
    }

    private void reset() throws IOException {
        island = new ChaotixIsland(cartridge.rom(), link);
        sprites.begin(ChaotixIsland.STAGE, height);
        phase = Phase.READY;
        polls = new Polls(cartridge.revision() == LinkedCartridge.Revision.CHAOTIX_EUROPE);
    }

    public int[] pixels() { return screen; }
    public int height() { return height; }
    public Phase phase() { return phase; }

    public void step(PlayerInputState pad) throws IOException {
        int buttons = polls.sample(pad);
        if (buttons != Polls.SKIP) advance(buttons & ~Polls.START, (buttons & Polls.START) != 0);
    }

    // This extra lets the player release the launch spin manually. No
    // BIOS startup, title, colour test or loading-time estimate is needed.
    void advance(int buttons, boolean startPressed) throws IOException {
        if (phase == Phase.READY) {
            if (startPressed) {
                island.start(buttons);
                phase = Phase.PLAYING;
            } else opening();
            return;
        }
        if (startPressed) {
            if (phase == Phase.RETRY || phase == Phase.CLEAR || (buttons & ChaotixPad.RECALL) != 0) {
                reset();
                opening();
            } else {
                phase = phase == Phase.PLAYING ? Phase.PAUSED : Phase.PLAYING;
            }
            return;
        }
        if (phase != Phase.PLAYING) return;
        island.step(buttons);
        // DrawObjects and VInt_StageInit. By the time a sprite picture is
        // visible the palette, rings and pickup effects have advanced. They
        // still use the camera that projected the completed picture.
        planes.water(island.elapsed);
        planes.band(island.band.link().distance());
        planes.draw(viewX, viewY, indexed, screen);
        planes.rings(island, viewX, indexed, screen);
        project();

        if (island.finishTicks > 0) phase = Phase.CLEAR;
        else if (island.elapsed >= 10 * 60 * 60 || island.objects.balance < -99) phase = Phase.RETRY;
    }

    private void opening() throws IOException {
        island.spin();
        project();
        planes.water(0);
        planes.draw(viewX, viewY, indexed, screen);
    }

    private void project() throws IOException {
        viewX = island.cameraX;
        viewY = island.cameraY;
        indexed = sprites.draw(actors.build(island, island.clock - 1), island.clock);
    }
}
