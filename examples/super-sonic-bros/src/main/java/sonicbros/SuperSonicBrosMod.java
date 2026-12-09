package sonicbros;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import sonicbros.ui.VoiceClips;

/**
 * Super Sonic Bros.: a platform fighter for up to four players (people or CPUs) on islands cut
 * from Sonic 3 &amp; Knuckles' zones, with Sonic, Tails, Knuckles, Robotnik, Mecha Sonic, Egg Robo
 * and Rhinobot, all drawn from the player's own ROM. Registers one startup scene, laid out for
 * the 400-pixel widescreen view, and measures its voice clips so the scene can say one line at
 * a time.
 */
public final class SuperSonicBrosMod implements GgfMod {
    static final String AUDIO_MANIFEST = "audio/audio-manifest.yaml";

    @Override public void register(ModContext context) {
        VoiceClips clips;
        try {
            String manifest = new String(context.modAssets().readBounded(AUDIO_MANIFEST, 64 * 1024),
                    StandardCharsets.UTF_8);
            clips = VoiceClips.read(manifest, path -> context.modAssets().readBounded(path, VoiceClips.MAX_CLIP_BYTES));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot measure Super Sonic Bros. voice clips", e);
        }
        context.requireDisplayWidth(400);
        context.registerStartupScene(() -> new BrosScene(clips));
    }
}
