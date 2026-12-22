package tractor;

import com.openggf.mods.scene.SceneAudio;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BarnBandTest {
    @Test void aFullMenuLoopAndBothBuildsProducePlayableCuesWithoutTouchingStockMusic() {
        var output = new SceneAudio() {
            int count;
            @Override public boolean playGeneratedSfx(int rate, short[] mono) {
                SceneAudio.super.playGeneratedSfx(rate, mono); // check the real length and rate limits
                int peak = 0;
                for (short value : mono) peak = Math.max(peak, Math.abs((int) value));
                assertTrue(peak > 0 && peak < Short.MAX_VALUE, "silent or clipped cue");
                count++;
                return true;
            }
            @Override public void playMusic(int id) { fail(); }
            @Override public void playSfx(int id) { fail(); }
            @Override public void fadeOutMusic() { fail(); }
            @Override public void stopMusic() { fail(); }
        };
        var band = new BarnBand(output);
        for (int i = 0; i < 32 * 24; i++) band.menu(false);
        assertEquals(32, output.count);
        band.ignition();
        band.circle();
        int previous = output.count;
        for (int t = 0; t <= 90; t++) band.nitro(t);
        band.shatter();
        assertEquals(previous + 12, output.count, "ignition, ten diesel beats and one crash");
        for (boolean cover : new boolean[]{true, false}) {
            var garage = new Garage(true, 0);
            var player = new GarageTest.Player();
            player.rings = 75;
            int start = output.count;
            for (int t = 0; t < 6 * (Garage.GONE + 1); t++) {
                garage.step(player, t, GarageTest.motion(0, false));
                if (garage.choosing()) {
                    if (garage.cover() != cover) garage.toggle();
                    garage.confirm();
                }
                band.visit(garage);
            }
            assertTrue(output.count >= start + 6 * 6);
        }
        for (int t = -55; t < 125; t++) band.inspection(t);
    }
}
